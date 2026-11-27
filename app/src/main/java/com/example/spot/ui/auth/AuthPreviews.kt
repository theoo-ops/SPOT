package com.example.spot.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.spot.R
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.theme.SpotTheme

// break-ui fixtures: they enter through the screens' parameters, the same boundary the ViewModels use.

@Composable
private fun Themed(animations: Boolean = true, content: @Composable () -> Unit) = SpotTheme {
    CompositionLocalProvider(LocalAnimationsEnabled provides animations) {
        Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() }
    }
}

@Composable
private fun SignIn(
    email: String = "",
    busy: AuthBusy? = null,
    message: AuthMessage? = null,
    emailError: Int? = null,
    passwordError: Int? = null,
) = SignInScreen(email, if (email.isEmpty()) "" else "hunter22", emailError, passwordError, busy, message, {}, {}, {}, {}, {}, {})

@Composable
private fun SignUp(name: String = "", busy: AuthBusy? = null, message: AuthMessage? = null) =
    SignUpScreen(name, "", "", null, null, null, busy, message, {}, {}, {}, {}, {}, {})

@Preview(name = "1 Sign in", widthDp = 360, heightDp = 760)
@Composable
private fun SignInPreview() = Themed { SignIn() }

@Preview(name = "2 Sign in: field errors", widthDp = 360, heightDp = 760)
@Composable
private fun SignInErrorsPreview() = Themed {
    SignIn(email = "marylein@", emailError = R.string.auth_error_email_invalid, passwordError = R.string.auth_error_password_empty)
}

@Preview(name = "3 Sign in: Google in progress (both disabled)", widthDp = 360, heightDp = 760)
@Composable
private fun SignInGoogleBusyPreview() = Themed { SignIn(email = "marylein@gmail.com", busy = AuthBusy.Google) }

@Preview(name = "4 Sign in: email in progress", widthDp = 360, heightDp = 760)
@Composable
private fun SignInEmailBusyPreview() = Themed { SignIn(email = "marylein@gmail.com", busy = AuthBusy.Email) }

@Preview(name = "5 Sign in: in progress, animations off (words, no spinner)", widthDp = 360, heightDp = 760)
@Composable
private fun SignInReducedMotionPreview() = Themed(animations = false) { SignIn(email = "marylein@gmail.com", busy = AuthBusy.Google) }

@Preview(name = "6 Google failed: Try again", widthDp = 360, heightDp = 800)
@Composable
private fun SignInGoogleFailedPreview() = Themed { SignIn(message = AuthMessage(R.string.auth_msg_google_failed, retryGoogle = true)) }

@Preview(name = "7 Same-email collision", widthDp = 360, heightDp = 800)
@Composable
private fun SignInCollisionPreview() = Themed { SignIn(email = "marylein@gmail.com", message = AuthMessage(R.string.auth_msg_google_collision)) }

@Preview(name = "8 No Google account on the phone", widthDp = 360, heightDp = 800)
@Composable
private fun SignInNoAccountPreview() = Themed { SignIn(message = AuthMessage(R.string.auth_msg_google_no_account)) }

@Preview(name = "9 Font 200%", widthDp = 360, heightDp = 1600, fontScale = 2f)
@Composable
private fun SignInLargeFontPreview() = Themed { SignIn(message = AuthMessage(R.string.auth_msg_google_play_services)) }

@Preview(name = "10 Small phone 320x568", widthDp = 320, heightDp = 568)
@Composable
private fun SignInSmallPreview() = Themed { SignIn() }

@Preview(name = "11 Right-to-left (Arabic locale)", widthDp = 360, heightDp = 760, locale = "ar")
@Composable
private fun SignInRtlPreview() = Themed { SignIn(email = "maryam@example.com") }

@Preview(name = "12 Sign up: 30-character emoji name", widthDp = 360, heightDp = 860)
@Composable
private fun SignUpLongNamePreview() = Themed { SignUp(name = "Marylein Orquinaza dela Cruz 🍜") }

@Preview(name = "13 Sign up: right-to-left name", widthDp = 360, heightDp = 860)
@Composable
private fun SignUpRtlNamePreview() = Themed { SignUp(name = "مريم الأحمد") }

@Preview(name = "14 Sign up: Font 200%, creating", widthDp = 360, heightDp = 1800, fontScale = 2f)
@Composable
private fun SignUpLargeFontPreview() = Themed { SignUp(name = "Marylein Orquinaza", busy = AuthBusy.Email) }

@Preview(name = "15 Forgot password: link sent", widthDp = 360, heightDp = 760)
@Composable
private fun ForgotSentPreview() = Themed {
    ForgotPasswordScreen("marylein@gmail.com", null, null, AuthMessage(R.string.auth_msg_reset_sent, isError = false), {}, {}, {})
}

@Preview(name = "16 Google button alone, 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun GoogleButtonLargeFontPreview() = Themed { GoogleSignInButton(loading = false, enabled = true, onClick = {}) }

// ---------- Check your email ----------

@Composable
private fun Verify(busy: AuthBusy? = null, message: AuthMessage? = null, cooldown: Int = 0, email: String = "marylein@gmail.com") =
    VerifyEmailScreen(email, busy, message, cooldown, {}, {}, {})

@Preview(name = "17 Check your email: just signed up (resend in 60 s)", widthDp = 360, heightDp = 760)
@Composable
private fun VerifyPreview() = Themed { Verify(cooldown = 60) }

@Preview(name = "18 Check your email: not verified yet", widthDp = 360, heightDp = 800)
@Composable
private fun VerifyNotYetPreview() = Themed { Verify(message = AuthMessage(R.string.verify_msg_not_yet)) }

@Preview(name = "19 Check your email: long address, font 200%", widthDp = 360, heightDp = 1700, fontScale = 2f)
@Composable
private fun VerifyLongPreview() = Themed {
    Verify(email = "maria.clara.isabel.santos.delosreyes.mercado@students.batstate-u.edu.ph", message = AuthMessage(R.string.verify_msg_sent, isError = false))
}

@Preview(name = "20 Check your email: checking, animations off", widthDp = 360, heightDp = 760)
@Composable
private fun VerifyCheckingPreview() = Themed(animations = false) { Verify(busy = AuthBusy.Email) }
