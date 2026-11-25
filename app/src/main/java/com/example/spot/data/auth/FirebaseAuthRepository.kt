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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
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

    override val authState: StateFlow<AuthState> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser.toState()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.stateIn(scope, SharingStarted.Eagerly, auth.currentUser.toState())

    init {
        // Already signed in at launch: make sure the profile document exists (an earlier attempt may
        // have been offline). Does nothing when it exists.
        auth.currentUser?.let { user -> scope.launch { users.ensureUserDoc(user.uid, user.fallbackName()) } }
    }

    override suspend fun signIn(email: String, password: String): AuthResult = inAppScope {
        if (isOffline()) return@inAppScope AuthResult.Failure(AuthError.Offline)
        try {
            val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user
            user?.let { users.ensureUserDoc(it.uid, it.fallbackName()) }
            AuthResult.Success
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
                val name = ProfileName.forStorage(displayName)
                // Best effort: the Auth profile name is only the fallback if users/{uid} has to be recreated.
                runCatching { user.updateProfile(userProfileChangeRequest { this.displayName = name }).await() }
                users.ensureUserDoc(user.uid, name)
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

private fun FirebaseUser?.toState(): AuthState = if (this == null) AuthState.SignedOut else AuthState.SignedIn(uid)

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
