package com.example.spot.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodCategories
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.model.FoodSpot
import com.example.spot.di.AppGraph
import com.example.spot.location.Distance
import com.example.spot.location.LocationState
import com.example.spot.location.ReferencePoint
import com.example.spot.location.isPin
import com.example.spot.location.origin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalTime

enum class Greeting {
    Morning, Afternoon, Evening;

    companion object {
        fun at(time: LocalTime): Greeting = when (time.hour) {
            in 5..11 -> Morning
            in 12..17 -> Afternoon
            else -> Evening
        }
    }
}

@Immutable
data class SpotItem(
    val id: String,
    val name: String,
    val category: String,
    val rating: Double?,
    /** Null when there is no trustworthy location: the card shows the category only. */
    val distanceLabel: String?,
)

/** Why Home lists nothing near you: there is no pin and no precise live location. */
enum class LocationOff { NoPermission, ServicesOff, Approximate }

/**
 * Nearby needs somewhere to measure from. Null: there is one (a precise fix or the pin), or a fix is on
 * its way (the list keeps loading). Otherwise the reason, and Home shows "Turn on location" instead.
 */
fun locationOff(reference: ReferencePoint, location: LocationState): LocationOff? = when {
    reference.origin != null -> null
    else -> when (location) {
        LocationState.Loading -> null
        LocationState.PermissionDenied -> LocationOff.NoPermission
        LocationState.Unavailable -> LocationOff.ServicesOff
        is LocationState.Available -> LocationOff.Approximate // a precise fix would have been the origin
    }
}

@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val greeting: Greeting = Greeting.Morning,
    val categories: List<String> = FoodCategories.all,
    /** null = "All". */
    val selectedCategory: String? = null,
    /** Filtered by [selectedCategory]; nearest first when distances are known, else repository order. */
    val spots: List<SpotItem> = emptyList(),
    /** Non-null: no location, so [spots] is empty and Home asks to turn location on. */
    val locationOff: LocationOff? = null,
)

class HomeViewModel(
    repository: FoodSpotRepository,
    referencePoints: Flow<ReferencePoint>,
    location: Flow<LocationState>,
    private val refreshLocation: () -> Unit = {},
    private val clock: () -> LocalTime = { LocalTime.now() },
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeSpots(),
        referencePoints,
        location,
        selectedCategory,
    ) { spots, reference, live, selected ->
        val origin = reference.origin // a precise live fix, else the pin; null: nothing is "nearby"
        val filtered = spots.filter { selected == null || selected in it.categories }
        HomeUiState(
            isLoading = origin == null && live == LocationState.Loading, // waiting for the first fix
            greeting = Greeting.at(clock()),
            selectedCategory = selected,
            locationOff = locationOff(reference, live),
            spots = if (origin == null) {
                emptyList()
            } else {
                filtered
                    .map { it to Distance.meters(origin, it.location) }
                    .sortedBy { (_, meters) -> meters }
                    .map { (spot, meters) -> spot.toItem(Distance.format(meters, fromPin = reference.isPin)) }
            },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(greeting = Greeting.at(clock())),
    )

    /** After "Turn on location": permission granted, or location switched on. */
    fun onLocationTurnedOn() = refreshLocation()

    /** null selects "All". */
    fun selectCategory(category: String?) {
        selectedCategory.value = category
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { HomeViewModel(
                    AppGraph.listedSpotRepository,
                    AppGraph.referencePoints.state,
                    AppGraph.userLocationProvider.state,
                    refreshLocation = AppGraph.userLocationProvider::refresh,
                )
            }
        }
    }
}

internal fun FoodSpot.toItem(distanceLabel: String?) = SpotItem(
    id = id, name = name, category = categoryLabel, rating = rating,
    distanceLabel = distanceLabel,
)
