package com.example.spot.ui.auth

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.data.profile.ProfileName

private val EmailKeyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false)

/** The Activity hosting Compose: Credential Manager's sheet must be shown from it, not the application context. */
@Composable
private fun rememberActivityContext(): Context? = LocalActivity.current

// ---------- Sign in ----------

@Composable
fun SignInRoute(
    onCreateAccount: () -> Unit,
    onForgotPassword: (email: String) -> Unit,
    viewModel: SignInViewModel = viewModel(factory = SignInViewModel.Factory),
) {
    val activity = rememberActivityContext()
    SignInScreen(
        email = viewModel.email,
        password = viewModel.password,
        emailError = viewModel.emailError,
        passwordError = viewModel.passwordError,
        busy = viewModel.busy,
        message = viewModel.message,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSignIn = viewModel::signIn,
        onGoogle = { activity?.let(viewModel::continueWithGoogle) },
        onForgotPassword = { onForgotPassword(viewModel.email.trim()) },
        onCreateAccount = onCreateAccount,
    )
}

@Composable
fun SignInScreen(
    email: String,
    password: String,
    emailError: Int?,
    passwordError: Int?,
    busy: AuthBusy?,
    message: AuthMessage?,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
    onGoogle: () -> Unit,
    onForgotPassword: () -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val idle = busy == null
    AuthLayout(
        title = R.string.auth_sign_in_title,
        subtitle = R.string.auth_sign_in_subtitle,
        modifier = modifier,
        footer = { AuthFooter(R.string.auth_no_account, R.string.auth_go_sign_up, enabled = idle, onClick = onCreateAccount) },
    ) {
        AuthTextField(
            value = email, onValueChange = onEmailChange, label = R.string.auth_email, error = emailError, enabled = idle,
            contentType = ContentType.EmailAddress + ContentType.Username, keyboardOptions = EmailKeyboard,
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(
            value = password, onValueChange = onPasswordChange, error = passwordError, enabled = idle, isNew = false,
            imeAction = ImeAction.Done, onImeAction = { focus.clearFocus(); onSignIn() },
        )
        TextButton(onClick = onForgotPassword, enabled = idle, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.auth_forgot_link))
        }
        Spacer(Modifier.height(8.dp))
        PrimaryAndGoogle(
            primaryLabel = R.string.auth_sign_in, primaryProgress = R.string.auth_progress_signing_in,
            busy = busy, message = message,
            onPrimary = { focus.clearFocus(); onSignIn() }, onGoogle = { focus.clearFocus(); onGoogle() },
        )
    }
}

// ---------- Sign up ----------

@Composable
fun SignUpRoute(
    onSignIn: () -> Unit,
    viewModel: SignUpViewModel = viewModel(factory = SignUpViewModel.Factory),
) {
    val activity = rememberActivityContext()
    SignUpScreen(
        name = viewModel.name,
        email = viewModel.email,
        password = viewModel.password,
        nameError = viewModel.nameError,
        emailError = viewModel.emailError,
        passwordError = viewModel.passwordError,
        busy = viewModel.busy,
        message = viewModel.message,
        onNameChange = viewModel::onNameChange,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSignUp = viewModel::signUp,
        onGoogle = { activity?.let(viewModel::continueWithGoogle) },
        onSignIn = onSignIn,
    )
}

@Composable
fun SignUpScreen(
    name: String,
    email: String,
    password: String,
    nameError: Int?,
    emailError: Int?,
    passwordError: Int?,
    busy: AuthBusy?,
    message: AuthMessage?,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignUp: () -> Unit,
    onGoogle: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val idle = busy == null
    AuthLayout(
        title = R.string.auth_sign_up_title,
        subtitle = R.string.auth_sign_up_subtitle,
        modifier = modifier,
        footer = { AuthFooter(R.string.auth_have_account, R.string.auth_go_sign_in, enabled = idle, onClick = onSignIn) },
    ) {
        AuthTextField(
            value = name, onValueChange = onNameChange, label = R.string.auth_name, error = nameError, enabled = idle,
            contentType = ContentType.PersonFullName,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            counter = stringResource(R.string.profile_sheet_counter, ProfileName.length(name), ProfileName.MaxLength),
        )
        Spacer(Modifier.height(8.dp))
        AuthTextField(
            value = email, onValueChange = onEmailChange, label = R.string.auth_email, error = emailError, enabled = idle,
            contentType = ContentType.EmailAddress + ContentType.NewUsername, keyboardOptions = EmailKeyboard,
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(
            value = password, onValueChange = onPasswordChange, error = passwordError, enabled = idle, isNew = true,
            imeAction = ImeAction.Done, onImeAction = { focus.clearFocus(); onSignUp() },
        )
        Spacer(Modifier.height(16.dp))
        PrimaryAndGoogle(
            primaryLabel = R.string.auth_create_account, primaryProgress = R.string.auth_progress_creating,
            busy = busy, message = message,
            onPrimary = { focus.clearFocus(); onSignUp() }, onGoogle = { focus.clearFocus(); onGoogle() },
        )
    }
}

// ---------- Forgot password ----------

@Composable
fun ForgotPasswordRoute(
    onBack: () -> Unit,
    viewModel: ForgotPasswordViewModel = viewModel(factory = ForgotPasswordViewModel.Factory),
) {
    ForgotPasswordScreen(
        email = viewModel.email,
        emailError = viewModel.emailError,
        busy = viewModel.busy,
        message = viewModel.message,
        onEmailChange = viewModel::onEmailChange,
        onSend = viewModel::send,
        onBack = onBack,
    )
}

@Composable
fun ForgotPasswordScreen(
    email: String,
    emailError: Int?,
    busy: AuthBusy?,
    message: AuthMessage?,
    onEmailChange: (String) -> Unit,
    onSend: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val idle = busy == null
    AuthLayout(
        title = R.string.auth_forgot_title,
        subtitle = R.string.auth_forgot_subtitle,
        modifier = modifier,
        footer = {
            TextButton(onClick = onBack, enabled = idle, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.auth_back_to_sign_in))
            }
        },
    ) {
        AuthTextField(
            value = email, onValueChange = onEmailChange, label = R.string.auth_email, error = emailError, enabled = idle,
            contentType = ContentType.EmailAddress,
            keyboardOptions = EmailKeyboard.copy(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { focus.clearFocus(); onSend() }),
        )
        Spacer(Modifier.height(16.dp))
        if (message != null) {
            AuthMessageCard(message, onRetryGoogle = {})
            Spacer(Modifier.height(16.dp))
        }
        PrimaryAuthButton(
            label = R.string.auth_send_link, progressLabel = R.string.auth_progress_sending,
            loading = busy != null, enabled = idle, onClick = { focus.clearFocus(); onSend() },
        )
    }
}
