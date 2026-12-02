package com.example.spot.data.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.spot.R
import com.example.spot.ui.auth.AuthMessage
import com.example.spot.ui.auth.message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Step 11 item 7: every way the Google sheet can end, and what the screen shows for it. */
class GoogleSignInMappingTest {
    @Test fun credentialManagerErrors() {
        assertEquals(GoogleTokenResult.Cancelled, mapCredentialError(GetCredentialCancellationException()))
        assertEquals(GoogleTokenResult.NoAccount, mapCredentialError(NoCredentialException()))
        assertEquals(GoogleTokenResult.Interrupted, mapCredentialError(GetCredentialInterruptedException()))
        assertEquals(GoogleTokenResult.PlayServicesUnavailable, mapCredentialError(GetCredentialProviderConfigurationException()))
        assertEquals(GoogleTokenResult.PlayServicesUnavailable, mapCredentialError(GetCredentialUnsupportedException()))
        assertEquals(GoogleTokenResult.Failed, mapCredentialError(GetCredentialUnknownException()))
    }

    @Test fun dismissingTheSheetShowsNothing() {
        assertNull(GoogleSignInResult.Cancelled.message())
        assertNull(GoogleSignInResult.Success(isNewUser = true).message())
    }

    @Test fun plainMessages() {
        assertEquals(AuthMessage(R.string.auth_msg_google_no_account), GoogleSignInResult.NoGoogleAccount.message())
        assertEquals(AuthMessage(R.string.auth_msg_offline), GoogleSignInResult.Offline.message())
        assertEquals(AuthMessage(R.string.auth_msg_google_collision), GoogleSignInResult.EmailCollision.message())
        assertEquals(AuthMessage(R.string.auth_msg_google_play_services), GoogleSignInResult.PlayServicesUnavailable.message())
    }

    @Test fun interruptedAndUnknownOfferTryAgain() {
        assertEquals(true, GoogleSignInResult.Interrupted.message()?.retryGoogle)
        assertEquals(true, GoogleSignInResult.Failed.message()?.retryGoogle)
    }

    @Test fun tokenNeverAppearsInToString() {
        val token = GoogleTokenResult.Token("eyJsecret", "Marylein", "marylein@gmail.com")
        assertEquals("Token(…)", token.toString())
    }
}
