package com.example.spot.ui.details

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.model.FoodSpot
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.places.PlaceRepository
import com.example.spot.data.places.PlaceWriteResult
import com.example.spot.data.places.RateResult
import com.example.spot.data.saved.SavedSpotsRepository
import com.example.spot.di.AppGraph
import com.example.spot.location.Distance
import com.example.spot.location.ReferencePoint
import com.example.spot.location.isPin
import com.example.spot.location.origin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DetailsUiState {
    data object Loading : DetailsUiState

    /** The id isn't in the data (removed spot, stale link). */
    data object NotFound : DetailsUiState

    @Immutable
    data class Loaded(
        val spot: SpotDetails,
        val isSaved: Boolean,
        /** The signed-in user's stars, shown at once while saving (null = not rated). */
        val myStars: Int? = null,
        val rating: Boolean = false,
        /** The signed-in user logged this place: Edit and Remove show. */
        val isMine: Boolean = false,
    ) : DetailsUiState
}

/** What the screen shows. A null field is missing data, and its part of the screen is hidden. */
@Immutable
data class SpotDetails(
    val id: String,
    val name: String,
    /** Empty when unknown: no chips. */
    val categories: List<String>,
    /** null = nobody has rated it yet: shows "New", like Home. */
    val rating: Double?,
    /** Number of ratings; null when nobody has rated it: "(12 ratings)" is hidden. */
    val reviewCount: Int? = null,
    /** null without a pin or a precise location fix. */
    val distanceMeters: Double?,
    /** Measured from the user's pin ("200 m from pin") rather than their live location. */
    val distanceFromPin: Boolean = false,
    val hours: String?,
    val address: String?,
    val latitude: Double,
    val longitude: Double,
)

internal fun FoodSpot.toDetails(origin: GeoPoint?, fromPin: Boolean = false) = SpotDetails(
    id = id,
    name = name,
    categories = categories.filter { it.isNotBlank() },
    rating = rating,
    reviewCount = reviewCount,
    distanceMeters = origin?.let { Distance.meters(it, location) },
    distanceFromPin = fromPin && origin != null,
    hours = hours.takeIf { it.isNotBlank() },
    address = address.takeIf { it.isNotBlank() },
    latitude = latitude,
    longitude = longitude,
)

sealed interface DetailsEvent {
    data class Rated(val result: RateResult) : DetailsEvent
    data object Removed : DetailsEvent
    data object RemoveFailed : DetailsEvent
}

class DetailsViewModel(
    private val spotId: String,
    foodSpots: FoodSpotRepository,
    private val savedSpots: SavedSpotsRepository,
    referencePoints: Flow<ReferencePoint>,
    private val places: PlaceRepository,
) : ViewModel() {

    /** Stars the user just tapped, shown until the saved rating arrives (or the save fails). */
    private val pendingStars = MutableStateFlow<Int?>(null)
    private val removed = MutableStateFlow(false)
    private val events = Channel<DetailsEvent>(Channel.BUFFERED)
    val detailsEvents: Flow<DetailsEvent> = events.receiveAsFlow()

    // Live: an edit, a rating (anyone's) or a removal shows here at once.
    private val spot = foodSpots.observeSpots().map { list -> list.firstOrNull { it.id == spotId } }.distinctUntilChanged()
    private val mine = combine(places.myRating(spotId), pendingStars, places.currentUid) { saved, pending, uid ->
        Triple(saved, pending, uid)
    }

    val uiState: StateFlow<DetailsUiState> = combine(
        spot, savedSpots.isSaved(spotId), referencePoints, mine, removed,
    ) { spot, saved, reference, (myStars, pending, uid), gone ->
        if (spot == null || gone) DetailsUiState.NotFound
        else DetailsUiState.Loaded(
            spot = spot.toDetails(reference.origin, reference.isPin),
            isSaved = saved,
            myStars = pending ?: myStars,
            rating = pending != null,
            isMine = uid != null && spot.createdBy == uid,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsUiState.Loading)

    fun toggleSaved() {
        viewModelScope.launch { savedSpots.toggle(spotId) }
    }

    fun rate(stars: Int) {
        if (pendingStars.value != null) return // one rating at a time
        pendingStars.value = stars
        viewModelScope.launch {
            val result = places.rate(spotId, stars)
            pendingStars.value = null
            events.send(DetailsEvent.Rated(result))
        }
    }

    fun remove() {
        viewModelScope.launch {
            when (places.remove(spotId)) {
                is PlaceWriteResult.Saved -> {
                    removed.value = true
                    events.send(DetailsEvent.Removed)
                }
                else -> events.send(DetailsEvent.RemoveFailed)
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                DetailsViewModel(
                    spotId = createSavedStateHandle().get<String>("id").orEmpty(), // the "details/{id}" argument
                    foodSpots = AppGraph.foodSpotRepository,
                    savedSpots = AppGraph.savedSpotsRepository,
                    referencePoints = AppGraph.referencePoints.state,
                    places = AppGraph.placeRepository,
                )
            }
        }
    }
}
