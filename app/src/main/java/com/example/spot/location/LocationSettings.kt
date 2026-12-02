package com.example.spot.location

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

/**
 * Returns a function that asks to turn the phone's location on with Google Play services' own
 * "Turn on location" dialog (SettingsClient.checkLocationSettings → ResolvableApiException), so the user
 * never has to leave the app. [onEnabled]: location is on (already, or the user tapped Turn on).
 * [onUnavailable]: no dialog is possible (or the user said No): explain instead.
 */
@Composable
fun rememberTurnOnLocation(onEnabled: () -> Unit, onUnavailable: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val latestEnabled by rememberUpdatedState(onEnabled)
    val latestUnavailable by rememberUpdatedState(onUnavailable)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) latestEnabled() else latestUnavailable()
    }
    return {
        val request = LocationSettingsRequest.Builder()
            .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build())
            .setAlwaysShow(true)
            .build()
        LocationServices.getSettingsClient(context).checkLocationSettings(request)
            .addOnSuccessListener { latestEnabled() }
            .addOnFailureListener { e ->
                if (e is ResolvableApiException) {
                    launcher.launch(IntentSenderRequest.Builder(e.resolution).build())
                } else {
                    latestUnavailable()
                }
            }
    }
}
