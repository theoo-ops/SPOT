package com.example.spot.di

import android.content.Context
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.fake.DebugData
import com.example.spot.data.fake.FakeFoodSpotRepository
import com.example.spot.data.fake.SeedFoodSpots
import com.example.spot.data.profile.DataStoreProfileRepository
import com.example.spot.data.profile.InMemoryProfileRepository
import com.example.spot.data.profile.ProfileRepository
import com.example.spot.data.profile.profileDataStore
import com.example.spot.data.saved.DataStoreSavedSpotsRepository
import com.example.spot.data.saved.InMemorySavedSpotsRepository
import com.example.spot.data.saved.SavedSpotsRepository
import com.example.spot.data.saved.savedSpotsDataStore
import com.example.spot.data.remote.FirestoreFoodSpotRepository
import com.example.spot.data.remote.createFirestore
import com.example.spot.location.FusedUserLocationProvider
import com.example.spot.location.UserLocationProvider
import com.example.spot.network.ConnectivityNetworkMonitor
import com.example.spot.network.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-rolled dependency container, initialised once in SpotApplication. */
object AppGraph {
    private lateinit var appContext: Context

    /** Lives as long as the process; shared flows (like location) run in it. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Cloud Firestore; DebugData.Enabled swaps in the in-memory worst-case data instead. */
    val foodSpotRepository: FoodSpotRepository by lazy {
        if (DebugData.Enabled) FakeFoodSpotRepository(spots = DebugData.spotsOr(SeedFoodSpots))
        else FirestoreFoodSpotRepository(createFirestore(), appScope)
    }
    val networkMonitor: NetworkMonitor by lazy { ConnectivityNetworkMonitor(appContext, appScope) }
    val userLocationProvider: UserLocationProvider by lazy { FusedUserLocationProvider(appContext, appScope) }
    val profileRepository: ProfileRepository by lazy {
        if (DebugData.Enabled) InMemoryProfileRepository(DebugData.ProfileName)
        else DataStoreProfileRepository(appContext.profileDataStore)
    }
    val savedSpotsRepository: SavedSpotsRepository by lazy {
        if (DebugData.Enabled) InMemorySavedSpotsRepository(DebugData.savedEntries())
        else DataStoreSavedSpotsRepository(appContext.savedSpotsDataStore)
    }
}
