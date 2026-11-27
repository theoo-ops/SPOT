package com.example.spot.ui.auth

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.R
import com.example.spot.data.auth.AuthError
import com.example.spot.data.auth.AuthRepository
import com.example.spot.data.auth.AuthResult
import com.example.spot.data.auth.GoogleSignInResult
import com.example.spot.data.profile.ProfileName
import com.example.spot.di.AppGraph
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import kotlinx.coroutines.launch

/** Which button started the action in progress; both buttons are disabled while it isn't null. */
enum class AuthBusy { Email, Google }

/** A message under the form. [retryGoogle] adds "Try again"; info messages (reset link sent) aren't errors. */
@Immutable
data class AuthMessage(@param:StringRes val text: Int, val isError: Boolean = true, val retryGoogle: Boolean = false)

/** The one place the form rules live. Returns a string resource for the field's error, or null. */
object AuthValidation {
    const val MinPasswordLength = 6 // Firebase's own minimum
    private val EmailShape = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    @StringRes fun email(email: String): Int? = when {
        email.isBlank() -> R.string.auth_error_email_empty
        !EmailShape.matches(email.trim()) -> R.string.auth_error_email_invalid
        else -> null
    }

    @StringRes fun signInPassword(password: String): Int? = if (password.isEmpty()) R.string.auth_error_password_empty else null

    @StringRes fun newPassword(password: String): Int? = when {
        password.isEmpty() -> R.string.auth_error_password_empty
        password.length < MinPasswordLength -> R.string.auth_error_password_short
        else -> null
    }

    @StringRes fun name(name: String): Int? = if (name.isBlank()) R.string.auth_error_name_empty else null
}

@StringRes
internal fun AuthError.message(): Int = when (this) {
    AuthError.WrongCredentials -> R.string.auth_msg_wrong_credentials
    AuthError.EmailInUse -> R.string.auth_msg_email_in_use
    AuthError.UserDisabled -> R.string.auth_msg_user_disabled
    AuthError.TooManyRequests -> R.string.auth_msg_too_many
    AuthError.Offline -> R.string.auth_msg_offline
    AuthError.WeakPassword -> R.string.auth_error_password_short
    AuthError.InvalidEmail -> R.string.auth_error_email_invalid
    AuthError.Unknown -> R.string.auth_msg_unknown
}

/** Google result -> what the form shows. Cancelling the sheet (and success) shows nothing. */
internal fun GoogleSignInResult.message(): AuthMessage? = when (this) {
    is GoogleSignInResult.Success, GoogleSignInResult.Cancelled -> null
    GoogleSignInResult.NoGoogleAccount -> AuthMessage(R.string.auth_msg_google_no_account)
    GoogleSignInResult.Offline -> AuthMessage(R.string.auth_msg_offline)
    GoogleSignInResult.EmailCollision -> AuthMessage(R.string.auth_msg_google_collision)
    GoogleSignInResult.PlayServicesUnavailable -> AuthMessage(R.string.auth_msg_google_play_services)
    GoogleSignInResult.Interrupted -> AuthMessage(R.string.auth_msg_google_interrupted, retryGoogle = true)
    GoogleSignInResult.Failed -> AuthMessage(R.string.auth_msg_google_failed, retryGoogle = true)
}

/**
 * Shared by Sign In and Sign Up: progress, the message, and "Continue with Google".
 * State is Compose state written synchronously (like Search), so typing never makes the cursor jump.
 */
abstract class AuthFormViewModel(protected val auth: AuthRepository, network: NetworkMonitor) : ViewModel() {
    var busy by mutableStateOf<AuthBusy?>(null)
        protected set
    var message by mutableStateOf<AuthMessage?>(null)
        protected set

    // Collecting keeps the monitor's state current while these screens are open.
    private var offline = false

    init {
        viewModelScope.launch { network.status.collect { offline = it == NetworkStatus.Offline } }
    }

    /** False (with the offline message) when the phone has no network: no point opening a sheet or a request. */
    protected fun checkOnline(): Boolean {
        if (offline) message = AuthMessage(R.string.auth_msg_offline)
        return !offline
    }

    /**
     * [activityContext] is the current Activity. The call lives in viewModelScope, so a rotation while the
     * Google sheet is open keeps waiting for the same result instead of losing it.
     */
    fun continueWithGoogle(activityContext: Context) {
        if (busy != null) return // second tap while anything runs
        message = null
        if (!checkOnline()) return
        busy = AuthBusy.Google
        viewModelScope.launch {
            val result = auth.signInWithGoogle(activityContext)
            // On success the sign-in screens are about to disappear: stay busy so nothing can be tapped.
            if (result !is GoogleSignInResult.Success) busy = null
            message = result.message()
        }
    }

    /** Runs an email/password action with progress on the primary button. */
    protected fun runEmailAction(action: suspend () -> AuthResult, onFailure: (AuthError) -> Unit) {
        busy = AuthBusy.Email
        viewModelScope.launch {
            when (val result = action()) {
                AuthResult.Success -> Unit // the auth state switches the screen; stay busy until then
                is AuthResult.Failure -> {
                    busy = null
                    onFailure(result.error)
                }
            }
        }
    }
}

class SignInViewModel(auth: AuthRepository, network: NetworkMonitor, private val savedState: SavedStateHandle) :
    AuthFormViewModel(auth, network) {

    // The email survives process death; the password deliberately doesn't (it would be written to disk).
    var email by mutableStateOf(savedState.get<String>(KeyEmail).orEmpty())
        private set
    var password by mutableStateOf("")
        private set
    var emailError by mutableStateOf<Int?>(null)
        private set
    var passwordError by mutableStateOf<Int?>(null)
        private set

    fun onEmailChange(value: String) {
        email = value
        savedState[KeyEmail] = value
        emailError = null
    }

    fun onPasswordChange(value: String) {
        password = value
        passwordError = null
    }

    fun signIn() {
        if (busy != null) return
        emailError = AuthValidation.email(email)
        passwordError = AuthValidation.signInPassword(password)
        message = null
        if (emailError != null || passwordError != null || !checkOnline()) return
        runEmailAction({ auth.signIn(email, password) }) { error ->
            if (error == AuthError.InvalidEmail) emailError = R.string.auth_error_email_invalid
            else message = AuthMessage(error.message())
        }
    }

    companion object {
        private const val KeyEmail = "email"
        val Factory = viewModelFactory {
            initializer { SignInViewModel(AppGraph.authRepository, AppGraph.networkMonitor, createSavedStateHandle()) }
        }
    }
}

class SignUpViewModel(auth: AuthRepository, network: NetworkMonitor, private val savedState: SavedStateHandle) :
    AuthFormViewModel(auth, network) {

    var name by mutableStateOf(savedState.get<String>(KeyName).orEmpty())
        private set
    var email by mutableStateOf(savedState.get<String>(KeyEmail).orEmpty())
        private set
    var password by mutableStateOf("")
        private set
    var nameError by mutableStateOf<Int?>(null)
        private set
    var emailError by mutableStateOf<Int?>(null)
        private set
    var passwordError by mutableStateOf<Int?>(null)
        private set

    fun onNameChange(value: String) {
        name = ProfileName.take(value, ProfileName.MaxLength) // never more than 30 characters, like Edit name
        savedState[KeyName] = name
        nameError = null
    }

    fun onEmailChange(value: String) {
        email = value
        savedState[KeyEmail] = value
        emailError = null
    }

    fun onPasswordChange(value: String) {
        password = value
        passwordError = null
    }

    fun signUp() {
        if (busy != null) return
        nameError = AuthValidation.name(name)
        emailError = AuthValidation.email(email)
        passwordError = AuthValidation.newPassword(password)
        message = null
        if (nameError != null || emailError != null || passwordError != null || !checkOnline()) return
        runEmailAction({ auth.signUp(name, email, password) }) { error ->
            when (error) {
                AuthError.InvalidEmail -> emailError = R.string.auth_error_email_invalid
                AuthError.WeakPassword -> passwordError = R.string.auth_error_password_short
                else -> message = AuthMessage(error.message())
            }
        }
    }

    companion object {
        private const val KeyName = "name"
        private const val KeyEmail = "email"
        val Factory = viewModelFactory {
            initializer { SignUpViewModel(AppGraph.authRepository, AppGraph.networkMonitor, createSavedStateHandle()) }
        }
    }
}

class ForgotPasswordViewModel(auth: AuthRepository, network: NetworkMonitor, private val savedState: SavedStateHandle) :
    AuthFormViewModel(auth, network) {

    /** Starts with what was typed on Sign In (the "email" navigation argument). */
    var email by mutableStateOf(savedState.get<String>(KeyEmail).orEmpty())
        private set
    var emailError by mutableStateOf<Int?>(null)
        private set

    fun onEmailChange(value: String) {
        email = value
        savedState[KeyEmail] = value
        emailError = null
    }

    fun send() {
        if (busy != null) return
        emailError = AuthValidation.email(email)
        message = null
        if (emailError != null || !checkOnline()) return
        busy = AuthBusy.Email
        viewModelScope.launch {
            val result = auth.sendPasswordReset(email)
            busy = null
            message = when (result) {
                AuthResult.Success -> AuthMessage(R.string.auth_msg_reset_sent, isError = false)
                is AuthResult.Failure ->
                    if (result.error == AuthError.InvalidEmail) null.also { emailError = R.string.auth_error_email_invalid }
                    else AuthMessage(result.error.message())
            }
        }
    }

    companion object {
        const val KeyEmail = "email"
        val Factory = viewModelFactory {
            initializer { ForgotPasswordViewModel(AppGraph.authRepository, AppGraph.networkMonitor, createSavedStateHandle()) }
        }
    }
}
