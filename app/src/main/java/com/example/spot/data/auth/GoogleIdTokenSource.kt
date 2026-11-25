package com.example.spot.data.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/** What the Google sheet gave back. [email] and [displayName] are only used for the name fallback; never logged. */
sealed interface GoogleTokenResult {
    class Token(val idToken: String, val displayName: String?, val email: String?) : GoogleTokenResult {
        override fun toString() = "Token(…)" // keeps the token and email out of any accidental log
    }
    data object Cancelled : GoogleTokenResult
    data object NoAccount : GoogleTokenResult
    data object PlayServicesUnavailable : GoogleTokenResult
    data object Interrupted : GoogleTokenResult
    data object Failed : GoogleTokenResult
}

/** Gets a Google ID token from the user. Separate from Firebase so the error mapping can be unit tested. */
fun interface GoogleIdTokenSource {
    suspend fun getIdToken(activityContext: Context): GoogleTokenResult
}

/**
 * Credential Manager's "Sign in with Google" BUTTON flow (GetSignInWithGoogleOption): always shows the
 * account chooser, lets the user add an account when there is none, and never signs in silently.
 * (GetGoogleIdOption is the bottom-sheet flow meant for automatic prompts at launch, which SPOT doesn't do.)
 *
 * [serverClientId] is the WEB client ID (R.string.default_web_client_id, generated from google-services.json),
 * not the Android one: Firebase verifies the token was issued for it.
 */
class CredentialManagerGoogleIdTokenSource(
    private val serverClientId: String,
    private val log: (String) -> Unit,
) : GoogleIdTokenSource {

    override suspend fun getIdToken(activityContext: Context): GoogleTokenResult {
        val availability = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activityContext)
        if (availability != ConnectionResult.SUCCESS) {
            log("Google Play services unavailable (code $availability)")
            return GoogleTokenResult.PlayServicesUnavailable
        }

        val option = GetSignInWithGoogleOption.Builder(serverClientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activityContext).getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleTokenResult.Token(google.idToken, google.displayName, google.id)
            } else {
                log("Unexpected credential type")
                GoogleTokenResult.Failed
            }
        } catch (e: GetCredentialException) {
            mapCredentialError(e).also { if (it != GoogleTokenResult.Cancelled) log("Google sheet failed: ${e.javaClass.simpleName}") }
        } catch (_: GoogleIdTokenParsingException) {
            log("Google ID token could not be parsed")
            GoogleTokenResult.Failed
        }
    }
}

/** Credential Manager exception -> result. Class names only: their messages can contain account details. */
internal fun mapCredentialError(e: GetCredentialException): GoogleTokenResult = when (e) {
    is GetCredentialCancellationException -> GoogleTokenResult.Cancelled
    is NoCredentialException -> GoogleTokenResult.NoAccount
    is GetCredentialInterruptedException -> GoogleTokenResult.Interrupted
    // No credential provider on the phone: Play services missing, disabled or too old.
    is GetCredentialProviderConfigurationException, is GetCredentialUnsupportedException -> GoogleTokenResult.PlayServicesUnavailable
    else -> GoogleTokenResult.Failed
}
