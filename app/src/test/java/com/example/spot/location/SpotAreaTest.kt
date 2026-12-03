package com.example.spot.location

import com.example.spot.data.model.GeoPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotAreaTest {

    @Test fun theAlfamartReferencePointIsInside() = assertTrue(SpotArea.contains(SpotGeo.ReferencePoint))

    @Test fun theBatStateUAlangilanCampusIsInside() {
        assertTrue(SpotArea.contains(GeoPoint(13.7842509, 121.0740676))) // the middle of the campus
        assertTrue(SpotArea.contains(GeoPoint(13.7852, 121.0735))) // its north-west corner
        assertTrue(SpotArea.contains(GeoPoint(13.7836, 121.0745))) // its south tip
    }

    @Test fun placesInsideTheOutline() {
        assertTrue(SpotArea.contains(GeoPoint(13.7860, 121.0745))) // the middle of the subdivision
        assertTrue(SpotArea.contains(GeoPoint(13.7840, 121.0745)))
    }

    @Test fun placesOutsideTheOutline() {
        assertFalse(SpotArea.contains(GeoPoint(13.7800, 121.0700))) // south-west, past the edge
        assertFalse(SpotArea.contains(GeoPoint(13.7921, 121.0740))) // ~700 m north
        assertFalse(SpotArea.contains(GeoPoint(13.7840, 121.0851))) // ~1 km east
    }

    @Test fun insideTheBoxButOutsideTheShape() {
        // The outline is not a rectangle: its south-west corner of the bounding box is outside it.
        val corner = GeoPoint(SpotArea.south + 0.0001, SpotArea.west + 0.0001)
        assertFalse(SpotArea.contains(corner))
    }
}
