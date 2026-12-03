package com.example.spot.location

import com.example.spot.data.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Step 12 item 7: where distances are measured from, and how they read. */
class ReferencePointTest {
    private val pin = GeoPoint(13.7840, 121.0740)
    private val here = LocationState.Available(13.7900, 121.0800, accuracyMeters = 8f, isPrecise = true)
    private val nbsp = ' '

    @Test fun liveLocationWinsOverPin() {
        assertEquals(ReferencePoint.Live(here.point), referencePointOf(pin, here))
    }

    @Test fun pinStandsInForApproximateLocation() {
        assertEquals(ReferencePoint.Pin(pin), referencePointOf(pin, here.copy(isPrecise = false)))
    }

    @Test fun preciseLiveLocationWithoutPin() {
        assertEquals(ReferencePoint.Live(here.point), referencePointOf(null, here))
    }

    @Test fun approximateLocationIsNotTrusted() {
        assertEquals(ReferencePoint.Unavailable, referencePointOf(null, here.copy(isPrecise = false)))
    }

    @Test fun pinWorksWithLocationDeniedOrOff() {
        assertEquals(ReferencePoint.Pin(pin), referencePointOf(pin, LocationState.PermissionDenied))
        assertEquals(ReferencePoint.Pin(pin), referencePointOf(pin, LocationState.Unavailable))
        assertEquals(ReferencePoint.Pin(pin), referencePointOf(pin, LocationState.Loading))
    }

    @Test fun nothingToMeasureFrom() {
        assertEquals(ReferencePoint.Unavailable, referencePointOf(null, LocationState.PermissionDenied))
        assertNull(Distance.label(ReferencePoint.Unavailable, pin))
    }

    @Test fun labelsSayWhereTheyAreMeasuredFrom() {
        val spot = GeoPoint(13.7858, 121.0740) // about 200 m north of the pin
        assertEquals("200${nbsp}m${nbsp}from${nbsp}pin", Distance.label(ReferencePoint.Pin(pin), spot))
        assertEquals("200${nbsp}m${nbsp}away", Distance.label(ReferencePoint.Live(pin), spot))
    }

    @Test fun largeDistancesStayReadable() {
        // A pin placed abroad: Manila to Tokyo is about 3,000 km.
        assertEquals("120${nbsp}km", Distance.formatShort(120_400.0))
        assertEquals("12,450${nbsp}km${nbsp}from${nbsp}pin", Distance.format(12_449_600.0, fromPin = true))
        assertEquals("1.0${nbsp}km${nbsp}away", Distance.format(1_000.0))
    }
}
