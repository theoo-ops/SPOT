package com.example.spot.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Who is signed in. Firebase knows this synchronously at launch, so there is no "loading" state. */
sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val uid: String) : AuthState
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

    private fun signedIn(): AuthResult {
        state.value = AuthState.SignedIn("debug-user")
        return AuthResult.Success
    }
}
