package com.example.spot.data

import com.example.spot.data.model.FoodSpot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

interface FoodSpotRepository {
    /** Every spot. Emits again whenever the data changes. */
    fun observeSpots(): Flow<List<FoodSpot>>

    suspend fun getSpot(id: String): FoodSpot?

    /**
     * Spots whose name or category matches [query] (case- and accent-insensitive, see
     * [SearchMatching]), within [category] when it isn't null. An empty query returns every spot.
     * Unsorted: the caller orders by distance or rating.
     */
    suspend fun search(query: String, category: String?): List<FoodSpot>

    /**
     * Where the current list came from, for the offline banner and the "Try again" state.
     * The default suits in-memory data (previews, tests): always live.
     */
    val syncState: Flow<SpotSyncState>
        get() = observeSpots().map { SpotSyncState(SpotSync.Ready(fromCache = false), hasSpots = it.isNotEmpty()) }
            .distinctUntilChanged()

    /** Try loading again after a failure or a cold start with no network ("Try again"). */
    fun refresh() = Unit
}

sealed interface SpotSync {
    /** Waiting for the first result (or retrying). */
    data object Loading : SpotSync

    /** @param fromCache true when the list comes from the phone's copy, not confirmed by the server. */
    data class Ready(val fromCache: Boolean) : SpotSync

    /** Loading stopped with an error; the last list, if any, is still shown. */
    data class Failed(val error: SpotLoadError) : SpotSync
}

enum class SpotLoadError { PermissionDenied, Unavailable, Timeout, Unknown }

data class SpotSyncState(val status: SpotSync, val hasSpots: Boolean)

object FoodCategories {
    /**
     * Chip order on Home. A category may have no spots yet (Bakery in the seed data);
     * Home shows its empty state for it.
     */
    val all = listOf("Filipino", "Karinderya", "Café", "Pizza", "Milk Tea", "Drinks", "Grill", "Bakery")
}
