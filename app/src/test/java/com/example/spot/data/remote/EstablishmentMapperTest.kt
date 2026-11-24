package com.example.spot.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** break-ui for documents typed by hand in the Firebase console: every bad one is skipped, none crash. */
class EstablishmentMapperTest {

    private val good: Map<String, Any?> = mapOf(
        "name" to "Mang Juan's Carinderia",
        "category" to "Filipino",
        "rating" to 4.6,
        "reviewCount" to 120L, // Firestore returns whole numbers as Long
        "latitude" to 13.78581,
        "longitude" to 121.074, // a Double
        "address" to "Golden Country Homes, BatStateU Alangilan",
        "hours" to "8:00 AM – 9:00 PM",
        "photoUrl" to "https://firebasestorage.googleapis.com/v0/b/x/o/a.webp?alt=media",
        "isActive" to true,
    )

    private fun parse(data: Map<String, Any?>?) = EstablishmentMapper.parse("doc-1", data)
    private fun valid(data: Map<String, Any?>) = (parse(data) as EstablishmentParse.Valid).spot
    private fun reason(data: Map<String, Any?>?) = (parse(data) as EstablishmentParse.Invalid).reason

    @Test fun fullDocument() {
        val spot = valid(good)
        assertEquals("doc-1", spot.id)
        assertEquals("Mang Juan's Carinderia", spot.name)
        assertEquals(4.6, spot.rating!!, 0.0)
        assertEquals(120, spot.reviewCount)
        assertEquals(121.074, spot.longitude, 0.0)
        assertTrue(spot.photoUrl!!.startsWith("https://"))
    }

    @Test fun wholeNumbersAndLongsAreNumbers() {
        val spot = valid(good + mapOf("rating" to 5L, "latitude" to 14L, "longitude" to 121L, "reviewCount" to 3.0))
        assertEquals(5.0, spot.rating!!, 0.0)
        assertEquals(3, spot.reviewCount)
    }

    @Test fun optionalFieldsMayBeMissing() {
        val spot = valid(good - setOf("rating", "reviewCount", "address", "hours", "photoUrl"))
        assertNull(spot.rating) // shown as "New"
        assertNull(spot.reviewCount)
        assertEquals("", spot.address)
        assertEquals("", spot.hours)
        assertNull(spot.photoUrl) // placeholder
    }

    @Test fun textIsTrimmedAndBlankOptionalTextIsMissing() {
        val spot = valid(good + mapOf("name" to "  Jo's  ", "hours" to "   ", "photoUrl" to ""))
        assertEquals("Jo's", spot.name)
        assertEquals("", spot.hours)
        assertNull(spot.photoUrl)
    }

    @Test fun sixtyCharacterNameIsKeptWhole() {
        val name = "Kusina ni Aling Rosario at Kakanin sa Kanto — Golden Country"
        assertEquals(60, name.length)
        assertEquals(name, valid(good + ("name" to name)).name)
    }

    @Test fun inactiveIsHiddenNotAnError() {
        assertEquals(EstablishmentParse.Inactive, parse(good + ("isActive" to false)))
    }

    @Test fun missingRequiredFields() {
        assertEquals("name is missing", reason(good - "name"))
        assertEquals("isActive is missing", reason(good - "isActive"))
        assertEquals("name is empty", reason(good + ("name" to "  ")))
        assertEquals("latitude is missing; longitude is missing", reason(good - setOf("latitude", "longitude")))
    }

    @Test fun wrongTypes() {
        assertEquals("rating should be a number, not text", reason(good + ("rating" to "4.5")))
        assertEquals("latitude should be a number, not text", reason(good + ("latitude" to "13.78")))
        assertEquals("isActive should be true or false, not text", reason(good + ("isActive" to "true")))
        assertEquals("name should be text, not a number", reason(good + ("name" to 42L)))
        assertEquals("category should be text, not an array", reason(good + ("category" to listOf("Filipino"))))
        assertEquals("hours should be text, not a map", reason(good + ("hours" to mapOf("open" to "8"))))
    }

    @Test fun valuesOutOfRange() {
        assertEquals("latitude is 200.0, outside -90–90", reason(good + ("latitude" to 200.0)))
        assertEquals("rating is 6.0, outside 0–5", reason(good + ("rating" to 6.0)))
        assertEquals("rating is NaN, outside 0–5", reason(good + ("rating" to Double.NaN)))
        assertEquals("reviewCount is 2.5, not a whole number of 0 or more", reason(good + ("reviewCount" to 2.5)))
        assertEquals("reviewCount is -1, not a whole number of 0 or more", reason(good + ("reviewCount" to -1L)))
    }

    @Test fun photoUrlMustBeHttps() {
        assertEquals("photoUrl must start with https://", reason(good + ("photoUrl" to "http://example.com/a.jpg")))
        assertEquals("photoUrl must start with https://", reason(good + ("photoUrl" to "gs://bucket/a.jpg")))
        assertEquals("photoUrl should be text, not true/false", reason(good + ("photoUrl" to true)))
    }

    @Test fun everyProblemIsListed() {
        val bad = mapOf("name" to 1L, "category" to "Café", "latitude" to "x", "isActive" to true)
        assertEquals(
            "name should be text, not a number; latitude should be a number, not text; longitude is missing",
            reason(bad),
        )
    }

    @Test fun emptyDocumentAndUnknownTypesNeverThrow() {
        assertEquals("the document has no fields", reason(null))
        assertTrue(reason(emptyMap()).startsWith("name is missing"))
        assertEquals("latitude should be a number, not Any", reason(good + ("latitude" to Any())))
    }
}
