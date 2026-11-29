package com.example.spot.ui.directions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.spot.R
import com.example.spot.data.directions.Maneuver
import com.example.spot.data.directions.Route
import com.example.spot.data.directions.RouteProgress
import com.example.spot.data.directions.TravelMode
import com.example.spot.data.directions.TravelTime
import com.example.spot.location.Distance
import com.example.spot.location.LocationState
import com.example.spot.ui.motion.rememberPressScale
import com.example.spot.ui.theme.Burgundy

// ---------- Top bar ----------

@Composable
internal fun DirectionsTopBar(name: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
        }
        Column(Modifier.weight(1f).padding(end = 16.dp).semantics(mergeDescendants = true) { heading() }) {
            Text(
                stringResource(R.string.directions_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------- Next turn ----------

/**
 * The next thing to do, over the map: "In 120 m / Turn left onto Neptune St". At the very start it shows the
 * first step ("Head north"). TalkBack reads the instruction when it changes, not every new distance.
 */
@Composable
internal fun NextTurnBanner(route: Route, progress: RouteProgress, name: String, modifier: Modifier = Modifier) {
    val i = progress.stepIndex
    val next = route.steps.getOrNull(i + 1)
    val atStart = i == 0 && progress.metersIntoStep < StartMeters
    val maneuver: Maneuver
    val instruction: String
    val distance: String?
    when {
        atStart -> {
            maneuver = route.steps[0].maneuver
            instruction = route.steps[0].instruction.ifBlank { stringResource(R.string.directions_head_out) }
            distance = null
        }
        next != null -> {
            maneuver = next.maneuver
            instruction = next.instruction.ifBlank { stringResource(R.string.directions_continue) }
            distance = stringResource(R.string.directions_in, Distance.formatShort(progress.metersToNextTurn(route).toDouble()))
        }
        else -> {
            maneuver = Maneuver.Arrive
            instruction = stringResource(R.string.directions_arrive_at, name)
            distance = stringResource(R.string.directions_in, Distance.formatShort(progress.remainingMeters.toDouble()))
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(6.dp, shape)
            .clip(shape)
            .background(Burgundy)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ManeuverIcon(maneuver, tint = Color.White, size = 36.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            distance?.let {
                Text(it, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
            }
            Text(
                instruction,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private const val StartMeters = 20.0

/**
 * One arrow, turned to the maneuver. Drawn left-to-right even in RTL layouts: "turn right" is a
 * direction on the street, not a reading direction.
 */
@Composable
internal fun ManeuverIcon(maneuver: Maneuver, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    if (maneuver == Maneuver.Arrive) {
        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = tint, modifier = modifier.size(size))
        return
    }
    val degrees = when (maneuver) {
        Maneuver.Depart, Maneuver.Straight -> -90f
        Maneuver.SlightRight -> -45f
        Maneuver.Right -> 0f
        Maneuver.SharpRight -> 45f
        Maneuver.UTurn -> 90f
        Maneuver.SharpLeft -> 135f
        Maneuver.Left -> 180f
        Maneuver.SlightLeft -> -135f
        Maneuver.Arrive -> 0f
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = tint,
            modifier = modifier.size(size).rotate(degrees),
        )
    }
}

// ---------- Round map button ----------

@Composable
internal fun OverviewButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    Box(
        modifier = modifier
            .size(56.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_map),
            contentDescription = stringResource(R.string.directions_cd_overview),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

// ---------- Card under the map ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectionsCard(
    state: DirectionsUiState,
    deniedForever: Boolean,
    onMode: (TravelMode) -> Unit,
    onRetry: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenGoogleMaps: () -> Unit,
    onDone: () -> Unit,
) {
    var showSteps by rememberSaveable { mutableStateOf(false) }
    val route = (state.status as? RouteStatus.Ready)?.route
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.arrived) {
                Text(
                    stringResource(R.string.directions_arrived_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                )
                Text(stringResource(R.string.directions_arrived_body, state.name), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PrimaryButton(stringResource(R.string.directions_done), onDone)
                return@Column
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TravelMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { onMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, TravelMode.entries.size),
                    ) { Text(stringResource(mode.label())) }
                }
            }

            when (val status = state.status) {
                RouteStatus.WaitingForStart -> when (state.location) {
                    LocationState.PermissionDenied -> Message(
                        text = stringResource(R.string.directions_need_location),
                        action = stringResource(if (deniedForever) R.string.explore_banner_open_settings else R.string.explore_banner_turn_on_location),
                        onAction = if (deniedForever) onOpenAppSettings else onRequestPermission,
                    )
                    LocationState.Unavailable -> Message(
                        text = stringResource(R.string.directions_services_off),
                        action = stringResource(R.string.explore_banner_turn_on),
                        onAction = onOpenLocationSettings,
                    )
                    else -> Working(stringResource(R.string.directions_locating))
                }
                RouteStatus.Loading -> Working(stringResource(R.string.directions_finding))
                is RouteStatus.Problem -> Message(
                    text = stringResource(status.problem.text(state.mode)),
                    action = stringResource(R.string.connectivity_try_again).takeIf { status.problem.canRetry },
                    onAction = onRetry,
                )
                is RouteStatus.Ready -> Summary(state, status)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (route != null) {
                    OutlinedButton(onClick = { showSteps = true }, shape = CircleShape) { Text(stringResource(R.string.directions_steps)) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onOpenGoogleMaps) { Text(stringResource(R.string.directions_open_google_maps)) }
            }
        }
    }

    if (showSteps && route != null) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(onDismissRequest = { showSteps = false }, sheetState = sheet) {
            StepsList(route, state.progress?.stepIndex, state.name)
        }
    }
}

@Composable
private fun Summary(state: DirectionsUiState, status: RouteStatus.Ready) {
    val route = status.route
    // Once moving, what is left; before that (or from a pin), the whole trip.
    val seconds = state.progress?.remainingSeconds ?: route.durationSeconds
    val meters = state.progress?.remainingMeters ?: route.distanceMeters
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                TravelTime.format(seconds),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                Distance.formatShort(meters.toDouble()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
        val from = when (val start = state.start) {
            is RouteStart.Pin -> R.string.directions_from_pin
            is RouteStart.Live -> if (start.isPrecise) R.string.directions_from_location else R.string.directions_from_approximate
            null -> R.string.directions_from_location
        }
        Text(
            stringResource(if (status.rerouting) R.string.directions_rerouting else from),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Working(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun Message(text: String, action: String?, onAction: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        action?.let { PrimaryButton(it, onAction) }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    Button(
        onClick = onClick,
        shape = CircleShape,
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    ) { Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) }
}

// ---------- Steps ----------

@Composable
private fun StepsList(route: Route, current: Int?, name: String) {
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        item {
            Text(
                stringResource(R.string.directions_steps_title, name),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
            )
        }
        itemsIndexed(route.steps) { index, step ->
            StepRow(
                maneuver = step.maneuver,
                text = step.instruction.ifBlank {
                    stringResource(if (index == 0) R.string.directions_head_out else R.string.directions_continue)
                },
                distance = Distance.formatShort(step.distanceMeters.toDouble()).takeIf { step.distanceMeters > 0 },
                isCurrent = index == current,
            )
        }
        item { StepRow(Maneuver.Arrive, stringResource(R.string.directions_arrive_at, name), distance = null, isCurrent = false) }
    }
}

@Composable
private fun StepRow(maneuver: Maneuver, text: String, distance: String?, isCurrent: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ManeuverIcon(maneuver, tint = MaterialTheme.colorScheme.primary, size = 24.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            distance?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ---------- Spot gone ----------

@Composable
internal fun GoneCard(onBack: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.details_not_found_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.details_not_found_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(stringResource(R.string.details_go_back), onBack)
    }
}

private fun TravelMode.label() = when (this) {
    TravelMode.Drive -> R.string.directions_mode_drive
    TravelMode.Walk -> R.string.directions_mode_walk
}

private val RouteProblem.canRetry get() = this == RouteProblem.Offline || this == RouteProblem.Failed

private fun RouteProblem.text(mode: TravelMode) = when (this) {
    RouteProblem.Offline -> R.string.directions_offline
    RouteProblem.NoRoute -> if (mode == TravelMode.Walk) R.string.directions_no_walking_route else R.string.directions_no_driving_route
    RouteProblem.NotAvailable -> R.string.directions_not_available
    RouteProblem.Failed -> R.string.directions_failed
}
