package com.example.spot.ui.auth

import com.example.spot.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthValidationTest {
    @Test fun email() {
        assertEquals(R.string.auth_error_email_empty, AuthValidation.email("  "))
        assertEquals(R.string.auth_error_email_invalid, AuthValidation.email("marylein"))
        assertEquals(R.string.auth_error_email_invalid, AuthValidation.email("marylein@gmail"))
        assertEquals(R.string.auth_error_email_invalid, AuthValidation.email("mary lein@gmail.com"))
        assertNull(AuthValidation.email(" marylein.o+spot@gmail.com "))
    }

    @Test fun passwords() {
        assertEquals(R.string.auth_error_password_empty, AuthValidation.signInPassword(""))
        assertNull(AuthValidation.signInPassword("x")) // sign-in never judges length: old accounts may differ
        assertEquals(R.string.auth_error_password_short, AuthValidation.newPassword("12345"))
        assertNull(AuthValidation.newPassword("123456"))
    }

    @Test fun name() {
        assertEquals(R.string.auth_error_name_empty, AuthValidation.name(" \n"))
        assertNull(AuthValidation.name("🍜"))
    }
}
