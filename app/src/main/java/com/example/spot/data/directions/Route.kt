package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint

enum class TravelMode { Drive, Walk }

/** Which way a step turns, for its arrow. Google's ramps, forks and roundabouts fold into the nearest turn. */
enum class Maneuver {
    Depart, Straight, SlightLeft, Left, SharpLeft, SlightRight, Right, SharpRight, UTurn, Arrive;

    companion object {
        /** The Routes API's `maneuver` value ("TURN_LEFT", "RAMP_RIGHT", ...). */
        fun fromApi(value: String?): Maneuver = when (value) {
            "DEPART" -> Depart
            "TURN_SLIGHT_LEFT", "RAMP_LEFT", "FORK_LEFT" -> SlightLeft
            "TURN_LEFT", "ROUNDABOUT_LEFT" -> Left
            "TURN_SHARP_LEFT" -> SharpLeft
            "TURN_SLIGHT_RIGHT", "RAMP_RIGHT", "FORK_RIGHT" -> SlightRight
            "TURN_RIGHT", "ROUNDABOUT_RIGHT" -> Right
            "TURN_SHARP_RIGHT" -> SharpRight
            "UTURN_LEFT", "UTURN_RIGHT" -> UTurn
            else -> Straight // STRAIGHT, NAME_CHANGE, MERGE, FERRY, unknown
        }
    }
}

data class RouteStep(
    /** "Turn left onto Neptune St"; may be empty (Google sends none for some steps). */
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

    /** Google has no road or path between the two points (another island, too far to walk). */
    data object NoRoute : RouteResult

    data object Offline : RouteResult

    /**
     * The Maps key can't ask for routes: the Routes API isn't enabled for it, the key's restrictions don't
     * allow it, or there is no key. Logged with the reason; the user gets "Open in Google Maps".
     */
    data object NotAvailable : RouteResult

    /** Timed out, a server error, or an answer SPOT couldn't read. Try again may work. */
    data object Failed : RouteResult
}

/** Routes from a start point to a spot. */
interface DirectionsRepository {
    suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteResult
}
