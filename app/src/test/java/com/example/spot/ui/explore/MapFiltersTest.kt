package com.example.spot.ui.explore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFiltersTest {
    @Test fun defaultsShowEverything() {
        val f = MapFilters()
        assertTrue(f.matches(rating = null, distanceMeters = null))
        assertTrue(f.matches(rating = 1.0, distanceMeters = 99_000.0))
        assertEquals(0, f.activeCount)
    }

    @Test fun minimumRatingIsInclusive() {
        val f = MapFilters(minRating = 4.0)
        assertTrue(f.matches(4.0, null))
        assertTrue(f.matches(4.8, null))
        assertFalse(f.matches(3.99, null))
    }

    @Test fun unratedSpotsFollowTheSwitch() {
        assertTrue(MapFilters(minRating = 4.5, includeUnrated = true).matches(null, null))
        assertFalse(MapFilters(minRating = 4.5, includeUnrated = false).matches(null, null))
        // Without a minimum rating the switch changes nothing: unrated spots show.
        assertTrue(MapFilters(minRating = null, includeUnrated = false).matches(null, null))
    }

    @Test fun distanceIsInclusive() {
        val f = MapFilters(maxDistanceMeters = 500)
        assertTrue(f.matches(null, 500.0))
        assertFalse(f.matches(null, 500.1))
    }

    @Test fun distanceIsIgnoredWithoutAPreciseLocation() {
        assertTrue(MapFilters(maxDistanceMeters = 500).matches(4.0, distanceMeters = null))
    }

    @Test fun bothFiltersMustPass() {
        val f = MapFilters(minRating = 4.0, maxDistanceMeters = 1_000)
        assertTrue(f.matches(4.2, 800.0))
        assertFalse(f.matches(4.2, 1_200.0))
        assertFalse(f.matches(3.5, 800.0))
        assertEquals(2, f.activeCount)
    }

    @Test fun labels() {
        assertEquals("4.0", ratingLabel(4.0))
        assertEquals("500\u00A0m", distanceLabel(500))
        assertEquals("1\u00A0km", distanceLabel(1_000))
        assertEquals("2\u00A0km", distanceLabel(2_000))
    }
}
