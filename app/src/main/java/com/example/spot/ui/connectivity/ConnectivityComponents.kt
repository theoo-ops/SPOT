package com.example.spot.ui.connectivity

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.motion.PressMotion
import com.example.spot.ui.motion.rememberPressScale

/**
 * Wraps a screen that shows spot data: the offline banner on top, and (when [replaceWhenEmpty])
 * the "Try again" state instead of the screen when there is no list at all.
 */
@Composable
fun ConnectivityFrame(
    replaceWhenEmpty: Boolean,
    modifier: Modifier = Modifier,
    onAddPlace: () -> Unit = {},
    viewModel: ConnectivityViewModel = viewModel(factory = ConnectivityViewModel.Factory),
    content: @Composable () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ConnectivityFrame(state, onRetry = viewModel::retry, replaceWhenEmpty = replaceWhenEmpty, modifier = modifier, onAddPlace = onAddPlace, content = content)
}

@Composable
fun ConnectivityFrame(
    state: ConnectivityUiState,
    onRetry: () -> Unit,
    replaceWhenEmpty: Boolean,
    modifier: Modifier = Modifier,
    onAddPlace: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        OfflineBanner(state.banner)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val blocking = state.blocking
            when {
                !replaceWhenEmpty || blocking == null -> content()
                // An empty SPOT isn't an error: the way forward is adding the first place.
                blocking == BlockingReason.NoSpotsYet -> BlockingState(blocking, onRetry = onAddPlace, action = R.string.connectivity_empty_action)
                else -> BlockingState(blocking, onRetry)
            }
        }
    }
}

// ---------- Banner ----------

/**
 * A quiet strip, not an alarm: the list below still works. Slides open and fades in 150 ms
 * (out in 120 ms, faster than in), ease-out; instant when the system's animations are off.
 * TalkBack announces it when it appears.
 */
@Composable
fun OfflineBanner(message: BannerMessage?, modifier: Modifier = Modifier) {
    val animate = LocalAnimationsEnabled.current
    // Keep showing the last text while the banner animates out.
    val lastMessage = remember { mutableStateOf(BannerMessage.Offline) }
    if (message != null) lastMessage.value = message
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = if (animate) {
            expandVertically(tween(EnterMs, easing = PressMotion.EaseOut), expandFrom = Alignment.Top) +
                fadeIn(tween(EnterMs, easing = PressMotion.EaseOut))
        } else {
            EnterTransition.None
        },
        exit = if (animate) {
            shrinkVertically(tween(ExitMs, easing = PressMotion.EaseOut), shrinkTowards = Alignment.Top) +
                fadeOut(tween(ExitMs, easing = PressMotion.EaseOut))
        } else {
            ExitTransition.None
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .background(MaterialTheme.colorScheme.tertiaryContainer)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_cloud_off),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(
                    when (lastMessage.value) {
                        BannerMessage.Offline -> R.string.connectivity_banner_offline
                        BannerMessage.CantRefresh -> R.string.connectivity_banner_cant_refresh
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

private const val EnterMs = 150
private const val ExitMs = 120

// ---------- No list at all ----------

private data class BlockingCopy(@param:DrawableRes val icon: Int, @param:StringRes val title: Int, @param:StringRes val body: Int)

private fun BlockingReason.copy() = when (this) {
    BlockingReason.Offline -> BlockingCopy(R.drawable.ic_cloud_off, R.string.connectivity_offline_title, R.string.connectivity_offline_body)
    BlockingReason.CantReach -> BlockingCopy(R.drawable.ic_cloud_off, R.string.connectivity_cant_reach_title, R.string.connectivity_check_connection_body)
    BlockingReason.TimedOut -> BlockingCopy(R.drawable.ic_cloud_off, R.string.connectivity_timeout_title, R.string.connectivity_check_connection_body)
    BlockingReason.NoAccess -> BlockingCopy(R.drawable.ic_restaurant, R.string.connectivity_no_access_title, R.string.connectivity_no_access_body)
    BlockingReason.Unknown -> BlockingCopy(R.drawable.ic_restaurant, R.string.connectivity_unknown_title, R.string.connectivity_unknown_body)
    BlockingReason.NoSpotsYet -> BlockingCopy(R.drawable.ic_restaurant, R.string.connectivity_empty_title, R.string.connectivity_empty_body)
}

/** Centered and scrollable (200% font, landscape). One clear action. */
@Composable
fun BlockingState(reason: BlockingReason, onRetry: () -> Unit, modifier: Modifier = Modifier, @StringRes action: Int = R.string.connectivity_try_again) {
    val copy = reason.copy()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(copy.icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(copy.title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(copy.body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        val interaction = remember { MutableInteractionSource() }
        val scale = rememberPressScale(interaction)
        Button(
            onClick = onRetry,
            shape = CircleShape,
            interactionSource = interaction,
            modifier = Modifier.heightIn(min = 48.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        ) {
            Text(stringResource(action))
        }
    }
}
