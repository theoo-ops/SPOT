package com.example.spot.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Who is signed in. Firebase knows this synchronously at launch, so there is no "loading" state. */
sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val uid: String) : AuthState

    /**
     * Signed in with email and password, but the address isn't verified yet: the app stays behind the
     * "Check your email" screen. [email] is shown there so the user knows which inbox to check.
     */
    data class Unverified(val uid: String, val email: String) : AuthState
}

/** "I've verified" and "Resend email" on the Check your email screen. */
enum class VerificationResult {
    /** Verified: the app opens. */
    Verified,
    NotYet,
    EmailSent,
    Offline,
    TooManyRequests,
    Failed,
}

/** How the current account proves who it is again before it can be deleted. */
enum class SignInMethod { Password, Google }

/** Firebase deletes an account only after a recent sign-in, so deleting starts by signing in again. */
sealed interface Reauthentication {
    data class Password(val password: String) : Reauthentication
    /** [activityContext] must be an Activity, as for "Continue with Google". */
    data class Google(val activityContext: Context) : Reauthentication
}

sealed interface DeleteAccountResult {
    /** The account and its data are gone; the app is back at Sign In. */
    data object Deleted : DeleteAccountResult
    /** The Google sheet was closed: nothing was deleted, show nothing. */
    data object Cancelled : DeleteAccountResult
    data object WrongPassword : DeleteAccountResult
    /** A different Google account was picked than the one signed in. */
    data object WrongAccount : DeleteAccountResult
    data object Offline : DeleteAccountResult
    data object TooManyRequests : DeleteAccountResult
    data object Failed : DeleteAccountResult
}

/** Why an email/password action failed, in terms the screens can explain. Never raw exception text. */
enum class AuthError {
    InvalidEmail,
    /** Wrong password, or no account with that email (Firebase no longer tells them apart). */
    WrongCredentials,
    EmailInUse,
    WeakPassword,
    UserDisabled,
    TooManyRequests,
    Offline,
    Unknown,
}

sealed interface AuthResult {
    data object Success : AuthResult
    data class Failure(val error: AuthError) : AuthResult
}

/** Every way "Continue with Google" can end. */
sealed interface GoogleSignInResult {
    data class Success(val isNewUser: Boolean) : GoogleSignInResult
    /** The user closed the Google sheet: show nothing. */
    data object Cancelled : GoogleSignInResult
    data object NoGoogleAccount : GoogleSignInResult
    data object Offline : GoogleSignInResult
    /** The email already belongs to a SPOT account that can't be linked automatically. */
    data object EmailCollision : GoogleSignInResult
    /** Google Play services missing, disabled or too old. */
    data object PlayServicesUnavailable : GoogleSignInResult
    /** The sheet was interrupted (another app took over, the system cancelled it). Worth retrying. */
    data object Interrupted : GoogleSignInResult
    data object Failed : GoogleSignInResult
}

interface AuthRepository {
    val authState: StateFlow<AuthState>

    suspend fun signIn(email: String, password: String): AuthResult

    /** Creates the account and its users/{uid} document with [displayName]. */
    suspend fun signUp(displayName: String, email: String, password: String): AuthResult

    /** Succeeds whether or not an account uses [email], so the screen never reveals which emails exist. */
    suspend fun sendPasswordReset(email: String): AuthResult

    /**
     * The "Continue with Google" button flow. [activityContext] must be an Activity: Credential Manager
     * shows its sheet on top of it (the application context fails).
     */
    suspend fun signInWithGoogle(activityContext: Context): GoogleSignInResult

    /** Signs out of Firebase, then clears Credential Manager's state so the account chooser shows next time. */
    suspend fun signOut()

    /** Checks with Firebase whether the email link was tapped; [Verified] switches [authState] to SignedIn. */
    suspend fun refreshVerification(): VerificationResult

    /** Sends the verification email again. */
    suspend fun resendVerification(): VerificationResult

    /** Which way the signed-in account can sign in again (password wins when it has both). Null when signed out. */
    fun currentSignInMethod(): SignInMethod?

    /**
     * Signs in again with [reauthentication], then deletes users/{uid}, its saved spots and the account.
     * Nothing is deleted unless the sign-in succeeds; offline, nothing is attempted.
     */
    suspend fun deleteAccount(reauthentication: Reauthentication): DeleteAccountResult
}

/** Previews, tests and the debug data set: always signed in, every action succeeds. */
class InMemoryAuthRepository(initial: AuthState = AuthState.SignedIn("debug-user")) : AuthRepository {
    private val state = MutableStateFlow(initial)
    override val authState: StateFlow<AuthState> = state

    override suspend fun signIn(email: String, password: String): AuthResult = signedIn()
    override suspend fun signUp(displayName: String, email: String, password: String): AuthResult = signedIn()
    override suspend fun sendPasswordReset(email: String): AuthResult = AuthResult.Success
    override suspend fun signInWithGoogle(activityContext: Context): GoogleSignInResult {
        signedIn()
        return GoogleSignInResult.Success(isNewUser = false)
    }

    override suspend fun signOut() {
        state.value = AuthState.SignedOut
    }

    override suspend fun refreshVerification(): VerificationResult {
        signedIn()
        return VerificationResult.Verified
    }

    override suspend fun resendVerification(): VerificationResult = VerificationResult.EmailSent
    override fun currentSignInMethod(): SignInMethod? = if (state.value is AuthState.SignedOut) null else SignInMethod.Password
    override suspend fun deleteAccount(reauthentication: Reauthentication): DeleteAccountResult {
        state.value = AuthState.SignedOut
        return DeleteAccountResult.Deleted
    }

    private fun signedIn(): AuthResult {
        state.value = AuthState.SignedIn("debug-user")
        return AuthResult.Success
    }
}
