package com.example.spot.data.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 11 item 4: the first name of a Google (or recreated) account. break-ui names included. */
class AccountNameTest {
    @Test fun usesTheProfileNameTrimmed() {
        assertEquals("Marylein Orquinaza", ProfileName.fromAccount("  Marylein Orquinaza  ", "m@gmail.com"))
    }

    @Test fun cutsLongNamesTo30VisibleCharacters() {
        val name = ProfileName.fromAccount("Maria Clara Isabel Santos de los Reyes y Mercado", null)
        assertEquals("Maria Clara Isabel Santos de l", name)
        assertEquals(30, ProfileName.length(name))
    }

    @Test fun neverSplitsAnEmojiWhenCutting() {
        val name = ProfileName.fromAccount("Marylein Orquinaza dela Cruz 🍜🍜🍜", null)
        assertEquals("Marylein Orquinaza dela Cruz 🍜", name)
        val family = "👨‍👩‍👧"
        assertEquals(family.repeat(30), ProfileName.fromAccount(family.repeat(31), null))
    }

    @Test fun keepsRightToLeftNames() {
        assertEquals("مريم الأحمد", ProfileName.fromAccount("مريم الأحمد", "maryam@example.com"))
    }

    @Test fun collapsesLineBreaksAndSpaces() {
        assertEquals("Jo Cruz", ProfileName.fromAccount("Jo\n\n  Cruz\t", null))
    }

    @Test fun fallsBackToTheEmailBeforeTheAt() {
        assertEquals("marylein.o", ProfileName.fromAccount(null, "marylein.o@gmail.com"))
        assertEquals("marylein.o", ProfileName.fromAccount("   ", "marylein.o@gmail.com"))
        assertEquals("abcdefghijklmnopqrstuvwxyz0123", ProfileName.fromAccount(null, "abcdefghijklmnopqrstuvwxyz0123456789@x.com"))
    }

    @Test fun fallsBackToGuest() {
        assertEquals("Guest", ProfileName.fromAccount(null, null))
        assertEquals("Guest", ProfileName.fromAccount("", "@gmail.com"))
        assertEquals("Guest", ProfileName.fromAccount(" \n ", "   @x.com"))
    }

    @Test fun storageFitsTheRulesLimit() {
        // The Firestore rules count UTF-16 units: an emoji is 2, a family emoji 8 (measured on the emulator).
        val debug = ProfileName.forStorage("Marylein Orquinaza dela Cruz 🍜") // 31 units: over a 30-unit rule
        assertEquals("Marylein Orquinaza dela Cruz 🍜", debug)
        val families = ProfileName.forStorage("👨‍👩‍👧".repeat(30)) // 240 units
        assertTrue(families.length <= ProfileName.StorageMaxUnits)
        assertEquals(15, ProfileName.length(families))
        assertEquals("Guest", ProfileName.forStorage("   "))
    }
}
