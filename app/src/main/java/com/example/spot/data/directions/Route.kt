package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint

enum class TravelMode { Drive, Walk }

/** Which way a step turns, for its arrow. Ramps, forks and roundabouts fold into the nearest turn. */
enum class Maneuver {
    Depart, Straight, SlightLeft, Left, SharpLeft, SlightRight, Right, SharpRight, UTurn, Arrive;

    companion object {
        /** OSRM's maneuver `type` ("depart", "turn", "fork", ...) and `modifier` ("left", "slight right", ...). */
        fun fromOsrm(type: String?, modifier: String?): Maneuver = when (type) {
            "depart" -> Depart
            "arrive" -> Arrive
            else -> when (modifier) {
                "slight left" -> SlightLeft
                "left" -> Left
                "sharp left" -> SharpLeft
                "slight right" -> SlightRight
                "right" -> Right
                "sharp right" -> SharpRight
                "uturn" -> UTurn
                else -> Straight // "straight", none, unknown
            }
        }
    }
}

data class RouteStep(
    /** "Turn left onto Neptune Street"; may be empty. */
    val instruction: String,
    val maneuver: Maneuver,
    val distanceMeters: Int,
    val durationSeconds: Int,
    /** The step's own stretch of road, start to end. */
    val points: List<GeoPoint>,
)

data class Route(
    val mode: TravelMode,
    val distanceMeters: Int,
    val durationSeconds: Int,
    /** The whole line to draw, start to end. */
    val points: List<GeoPoint>,
    val steps: List<RouteStep>,
)

sealed interface RouteResult {
    data class Found(val route: Route) : RouteResult

    /** There is no road or path between the two points (another island, no road near one of them). */
    data object NoRoute : RouteResult

    data object Offline : RouteResult

    /** The routing server refused (too many requests, or blocked). Logged; the user gets "Open in Google Maps". */
    data object NotAvailable : RouteResult

    /** Timed out, a server error, or an answer SPOT couldn't read. Try again may work. */
    data object Failed : RouteResult
}

/** Routes from a start point to a spot. */
interface DirectionsRepository {
    suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteResult
}
