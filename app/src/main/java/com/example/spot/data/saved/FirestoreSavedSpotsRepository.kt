package com.example.spot.data.saved

import com.example.spot.data.auth.AuthState
import com.example.spot.data.profile.Users
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Saved spots per account, in users/{uid}/saved/{spotId} = { savedAt }. They follow the account to any
 * phone and work offline (Firestore's cache; writes are queued and sent later).
 *
 * No leaks between accounts: every read goes through the CURRENT uid's path, so after switching
 * accounts nothing from the previous one can show, even from the phone's cache. There is no shared
 * in-memory copy: each screen's flow starts its own listener (Firestore merges identical ones).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirestoreSavedSpotsRepository(
    private val firestore: FirebaseFirestore,
    private val authState: StateFlow<AuthState>,
    legacy: DataStoreSavedSpotsRepository?,
    scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) : SavedSpotsRepository {

    init {
        // Spots saved before Step 10 lived only on this phone: move them into the first account that
        // signs in here, once, then delete the local copy so no other account receives them.
        if (legacy != null) {
            scope.launch {
                val uid = authState.filterIsInstance<AuthState.SignedIn>().first().uid
                importLegacy(uid, legacy)
            }
        }
    }

    override val saved: Flow<List<SavedEntry>> = authState.flatMapLatest { state ->
        when (state) {
            is AuthState.SignedIn -> listen(state.uid)
            AuthState.SignedOut, is AuthState.Unverified -> flowOf(emptyList())
        }
    }.distinctUntilChanged()

    private fun listen(uid: String): Flow<List<SavedEntry>> = callbackFlow {
        val registration = collection(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                log("Listening to saved spots failed: ${error.code}") // e.g. right after signing out
                return@addSnapshotListener
            }
            val entries = snapshot?.documents.orEmpty().mapNotNull { doc ->
                doc.getLong(Users.SavedAt)?.let { SavedEntry(doc.id, it) } // skips malformed documents
            }
            trySend(entries.newestFirst())
        }
        awaitClose { registration.remove() }
    }

    override suspend fun save(spotId: String) {
        if (!isSavedNow(spotId)) write(spotId, now())
    }

    override suspend fun remove(spotId: String) {
        val uid = currentUid() ?: return
        collection(uid).document(spotId).delete().addOnFailureListener { log("Removing a saved spot failed: ${it.javaClass.simpleName}") }
    }

    override suspend fun restore(spotId: String, savedAt: Long) = write(spotId, savedAt)

    override suspend fun isSavedNow(spotId: String): Boolean = saved.first().any { it.spotId == spotId }

    /** Fire-and-forget: the list updates at once from the local write; the server gets it when online. */
    private fun write(spotId: String, savedAt: Long) {
        val uid = currentUid() ?: return
        collection(uid).document(spotId).set(mapOf(Users.SavedAt to savedAt))
            .addOnFailureListener { log("Saving a spot failed: ${it.javaClass.simpleName}") }
    }

    private suspend fun importLegacy(uid: String, legacy: DataStoreSavedSpotsRepository) {
        val entries = legacy.saved.first()
        if (entries.isEmpty()) return
        val batch = firestore.batch()
        entries.forEach { batch.set(collection(uid).document(it.spotId), mapOf(Users.SavedAt to it.savedAt)) }
        batch.commit().addOnFailureListener { log("Moving saved spots to the account failed: ${it.javaClass.simpleName}") }
        legacy.clear() // the batch is already in Firestore's on-phone queue, which survives restarts
        log("Moved ${entries.size} saved spots from this phone to the account")
    }

    private fun currentUid() = (authState.value as? AuthState.SignedIn)?.uid

    private fun collection(uid: String) = firestore.collection(Users.Collection).document(uid).collection(Users.Saved)
}
