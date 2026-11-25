package com.example.spot.data.remote

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings

/**
 * Local Firestore and Auth emulators for development (see firebase/README.md). Off by default; never ship
 * it on. Run `adb reverse tcp:8080 tcp:8080` and `adb reverse tcp:9099 tcp:9099` first: they forward
 * those ports on the phone (Android emulator or USB phone) to your computer, so 127.0.0.1 reaches them.
 */
object FirestoreEmulator {
    const val Enabled = false
    const val Host = "127.0.0.1"
    const val Port = 8080
    const val AuthPort = 9099
}

/**
 * The app's one Firestore instance. Settings must be applied before the first read.
 *
 * Offline cache: on Android, Firestore keeps a persistent cache on the phone by default. It is set
 * explicitly here so the choice is visible: listeners get the cached list when offline, and the
 * cache survives app restarts (cold start in airplane mode shows the last list).
 */
fun createFirestore(): FirebaseFirestore = Firebase.firestore.apply {
    firestoreSettings = firestoreSettings {
        setLocalCacheSettings(persistentCacheSettings { }) // default size (100 MB); the spot list is tiny
    }
    // After the settings: assigning settings resets the host, which would undo useEmulator().
    if (FirestoreEmulator.Enabled) useEmulator(FirestoreEmulator.Host, FirestoreEmulator.Port)
}

/** The app's one FirebaseAuth instance; on the Auth emulator when [FirestoreEmulator.Enabled]. */
fun createAuth(): FirebaseAuth = Firebase.auth.apply {
    if (FirestoreEmulator.Enabled) useEmulator(FirestoreEmulator.Host, FirestoreEmulator.AuthPort)
}
