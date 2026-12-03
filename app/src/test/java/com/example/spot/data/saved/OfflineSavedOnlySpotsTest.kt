package com.example.spot.data.saved

import com.example.spot.data.fake.FakeFoodSpotRepository
import com.example.spot.data.fake.SeedFoodSpots
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSavedOnlySpotsTest {
    private class FakeNetwork(status: NetworkStatus) : NetworkMonitor {
        override val status = MutableStateFlow(status)
    }

    private val all = FakeFoodSpotRepository(spots = SeedFoodSpots)

    private fun listed(status: NetworkStatus, savedIds: List<String>): OfflineSavedOnlySpots {
        val saved = InMemorySavedSpotsRepository(savedIds.mapIndexed { i, id -> SavedEntry(id, 1_000L - i) })
        return OfflineSavedOnlySpots(all, saved, FakeNetwork(status))
    }

    private fun ids(repo: OfflineSavedOnlySpots) = runBlocking { repo.observeSpots().first().map { it.id }.toSet() }

    @Test fun onlineListsEverySpot() {
        assertEquals(SeedFoodSpots.map { it.id }.toSet(), ids(listed(NetworkStatus.Online, listOf("pizza-house"))))
    }

    @Test fun offlineListsOnlySavedSpots() {
        assertEquals(setOf("pizza-house", "cafe-dulce"), ids(listed(NetworkStatus.Offline, listOf("pizza-house", "cafe-dulce"))))
    }

    @Test fun offlineSearchStaysWithinSavedSpots() = runBlocking {
        val repo = listed(NetworkStatus.Offline, listOf("pizza-house"))
        assertEquals(listOf("pizza-house"), repo.search("pizza", "Pizza").map { it.id }) // not Slice & More or Rico's
    }

    @Test fun offlineWithNothingSavedHasNoSpots() = runBlocking {
        val repo = listed(NetworkStatus.Offline, emptyList())
        assertTrue(repo.observeSpots().first().isEmpty())
        assertFalse(repo.syncState.first().hasSpots) // the offline screen, not an empty list
    }

    @Test fun anOpenSpotStillLoadsOffline() = runBlocking {
        assertNotNull(listed(NetworkStatus.Offline, emptyList()).getSpot("ihaw-ihaw"))
    }
}
