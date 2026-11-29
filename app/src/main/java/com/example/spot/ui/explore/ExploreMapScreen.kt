package com.example.spot.ui.explore

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.pin.Pin
import com.example.spot.data.pin.PinSource
import com.example.spot.location.LocationPermissions
import com.example.spot.location.LocationState
import com.example.spot.location.PermissionOutcome
import com.example.spot.location.SpotGeo
import com.example.spot.location.rememberLocationPermissionRequest
import com.example.spot.location.rememberTurnOnLocation
import com.example.spot.ui.components.CategoryChips
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.motion.PressMotion
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

@Composable
fun ExploreMapRoute(
    onBack: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onAddPlaceAt: (Double, Double) -> Unit,
    viewModel: ExploreViewModel = viewModel(factory = ExploreViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tipShown by viewModel.tipShown.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val msgApproximate = stringResource(R.string.pin_msg_needs_precise)
    val msgDenied = stringResource(R.string.pin_msg_denied)
    val msgServicesOff = stringResource(R.string.pin_msg_services_off)
    val actionSettings = stringResource(R.string.pin_action_settings)
    val actionTurnOn = stringResource(R.string.explore_banner_turn_on)
    val msgCopied = stringResource(R.string.pin_msg_copied)
    val shareTitle = stringResource(R.string.pin_share_title)

    // "Don't ask again" is only knowable right after a denial, so remember it for this screen.
    var deniedForever by rememberSaveable { mutableStateOf(false) }
    // Set when the permission dialog was opened by "Pin my location": continue with the pin after it.
    var pinAfterPermission by rememberSaveable { mutableStateOf(false) }
    val requestPermission = rememberLocationPermissionRequest { outcome ->
        deniedForever = outcome == PermissionOutcome.DeniedPermanently
        viewModel.refreshLocation()
        if (pinAfterPermission) {
            pinAfterPermission = false
            when (outcome) {
                PermissionOutcome.Precise -> viewModel.pinMyLocation()
                PermissionOutcome.Approximate -> scope.launch { snackbarHost.showSnackbar(msgApproximate, withDismissAction = true) }
                PermissionOutcome.Denied -> scope.launch { snackbarHost.showSnackbar(msgDenied, withDismissAction = true) }
                PermissionOutcome.DeniedPermanently -> scope.launch {
                    val result = snackbarHost.showSnackbar(msgDenied, actionLabel = actionSettings, withDismissAction = true)
                    if (result == SnackbarResult.ActionPerformed) context.startActivity(LocationPermissions.appSettingsIntent(context))
                }
            }
        }
    }
    val turnOnLocation = rememberTurnOnLocation(
        onEnabled = { viewModel.refreshLocation(); viewModel.pinMyLocation() },
        onUnavailable = {
            scope.launch {
                val result = snackbarHost.showSnackbar(msgServicesOff, actionLabel = actionTurnOn, withDismissAction = true)
                if (result == SnackbarResult.ActionPerformed) context.startActivity(LocationPermissions.locationSettingsIntent())
            }
        },
    )

    // Ask when the user opens the map (never at app start), once per visit, not again on rotation.
    var askedThisVisit by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        logIfMapsKeyMissing(context)
        if (!askedThisVisit) {
            askedThisVisit = true
            if (!LocationPermissions.isGranted(context)) requestPermission()
        }
    }

    ExploreMapScreen(
        state = state,
        deniedForever = deniedForever,
        onBack = onBack,
        onCategorySelect = viewModel::selectCategory,
        onMinRating = viewModel::setMinRating,
        onIncludeUnrated = viewModel::setIncludeUnrated,
        onMaxDistance = viewModel::setMaxDistance,
        onClearFilters = viewModel::clearFilters,
        onSpotSelect = viewModel::selectSpot,
        onClearSelection = viewModel::clearSelection,
        onOpenDetails = onOpenDetails,
        onAddPlaceAt = onAddPlaceAt,
        onRequestPermission = requestPermission,
        onOpenAppSettings = { context.startActivity(LocationPermissions.appSettingsIntent(context)) },
        onOpenLocationSettings = { context.startActivity(LocationPermissions.locationSettingsIntent()) },
        snackbarHost = snackbarHost,
        pinEvents = viewModel.pinEvents,
        tipShown = tipShown,
        onTipShown = viewModel::markTipShown,
        onPinMyLocation = viewModel::pinMyLocation,
        onPlacePinAt = viewModel::placePinAt,
        onMovePin = viewModel::movePinTo,
        onRemovePin = viewModel::removePin,
        onRestorePin = viewModel::restorePin,
        onRequestPreciseForPin = { pinAfterPermission = true; requestPermission() },
        onTurnOnLocationForPin = turnOnLocation,
        onCopyPin = { pin ->
            val text = pinCoordinates(pin.latitude, pin.longitude)
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(text, text))
            // Android 13+ shows its own "Copied" confirmation; a second one would be noise.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) scope.launch { snackbarHost.showSnackbar(msgCopied) }
        },
        onSharePin = { pin ->
            val url = "https://www.google.com/maps/search/?api=1&query=${pin.latitude},${pin.longitude}"
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
            try {
                context.startActivity(Intent.createChooser(send, shareTitle))
            } catch (_: ActivityNotFoundException) {
                // No app can share text; nothing sensible to offer.
            }
        },
    )
}

@Composable
fun ExploreMapScreen(
    state: ExploreUiState,
    deniedForever: Boolean,
    onBack: () -> Unit,
    onCategorySelect: (String?) -> Unit,
    onMinRating: (Double?) -> Unit,
    onIncludeUnrated: (Boolean) -> Unit,
    onMaxDistance: (Int?) -> Unit,
    onClearFilters: () -> Unit,
    onSpotSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: SnackbarHostState = remember { SnackbarHostState() },
    pinEvents: Flow<PinEvent> = emptyFlow(),
    tipShown: Boolean? = true,
    onTipShown: () -> Unit = {},
    onPinMyLocation: () -> Unit = {},
    onPlacePinAt: (Double, Double) -> Unit = { _, _ -> },
    onMovePin: (Double, Double) -> Unit = { _, _ -> },
    onRemovePin: (Pin) -> Unit = {},
    onRestorePin: (Pin) -> Unit = {},
    onRequestPreciseForPin: () -> Unit = {},
    onTurnOnLocationForPin: () -> Unit = {},
    onCopyPin: (Pin) -> Unit = {},
    onSharePin: (Pin) -> Unit = {},
    onAddPlaceAt: (Double, Double) -> Unit = { _, _ -> },
) {
    val animate = LocalAnimationsEnabled.current
    val scope = rememberCoroutineScope()
    val location = state.location
    val userPoint = (location as? LocationState.Available)?.point

    // Saveable: the camera survives rotation. First position: the user if known, else the reference point.
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom((userPoint ?: SpotGeo.ReferencePoint).toLatLng(), ExploreMotion.CameraZoom)
    }
    // Center on the user once, when the first fix arrives, unless they already moved the map.
    var centeredOnUser by rememberSaveable { mutableStateOf(userPoint != null) }
    LaunchedEffect(userPoint) {
        if (userPoint != null && !centeredOnUser) {
            centeredOnUser = true
            if (camera.cameraMoveStartedReason != CameraMoveStartedReason.GESTURE) {
                camera.moveOrAnimate(CameraUpdateFactory.newLatLngZoom(userPoint.toLatLng(), ExploreMotion.CameraZoom), animate)
            }
        }
    }

    // Recomposes only when the zoom crosses the line, not on every camera frame.
    val showNames by remember { derivedStateOf { camera.position.zoom >= ExploreMotion.NameZoom } }

    var mapLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MapLoadTimeoutMs)
        if (!mapLoaded) logMapDidNotLoad()
    }

    var showFilters by rememberSaveable { mutableStateOf(false) } // stays open across rotation
    val online by rememberIsOnline()
    var dismissed by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val banner = when {
        !online -> BannerKind.Offline
        location is LocationState.PermissionDenied ->
            if (deniedForever) BannerKind.PermissionDeniedForever else BannerKind.PermissionDenied
        location is LocationState.Unavailable -> BannerKind.LocationServicesOff
        location is LocationState.Available && !location.isPrecise -> BannerKind.Approximate
        else -> null
    }?.takeUnless { it.name in dismissed }

    // ---------- My pin ----------
    var pinCardOpen by rememberSaveable { mutableStateOf(false) } // survives rotation and process death
    var announcement by remember { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    val resources = LocalResources.current
    val msgRemoved = stringResource(R.string.pin_msg_removed)
    val actionUndo = stringResource(R.string.saved_undo)
    val msgNeedsPrecise = stringResource(R.string.pin_msg_needs_precise)
    val actionAllowPrecise = stringResource(R.string.pin_action_allow_precise)
    val msgDenied = stringResource(R.string.pin_msg_denied)
    val actionSettings = stringResource(R.string.pin_action_settings)
    val msgNoFix = stringResource(R.string.pin_msg_no_fix)
    val actionTryAgain = stringResource(R.string.connectivity_try_again)
    val msgTip = stringResource(R.string.pin_tip)
    val latestDeniedForever by rememberUpdatedState(deniedForever)
    LaunchedEffect(pinEvents) {
        pinEvents.collect { event ->
            when (event) {
                is PinEvent.Placed -> {
                    // The one committed moment gets the one haptic. Dragging and removing stay silent.
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onClearSelection()
                    pinCardOpen = true
                    announcement = event.pin.accuracyMeters?.takeIf { event.pin.source == PinSource.Gps }?.let {
                        val m = it.roundToInt().coerceAtLeast(1)
                        resources.getQuantityString(R.plurals.pin_placed_announcement, m, m)
                    } ?: resources.getString(R.string.pin_placed_announcement_manual)
                    camera.moveOrAnimate(CameraUpdateFactory.newLatLngZoom(event.pin.point.toLatLng(), PinRules.Zoom), animate)
                }
                is PinEvent.Removed -> {
                    pinCardOpen = false
                    launch {
                        snackbarHost.currentSnackbarData?.dismiss() // one Undo at a time, like Saved
                        if (snackbarHost.showSnackbar(msgRemoved, actionLabel = actionUndo) == SnackbarResult.ActionPerformed) {
                            onRestorePin(event.pin)
                        }
                    }
                }
                PinEvent.NeedsPrecise -> launch {
                    val result = snackbarHost.showSnackbar(msgNeedsPrecise, actionLabel = actionAllowPrecise, withDismissAction = true, duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) onRequestPreciseForPin()
                }
                PinEvent.NoPermission -> if (latestDeniedForever) {
                    launch {
                        val result = snackbarHost.showSnackbar(msgDenied, actionLabel = actionSettings, withDismissAction = true, duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) onOpenAppSettings()
                    }
                } else {
                    onRequestPreciseForPin() // the system dialog explains itself
                }
                PinEvent.ServicesOff -> onTurnOnLocationForPin()
                PinEvent.NoFix -> launch {
                    val result = snackbarHost.showSnackbar(msgNoFix, actionLabel = actionTryAgain, withDismissAction = true, duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) onPinMyLocation()
                }
            }
        }
    }
    // Discoverability: the first time the map opens with no pin, once ever.
    LaunchedEffect(tipShown, state.isLoadingSpots) {
        if (tipShown == false && !state.isLoadingSpots && state.pin == null) {
            onTipShown() // first, so a rotation mid-snackbar doesn't show it again
            // In the screen's scope: saving the flag changes tipShown and restarts this effect,
            // which must not cancel the snackbar it just started.
            scope.launch { snackbarHost.showSnackbar(msgTip, withDismissAction = true, duration = SnackbarDuration.Long) }
        }
    }
    LaunchedEffect(state.pin == null) { if (state.pin == null) pinCardOpen = false }
    // "Placed 2 days ago" stays current while the map is open (once a minute; no animation).
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    val onLocate: () -> Unit = {
        when (location) {
            is LocationState.Available -> scope.launch {
                camera.moveOrAnimate(CameraUpdateFactory.newLatLngZoom(location.point.toLatLng(), ExploreMotion.CameraZoom), animate)
            }
            LocationState.PermissionDenied -> if (deniedForever) onOpenAppSettings() else onRequestPermission()
            LocationState.Unavailable -> onOpenLocationSettings()
            LocationState.Loading -> Unit
        }
    }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ExploreTopBar(onBack = onBack, onFilter = { showFilters = true }, activeFilters = state.filters.activeCount)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = camera,
                contentDescription = stringResource(R.string.explore_map_description),
                properties = remember { MapProperties(mapStyleOptions = MapStyleOptions(MutedMapStyle)) },
                uiSettings = remember {
                    MapUiSettings(
                        zoomControlsEnabled = false,
                        myLocationButtonEnabled = false,
                        mapToolbarEnabled = false,
                        indoorLevelPickerEnabled = false,
                    )
                },
                // Keeps Google's logo and camera centring clear of the chips and the locate button.
                contentPadding = PaddingValues(top = 64.dp, bottom = 8.dp),
                onMapClick = { onClearSelection(); pinCardOpen = false },
                onMapLongClick = { onPlacePinAt(it.latitude, it.longitude) }, // place or move the pin exactly there
                onMapLoaded = { mapLoaded = true },
            ) {
                state.spots.forEach { spot ->
                    key(spot.id) {
                        val selected = spot.id == state.selected?.id
                        val select = { onSpotSelect(spot.id); pinCardOpen = false; true } // true: no default info window
                        MarkerComposable(
                            spot.id, selected,
                            state = rememberUpdatedMarkerState(spot.position.toLatLng()),
                            title = spot.name,
                            contentDescription = spot.name,
                            zIndex = if (selected) 2f else 1f,
                            onClick = { select() },
                        ) { SpotPin(selected) }
                        // The selected spot's callout already shows its name.
                        if (showNames && !selected) SpotNameMarker(spot.id, spot.name, spot.position.toLatLng(), onClick = select)
                    }
                }
                state.pin?.let { pin ->
                    MyPinOnMap(
                        pin = pin,
                        title = stringResource(R.string.pin_title),
                        onClick = { onClearSelection(); pinCardOpen = true },
                        onDragged = onMovePin,
                    )
                }
                if (location is LocationState.Available) {
                    val here = location.point.toLatLng()
                    Circle(
                        center = here,
                        radius = location.accuracyMeters.toDouble(),
                        fillColor = UserHaloFill,
                        strokeColor = UserHaloStroke,
                        strokeWidth = 2f,
                    )
                    MarkerComposable(
                        "me",
                        state = rememberUpdatedMarkerState(here),
                        title = stringResource(R.string.cd_your_location),
                        contentDescription = stringResource(R.string.cd_your_location),
                        anchor = Offset(0.5f, 0.5f),
                        zIndex = 3f,
                        onClick = { true },
                    ) { UserDot() }
                }
            }

            state.selected?.let { spot ->
                CalloutAnchoredToMarker(spot, camera, onClick = { onOpenDetails(spot.id) })
            }

            Column(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                CategoryChips(
                    categories = state.categories,
                    selected = state.selectedCategory,
                    onSelect = onCategorySelect,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                )
                banner?.let { kind ->
                    LocationBanner(
                        kind = kind,
                        onAction = {
                            when (kind) {
                                BannerKind.PermissionDenied, BannerKind.Approximate -> onRequestPermission()
                                BannerKind.PermissionDeniedForever -> onOpenAppSettings()
                                BannerKind.LocationServicesOff -> onOpenLocationSettings()
                                BannerKind.Offline -> Unit
                            }
                        },
                        onDismiss = { dismissed = dismissed + kind.name },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            if (!state.isLoadingSpots && state.spots.isEmpty()) {
                when {
                    // Filters first: clearing them is the smaller step back.
                    state.filters.isActive -> EmptyMapMessage(
                        title = stringResource(R.string.explore_empty_filtered_title),
                        body = stringResource(R.string.explore_empty_filtered_body),
                        action = stringResource(R.string.explore_clear_filters),
                        onAction = onClearFilters,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                    state.selectedCategory != null -> EmptyMapMessage(
                        title = stringResource(R.string.explore_empty_title, state.selectedCategory),
                        body = stringResource(R.string.explore_empty_body),
                        action = stringResource(R.string.home_empty_action),
                        onAction = { onCategorySelect(null) },
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
            }

            // Bottom: the round buttons, then messages, then the pin card. The card pushes the buttons up
            // instead of covering them.
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.align(Alignment.End), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PinButton(isLocating = state.pinLocating, onClick = onPinMyLocation)
                    LocateButton(isLocating = location is LocationState.Loading, onClick = onLocate)
                }
                SnackbarHost(snackbarHost)
                AnimatedVisibility(
                    visible = pinCardOpen && state.pin != null,
                    enter = if (animate) {
                        slideInVertically(tween(PinRules.CardMs, easing = PressMotion.EaseOut)) { it / 3 } +
                            fadeIn(tween(PinRules.CardMs, easing = PressMotion.EaseOut))
                    } else {
                        EnterTransition.None
                    },
                    exit = if (animate) fadeOut(tween(120)) else ExitTransition.None,
                ) {
                    state.pin?.let { pin ->
                        PinCard(
                            pin = pin,
                            now = now,
                            nearbySpot = state.pinNearbySpot,
                            isLocating = state.pinLocating,
                            announcement = announcement,
                            onClose = { pinCardOpen = false },
                            onCopy = { onCopyPin(pin) },
                            onShare = { onSharePin(pin) },
                            onMoveHere = onPinMyLocation,
                            onRemove = { onRemovePin(pin) },
                            onOpenSpot = onOpenDetails,
                            onAddPlace = { onAddPlaceAt(pin.latitude, pin.longitude) },
                        )
                    }
                }
            }
        }
    }

    if (showFilters) {
        FiltersSheet(
            filters = state.filters,
            distanceAvailable = state.distanceFilterAvailable,
            matchingCount = state.spots.size,
            onMinRating = onMinRating,
            onIncludeUnrated = onIncludeUnrated,
            onMaxDistance = onMaxDistance,
            onReset = onClearFilters,
            onDismiss = { showFilters = false },
        )
    }
}

/** Keeps the callout's bottom tip just above the selected pin as the camera moves. */
@Composable
private fun CalloutAnchoredToMarker(spot: MapSpot, camera: CameraPositionState, onClick: () -> Unit) {
    val gapPx = with(LocalDensity.current) { (SelectedPinSize + 2.dp).roundToPx() }
    val target = remember(spot.position) { spot.position.toLatLng() }
    SpotCallout(
        spot = spot,
        onClick = onClick,
        modifier = Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(constraints.maxWidth, constraints.maxHeight) {
                camera.position // read: re-place on every camera move (layout only, no recomposition)
                val point = camera.projection?.toScreenLocation(target) ?: return@layout
                placeable.place(point.x - placeable.width / 2, point.y - gapPx - placeable.height)
            }
        },
    )
}

/**
 * The pin marker (draggable) and, for a GPS pin, its accuracy circle. The circle grows from nothing to the
 * accuracy radius once per placement (300 ms ease-out, or at once with animations off) and hides while the
 * pin is dragged: after a drag the user chose the spot, so GPS accuracy no longer applies.
 */
@Composable
private fun MyPinOnMap(pin: Pin, title: String, onClick: () -> Unit, onDragged: (Double, Double) -> Unit) {
    val animate = LocalAnimationsEnabled.current
    val markerState = remember(pin.latitude, pin.longitude) { MarkerState(LatLng(pin.latitude, pin.longitude)) }
    val latestOnDragged by rememberUpdatedState(onDragged)
    LaunchedEffect(markerState) {
        snapshotFlow { markerState.isDragging }.drop(1).collect { dragging ->
            if (!dragging) latestOnDragged(markerState.position.latitude, markerState.position.longitude)
        }
    }
    val accuracy = pin.accuracyMeters?.takeIf { pin.source == PinSource.Gps }
    if (accuracy != null && !markerState.isDragging) {
        val radius = remember(pin.placedAt) { Animatable(if (animate) 0f else accuracy) }
        LaunchedEffect(pin.placedAt) {
            if (animate) radius.animateTo(accuracy, tween(PinRules.AccuracyCircleMs, easing = PressMotion.EaseOut))
        }
        Circle(
            center = LatLng(pin.latitude, pin.longitude),
            radius = radius.value.toDouble(),
            fillColor = PinAccuracyFill,
            strokeColor = PinAccuracyStroke,
            strokeWidth = 2f,
        )
    }
    MarkerComposable(
        "my-pin",
        state = markerState,
        title = title,
        contentDescription = title,
        draggable = true,
        zIndex = 2.5f, // above restaurant pins, below the blue "you are here" dot
        onClick = { onClick(); true },
    ) { PinMarker() }
}

private suspend fun CameraPositionState.moveOrAnimate(update: CameraUpdate, animate: Boolean) {
    if (animate) animate(update) else move(update) // jump when the system's animations are off
}

internal fun GeoPoint.toLatLng() = LatLng(latitude, longitude)

/**
 * Light, muted style for every map in SPOT. The places people give directions by keep their labels
 * ("beside the church", "across from the city hall", "near the jeep terminal"): landmarks, schools, parks,
 * churches, hospitals, government offices, sports places and bus/jeep terminals. Shops and restaurants are
 * hidden: Google's food icons would compete with SPOT's own pins. Later rules win, so the labels go off
 * first, then these come back; transit lines stay off and only the terminals return.
 */
internal const val MutedMapStyle = """[
  {"featureType":"poi","elementType":"labels","stylers":[{"visibility":"off"}]},
  {"featureType":"poi.attraction","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.school","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.park","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.place_of_worship","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.medical","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.government","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.sports_complex","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"featureType":"poi.business","stylers":[{"visibility":"off"}]},
  {"featureType":"transit","stylers":[{"visibility":"off"}]},
  {"featureType":"transit.station.bus","elementType":"labels","stylers":[{"visibility":"on"}]},
  {"elementType":"geometry","stylers":[{"saturation":-30},{"lightness":10}]}
]"""
