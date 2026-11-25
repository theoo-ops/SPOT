package com.example.spot.data.profile

import com.example.spot.data.auth.AuthState
import com.example.spot.data.auth.await
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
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

/** Field names of users/{uid}. The Firestore rules check exactly these. */
object Users {
    const val Collection = "users"
    const val DisplayName = "displayName"
    const val CreatedAt = "createdAt"
    const val Saved = "saved"   // subcollection users/{uid}/saved/{spotId}
    const val SavedAt = "savedAt"
}

/** users/{uid}: one profile document per account, readable and writable only by its owner. */
class UserDocuments(private val firestore: FirebaseFirestore, private val log: (String) -> Unit) {

    fun document(uid: String) = firestore.collection(Users.Collection).document(uid)

    /**
     * Creates users/{uid} with [displayName] if it doesn't exist yet, and does nothing if it does, so it
     * is safe to call on every sign-in: an existing name is never overwritten. A transaction makes
     * "check, then create" one step. Transactions need the server; offline (or after 10 s) this gives up
     * and returns false, and the next sign-in or app start tries again.
     */
    suspend fun ensureUserDoc(uid: String, displayName: String): Boolean {
        val ref = document(uid)
        val created = withTimeoutOrNull(EnsureTimeoutMs) {
            runCatching {
                firestore.runTransaction { tx ->
                    if (!tx.get(ref).exists()) {
                        tx.set(ref, mapOf(Users.DisplayName to ProfileName.forStorage(displayName), Users.CreatedAt to FieldValue.serverTimestamp()))
                    }
                    null
                }.await()
            }.onFailure { log("ensureUserDoc failed: ${it.javaClass.simpleName}") }.isSuccess
        }
        if (created == null) log("ensureUserDoc timed out")
        return created == true
    }

    /** The saved name, normalised; null while the document doesn't exist (yet). */
    fun observeDisplayName(uid: String): Flow<String?> = callbackFlow {
        val registration = document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                // PERMISSION_DENIED right after signing out (the listener outlives the account for a moment).
                log("Listening to the profile failed: ${error.code}")
                return@addSnapshotListener
            }
            trySend(snapshot?.getString(Users.DisplayName)?.let(ProfileName::normalize))
        }
        awaitClose { registration.remove() }
    }.distinctUntilChanged()

    /** Fire-and-forget: Firestore applies it locally at once and sends it when online. */
    fun setDisplayName(uid: String, name: String) {
        document(uid).update(Users.DisplayName, ProfileName.forStorage(name))
            .addOnFailureListener { log("Saving the name failed: ${it.javaClass.simpleName}") }
    }

    /**
     * Deletes users/{uid}/saved/... and users/{uid}, waiting for the server each time (only called online,
     * from Delete account). Throws if anything fails or takes over 20 s, so the account is kept and the
     * user can try again.
     */
    suspend fun deleteUserData(uid: String) {
        // withTimeoutOrNull, not withTimeout: a timeout must be an ordinary failure, not a cancellation.
        withTimeoutOrNull(DeleteTimeoutMs) {
            val saved = document(uid).collection(Users.Saved).get(Source.SERVER).await()
            saved.documents.chunked(MaxBatch).forEach { chunk ->
                firestore.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
            }
            document(uid).delete().await()
            Unit // delete() gives a null result; Unit tells success apart from the timeout's null
        } ?: throw IllegalStateException("Deleting the profile timed out")
    }

    private companion object {
        const val EnsureTimeoutMs = 10_000L
        const val DeleteTimeoutMs = 20_000L
        const val MaxBatch = 400 // Firestore allows 500 writes per batch
    }
}

/** The signed-in user's name from users/{uid}. Signed out, or before the document exists: "Guest". */
@OptIn(ExperimentalCoroutinesApi::class)
class FirestoreProfileRepository(
    private val authState: StateFlow<AuthState>,
    private val users: UserDocuments,
) : ProfileRepository {

    override val displayName: Flow<String> = authState.flatMapLatest { state ->
        when (state) {
            is AuthState.SignedIn -> users.observeDisplayName(state.uid)
            AuthState.SignedOut, is AuthState.Unverified -> flowOf(null) // unverified: the rules refuse it anyway
        }
    }.map { it ?: ProfileName.Guest }.distinctUntilChanged()

    override suspend fun setDisplayName(name: String) {
        val uid = (authState.value as? AuthState.SignedIn)?.uid ?: return
        users.setDisplayName(uid, name)
    }
}
