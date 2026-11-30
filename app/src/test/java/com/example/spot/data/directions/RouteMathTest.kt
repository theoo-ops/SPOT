package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteMathTest {

    @Test fun decodesGooglesExamplePolyline() {
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(listOf(GeoPoint(38.5, -120.2), GeoPoint(40.7, -120.95), GeoPoint(43.252, -126.453)), points)
    }

    @Test fun badPolylinesDecodeToWhatIsWhole() {
        assertEquals(emptyList<GeoPoint>(), Polyline.decode(""))
        assertEquals(1, Polyline.decode("_p~iF~ps|U_ulL").size) // cut off mid-point
    }

    // An "L": 200 m north, then 300 m east. 1e-3 degrees of latitude ≈ 111 m.
    private val a = GeoPoint(13.780, 121.070)
    private val b = GeoPoint(13.780 + 200 / 111_195.0, 121.070)
    private val c = GeoPoint(b.latitude, 121.070 + 300 / (111_195.0 * Math.cos(Math.toRadians(b.latitude))))
    private val route = Route(
        mode = TravelMode.Walk,
        distanceMeters = 500,
        durationSeconds = 400,
        points = listOf(a, b, c),
        steps = listOf(
            RouteStep("Head north", Maneuver.Depart, 200, 160, listOf(a, b)),
            RouteStep("Turn right", Maneuver.Right, 300, 240, listOf(b, c)),
        ),
    )

    @Test fun progressAlongTheFirstStep() {
        val halfway = GeoPoint((a.latitude + b.latitude) / 2, a.longitude)
        val p = RouteMath.progress(route, halfway)!!
        assertEquals(0, p.stepIndex)
        assertEquals(100.0, p.metersIntoStep, 1.0)
        assertEquals(400.0, p.remainingMeters.toDouble(), 1.0)
        assertEquals(320.0, p.remainingSeconds.toDouble(), 1.0)
        assertEquals(100.0, p.metersToNextTurn(route).toDouble(), 1.0)
        assertFalse(RouteMath.isOffRoute(p, accuracyMeters = 10f))
    }

    @Test fun offTheLine() {
        val sideways = GeoPoint((a.latitude + b.latitude) / 2, a.longitude - 80 / 108_000.0) // ~80 m west
        val p = RouteMath.progress(route, sideways)!!
        assertEquals(80.0, p.metersFromRoute, 3.0)
        assertTrue(RouteMath.isOffRoute(p, accuracyMeters = 10f))
        assertFalse(RouteMath.isOffRoute(p, accuracyMeters = 120f)) // a poor fix is not proof of a wrong turn
    }

    @Test fun arriving() {
        val p = RouteMath.progress(route, c)!!
        assertEquals(1, p.stepIndex)
        assertEquals(0, p.remainingMeters)
        assertTrue(RouteMath.hasArrived(route, p, c, destination = c))
        val start = RouteMath.progress(route, a)!!
        assertFalse(RouteMath.hasArrived(route, start, a, destination = c))
    }

    @Test fun noSteps() = assertNull(RouteMath.progress(route.copy(steps = emptyList()), a))

    @Test fun travelTime() {
        assertEquals("1 min", TravelTime.format(0))
        assertEquals("1 min", TravelTime.format(89))
        assertEquals("12 min", TravelTime.format(12 * 60))
        assertEquals("1 h", TravelTime.format(3600))
        assertEquals("1 h 5 min", TravelTime.format(3900))
    }

    @Test fun maneuversFoldIntoArrows() {
        assertEquals(Maneuver.Depart, Maneuver.fromOsrm("depart", "left"))
        assertEquals(Maneuver.Left, Maneuver.fromOsrm("roundabout", "left"))
        assertEquals(Maneuver.SlightRight, Maneuver.fromOsrm("on ramp", "slight right"))
        assertEquals(Maneuver.UTurn, Maneuver.fromOsrm("turn", "uturn"))
        assertEquals(Maneuver.Straight, Maneuver.fromOsrm("new name", null))
        assertEquals(Maneuver.Straight, Maneuver.fromOsrm("something new", "sideways"))
    }
}
