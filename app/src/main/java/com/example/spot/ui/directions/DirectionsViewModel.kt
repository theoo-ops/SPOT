package com.example.spot.ui.directions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.directions.DirectionsRepository
import com.example.spot.data.directions.Route
import com.example.spot.data.directions.RouteMath
import com.example.spot.data.directions.RouteProgress
import com.example.spot.data.directions.RouteResult
import com.example.spot.data.directions.TravelMode
import com.example.spot.data.model.GeoPoint
import com.example.spot.di.AppGraph
import com.example.spot.location.LocationState
import com.example.spot.location.UserLocationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the route starts. A precise live fix wins; else the user's pin; else an approximate fix. */
sealed interface RouteStart {
    val point: GeoPoint

    /** [isPrecise] false: approximate location, the start may be off by a kilometre. */
    data class Live(override val point: GeoPoint, val accuracyMeters: Float, val isPrecise: Boolean) : RouteStart
    data class Pin(override val point: GeoPoint) : RouteStart
}

internal fun routeStartOf(location: LocationState, pin: GeoPoint?): RouteStart? {
    val live = location as? LocationState.Available
    return when {
        live != null && live.isPrecise -> RouteStart.Live(live.point, live.accuracyMeters, isPrecise = true)
        pin != null -> RouteStart.Pin(pin)
        live != null -> RouteStart.Live(live.point, live.accuracyMeters, isPrecise = false)
        else -> null
    }
}

/** Why there is no route yet, or what went wrong. */
enum class RouteProblem { Offline, NoRoute, NotAvailable, Failed }

sealed interface RouteStatus {
    /** No start point yet (see [DirectionsUiState.location]). */
    data object WaitingForStart : RouteStatus
    data object Loading : RouteStatus
    data class Problem(val problem: RouteProblem) : RouteStatus

    /** [rerouting]: the user left the line and a new route is on its way; this one still shows. */
    data class Ready(val route: Route, val rerouting: Boolean = false) : RouteStatus
}

@Immutable
data class DirectionsUiState(
    val isLoading: Boolean = true,
    /** The spot is gone (removed, stale link). */
    val notFound: Boolean = false,
    val name: String = "",
    val destination: GeoPoint? = null,
    val mode: TravelMode = TravelMode.Drive,
    val location: LocationState = LocationState.Loading,
    val start: RouteStart? = null,
    val status: RouteStatus = RouteStatus.WaitingForStart,
    /** Along the route, from a live fix; null from a pin or before the first fix. */
    val progress: RouteProgress? = null,
    val arrived: Boolean = false,
)

/**
 * Directions to one spot, inside SPOT. One route is asked for per start and travel mode (each costs a
 * Routes API call). From a live fix, the route follows the user: off the line for a while, it asks for a new one,
 * at most every [RerouteEveryMs]. Arriving ends the trip.
 */
class DirectionsViewModel(
    private val spotId: String,
    foodSpots: FoodSpotRepository,
    private val location: UserLocationProvider,
    pin: Flow<GeoPoint?>,
    private val directions: DirectionsRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val spot = foodSpots.observeSpots().map { list -> list.firstOrNull { it.id == spotId } }.distinctUntilChanged()
    private val mode = savedState.getStateFlow(ModeKey, TravelMode.Drive.name)
        .map { name -> TravelMode.entries.firstOrNull { it.name == name } ?: TravelMode.Drive }
    private val start = combine(location.state, pin) { live, pinPoint -> live to routeStartOf(live, pinPoint) }

    /** The last answer per travel mode, and the start kind it was asked from. */
    private val routes = MutableStateFlow<Map<TravelMode, Fetched>>(emptyMap())
    private val arrived = MutableStateFlow(false)
    private val jobs = mutableMapOf<TravelMode, Job>()

    private data class Fetched(val status: RouteStatus, val fromLive: Boolean, val at: Long)

    val uiState: StateFlow<DirectionsUiState> = combine(spot, mode, start, routes, arrived) { spot, mode, (live, start), routes, done ->
        if (spot == null) return@combine DirectionsUiState(isLoading = false, notFound = true)
        val fetched = routes[mode]
        if (start != null && !done) maybeFetch(mode, start, spot.location, fetched)
        val status = when {
            fetched != null -> fetched.status
            start == null -> RouteStatus.WaitingForStart
            else -> RouteStatus.Loading
        }
        val route = (status as? RouteStatus.Ready)?.route
        val progress = if (route != null && start is RouteStart.Live) RouteMath.progress(route, start.point) else null
        if (route != null && progress != null && start is RouteStart.Live && start.isPrecise &&
            RouteMath.hasArrived(route, progress, start.point, spot.location)
        ) {
            arrived.value = true
        }
        DirectionsUiState(
            isLoading = false,
            name = spot.name,
            destination = spot.location,
            mode = mode,
            location = live,
            start = start,
            status = status,
            progress = progress,
            arrived = done || arrived.value,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DirectionsUiState())

    fun selectMode(mode: TravelMode) {
        savedState[ModeKey] = mode.name
    }

    fun retry() {
        val current = uiState.value.mode
        routes.update { it - current }
    }

    /** After a permission answer or a trip to Settings. */
    fun refreshLocation() = location.refresh()

    private fun maybeFetch(mode: TravelMode, start: RouteStart, to: GeoPoint, fetched: Fetched?) {
        if (jobs[mode]?.isActive == true) return
        val fromLive = start is RouteStart.Live
        val now = clock()
        val reroute = fetched != null && fromLive && fetched.fromLive && (fetched.status as? RouteStatus.Ready)?.let { ready ->
            val progress = RouteMath.progress(ready.route, start.point)
            progress != null && RouteMath.isOffRoute(progress, (start as RouteStart.Live).accuracyMeters) &&
                now - fetched.at >= RerouteEveryMs
        } == true
        val needed = when {
            fetched == null -> true
            fetched.status is RouteStatus.Problem -> false // waits for Try again
            fromLive && !fetched.fromLive -> true // a live fix arrived after a route from the pin
            else -> reroute
        }
        if (!needed) return
        if (reroute) {
            routes.update { it + (mode to fetched!!.copy(status = (fetched.status as RouteStatus.Ready).copy(rerouting = true))) }
        }
        jobs[mode] = viewModelScope.launch {
            val status = when (val result = directions.route(start.point, to, mode)) {
                is RouteResult.Found -> RouteStatus.Ready(result.route)
                // A failed reroute keeps the old line rather than taking the map away mid-trip.
                else -> if (reroute) (fetched!!.status as RouteStatus.Ready).copy(rerouting = false)
                else RouteStatus.Problem(result.toProblem())
            }
            routes.update { it + (mode to Fetched(status, fromLive, clock())) }
        }
    }

    companion object {
        private const val ModeKey = "mode"

        /** At most one new route this often while the user is off the line. */
        const val RerouteEveryMs = 20_000L

        val Factory = viewModelFactory {
            initializer {
                val handle = createSavedStateHandle()
                DirectionsViewModel(
                    spotId = handle.get<String>("id").orEmpty(), // the "directions/{id}" argument
                    foodSpots = AppGraph.foodSpotRepository,
                    location = AppGraph.userLocationProvider,
                    pin = AppGraph.pinRepository.pin.map { it?.point },
                    directions = AppGraph.directionsRepository,
                    savedState = handle,
                )
            }
        }
    }
}

private fun RouteResult.toProblem() = when (this) {
    RouteResult.Offline -> RouteProblem.Offline
    RouteResult.NoRoute -> RouteProblem.NoRoute
    RouteResult.NotAvailable -> RouteProblem.NotAvailable
    else -> RouteProblem.Failed
}
