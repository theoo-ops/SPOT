package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsrmRoutesTest {

    // Two steps of a real answer (Neptune Street, Golden Country Homes), cut short; the geometry is Google's
    // polyline example, which OSRM uses too.
    private val answer = """
        {"code":"Ok","routes":[{"geometry":"_p~iF~ps|U_ulLnnqC_mqNvxq`@","distance":493.6,"duration":78.4,
          "legs":[{"steps":[
            {"geometry":"_p~iF~ps|U_ulLnnqC","distance":222.2,"duration":34.1,"name":"Neptune Street",
             "maneuver":{"type":"depart","modifier":"left","bearing_after":92}},
            {"geometry":"_ulLnnqC_mqNvxq`@","distance":271.4,"duration":44.3,"name":"Mercury Street",
             "maneuver":{"type":"end of road","modifier":"left"}},
            {"geometry":"_mqNvxq`@_mqNvxq`@","distance":0,"duration":0,"name":"",
             "maneuver":{"type":"arrive"}}
          ]}]}]}
    """.trimIndent()

    @Test fun readsTheRouteAndItsSteps() {
        val route = (OsrmRoutesRepository.parse(answer, TravelMode.Drive) as RouteResult.Found).route
        assertEquals(494, route.distanceMeters)
        assertEquals(78, route.durationSeconds)
        assertEquals(3, route.points.size)
        assertEquals(2, route.steps.size) // the empty "arrive" step is dropped: the screen says it itself
        assertEquals("Head east on Neptune Street", route.steps[0].instruction)
        assertEquals(Maneuver.Depart, route.steps[0].maneuver)
        assertEquals("Turn left onto Mercury Street", route.steps[1].instruction)
        assertEquals(Maneuver.Left, route.steps[1].maneuver)
        assertEquals(271, route.steps[1].distanceMeters)
    }

    @Test fun noRoad() {
        assertEquals(RouteResult.NoRoute, OsrmRoutesRepository.parse("""{"message":"Impossible route between points","code":"NoRoute"}""", TravelMode.Walk))
        assertEquals(RouteResult.NoRoute, OsrmRoutesRepository.parse("""{"code":"NoSegment"}""", TravelMode.Walk))
    }

    @Test fun otherErrorsCanBeRetried() =
        assertEquals(RouteResult.Failed, OsrmRoutesRepository.parse("""{"code":"TooBig"}""", TravelMode.Drive))

    @Test fun urlPutsLongitudeFirstAndPicksTheProfile() {
        val url = OsrmRoutesRepository.url(GeoPoint(13.785169, 121.072485), GeoPoint(13.784, 121.07724), TravelMode.Walk)
        assertTrue(url, url.contains("/routed-foot/route/v1/foot/121.072485,13.785169;121.077240,13.784000?"))
        assertTrue(OsrmRoutesRepository.url(GeoPoint(0.0, 0.0), GeoPoint(1.0, 1.0), TravelMode.Drive).contains("/routed-car/route/v1/driving/"))
    }

    @Test fun instructions() {
        assertEquals("Keep right onto Bagon Avenue", Instructions.text("fork", "slight right", "Bagon Avenue"))
        assertEquals("Continue onto Sampaguita Street", Instructions.text("new name", "straight", "Sampaguita Street"))
        assertEquals("At the roundabout, take exit 2", Instructions.text("roundabout", "right", "", exit = 2))
        assertEquals("Make a U-turn", Instructions.text("turn", "uturn", ""))
        assertEquals("Head", Instructions.text("depart", null, ""))
    }
}
