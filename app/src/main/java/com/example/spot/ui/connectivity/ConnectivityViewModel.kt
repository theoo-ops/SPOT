package com.example.spot.ui.connectivity

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.SpotLoadError
import com.example.spot.data.SpotSync
import com.example.spot.data.SpotSyncState
import com.example.spot.di.AppGraph
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** The thin strip above the content while a list is still shown. */
enum class BannerMessage { Offline, CantRefresh }

/** Replaces the content when there is no list at all. */
enum class BlockingReason { Offline, CantReach, TimedOut, NoAccess, Unknown, NoSpotsYet }

@Immutable
data class ConnectivityUiState(val banner: BannerMessage? = null, val blocking: BlockingReason? = null)

/**
 * The network hint plus where the data came from → what to show. Pure, so it is unit-tested.
 * While the first result is loading, nothing is shown (the screens have their own loading state).
 */
fun connectivityState(network: NetworkStatus, data: SpotSyncState): ConnectivityUiState {
    val offline = network == NetworkStatus.Offline
    val status = data.status
    if (data.hasSpots) {
        val banner = when {
            status is SpotSync.Failed -> BannerMessage.CantRefresh
            offline || status == SpotSync.Ready(fromCache = true) -> BannerMessage.Offline
            else -> null
        }
        return ConnectivityUiState(banner = banner)
    }
    val blocking = when (status) {
        SpotSync.Loading -> null
        is SpotSync.Ready -> when {
            !status.fromCache -> BlockingReason.NoSpotsYet      // the server says the list is empty
            offline -> BlockingReason.Offline                   // nothing on the phone yet, no network
            else -> BlockingReason.CantReach                    // a network, but Firestore can't reach the server
        }
        is SpotSync.Failed -> if (offline) BlockingReason.Offline else when (status.error) {
            SpotLoadError.PermissionDenied -> BlockingReason.NoAccess
            SpotLoadError.Unavailable -> BlockingReason.CantReach
            SpotLoadError.Timeout -> BlockingReason.TimedOut
            SpotLoadError.Unknown -> BlockingReason.Unknown
        }
    }
    return ConnectivityUiState(blocking = blocking)
}

class ConnectivityViewModel(
    network: NetworkMonitor,
    private val spots: FoodSpotRepository,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ConnectivityUiState> = combine(network.status, spots.syncState) { net, data -> net to data }
        .mapLatest { (net, data) ->
            // With a network, Firestore shows its cached copy first and the server's a moment later.
            // Wait before calling that "offline", so a normal start doesn't flash the banner.
            if (net == NetworkStatus.Online && data.status == SpotSync.Ready(fromCache = true)) delay(CacheGraceMs)
            connectivityState(net, data)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConnectivityUiState())

    fun retry() = spots.refresh()

    companion object {
        const val CacheGraceMs = 3_000L

        val Factory = viewModelFactory {
            initializer { ConnectivityViewModel(AppGraph.networkMonitor, AppGraph.listedSpotRepository) }
        }
    }
}
