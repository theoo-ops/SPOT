package com.example.spot.ui.directions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.data.directions.TravelMode
import com.example.spot.location.LocationPermissions
import com.example.spot.location.PermissionOutcome
import com.example.spot.location.rememberLocationPermissionRequest
import com.example.spot.ui.details.openDirections
import com.example.spot.ui.explore.LocateButton
import com.example.spot.ui.explore.MutedMapStyle
import com.example.spot.ui.explore.PinMarker
import com.example.spot.ui.explore.SpotNameMarker
import com.example.spot.ui.explore.SpotPin
import com.example.spot.ui.explore.UserDot
import com.example.spot.ui.explore.UserHaloFill
import com.example.spot.ui.explore.UserHaloStroke
import com.example.spot.ui.explore.toLatLng
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.theme.Burgundy
import com.example.spot.ui.theme.BurgundyDeep
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dot
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@Composable
fun DirectionsRoute(
    onBack: () -> Unit,
    viewModel: DirectionsViewModel = viewModel(factory = DirectionsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val noMapsApp = stringResource(R.string.details_no_maps_app)

    var deniedForever by rememberSaveable { mutableStateOf(false) }
    val requestPermission = rememberLocationPermissionRequest { outcome ->
        deniedForever = outcome == PermissionOutcome.DeniedPermanently
        viewModel.refreshLocation()
    }
    // Directions start from where the user is: ask once when the screen opens, unless a pin can stand in.
    var askedThisVisit by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.isLoading) {
        if (!state.isLoading && !askedThisVisit) {
            askedThisVisit = true
            if (!LocationPermissions.isGranted(context) && state.start == null) requestPermission()
        }
    }

    DirectionsScreen(
        state = state,
        deniedForever = deniedForever,
        snackbarHost = snackbarHost,
        onBack = onBack,
        onMode = viewModel::selectMode,
        onRetry = viewModel::retry,
        onRequestPermission = requestPermission,
        onOpenAppSettings = { context.startActivity(LocationPermissions.appSettingsIntent(context)) },
        onOpenLocationSettings = { context.startActivity(LocationPermissions.locationSettingsIntent()) },
        onOpenGoogleMaps = {
            val to = state.destination
            if (to != null && !openDirections(context, to.latitude, to.longitude)) {
                scope.launch { snackbarHost.showSnackbar(noMapsApp) }
            }
        },
    )
}

/**
 * The map with the route on top, the card under it. The camera shows the whole route once it arrives; the
 * locate button follows the user (until they move the map themselves), the route button shows it all again.
 * The screen stays on while a route is shown, like a maps app.
 */
@Composable
fun DirectionsScreen(
    state: DirectionsUiState,
    deniedForever: Boolean,
    snackbarHost: SnackbarHostState,
    onBack: () -> Unit,
    onMode: (TravelMode) -> Unit,
    onRetry: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenGoogleMaps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animate = LocalAnimationsEnabled.current
    val scope = rememberCoroutineScope()
    val route = (state.status as? RouteStatus.Ready)?.route
    val start = state.start

    val view = LocalView.current
    DisposableEffect(route != null && !state.arrived) {
        view.keepScreenOn = route != null && !state.arrived
        onDispose { view.keepScreenOn = false }
    }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        DirectionsTopBar(name = state.name, onBack = onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val destination = state.destination
            if (destination == null) {
                if (state.isLoading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (LocalInspectionMode.current) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh))
            } else {
                val camera = rememberCameraPositionState {
                    position = CameraPosition.fromLatLngZoom(destination.toLatLng(), OverviewZoom)
                }
                var mapLoaded by remember { mutableStateOf(false) }
                var following by rememberSaveable { mutableStateOf(false) }
                var userMovedMap by rememberSaveable { mutableStateOf(false) }
                val paddingPx = with(LocalDensity.current) { RoutePadding.roundToPx() }

                fun showWholeRoute() {
                    val points = route?.points.orEmpty().map { it.toLatLng() } + listOfNotNull(start?.point?.toLatLng(), destination.toLatLng())
                    if (!mapLoaded || points.size < 2) return
                    val bounds = LatLngBounds.builder().apply { points.forEach(::include) }.build()
                    scope.launch { camera.moveOrAnimate(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx), animate) }
                }
                // The first route (and a new one after a reroute or a mode change) is shown whole, unless the
                // user has taken the map.
                LaunchedEffect(route, mapLoaded) {
                    if (route != null && mapLoaded && !userMovedMap && !following) showWholeRoute()
                }
                LaunchedEffect(camera) {
                    snapshotFlow { camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE }
                        .filter { it }
                        .collect { userMovedMap = true; following = false }
                }
                val livePoint = (start as? RouteStart.Live)?.point
                LaunchedEffect(following, livePoint) {
                    if (following && livePoint != null) {
                        camera.moveOrAnimate(CameraUpdateFactory.newLatLngZoom(livePoint.toLatLng(), FollowZoom), animate)
                    }
                }

                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = camera,
                    contentDescription = stringResource(R.string.directions_map_description, state.name),
                    properties = remember { MapProperties(mapStyleOptions = MapStyleOptions(MutedMapStyle)) },
                    uiSettings = remember {
                        MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = false, mapToolbarEnabled = false, indoorLevelPickerEnabled = false)
                    },
                    contentPadding = PaddingValues(top = if (route != null) 96.dp else 8.dp, bottom = 8.dp),
                    onMapLoaded = { mapLoaded = true },
                ) {
                    route?.let { RouteLine(it.points.map { p -> p.toLatLng() }, walking = it.mode == TravelMode.Walk) }
                    val to = destination.toLatLng()
                    MarkerComposable(
                        "destination",
                        state = rememberUpdatedMarkerState(to),
                        title = state.name,
                        contentDescription = state.name,
                        zIndex = 2f,
                        onClick = { true },
                    ) { SpotPin(selected = true) }
                    SpotNameMarker("destination", state.name, to, onClick = { true })
                    when (start) {
                        is RouteStart.Live -> {
                            val here = start.point.toLatLng()
                            Circle(
                                center = here,
                                radius = start.accuracyMeters.toDouble(),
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
                        is RouteStart.Pin -> MarkerComposable(
                            "start-pin",
                            state = rememberUpdatedMarkerState(start.point.toLatLng()),
                            title = stringResource(R.string.pin_title),
                            contentDescription = stringResource(R.string.pin_title),
                            zIndex = 2.5f,
                            onClick = { true },
                        ) { PinMarker() }
                        null -> Unit
                    }
                }

                if (route != null && state.progress != null && !state.arrived) {
                    NextTurnBanner(
                        route = route,
                        progress = state.progress,
                        name = state.name,
                        modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }

                Column(
                    Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (route != null) {
                        OverviewButton(onClick = {
                            following = false
                            userMovedMap = false
                            showWholeRoute()
                        })
                    }
                    if (start is RouteStart.Live) {
                        LocateButton(isLocating = false, onClick = { following = true })
                    }
                }
            }
            SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }

        if (!state.isLoading && !state.notFound) {
            DirectionsCard(
                state = state,
                deniedForever = deniedForever,
                onMode = onMode,
                onRetry = onRetry,
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onOpenLocationSettings = onOpenLocationSettings,
                onOpenGoogleMaps = onOpenGoogleMaps,
                onDone = onBack,
            )
        } else if (state.notFound) {
            GoneCard(onBack)
        }
    }
}

/**
 * The route: a dark casing under a burgundy line, round ends and joins. Walking is dotted, as in most
 * maps apps, so the two modes read differently at a glance.
 */
@Composable
private fun RouteLine(points: List<LatLng>, walking: Boolean) {
    val density = LocalDensity.current
    val outer = with(density) { 9.dp.toPx() }
    val inner = with(density) { 6.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    if (!walking) {
        Polyline(points = points, color = BurgundyDeep, width = outer, jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap(), zIndex = 0.1f)
    }
    Polyline(
        points = points,
        color = Burgundy,
        width = inner,
        jointType = JointType.ROUND,
        startCap = RoundCap(),
        endCap = RoundCap(),
        pattern = if (walking) listOf(Dot(), Gap(gap)) else null,
        zIndex = 0.2f,
    )
}

private suspend fun CameraPositionState.moveOrAnimate(update: CameraUpdate, animate: Boolean) {
    if (animate) animate(update) else move(update)
}

private const val OverviewZoom = 15f
private const val FollowZoom = 17f
private val RoutePadding = 56.dp
