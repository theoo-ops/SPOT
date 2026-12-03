package com.example.spot.ui.home

import com.example.spot.data.model.GeoPoint
import com.example.spot.location.LocationState
import com.example.spot.location.ReferencePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeLocationOffTest {
    private val here = GeoPoint(13.784, 121.074)
    private val precise = LocationState.Available(here.latitude, here.longitude, 10f, isPrecise = true)

    @Test fun reasons() {
        assertEquals(LocationOff.ServicesOff, locationOff(ReferencePoint.Unavailable, LocationState.Unavailable))
        assertEquals(LocationOff.NoPermission, locationOff(ReferencePoint.Unavailable, LocationState.PermissionDenied))
        assertEquals(LocationOff.Approximate, locationOff(ReferencePoint.Unavailable, precise.copy(isPrecise = false)))
    }

    @Test fun aFixOnItsWayIsNotOff() = assertNull(locationOff(ReferencePoint.Unavailable, LocationState.Loading))

    @Test fun aPinStandsInWhenLocationIsOff() = assertNull(locationOff(ReferencePoint.Pin(here), LocationState.Unavailable))

    @Test fun aLiveFixIsNotOff() = assertNull(locationOff(ReferencePoint.Live(here), precise))
}
