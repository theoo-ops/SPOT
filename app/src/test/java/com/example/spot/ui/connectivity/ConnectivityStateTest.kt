package com.example.spot.ui.connectivity

import com.example.spot.data.SpotLoadError
import com.example.spot.data.SpotSync
import com.example.spot.data.SpotSyncState
import com.example.spot.network.NetworkStatus.Offline
import com.example.spot.network.NetworkStatus.Online
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectivityStateTest {
    private val live = SpotSync.Ready(fromCache = false)
    private val cached = SpotSync.Ready(fromCache = true)
    private fun data(status: SpotSync, hasSpots: Boolean) = SpotSyncState(status, hasSpots)
    private fun banner(b: BannerMessage) = ConnectivityUiState(banner = b)
    private fun blocking(b: BlockingReason) = ConnectivityUiState(blocking = b)
    private val nothing = ConnectivityUiState()

    @Test fun onlineAndLiveShowsNothing() = assertEquals(nothing, connectivityState(Online, data(live, true)))

    @Test fun loadingShowsNothing() {
        assertEquals(nothing, connectivityState(Online, data(SpotSync.Loading, false)))
        assertEquals(nothing, connectivityState(Offline, data(SpotSync.Loading, false))) // the cache answers in a moment
    }

    @Test fun offlineWithAListShowsTheBanner() {
        assertEquals(banner(BannerMessage.Offline), connectivityState(Offline, data(cached, true)))
        assertEquals(banner(BannerMessage.Offline), connectivityState(Offline, data(live, true))) // network hint first
        assertEquals(banner(BannerMessage.Offline), connectivityState(Online, data(cached, true))) // a network, no server
    }

    @Test fun failedWithAListKeepsTheListAndSaysSo() =
        assertEquals(banner(BannerMessage.CantRefresh), connectivityState(Online, data(SpotSync.Failed(SpotLoadError.Unavailable), true)))

    @Test fun coldStartOfflineWithNoCache() {
        assertEquals(blocking(BlockingReason.Offline), connectivityState(Offline, data(cached, false)))
        assertEquals(blocking(BlockingReason.CantReach), connectivityState(Online, data(cached, false)))
    }

    @Test fun emptyCollection() = assertEquals(blocking(BlockingReason.NoSpotsYet), connectivityState(Online, data(live, false)))

    @Test fun errorsBecomePlainReasons() {
        fun failed(e: SpotLoadError) = connectivityState(Online, data(SpotSync.Failed(e), false))
        assertEquals(blocking(BlockingReason.NoAccess), failed(SpotLoadError.PermissionDenied))
        assertEquals(blocking(BlockingReason.CantReach), failed(SpotLoadError.Unavailable))
        assertEquals(blocking(BlockingReason.TimedOut), failed(SpotLoadError.Timeout))
        assertEquals(blocking(BlockingReason.Unknown), failed(SpotLoadError.Unknown))
        // Offline explains any error better than the error itself.
        assertEquals(blocking(BlockingReason.Offline), connectivityState(Offline, data(SpotSync.Failed(SpotLoadError.Timeout), false)))
    }
}
