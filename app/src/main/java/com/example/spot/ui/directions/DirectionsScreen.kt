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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.example.spot.ui.explore.PinMarker
import com.example.spot.ui.explore.SpotNameMarker
import com.example.spot.ui.explore.SpotPinMarker
import com.example.spot.ui.explore.UserDotMarker
import com.example.spot.ui.map.MapRoute
import com.example.spot.ui.map.SpotMap
import com.example.spot.ui.map.mapAnchor
import com.example.spot.ui.map.rememberSpotMapState
import com.example.spot.ui.motion.LocalAnimationsEnabled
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
            } else {
                val camera = rememberSpotMapState(destination, OverviewZoom)
                var mapLoaded by remember { mutableStateOf(false) }
                var following by rememberSaveable { mutableStateOf(false) }
                var userMovedMap by rememberSaveable { mutableStateOf(false) }
                val paddingPx = with(LocalDensity.current) { RoutePadding.roundToPx() }

                fun showWholeRoute() {
                    val points = route?.points.orEmpty() + listOfNotNull(start?.point, destination)
                    if (!mapLoaded || points.size < 2) return
                    scope.launch { camera.showAll(points, paddingPx, animate) }
                }
                // The first route (and a new one after a reroute or a mode change) is shown whole, unless the
                // user has taken the map.
                LaunchedEffect(route, mapLoaded) {
                    if (route != null && mapLoaded && !userMovedMap && !following) showWholeRoute()
                }
                LaunchedEffect(camera) {
                    snapshotFlow { camera.isMoving && camera.movedByGesture }
                        .filter { it }
                        .collect { userMovedMap = true; following = false }
                }
                val livePoint = (start as? RouteStart.Live)?.point
                LaunchedEffect(following, livePoint) {
                    if (following && livePoint != null) {
                        camera.moveTo(livePoint, FollowZoom, animate)
                    }
                }

                SpotMap(
                    state = camera,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = stringResource(R.string.directions_map_description, state.name),
                    route = route?.let { MapRoute(it.points, dotted = it.mode == TravelMode.Walk) },
                    contentPadding = PaddingValues(top = if (route != null) 96.dp else 8.dp, bottom = 8.dp),
                    onMapLoaded = { mapLoaded = true },
                ) {
                    SpotNameMarker(camera, state.name, destination)
                    when (start) {
                        is RouteStart.Live -> Unit // drawn last, on top
                        is RouteStart.Pin -> {
                            val label = stringResource(R.string.pin_title)
                            Box(Modifier.mapAnchor(camera, start.point).semantics { contentDescription = label }) { PinMarker() }
                        }
                        null -> Unit
                    }
                    SpotPinMarker(camera, destination, state.name, selected = true)
                    if (start is RouteStart.Live) UserDotMarker(camera, start.point, start.accuracyMeters)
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

// MapLibre zooms (one less than Google's for the same scale).
private const val OverviewZoom = 14.0
private const val FollowZoom = 16.0
private val RoutePadding = 56.dp
