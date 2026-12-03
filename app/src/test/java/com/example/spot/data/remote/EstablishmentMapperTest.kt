package com.example.spot.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** break-ui for documents (logged in the app, or typed in the Firebase console): every bad one is skipped, none crash. */
class EstablishmentMapperTest {

    private val good: Map<String, Any?> = mapOf(
        "name" to "Mang Juan's Carinderia",
        "category" to "Filipino",
        "ratingSum" to 552L, // Firestore returns whole numbers as Long
        "ratingCount" to 120L,
        "latitude" to 13.78581,
        "longitude" to 121.074, // a Double
        "address" to "Golden Country Homes, BatStateU Alangilan",
        "hours" to "8:00 AM – 9:00 PM",
        "isActive" to true,
        "createdBy" to "uid-123",
    )

    private fun parse(data: Map<String, Any?>?) = EstablishmentMapper.parse("doc-1", data)
    private fun valid(data: Map<String, Any?>) = (parse(data) as EstablishmentParse.Valid).spot
    private fun reason(data: Map<String, Any?>?) = (parse(data) as EstablishmentParse.Invalid).reason

    @Test fun fullDocument() {
        val spot = valid(good)
        assertEquals("doc-1", spot.id)
        assertEquals("Mang Juan's Carinderia", spot.name)
        assertEquals(4.6, spot.rating!!, 1e-9) // 552 / 120
        assertEquals(120, spot.reviewCount)
        assertEquals(121.074, spot.longitude, 0.0)
        assertEquals("uid-123", spot.createdBy)
    }

    @Test fun olderPlacesWithoutCategoriesUseTheirCategory() {
        assertEquals(listOf("Filipino"), valid(good).categories)
    }

    @Test fun categoriesArrayWins() {
        val spot = valid(good + ("categories" to listOf("Filipino", "Drinks")))
        assertEquals(listOf("Filipino", "Drinks"), spot.categories)
        assertEquals("Filipino, Drinks", spot.categoryLabel)
    }

    @Test fun badCategoriesArray() {
        assertEquals("categories should be a non-empty array of text", reason(good + ("categories" to emptyList<String>())))
        assertEquals("categories should be a non-empty array of text", reason(good + ("categories" to listOf("Café", 3L))))
        assertEquals("categories should be an array of text, not text", reason(good + ("categories" to "Café")))
    }

    @Test fun wholeNumbersAndLongsAreNumbers() {
        val spot = valid(good + mapOf("ratingSum" to 15.0, "latitude" to 14L, "longitude" to 121L, "ratingCount" to 3.0))
        assertEquals(5.0, spot.rating!!, 0.0)
        assertEquals(3, spot.reviewCount)
    }

    @Test fun optionalFieldsMayBeMissing() {
        val spot = valid(good - setOf("ratingSum", "ratingCount", "address", "hours", "createdBy"))
        assertNull(spot.rating) // shown as "New"
        assertNull(spot.reviewCount)
        assertEquals("", spot.address)
        assertEquals("", spot.hours)
        assertNull(spot.createdBy) // made in the console: nobody can edit it in the app
    }

    @Test fun textIsTrimmedAndBlankOptionalTextIsMissing() {
        val spot = valid(good + mapOf("name" to "  Jo's  ", "hours" to "   "))
        assertEquals("Jo's", spot.name)
        assertEquals("", spot.hours)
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
        assertEquals("ratingSum should be a whole number, not text", reason(good + ("ratingSum" to "4.5")))
        assertEquals("latitude should be a number, not text", reason(good + ("latitude" to "13.78")))
        assertEquals("isActive should be true or false, not text", reason(good + ("isActive" to "true")))
        assertEquals("name should be text, not a number", reason(good + ("name" to 42L)))
        assertEquals("category should be text, not an array", reason(good + ("category" to listOf("Filipino"))))
        assertEquals("hours should be text, not a map", reason(good + ("hours" to mapOf("open" to "8"))))
    }

    @Test fun valuesOutOfRange() {
        assertEquals("latitude is 200.0, outside -90–90", reason(good + ("latitude" to 200.0)))
        assertEquals("ratingSum is NaN, not a whole number of 0 or more", reason(good + ("ratingSum" to Double.NaN)))
        assertEquals("ratingCount is 2.5, not a whole number of 0 or more", reason(good + ("ratingCount" to 2.5)))
        assertEquals("ratingCount is -1, not a whole number of 0 or more", reason(good + ("ratingCount" to -1L)))
    }

    @Test fun impossibleRatingTotals() {
        // Every rating is 1–5 stars: 3 ratings add up to 3–15.
        assertEquals("ratingSum is 16, impossible for ratingCount 3", reason(good + mapOf("ratingSum" to 16L, "ratingCount" to 3L)))
        assertEquals("ratingSum is 2, impossible for ratingCount 3", reason(good + mapOf("ratingSum" to 2L, "ratingCount" to 3L)))
        assertEquals("ratingSum is 4, impossible for ratingCount 0", reason(good + mapOf("ratingSum" to 4L, "ratingCount" to 0L)))
        assertEquals(1.0, valid(good + mapOf("ratingSum" to 3L, "ratingCount" to 3L)).rating!!, 0.0)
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
