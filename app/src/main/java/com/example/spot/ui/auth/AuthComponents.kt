package com.example.spot.ui.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spot.R
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.motion.rememberPressScale

/** Both sign-in buttons: same height and shape, so they carry the same visual weight. */
private val AuthButtonHeight = 48.dp
private val AuthButtonShape = CircleShape // pill: SPOT's Material buttons, and one of Google's two shapes

/**
 * Logo, title, subtitle, then the form. Scrolls (small phones, 200% font, keyboard open) and stays clear
 * of the status bar, navigation bar and keyboard. Capped at 480dp wide so tablets don't stretch the fields.
 */
@Composable
internal fun AuthLayout(
    @StringRes title: Int,
    @StringRes subtitle: Int,
    modifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            SpotMark()
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(4.dp))
            Text(stringResource(subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            content()
            Spacer(Modifier.weight(1f).heightIn(min = 24.dp))
            footer()
        }
    }
}

/** The app icon's pin and utensils on burgundy (as on About), smaller. Decorative. */
@Composable
private fun SpotMark() {
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary).padding(11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_spot_pin), contentDescription = null, contentScale = ContentScale.Fit)
        Image(
            painterResource(R.drawable.ic_spot_utensils), contentDescription = null,
            modifier = Modifier.size(20.dp).align(Alignment.TopCenter).padding(top = 3.dp),
        )
    }
}

@Composable
internal fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes error: Int?,
    enabled: Boolean,
    contentType: ContentType,
    keyboardOptions: KeyboardOptions,
    modifier: Modifier = Modifier,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    @StringRes hint: Int? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: @Composable (() -> Unit)? = null,
    counter: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { this.contentType = contentType }, // password managers / autofill
        enabled = enabled,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = error != null,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        supportingText = if (error != null || hint != null || counter != null) {
            {
                Row(Modifier.fillMaxWidth()) {
                    val text = error ?: hint
                    Text(text?.let { stringResource(it) }.orEmpty(), modifier = Modifier.weight(1f))
                    if (counter != null) Text(counter, textAlign = TextAlign.End)
                }
            }
        } else {
            null
        },
    )
}

/** Password with a show/hide toggle (48dp, labelled for TalkBack). [isNew] tells autofill to offer a strong password. */
@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes error: Int?,
    enabled: Boolean,
    isNew: Boolean,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    AuthTextField(
        value = value,
        onValueChange = onValueChange,
        label = R.string.auth_password,
        error = error,
        hint = if (isNew) R.string.auth_password_hint else null,
        enabled = enabled,
        contentType = if (isNew) ContentType.NewPassword else ContentType.Password,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onImeAction() }, onGo = { onImeAction() }),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painter = painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    contentDescription = stringResource(if (visible) R.string.auth_hide_password else R.string.auth_show_password),
                )
            }
        },
        modifier = modifier,
    )
}

/**
 * The burgundy primary action. While [loading] it keeps its colour (only the label changes to a spinner)
 * and ignores taps; while the other button works it is disabled the standard Material way.
 * TalkBack hears the progress text through a polite live region.
 */
@Composable
internal fun PrimaryAuthButton(
    @StringRes label: Int,
    @StringRes progressLabel: Int,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    val animate = LocalAnimationsEnabled.current
    val progressText = stringResource(progressLabel)
    val colors = ButtonDefaults.buttonColors()
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = AuthButtonShape,
        interactionSource = interaction,
        colors = if (loading) {
            ButtonDefaults.buttonColors(disabledContainerColor = colors.containerColor, disabledContentColor = colors.contentColor)
        } else {
            colors
        },
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = AuthButtonHeight)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (loading) stateDescription = progressText
            },
    ) {
        when {
            // Reduced motion: a word instead of a spinning ring.
            loading && !animate -> Text(progressText, style = MaterialTheme.typography.labelLarge)
            loading -> CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            else -> Text(stringResource(label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Google's colours and font, from the Sign in with Google branding guidelines
 * (developers.google.com/identity/branding-guidelines). Fixed values on purpose: they must not follow SPOT's theme.
 */
private object GoogleButtonSpec {
    val Fill = Color(0xFFFFFFFF)        // light theme
    val Stroke = Color(0xFF747775)      // 1dp, inside
    val Text = Color(0xFF1F1F1F)
    val Font = FontFamily(Font(R.font.google_sans_medium, FontWeight.Medium))
    val LabelStyle = TextStyle(fontFamily = Font, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, color = Text)
    val IconSize = 20.dp
    val PaddingStart = 12.dp            // before the G
    val IconTextGap = 10.dp
    val PaddingEnd = 12.dp              // after the text
}

/**
 * "Continue with Google": light theme, pill, the official full-colour G (never tinted or redrawn) and
 * Google Sans. Same height and width as the primary button. While [loading], a spinner replaces the G
 * (with reduced motion, the label says "Signing in…" instead) and taps are ignored. Disabled while the
 * other button works, but it keeps Google's colours: the guidelines don't allow a greyed-out G.
 * TalkBack reads the label as the button's name, plus "Signing in…" through a polite live region.
 */
@Composable
internal fun GoogleSignInButton(
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    val animate = LocalAnimationsEnabled.current
    val progressText = stringResource(R.string.auth_progress_signing_in)
    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = AuthButtonShape,
        color = GoogleButtonSpec.Fill,
        contentColor = GoogleButtonSpec.Text,
        border = BorderStroke(1.dp, GoogleButtonSpec.Stroke),
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = AuthButtonHeight)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (loading) stateDescription = progressText
            },
    ) {
        Row(
            modifier = Modifier.padding(start = GoogleButtonSpec.PaddingStart, end = GoogleButtonSpec.PaddingEnd, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading && animate) {
                CircularProgressIndicator(Modifier.size(GoogleButtonSpec.IconSize), color = GoogleButtonSpec.Text, strokeWidth = 2.dp)
            } else {
                Image(painterResource(R.drawable.ic_google_g), contentDescription = null, modifier = Modifier.size(GoogleButtonSpec.IconSize))
            }
            Spacer(Modifier.width(GoogleButtonSpec.IconTextGap))
            Text(
                text = if (loading && !animate) progressText else stringResource(R.string.auth_continue_with_google),
                style = GoogleButtonSpec.LabelStyle,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A line, "or", a line. */
@Composable
internal fun OrDivider(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = stringResource(R.string.auth_or),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Error (or info) under the form, announced politely; Google failures add "Try again". */
@Composable
internal fun AuthMessageCard(message: AuthMessage, onRetryGoogle: () -> Unit, modifier: Modifier = Modifier) {
    val container = if (message.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val content = if (message.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = if (message.retryGoogle) 4.dp else 12.dp)) {
            Text(stringResource(message.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
            if (message.retryGoogle) {
                TextButton(onClick = onRetryGoogle, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.auth_try_again))
                }
            }
        }
    }
}

/** "New to SPOT? Create an account": the action is its own 48dp text button. */
@Composable
internal fun AuthFooter(@StringRes prompt: Int, @StringRes action: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(prompt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(action)) }
    }
}

/** Spacing between the form, the divider and the Google button, the same on Sign In and Sign Up. */
@Composable
internal fun ColumnScope.PrimaryAndGoogle(
    @StringRes primaryLabel: Int,
    @StringRes primaryProgress: Int,
    busy: AuthBusy?,
    message: AuthMessage?,
    onPrimary: () -> Unit,
    onGoogle: () -> Unit,
) {
    if (message != null) {
        AuthMessageCard(message, onRetryGoogle = onGoogle)
        Spacer(Modifier.height(16.dp))
    }
    PrimaryAuthButton(primaryLabel, primaryProgress, loading = busy == AuthBusy.Email, enabled = busy == null, onClick = onPrimary)
    OrDivider(Modifier.padding(vertical = 20.dp))
    GoogleSignInButton(loading = busy == AuthBusy.Google, enabled = busy == null, onClick = onGoogle)
}
