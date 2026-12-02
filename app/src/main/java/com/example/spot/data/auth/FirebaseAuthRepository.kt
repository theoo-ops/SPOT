package com.example.spot.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.ClearCredentialException
import com.example.spot.data.profile.ProfileName
import com.example.spot.data.profile.UserDocuments
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Firebase Authentication: email/password and Google. Logs carry exception class names and error
 * codes only, never emails, names, passwords or tokens.
 *
 * Each action runs in [scope] (the app's scope), not the caller's: signing in switches the whole UI
 * from the sign-in screens to the app, which ends the sign-in screen's ViewModel, and the follow-up
 * work (the users/{uid} document) must still finish.
 */
class FirebaseAuthRepository(
    private val auth: FirebaseAuth,
    private val users: UserDocuments,
    private val network: NetworkMonitor,
    private val google: GoogleIdTokenSource,
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
) : AuthRepository {

    private val state = MutableStateFlow(auth.currentUser.toState())
    override val authState: StateFlow<AuthState> = state.asStateFlow()

    init {
        // Already signed in (and verified) at launch: make sure the profile document exists (an earlier
        // attempt may have been offline). Does nothing when it exists.
        auth.currentUser?.takeIf { state.value is AuthState.SignedIn }?.let { user ->
            scope.launch { users.ensureUserDoc(user.uid, user.fallbackName()) }
        }
        // Sign-in, sign-out, account deleted. (Verifying the email doesn't fire this: refreshVerification
        // publishes that one.) Lives as long as the app, like this repository.
        auth.addAuthStateListener { publish(it.currentUser) }
    }

    /**
     * The one place [authState] changes. Becoming SignedIn (new account, or just verified) also creates
     * users/{uid} if needed: the Firestore rules only accept it from a verified account.
     */
    private fun publish(user: FirebaseUser?) {
        val previous = state.value
        val next = user.toState()
        state.value = next
        if (user != null && next is AuthState.SignedIn && (previous as? AuthState.SignedIn)?.uid != next.uid) {
            scope.launch { users.ensureUserDoc(user.uid, user.fallbackName()) }
        }
    }

    override suspend fun signIn(email: String, password: String): AuthResult = inAppScope {
        if (isOffline()) return@inAppScope AuthResult.Failure(AuthError.Offline)
        try {
            auth.signInWithEmailAndPassword(email.trim(), password).await()
            AuthResult.Success // unverified accounts land on Check your email
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Failure(e.toAuthError().also { log("Sign-in failed: ${e.javaClass.simpleName}") })
        }
    }

    override suspend fun signUp(displayName: String, email: String, password: String): AuthResult = inAppScope {
        if (isOffline()) return@inAppScope AuthResult.Failure(AuthError.Offline)
        try {
            val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            if (user != null) {
                // Kept on the Auth account until the email is verified; users/{uid} is created from it then.
                runCatching { user.updateProfile(userProfileChangeRequest { this.displayName = ProfileName.forStorage(displayName) }).await() }
                    .onFailure { log("Saving the name on the account failed: ${it.javaClass.simpleName}") }
                // Best effort: Check your email has "Resend email" if this one doesn't arrive.
                runCatching { user.sendEmailVerification().await() }
                    .onFailure { log("Sending the verification email failed: ${it.javaClass.simpleName}") }
            }
            AuthResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Failure(e.toAuthError().also { log("Sign-up failed: ${e.javaClass.simpleName}") })
        }
    }

    override suspend fun sendPasswordReset(email: String): AuthResult = inAppScope {
        if (isOffline()) return@inAppScope AuthResult.Failure(AuthError.Offline)
        try {
            auth.sendPasswordResetEmail(email.trim()).await()
            AuthResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Password reset failed: ${e.javaClass.simpleName}")
            when (val error = e.toAuthError()) {
                // "No account with this email" must look like success, or the screen reveals who has an account.
                AuthError.WrongCredentials, AuthError.UserDisabled -> AuthResult.Success
                else -> AuthResult.Failure(error)
            }
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context): GoogleSignInResult {
        if (isOffline()) return GoogleSignInResult.Offline
        // The sheet belongs to the Activity, so it runs in the caller's scope (rotation keeps the ViewModel
        // and this call alive); only the Firebase part below moves to the app scope.
        val token = when (val result = google.getIdToken(activityContext)) {
            is GoogleTokenResult.Token -> result
            GoogleTokenResult.Cancelled -> return GoogleSignInResult.Cancelled
            GoogleTokenResult.NoAccount -> return GoogleSignInResult.NoGoogleAccount
            GoogleTokenResult.PlayServicesUnavailable -> return GoogleSignInResult.PlayServicesUnavailable
            GoogleTokenResult.Interrupted -> return GoogleSignInResult.Interrupted
            GoogleTokenResult.Failed -> return GoogleSignInResult.Failed
        }
        return inAppScope {
            try {
                // No nonce: Firebase's Android Google flow verifies the ID token itself and
                // GoogleAuthProvider.getCredential has no nonce parameter, so a nonce would never be checked.
                val credential = GoogleAuthProvider.getCredential(token.idToken, null)
                val result = auth.signInWithCredential(credential).await()
                val user = result.user ?: return@inAppScope GoogleSignInResult.Failed
                // Every time, not only when new: it creates the document if missing and never overwrites a
                // saved name (a returning user, or an email account that Google just took over).
                users.ensureUserDoc(user.uid, ProfileName.fromAccount(token.displayName, token.email))
                GoogleSignInResult.Success(isNewUser = result.additionalUserInfo?.isNewUser == true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Google sign-in failed: ${e.javaClass.simpleName}")
                when (e) {
                    is FirebaseAuthUserCollisionException -> GoogleSignInResult.EmailCollision
                    is FirebaseNetworkException -> GoogleSignInResult.Offline
                    else -> GoogleSignInResult.Failed
                }
            }
        }
    }

    override suspend fun signOut() {
        auth.signOut() // authState -> SignedOut: SpotRoot swaps the app for the sign-in screens
        clearCredentialState()
    }

    override suspend fun refreshVerification(): VerificationResult = inAppScope {
        val user = auth.currentUser ?: return@inAppScope VerificationResult.Failed
        if (isOffline()) return@inAppScope VerificationResult.Offline
        try {
            user.reload().await() // fetches emailVerified from the server
            val fresh = auth.currentUser ?: return@inAppScope VerificationResult.Failed
            if (!fresh.isEmailVerified) return@inAppScope VerificationResult.NotYet
            // A new token carries email_verified = true, which the Firestore rules check.
            fresh.getIdToken(true).await()
            publish(fresh)
            VerificationResult.Verified
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Checking verification failed: ${e.javaClass.simpleName}")
            e.toVerificationResult()
        }
    }

    override suspend fun resendVerification(): VerificationResult = inAppScope {
        val user = auth.currentUser ?: return@inAppScope VerificationResult.Failed
        if (isOffline()) return@inAppScope VerificationResult.Offline
        try {
            user.sendEmailVerification().await()
            VerificationResult.EmailSent
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Resending the verification email failed: ${e.javaClass.simpleName}")
            e.toVerificationResult()
        }
    }

    override fun currentSignInMethod(): SignInMethod? {
        val providers = auth.currentUser?.providerData?.map { it.providerId } ?: return null
        return when {
            EmailAuthProvider.PROVIDER_ID in providers -> SignInMethod.Password
            GoogleAuthProvider.PROVIDER_ID in providers -> SignInMethod.Google
            else -> null
        }
    }

    override suspend fun deleteAccount(reauthentication: Reauthentication): DeleteAccountResult {
        if (isOffline()) return DeleteAccountResult.Offline
        val user = auth.currentUser ?: return DeleteAccountResult.Failed
        val credential: AuthCredential = when (reauthentication) {
            is Reauthentication.Password ->
                EmailAuthProvider.getCredential(user.email ?: return DeleteAccountResult.Failed, reauthentication.password)
            // The sheet runs in the caller's scope, like signing in.
            is Reauthentication.Google -> when (val token = google.getIdToken(reauthentication.activityContext)) {
                is GoogleTokenResult.Token -> GoogleAuthProvider.getCredential(token.idToken, null)
                GoogleTokenResult.Cancelled -> return DeleteAccountResult.Cancelled
                else -> return DeleteAccountResult.Failed
            }
        }
        return inAppScope {
            try {
                user.reauthenticate(credential).await()
                // Data first, while the account can still pass the rules; then the account itself.
                users.deleteUserData(user.uid)
                user.delete().await() // authState -> SignedOut: the app returns to Sign In
                clearCredentialState()
                DeleteAccountResult.Deleted
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Deleting the account failed: ${e.javaClass.simpleName}")
                e.toDeleteResult(withPassword = reauthentication is Reauthentication.Password)
            }
        }
    }

    private suspend fun clearCredentialState() {
        try {
            // So the Google account chooser appears next time instead of reusing the last account.
            CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: ClearCredentialException) {
            log("Clearing credential state failed: ${e.javaClass.simpleName}")
        }
    }

    private fun isOffline() = network.status.value == NetworkStatus.Offline

    private suspend fun <T> inAppScope(block: suspend () -> T): T = scope.async { block() }.await()
}

private fun FirebaseUser?.toState(): AuthState = if (this == null) {
    AuthState.SignedOut
} else {
    accountState(uid, email, isEmailVerified, hasPassword = providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID })
}

/**
 * Email/password accounts must verify their address before using the app. Google accounts come verified
 * (and an email account that Google took over or linked is verified too).
 */
internal fun accountState(uid: String, email: String?, emailVerified: Boolean, hasPassword: Boolean): AuthState =
    if (hasPassword && !emailVerified) AuthState.Unverified(uid, email.orEmpty()) else AuthState.SignedIn(uid)

private fun FirebaseUser.fallbackName() = ProfileName.fromAccount(displayName, email)

/** Firebase exception -> what the screen explains. */
internal fun Exception.toAuthError(): AuthError = when (this) {
    is FirebaseNetworkException -> AuthError.Offline
    is FirebaseTooManyRequestsException -> AuthError.TooManyRequests
    is FirebaseAuthWeakPasswordException -> AuthError.WeakPassword        // before its parent class below
    is FirebaseAuthUserCollisionException -> AuthError.EmailInUse
    is FirebaseAuthInvalidUserException ->
        if (errorCode == "ERROR_USER_DISABLED") AuthError.UserDisabled else AuthError.WrongCredentials
    is FirebaseAuthInvalidCredentialsException ->
        if (errorCode == "ERROR_INVALID_EMAIL") AuthError.InvalidEmail else AuthError.WrongCredentials
    else -> AuthError.Unknown
}

internal fun Exception.toVerificationResult(): VerificationResult = when (this) {
    is FirebaseNetworkException -> VerificationResult.Offline
    is FirebaseTooManyRequestsException -> VerificationResult.TooManyRequests
    else -> VerificationResult.Failed
}

/**
 * [withPassword]: the user typed a password (else they picked a Google account). A Google sign-in is never
 * reported as a wrong password: Firebase's documented error for "a different account" is
 * ERROR_USER_MISMATCH, and the Auth emulator reports it as an invalid credential instead.
 */
internal fun Exception.toDeleteResult(withPassword: Boolean): DeleteAccountResult = when (this) {
    is FirebaseNetworkException -> DeleteAccountResult.Offline
    is FirebaseTooManyRequestsException -> DeleteAccountResult.TooManyRequests
    is FirebaseAuthInvalidUserException ->
        if (errorCode == "ERROR_USER_MISMATCH") DeleteAccountResult.WrongAccount else DeleteAccountResult.Failed
    is FirebaseAuthInvalidCredentialsException ->
        if (withPassword) DeleteAccountResult.WrongPassword else DeleteAccountResult.WrongAccount
    else -> DeleteAccountResult.Failed
}
