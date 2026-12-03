package com.example.spot.data.places

import com.example.spot.data.auth.AuthState
import com.example.spot.data.auth.await
import com.example.spot.data.remote.Establishments
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Writes to establishments/{id} and establishments/{id}/ratings/{uid}. firebase/firestore.rules decides
 * who may do what; this class only turns its answers into [PlaceWriteResult]s.
 *
 * Adding, editing and removing work offline: Firestore saves the write on the phone, every screen shows
 * it at once, and it uploads later. So a write waits for the server only briefly (to catch a refusal);
 * after that it counts as saved and pending. Ratings need the internet (see [rate]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirestorePlaceRepository(
    private val firestore: FirebaseFirestore,
    private val authState: StateFlow<AuthState>,
    private val network: NetworkMonitor,
    private val log: (String) -> Unit,
) : PlaceRepository {

    private val places get() = firestore.collection(Establishments.Collection)

    override val currentUid: Flow<String?> = authState.map { (it as? AuthState.SignedIn)?.uid }.distinctUntilChanged()

    private fun uid(): String? = (authState.value as? AuthState.SignedIn)?.uid

    override suspend fun add(draft: PlaceDraft, stars: Int?): PlaceWriteResult {
        val uid = uid() ?: return PlaceWriteResult.NotAllowed
        if (PlaceRules.problems(draft).isNotEmpty() || (stars != null && stars !in 1..5)) return PlaceWriteResult.Invalid
        val doc = places.document() // a random id, made on the phone: works offline
        val batch = firestore.batch()
        batch.set(
            doc,
            fields(PlaceRules.clean(draft)) + mapOf(
                Establishments.IsActive to true,
                Establishments.CreatedBy to uid,
                Establishments.CreatedAt to FieldValue.serverTimestamp(),
                Establishments.RatingSum to (stars ?: 0).toLong(),
                Establishments.RatingCount to if (stars != null) 1L else 0L,
            ),
        )
        // The first rating goes in the same batch, so the average and the rating can't disagree.
        if (stars != null) batch.set(doc.collection(Establishments.Ratings).document(uid), rating(stars))
        return commit("add", doc.id, batch.commit())
    }

    override suspend fun update(id: String, draft: PlaceDraft): PlaceWriteResult {
        if (uid() == null) return PlaceWriteResult.NotAllowed
        if (PlaceRules.problems(draft).isNotEmpty()) return PlaceWriteResult.Invalid
        return commit("edit", id, places.document(id).update(fields(PlaceRules.clean(draft))))
    }

    override suspend fun remove(id: String): PlaceWriteResult {
        if (uid() == null) return PlaceWriteResult.NotAllowed
        val hide = mapOf(Establishments.IsActive to false, Establishments.UpdatedAt to FieldValue.serverTimestamp())
        return commit("remove", id, places.document(id).update(hide))
    }

    override fun myRating(spotId: String): Flow<Int?> = currentUid.flatMapLatest { uid ->
        if (uid == null) flowOf<Int?>(null)
        else callbackFlow<Int?> {
            val ref = places.document(spotId).collection(Establishments.Ratings).document(uid)
            val registration = ref.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    log("Reading your rating failed: ${error.code}")
                    return@addSnapshotListener // keep the last value
                }
                trySend(snapshot?.getLong(Establishments.Stars)?.toInt()?.takeIf { it in 1..5 })
            }
            awaitClose { registration.remove() }
        }
    }.distinctUntilChanged()

    /**
     * One transaction reads the place and the user's old rating, then writes the new rating and the new
     * sum and count. Transactions need the server, so offline it fails fast instead of queueing.
     */
    override suspend fun rate(spotId: String, stars: Int): RateResult {
        val uid = uid() ?: return RateResult.NotAllowed
        if (stars !in 1..5) return RateResult.Failed
        if (network.status.value == NetworkStatus.Offline) return RateResult.Offline
        val placeRef = places.document(spotId)
        val ratingRef = placeRef.collection(Establishments.Ratings).document(uid)
        val outcome = withTimeoutOrNull(RateTimeoutMs) {
            runCatching {
                firestore.runTransaction<Unit?> { tx ->
                    val place = tx.get(placeRef)
                    if (!place.exists() || place.getBoolean(Establishments.IsActive) != true) {
                        throw FirebaseFirestoreException("The place is gone", Code.NOT_FOUND)
                    }
                    val old = tx.get(ratingRef).getLong(Establishments.Stars)
                    if (old == stars.toLong()) return@runTransaction null // same stars: nothing to change
                    val sum = (place.getLong(Establishments.RatingSum) ?: 0L) + stars - (old ?: 0L)
                    val count = (place.getLong(Establishments.RatingCount) ?: 0L) + if (old == null) 1L else 0L
                    tx.set(ratingRef, rating(stars))
                    tx.update(placeRef, mapOf(Establishments.RatingSum to sum, Establishments.RatingCount to count))
                    null
                }.await()
            }
        } ?: return RateResult.Offline
        val error = outcome.exceptionOrNull() ?: return RateResult.Saved
        val code = (error as? FirebaseFirestoreException)?.code
        log("Rating failed: ${code ?: error::class.simpleName}")
        return when (code) {
            Code.NOT_FOUND -> RateResult.Gone
            Code.PERMISSION_DENIED, Code.UNAUTHENTICATED -> RateResult.NotAllowed
            Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> RateResult.Offline
            else -> RateResult.Failed
        }
    }

    /** The editable fields, plus the server's time of this edit. */
    private fun fields(d: PlaceDraft): Map<String, Any> = mapOf(
        Establishments.Name to d.name,
        Establishments.Category to d.categories.firstOrNull().orEmpty(),
        Establishments.Categories to d.categories,
        Establishments.Latitude to d.latitude,
        Establishments.Longitude to d.longitude,
        Establishments.Address to d.address,
        Establishments.Hours to d.hours,
        Establishments.UpdatedAt to FieldValue.serverTimestamp(),
    )

    private fun rating(stars: Int) = mapOf(
        Establishments.Stars to stars.toLong(),
        Establishments.UpdatedAt to FieldValue.serverTimestamp(),
    )

    /** Waits a few seconds for the server's answer; offline, or slower than that, the write is pending. */
    private suspend fun commit(action: String, id: String, task: Task<Void>): PlaceWriteResult {
        if (network.status.value == NetworkStatus.Offline) {
            task.addOnFailureListener { log("Pending $action was refused: ${(it as? FirebaseFirestoreException)?.code}") }
            return PlaceWriteResult.Saved(id, pending = true)
        }
        val outcome = withTimeoutOrNull(ServerWaitMs) { runCatching { task.await() } }
        if (outcome == null) {
            task.addOnFailureListener { log("Pending $action was refused: ${(it as? FirebaseFirestoreException)?.code}") }
            return PlaceWriteResult.Saved(id, pending = true)
        }
        val error = outcome.exceptionOrNull() ?: return PlaceWriteResult.Saved(id, pending = false)
        val code = (error as? FirebaseFirestoreException)?.code
        log("Place $action failed: ${code ?: error::class.simpleName}")
        return when (code) {
            Code.PERMISSION_DENIED, Code.UNAUTHENTICATED -> PlaceWriteResult.NotAllowed
            Code.INVALID_ARGUMENT -> PlaceWriteResult.Invalid
            else -> PlaceWriteResult.Failed
        }
    }

    private companion object {
        const val ServerWaitMs = 6_000L
        const val RateTimeoutMs = 10_000L
    }
}
