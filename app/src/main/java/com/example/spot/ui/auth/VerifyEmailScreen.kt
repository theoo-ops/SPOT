package com.example.spot.ui.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.R
import com.example.spot.data.auth.AuthRepository
import com.example.spot.data.auth.VerificationResult
import com.example.spot.di.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What "I've verified" / "Resend email" can show. Verified shows nothing: the app opens. */
internal fun VerificationResult.message(): AuthMessage? = when (this) {
    VerificationResult.Verified -> null
    VerificationResult.NotYet -> AuthMessage(R.string.verify_msg_not_yet)
    VerificationResult.EmailSent -> AuthMessage(R.string.verify_msg_sent, isError = false)
    VerificationResult.Offline -> AuthMessage(R.string.auth_msg_offline)
    VerificationResult.TooManyRequests -> AuthMessage(R.string.auth_msg_too_many)
    VerificationResult.Failed -> AuthMessage(R.string.auth_msg_unknown)
}

class VerifyEmailViewModel(
    private val auth: AuthRepository,
    /** Signing out removes this screen (and this ViewModel) at once. */
    private val signOutScope: CoroutineScope,
) : ViewModel() {
    var busy by mutableStateOf<AuthBusy?>(null)
        private set
    var message by mutableStateOf<AuthMessage?>(null)
        private set
    /** Seconds until "Resend email" works again (Firebase limits how often it sends). */
    var resendCooldown by mutableIntStateOf(ResendCooldownSeconds) // one was just sent at sign-up
        private set

    init {
        viewModelScope.launch { countDown() }
    }

    /** "I've verified". [quiet]: the automatic check when the user comes back from the email app shows no "not yet". */
    fun check(quiet: Boolean = false) {
        if (busy != null) return
        busy = AuthBusy.Email
        if (!quiet) message = null
        viewModelScope.launch {
            val result = auth.refreshVerification()
            if (result != VerificationResult.Verified) busy = null // verified: the app replaces this screen
            if (!quiet || result != VerificationResult.NotYet) message = result.message()
        }
    }

    fun resend() {
        if (busy != null || resendCooldown > 0) return
        busy = AuthBusy.Google // the second button's progress slot
        message = null
        viewModelScope.launch {
            val result = auth.resendVerification()
            busy = null
            message = result.message()
            if (result == VerificationResult.EmailSent) {
                resendCooldown = ResendCooldownSeconds
                countDown()
            }
        }
    }

    fun useAnotherAccount() {
        signOutScope.launch { auth.signOut() }
    }

    private suspend fun countDown() {
        while (resendCooldown > 0) {
            delay(1_000)
            resendCooldown--
        }
    }

    companion object {
        const val ResendCooldownSeconds = 60
        val Factory = viewModelFactory {
            initializer { VerifyEmailViewModel(AppGraph.authRepository, AppGraph.appScope) }
        }
    }
}

/** Shown instead of the app while an email/password account isn't verified (SpotRoot decides). */
@Composable
fun VerifyEmailRoute(email: String, viewModel: VerifyEmailViewModel = viewModel(factory = VerifyEmailViewModel.Factory)) {
    // Back from the email app (where the link was tapped): check quietly, so most people never tap "I've verified".
    var resumedOnce by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (resumedOnce) viewModel.check(quiet = true) else resumedOnce = true
        onPauseOrDispose { }
    }
    VerifyEmailScreen(
        email = email,
        busy = viewModel.busy,
        message = viewModel.message,
        resendCooldown = viewModel.resendCooldown,
        onCheck = { viewModel.check() },
        onResend = viewModel::resend,
        onUseAnotherAccount = viewModel::useAnotherAccount,
    )
}

@Composable
fun VerifyEmailScreen(
    email: String,
    busy: AuthBusy?,
    message: AuthMessage?,
    resendCooldown: Int,
    onCheck: () -> Unit,
    onResend: () -> Unit,
    onUseAnotherAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val idle = busy == null
    AuthLayout(
        title = R.string.verify_title,
        subtitle = R.string.verify_subtitle,
        modifier = modifier,
        footer = {
            TextButton(onClick = onUseAnotherAccount, enabled = idle, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.verify_use_another))
            }
        },
    ) {
        // The address on its own line: long emails wrap instead of hiding the instructions.
        Text(email, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.verify_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        if (message != null) {
            AuthMessageCard(message, onRetryGoogle = {})
            Spacer(Modifier.height(16.dp))
        }
        PrimaryAuthButton(
            label = R.string.verify_check, progressLabel = R.string.verify_checking,
            loading = busy == AuthBusy.Email, enabled = idle, onClick = onCheck,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onResend,
            enabled = idle && resendCooldown == 0,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(
                when {
                    busy == AuthBusy.Google -> stringResource(R.string.auth_progress_sending)
                    resendCooldown > 0 -> stringResource(R.string.verify_resend_in, resendCooldown)
                    else -> stringResource(R.string.verify_resend)
                },
            )
        }
    }
}
