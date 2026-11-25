package com.example.spot.data.auth

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Waits for a Google Play services Task (Firebase Auth, Firestore transactions) without adding the
 * kotlinx-coroutines-play-services library. Throws the Task's own exception on failure.
 *
 * Don't await Firestore WRITES: offline they only finish when the server confirms them, which may be
 * hours later. Writes are fire-and-forget; Firestore queues them on the phone.
 */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            error != null -> cont.resumeWithException(error)
            task.isCanceled -> cont.cancel()
            else -> cont.resume(task.result)
        }
    }
}
