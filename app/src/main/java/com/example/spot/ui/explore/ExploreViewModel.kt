package com.example.spot.ui.explore

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodCategories
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.model.GeoPoint
import com.example.spot.di.AppGraph
import com.example.spot.data.pin.Pin
import com.example.spot.data.pin.PinRepository
import com.example.spot.data.pin.PinSource
import com.example.spot.location.Distance
import com.example.spot.location.FreshFix
import com.example.spot.location.LocationState
import com.example.spot.location.UserLocationProvider
import com.example.spot.location.label
import com.example.spot.location.origin
import com.example.spot.location.referencePointOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class MapSpot(
    val id: String,
    val name: String,
    val category: String,
    val rating: Double?,
    val position: GeoPoint,
    /** Null when there is no trustworthy location. */
    val distanceLabel: String?,
)

@Immutable
data class ExploreUiState(
    val isLoadingSpots: Boolean = true,
    val location: LocationState = LocationState.Loading,
    val categories: List<String> = FoodCategories.all,
    /** null = "All". */
    val selectedCategory: String? = null,
    /** Spots in the selected category that pass [filters]: one marker each. */
    val spots: List<MapSpot> = emptyList(),
    val selected: MapSpot? = null,
    /** The Filters sheet's choices. */
    val filters: MapFilters = MapFilters(),
    /** False without a pin or a precise location: the distance filter is then off and greyed out. */
    val distanceFilterAvailable: Boolean = false,
    /** The user's pin, or null. */
    val pin: Pin? = null,
    /** A restaurant within a few metres of the pin (the pin may cover its marker). */
    val pinNearbySpot: MapSpot? = null,
    /** "Pin my location" is waiting for a fresh fix. */
    val pinLocating: Boolean = false,
)

/** One-shot results of pin actions, for the screen to show (snackbar, camera, haptic, TalkBack). */
sealed interface PinEvent {
    data class Placed(val pin: Pin) : PinEvent
    data class Removed(val pin: Pin) : PinEvent
    data object NeedsPrecise : PinEvent
    data object NoPermission : PinEvent
    data object ServicesOff : PinEvent
    data object NoFix : PinEvent
}

/** Category, filters and selected marker live in SavedStateHandle, so they survive rotation and process death. */
class ExploreViewModel(
    repository: FoodSpotRepository,
    private val locationProvider: UserLocationProvider,
    private val pins: PinRepository,
    private val savedState: SavedStateHandle,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val locating = MutableStateFlow(false)
    private var fixJob: Job? = null
    private val events = Channel<PinEvent>(Channel.BUFFERED)
    val pinEvents: Flow<PinEvent> = events.receiveAsFlow()

    /** null until read from the phone; then whether the long-press tip was ever shown. */
    val tipShown: StateFlow<Boolean?> = pins.tipShown.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val categoryFlow = savedState.getStateFlow<String?>(KeyCategory, null)
    private val selectedIdFlow = savedState.getStateFlow<String?>(KeySelected, null)
    private val filtersFlow = combine(
        savedState.getStateFlow<Double?>(KeyMinRating, null),
        savedState.getStateFlow(KeyIncludeUnrated, true),
        savedState.getStateFlow<Int?>(KeyMaxDistance, null),
    ) { minRating, includeUnrated, maxDistance -> MapFilters(minRating, includeUnrated, maxDistance) }

    val uiState: StateFlow<ExploreUiState> = combine(
        repository.observeSpots(),
        locationProvider.state,
        categoryFlow,
        selectedIdFlow,
        combine(filtersFlow, pins.pin, locating, ::Triple),
    ) { spots, location, category, selectedId, (filters, pin, isLocating) ->
        // Distances on the map follow the same rule as every other screen: a precise fix, else the pin.
        val reference = referencePointOf(pin?.point, location)
        val origin = reference.origin
        val visible = spots
            .filter { category == null || category in it.categories }
            .filter { filters.matches(it.rating, origin?.let { o -> Distance.meters(o, it.location) }) }
            .map {
                MapSpot(it.id, it.name, it.categoryLabel, it.rating, it.location, Distance.label(reference, it.location))
            }
        val nearby = pin?.let { p ->
            visible.map { it to Distance.meters(p.point, it.position) }
                .filter { (_, meters) -> meters <= PinRules.NearbySpotMeters }
                .minByOrNull { (_, meters) -> meters }?.first
        }
        ExploreUiState(
            isLoadingSpots = false,
            location = location,
            selectedCategory = category,
            spots = visible,
            selected = visible.firstOrNull { it.id == selectedId },
            filters = filters,
            distanceFilterAvailable = origin != null,
            pin = pin,
            pinNearbySpot = nearby,
            pinLocating = isLocating,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExploreUiState())

    fun selectCategory(category: String?) {
        savedState[KeyCategory] = category
    }

    fun selectSpot(id: String) {
        savedState[KeySelected] = id
    }

    fun clearSelection() {
        savedState[KeySelected] = null
    }

    // ---------- My pin ----------

    /**
     * "Pin my location" and "Move pin to my current location": one fresh high-accuracy fix. A second tap
     * while it runs does nothing; leaving the map cancels it (viewModelScope), rotating doesn't.
     */
    fun pinMyLocation() {
        if (fixJob?.isActive == true) return
        fixJob = viewModelScope.launch {
            locating.value = true
            try {
                val event = when (val fix = locationProvider.freshFix()) {
                    is FreshFix.Fix -> {
                        val pin = Pin(fix.latitude, fix.longitude, fix.accuracyMeters, now(), PinSource.Gps)
                        pins.set(pin)
                        PinEvent.Placed(pin)
                    }
                    FreshFix.NotPrecise -> PinEvent.NeedsPrecise
                    FreshFix.NoPermission -> PinEvent.NoPermission
                    FreshFix.ServicesOff -> PinEvent.ServicesOff
                    FreshFix.NoFix -> PinEvent.NoFix
                }
                events.send(event)
            } finally {
                locating.value = false
            }
        }
    }

    /** Long-press: place or move the pin exactly there. Wins over a fix that's still on its way. */
    fun placePinAt(latitude: Double, longitude: Double) {
        fixJob?.cancel()
        viewModelScope.launch {
            val pin = Pin(latitude, longitude, accuracyMeters = null, placedAt = now(), source = PinSource.Manual)
            pins.set(pin)
            events.send(PinEvent.Placed(pin))
        }
    }

    /** After dragging: the user decided where it goes, so it's Manual and has no GPS accuracy any more. */
    fun movePinTo(latitude: Double, longitude: Double) {
        viewModelScope.launch {
            pins.set(Pin(latitude, longitude, accuracyMeters = null, placedAt = now(), source = PinSource.Manual))
        }
    }

    /** Removes at once; the screen offers Undo with the returned copy. */
    fun removePin(pin: Pin) {
        viewModelScope.launch {
            pins.clear()
            events.send(PinEvent.Removed(pin))
        }
    }

    fun restorePin(pin: Pin) {
        viewModelScope.launch { pins.set(pin) }
    }

    fun markTipShown() {
        viewModelScope.launch { pins.markTipShown() }
    }

    fun setMinRating(rating: Double?) {
        savedState[KeyMinRating] = rating
    }

    fun setIncludeUnrated(include: Boolean) {
        savedState[KeyIncludeUnrated] = include
    }

    fun setMaxDistance(meters: Int?) {
        savedState[KeyMaxDistance] = meters
    }

    /** "Reset" in the sheet and "Clear filters" on the empty map. The category chip stays as it is. */
    fun clearFilters() {
        savedState[KeyMinRating] = null
        savedState[KeyIncludeUnrated] = true
        savedState[KeyMaxDistance] = null
    }

    fun refreshLocation() = locationProvider.refresh()

    companion object {
        private const val KeyCategory = "category"
        private const val KeySelected = "selectedSpotId"
        private const val KeyMinRating = "filterMinRating"
        private const val KeyIncludeUnrated = "filterIncludeUnrated"
        private const val KeyMaxDistance = "filterMaxDistance"

        val Factory = viewModelFactory {
            initializer {
                ExploreViewModel(AppGraph.listedSpotRepository, AppGraph.userLocationProvider, AppGraph.pinRepository, createSavedStateHandle())
            }
        }
    }
}
