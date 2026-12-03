package com.example.spot.data.saved

import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.SpotSyncState
import com.example.spot.data.model.FoodSpot
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/**
 * The spots that Home, Explore and Search list: every spot while online, only the user's saved spots
 * while offline. Details, Directions, Saved and Add a place use [all] directly, so an open spot and the
 * duplicate check still see everything the phone has.
 */
class OfflineSavedOnlySpots(
    private val all: FoodSpotRepository,
    private val saved: SavedSpotsRepository,
    private val network: NetworkMonitor,
) : FoodSpotRepository {

    override fun observeSpots(): Flow<List<FoodSpot>> =
        combine(all.observeSpots(), saved.saved, network.status) { spots, entries, status -> listed(spots, entries, status) }
            .distinctUntilChanged()

    override suspend fun getSpot(id: String): FoodSpot? = all.getSpot(id)

    override suspend fun search(query: String, category: String?): List<FoodSpot> =
        listed(all.search(query, category), saved.saved.first(), network.status.value)

    /** As [all]'s, but "has spots" counts only the listed ones: offline with nothing saved shows the offline screen. */
    override val syncState: Flow<SpotSyncState>
        get() = combine(all.syncState, observeSpots()) { state, listed -> state.copy(hasSpots = listed.isNotEmpty()) }
            .distinctUntilChanged()

    override fun refresh() = all.refresh()

    private fun listed(spots: List<FoodSpot>, entries: List<SavedEntry>, status: NetworkStatus): List<FoodSpot> {
        if (status == NetworkStatus.Online) return spots
        val ids = entries.mapTo(HashSet()) { it.spotId }
        return spots.filter { it.id in ids }
    }
}
