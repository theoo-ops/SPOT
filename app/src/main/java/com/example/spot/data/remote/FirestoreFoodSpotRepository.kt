package com.example.spot.data.remote

import android.util.Log
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.SearchMatching
import com.example.spot.data.SpotLoadError
import com.example.spot.data.SpotSync
import com.example.spot.data.SpotSyncState
import com.example.spot.data.model.FoodSpot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Spots from Cloud Firestore. ONE snapshot listener serves every screen: it runs while anything
 * observes (plus 5 s, so tab switches don't restart it) and the result is shared. The collection
 * is small, so category filtering and search happen on the device from that one list instead of
 * extra queries, which keeps reads (the free quota) low.
 *
 * Offline: Firestore keeps a copy on the phone (see [createFirestore]); the listener then delivers
 * the cached list with fromCache = true, and the server's version as soon as it is reachable again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirestoreFoodSpotRepository(
    firestore: FirebaseFirestore,
    scope: CoroutineScope,
    private val log: (String) -> Unit = { Log.w(Tag, it) },
) : FoodSpotRepository {

    // isActive is filtered here too, so hidden spots are never downloaded (or counted as reads).
    private val query = firestore.collection(Establishments.Collection).whereEqualTo(Establishments.IsActive, true)
    private val attempts = MutableStateFlow(0)
    private val reportedProblems = mutableSetOf<String>()

    private data class State(val spots: List<FoodSpot>? = null, val sync: SpotSync = SpotSync.Loading)

    private sealed interface Event {
        data object Started : Event
        data class Snapshot(val spots: List<FoodSpot>, val fromCache: Boolean) : Event
        data class Error(val error: SpotLoadError) : Event
    }

    private val state: StateFlow<State> = attempts
        .flatMapLatest { listen() }   // "Try again" replaces the listener
        .scan(State()) { state, event ->
            when (event) {
                Event.Started -> state.copy(sync = SpotSync.Loading)                 // keep the last list
                // An empty list from the phone's cache before anything ever loaded means "nothing
                // cached yet", not "no spots": keep the list unknown so screens stay in their
                // loading state and the "Try again" state can explain instead.
                is Event.Snapshot -> if (event.fromCache && event.spots.isEmpty() && state.spots == null) {
                    state.copy(sync = SpotSync.Ready(fromCache = true))
                } else {
                    State(event.spots, SpotSync.Ready(event.fromCache))
                }
                is Event.Error -> state.copy(sync = SpotSync.Failed(event.error))     // keep the last list
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), State())

    private fun listen(): Flow<Event> = callbackFlow {
        trySend(Event.Started)
        // MetadataChanges.INCLUDE: also called when only fromCache flips (back online, same data).
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                log("Listening to ${Establishments.Collection} failed: ${error.code}")
                trySend(Event.Error(error.toLoadError())) // Firestore stops this listener; "Try again" starts a new one
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            val spots = snapshot.documents.mapNotNull { document ->
                when (val parsed = EstablishmentMapper.parse(document.id, document.data)) {
                    is EstablishmentParse.Valid -> parsed.spot
                    EstablishmentParse.Inactive -> null
                    is EstablishmentParse.Invalid -> null.also { report(document.id, parsed.reason) }
                }
            }
            trySend(Event.Snapshot(spots, fromCache = snapshot.metadata.isFromCache))
        }
        awaitClose { registration.remove() }
    }

    /** Each bad document is logged once per process, not on every snapshot. */
    private fun report(id: String, reason: String) {
        if (reportedProblems.add("$id: $reason")) log("Skipped ${Establishments.Collection}/$id: $reason")
    }

    override fun observeSpots(): Flow<List<FoodSpot>> = state.mapNotNull { it.spots }.distinctUntilChanged()

    override val syncState: Flow<SpotSyncState> =
        state.map { SpotSyncState(it.sync, hasSpots = !it.spots.isNullOrEmpty()) }.distinctUntilChanged()

    override suspend fun getSpot(id: String): FoodSpot? = loadedSpots().firstOrNull { it.id == id }

    override suspend fun search(query: String, category: String?): List<FoodSpot> =
        loadedSpots().filter { (category == null || category in it.categories) && SearchMatching.matches(it, query) }

    override fun refresh() = attempts.update { it + 1 }

    /** Waits for the first result (from the server or the phone's copy). */
    private suspend fun loadedSpots(): List<FoodSpot> = state.mapNotNull { it.spots }.first()

    private companion object {
        const val Tag = "FirestoreSpots"
    }
}

internal fun FirebaseFirestoreException.toLoadError(): SpotLoadError = when (code) {
    FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.UNAUTHENTICATED -> SpotLoadError.PermissionDenied
    FirebaseFirestoreException.Code.UNAVAILABLE -> SpotLoadError.Unavailable
    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> SpotLoadError.Timeout
    else -> SpotLoadError.Unknown
}
