package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint
import com.example.spot.location.Distance
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Routes from OpenStreetMap data: the free OSRM servers run by FOSSGIS (routing.openstreetmap.de), the same
 * ones openstreetmap.org uses. No key, no billing; their fair-use policy asks for a clear User-Agent and
 * light use. Coordinates are never logged.
 */
class OsrmRoutesRepository(
    private val network: NetworkMonitor,
    private val userAgent: String,
    private val log: (String) -> Unit,
) : DirectionsRepository {

    override suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteResult = withContext(Dispatchers.IO) {
        if (network.status.value == NetworkStatus.Offline) return@withContext RouteResult.Offline
        val connection = (URL(url(from, to, mode)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code in 200..299 || code == 400 -> parse(text, mode).also { result ->
                    if (result == RouteResult.Failed) log("Routing answer not usable ($code): ${errorMessage(text)}")
                }
                code == 403 || code == 429 -> {
                    log("Routing server refused the request ($code): ${errorMessage(text)}")
                    RouteResult.NotAvailable
                }
                else -> {
                    log("Routing server failed ($code): ${errorMessage(text)}")
                    RouteResult.Failed
                }
            }
        } catch (e: IOException) {
            log("Routing server unreachable: ${e.javaClass.simpleName}")
            if (network.status.value == NetworkStatus.Offline) RouteResult.Offline else RouteResult.Failed
        } catch (e: JSONException) {
            log("Routing answer unreadable: ${e.message}")
            RouteResult.Failed
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        internal fun url(from: GeoPoint, to: GeoPoint, mode: TravelMode): String {
            val profile = if (mode == TravelMode.Walk) "routed-foot/route/v1/foot" else "routed-car/route/v1/driving"
            fun p(g: GeoPoint) = String.format(Locale.US, "%.6f,%.6f", g.longitude, g.latitude)
            return "https://routing.openstreetmap.de/$profile/${p(from)};${p(to)}?overview=full&geometries=polyline&steps=true"
        }

        /** OSRM's answer as a [RouteResult]. "NoRoute" / "NoSegment" (no road near a point) are [RouteResult.NoRoute]. */
        internal fun parse(json: String, mode: TravelMode): RouteResult {
            val root = JSONObject(json)
            when (root.optString("code")) {
                "Ok" -> Unit
                "NoRoute", "NoSegment" -> return RouteResult.NoRoute
                else -> return RouteResult.Failed
            }
            val route = root.optJSONArray("routes")?.optJSONObject(0) ?: return RouteResult.NoRoute
            val points = Polyline.decode(route.optString("geometry"))
            if (points.size < 2) return RouteResult.NoRoute
            val steps = buildList {
                val legs = route.optJSONArray("legs") ?: return@buildList
                for (l in 0 until legs.length()) {
                    val legSteps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    for (s in 0 until legSteps.length()) {
                        val step = legSteps.getJSONObject(s)
                        val maneuver = step.optJSONObject("maneuver") ?: JSONObject()
                        val type = maneuver.optString("type")
                        val modifier = maneuver.optString("modifier").ifEmpty { null }
                        add(
                            RouteStep(
                                instruction = Instructions.text(
                                    type = type,
                                    modifier = modifier,
                                    name = step.optString("name"),
                                    exit = maneuver.optInt("exit", 0),
                                    bearingAfter = maneuver.optInt("bearing_after", -1),
                                ),
                                maneuver = Maneuver.fromOsrm(type, modifier),
                                distanceMeters = Math.round(step.optDouble("distance", 0.0)).toInt(),
                                durationSeconds = Math.round(step.optDouble("duration", 0.0)).toInt(),
                                points = Polyline.decode(step.optString("geometry")),
                            ),
                        )
                    }
                }
            }
            return RouteResult.Found(
                Route(
                    mode = mode,
                    distanceMeters = Math.round(route.optDouble("distance", 0.0)).toInt(),
                    durationSeconds = Math.round(route.optDouble("duration", 0.0)).toInt(),
                    points = points,
                    // The final "arrive" step has no length; the screen says "Arrive at <spot>" itself.
                    steps = steps.filterNot { it.maneuver == Maneuver.Arrive && it.distanceMeters == 0 },
                ),
            )
        }

        private fun errorMessage(json: String): String = try {
            JSONObject(json).optString("message")
        } catch (_: JSONException) {
            ""
        }
    }
}

/** English turn instructions from OSRM's maneuver type and modifier ("Turn left onto Mercury Street"). */
internal object Instructions {
    fun text(type: String, modifier: String?, name: String, exit: Int = 0, bearingAfter: Int = -1): String {
        val onto = if (name.isBlank()) "" else " onto $name"
        return when (type) {
            "depart" -> buildString {
                append("Head")
                compass(bearingAfter)?.let { append(" ").append(it) }
                if (name.isNotBlank()) append(" on ").append(name)
            }
            "arrive" -> "Arrive at your destination"
            "roundabout", "rotary", "roundabout turn" ->
                if (exit > 0) "At the roundabout, take exit $exit$onto" else "Go through the roundabout$onto"
            "exit roundabout", "exit rotary" -> "Leave the roundabout$onto"
            "merge" -> "Merge${modifier?.let { " " + side(it) }.orEmpty()}$onto"
            "new name", "continue", "notification", "use lane" ->
                if (modifier == null || modifier == "straight") "Continue$onto" else turn(modifier, onto)
            else -> turn(modifier ?: "straight", onto) // turn, end of road, fork, on ramp, off ramp
        }
    }

    private fun turn(modifier: String, onto: String): String = when (modifier) {
        "uturn" -> "Make a U-turn$onto"
        "straight" -> "Continue straight$onto"
        "slight left" -> "Keep left$onto"
        "slight right" -> "Keep right$onto"
        "sharp left" -> "Turn sharp left$onto"
        "sharp right" -> "Turn sharp right$onto"
        "left" -> "Turn left$onto"
        "right" -> "Turn right$onto"
        else -> "Continue$onto"
    }

    private fun side(modifier: String) = when {
        "left" in modifier -> "left"
        "right" in modifier -> "right"
        else -> ""
    }

    private fun compass(bearing: Int): String? {
        if (bearing !in 0..360) return null
        val names = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")
        return names[((bearing + 22) % 360) / 45]
    }
}

/** DebugData: an L-shaped route, no network. */
class FakeDirectionsRepository : DirectionsRepository {
    override suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteResult {
        val corner = GeoPoint(from.latitude, to.longitude)
        val speed = if (mode == TravelMode.Walk) 1.3 else 8.0 // m/s
        val first = Distance.meters(from, corner)
        val second = Distance.meters(corner, to)
        val steps = listOf(
            RouteStep("Head east", Maneuver.Depart, first.toInt(), (first / speed).toInt(), listOf(from, corner)),
            RouteStep("Turn left", Maneuver.Left, second.toInt(), (second / speed).toInt(), listOf(corner, to)),
        )
        return RouteResult.Found(
            Route(mode, (first + second).toInt(), ((first + second) / speed).toInt(), listOf(from, corner, to), steps),
        )
    }
}
