package com.example.spot.di

import android.content.Context
import android.util.Log
import com.example.spot.BuildConfig
import com.example.spot.R
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.auth.AuthRepository
import com.example.spot.data.auth.CredentialManagerGoogleIdTokenSource
import com.example.spot.data.auth.FirebaseAuthRepository
import com.example.spot.data.auth.InMemoryAuthRepository
import com.example.spot.data.directions.DirectionsRepository
import com.example.spot.data.directions.FakeDirectionsRepository
import com.example.spot.data.directions.OsrmRoutesRepository
import com.example.spot.data.fake.DebugData
import com.example.spot.data.fake.FakeFoodSpotRepository
import com.example.spot.data.fake.SeedFoodSpots
import com.example.spot.data.places.FirestorePlaceRepository
import com.example.spot.data.places.InMemoryPlaceRepository
import com.example.spot.data.places.PlaceRepository
import com.example.spot.data.pin.DataStorePinRepository
import com.example.spot.data.pin.InMemoryPinRepository
import com.example.spot.data.pin.PinRepository
import com.example.spot.data.pin.pinDataStore
import com.example.spot.data.profile.FirestoreProfileRepository
import com.example.spot.data.profile.InMemoryProfileRepository
import com.example.spot.data.profile.ProfileRepository
import com.example.spot.data.profile.UserDocuments
import com.example.spot.data.saved.DataStoreSavedSpotsRepository
import com.example.spot.data.saved.FirestoreSavedSpotsRepository
import com.example.spot.data.saved.InMemorySavedSpotsRepository
import com.example.spot.data.saved.OfflineSavedOnlySpots
import com.example.spot.data.saved.SavedSpotsRepository
import com.example.spot.data.saved.savedSpotsDataStore
import com.example.spot.data.remote.FirestoreFoodSpotRepository
import com.example.spot.data.remote.createAuth
import com.example.spot.data.remote.createFirestore
import com.example.spot.data.auth.AuthState
import com.example.spot.location.FusedUserLocationProvider
import com.example.spot.location.ReferencePoints
import com.example.spot.location.UserLocationProvider
import com.example.spot.network.ConnectivityNetworkMonitor
import com.example.spot.network.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Hand-rolled dependency container, initialised once in SpotApplication. */
object AppGraph {
    private lateinit var appContext: Context

    /** Lives as long as the process; shared flows (like location) run in it. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** One Firestore instance for spots, profiles and saved spots (its settings can only be set once). */
    private val firestore by lazy { createFirestore() }
    private val userDocuments by lazy { UserDocuments(firestore) { Log.w("SpotProfile", it) } }

    /** Firebase Authentication; DebugData.Enabled skips sign-in with an always-signed-in fake. */
    val authRepository: AuthRepository by lazy {
        if (DebugData.Enabled) InMemoryAuthRepository()
        else FirebaseAuthRepository(
            auth = createAuth(),
            users = userDocuments,
            network = networkMonitor,
            google = CredentialManagerGoogleIdTokenSource(appContext.getString(R.string.default_web_client_id)) { Log.w("SpotAuth", it) },
            appContext = appContext,
            scope = appScope,
            log = { Log.w("SpotAuth", it) },
        )
    }

    /** Cloud Firestore; DebugData.Enabled swaps in the in-memory worst-case data instead. */
    private val debugSpots by lazy { FakeFoodSpotRepository(spots = DebugData.spotsOr(SeedFoodSpots)) }
    val foodSpotRepository: FoodSpotRepository by lazy {
        if (DebugData.Enabled) debugSpots
        else FirestoreFoodSpotRepository(firestore, appScope)
    }

    /** What Home, Explore, Search and the offline banner list: only the saved spots while offline. */
    val listedSpotRepository: FoodSpotRepository by lazy {
        OfflineSavedOnlySpots(foodSpotRepository, savedSpotsRepository, networkMonitor)
    }

    /** Logging, editing and rating places (users add every place in the app). */
    val placeRepository: PlaceRepository by lazy {
        if (DebugData.Enabled) InMemoryPlaceRepository(debugSpots)
        else FirestorePlaceRepository(firestore, authRepository.authState, networkMonitor) { Log.w("SpotPlaces", it) }
    }
    val networkMonitor: NetworkMonitor by lazy { ConnectivityNetworkMonitor(appContext, appScope) }
    val userLocationProvider: UserLocationProvider by lazy { FusedUserLocationProvider(appContext, appScope) }

    /** Get Directions, inside SPOT: free OpenStreetMap routing (OSRM); DebugData draws a made-up route. */
    val directionsRepository: DirectionsRepository by lazy {
        if (DebugData.Enabled) FakeDirectionsRepository()
        else OsrmRoutesRepository(networkMonitor, userAgent = "SPOT-Android/${BuildConfig.VERSION_NAME}") { Log.w("SpotDirections", it) }
    }

    /** "My pin": on this phone only, for the signed-in account; cleared when that account signs out. */
    val pinRepository: PinRepository by lazy {
        if (DebugData.Enabled) InMemoryPinRepository()
        else DataStorePinRepository(appContext.pinDataStore, authRepository.authState).also { pins ->
            appScope.launch {
                authRepository.authState
                    .map { it is AuthState.SignedIn }
                    .distinctUntilChanged()
                    .drop(1) // only real changes, not the state at start
                    .filter { signedIn -> !signedIn }
                    .collect { pins.clear() } // sign-out and Delete account
            }
        }
    }

    /** Where every screen measures distances from: the pin if there is one, else a precise live fix. */
    val referencePoints: ReferencePoints by lazy { ReferencePoints(pinRepository, userLocationProvider, appScope) }

    /** The signed-in user's users/{uid} document. */
    val profileRepository: ProfileRepository by lazy {
        if (DebugData.Enabled) InMemoryProfileRepository(DebugData.ProfileName)
        else FirestoreProfileRepository(authRepository.authState, userDocuments)
    }

    /** Per account in users/{uid}/saved. Spots saved on this phone before Step 10 move into the first account. */
    val savedSpotsRepository: SavedSpotsRepository by lazy {
        if (DebugData.Enabled) InMemorySavedSpotsRepository(DebugData.savedEntries())
        else FirestoreSavedSpotsRepository(
            firestore = firestore,
            authState = authRepository.authState,
            legacy = DataStoreSavedSpotsRepository(appContext.savedSpotsDataStore),
            scope = appScope,
            log = { Log.w("SpotSaved", it) },
        )
    }
}
