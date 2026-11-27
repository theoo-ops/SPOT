package com.example.spot.ui.explore

import com.example.spot.data.pin.Pin
import com.example.spot.data.pin.PinSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 12: the pin card's coordinates, accuracy, age and low-accuracy warning. */
class PinFormatTest {
    private val nbsp = ' '

    @Test fun coordinatesHaveSixDecimals() {
        assertEquals("13.784012, 121.074123", pinCoordinates(13.7840123, 121.0741234))
        assertEquals("-89.999999, -179.999999", pinCoordinates(-89.999999, -179.999999))
        assertEquals("0.000000, 0.000000", pinCoordinates(0.0, 0.0))
    }

    @Test fun accuracyLabels() {
        assertEquals("±8${nbsp}m", accuracyLabel(7.6f))
        assertEquals("±1${nbsp}m", accuracyLabel(0.2f)) // never "±0 m"
        assertEquals("±120${nbsp}m", accuracyLabel(120f))
        assertEquals("±4.3${nbsp}km", accuracyLabel(4_321f))
    }

    @Test fun lowAccuracyOnlyForGpsPinsWorseThan50m() {
        val gps = Pin(13.78, 121.07, 51f, 0, PinSource.Gps)
        assertTrue(gps.isLowAccuracy())
        assertFalse(gps.copy(accuracyMeters = 50f).isLowAccuracy())
        assertFalse(gps.copy(accuracyMeters = null).isLowAccuracy())
        assertFalse(gps.copy(source = PinSource.Manual).isLowAccuracy()) // dragged: the user chose the spot
    }

    @Test fun placedAgoSteps() {
        val now = 1_800_000_000_000L
        assertEquals(PlacedAgo.JustNow, placedAgo(now - 30_000, now))
        assertEquals(PlacedAgo.Minutes(5), placedAgo(now - 5 * 60_000, now))
        assertEquals(PlacedAgo.Hours(3), placedAgo(now - 3 * 3_600_000, now))
        assertEquals(PlacedAgo.Days(2), placedAgo(now - 2 * 86_400_000, now))
        assertEquals(PlacedAgo.JustNow, placedAgo(now + 60_000, now)) // clock moved back: not "-1 minutes"
    }
}
