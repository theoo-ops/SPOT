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
import com.example.spot.location.Distance
import com.example.spot.location.LocationState
import com.example.spot.location.UserLocationProvider
import com.example.spot.location.distanceOrigin
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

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
    /** False without a precise location: the distance filter is then off and greyed out. */
    val distanceFilterAvailable: Boolean = false,
)

/** Category, filters and selected marker live in SavedStateHandle, so they survive rotation and process death. */
class ExploreViewModel(
    repository: FoodSpotRepository,
    private val locationProvider: UserLocationProvider,
    private val savedState: SavedStateHandle,
) : ViewModel() {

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
        filtersFlow,
    ) { spots, location, category, selectedId, filters ->
        val origin = location.distanceOrigin
        val visible = spots
            .filter { category == null || it.category == category }
            .filter { filters.matches(it.rating, origin?.let { o -> Distance.meters(o, it.location) }) }
            .map {
                MapSpot(it.id, it.name, it.category, it.rating, it.location, Distance.labelOrNull(origin, it.location))
            }
        ExploreUiState(
            isLoadingSpots = false,
            location = location,
            selectedCategory = category,
            spots = visible,
            selected = visible.firstOrNull { it.id == selectedId },
            filters = filters,
            distanceFilterAvailable = origin != null,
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
                ExploreViewModel(AppGraph.foodSpotRepository, AppGraph.userLocationProvider, createSavedStateHandle())
            }
        }
    }
}
