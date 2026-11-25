package com.example.spot.data.auth

import com.example.spot.R
import com.example.spot.ui.auth.AuthMessage
import com.example.spot.ui.auth.message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Who gets the app and who gets "Check your email". */
class AccountStateTest {
    @Test fun unverifiedPasswordAccountMustVerify() {
        assertEquals(AuthState.Unverified("u1", "m@gmail.com"), accountState("u1", "m@gmail.com", emailVerified = false, hasPassword = true))
    }

    @Test fun verifiedPasswordAccountGetsTheApp() {
        assertEquals(AuthState.SignedIn("u1"), accountState("u1", "m@gmail.com", emailVerified = true, hasPassword = true))
    }

    @Test fun googleOnlyAccountGetsTheApp() {
        // Google accounts come verified; even a stray false must not lock out an account without a password.
        assertEquals(AuthState.SignedIn("u1"), accountState("u1", "m@gmail.com", emailVerified = false, hasPassword = false))
    }

    @Test fun missingEmailDoesNotCrash() {
        assertEquals(AuthState.Unverified("u1", ""), accountState("u1", null, emailVerified = false, hasPassword = true))
    }

    @Test fun verificationMessages() {
        assertNull(VerificationResult.Verified.message())
        assertEquals(AuthMessage(R.string.verify_msg_not_yet), VerificationResult.NotYet.message())
        assertEquals(AuthMessage(R.string.verify_msg_sent, isError = false), VerificationResult.EmailSent.message())
        assertEquals(AuthMessage(R.string.auth_msg_offline), VerificationResult.Offline.message())
        assertEquals(AuthMessage(R.string.auth_msg_too_many), VerificationResult.TooManyRequests.message())
    }
}
