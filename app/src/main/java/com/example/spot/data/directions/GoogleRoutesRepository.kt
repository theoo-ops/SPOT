package com.example.spot.data.directions

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.spot.data.model.GeoPoint
import com.example.spot.location.Distance
import com.example.spot.network.NetworkMonitor
import com.example.spot.network.NetworkStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Google's Routes API (computeRoutes), with the same key as the map (MAPS_API_KEY). The key needs the
 * "Routes API" enabled in its Google Cloud project, and allowed in the key's API restrictions. An
 * Android-restricted key works: the request names this app and its signing certificate, like the Maps SDK does.
 * Coordinates are never logged.
 */
class GoogleRoutesRepository(
    context: Context,
    private val network: NetworkMonitor,
    private val log: (String) -> Unit,
) : DirectionsRepository {

    private val context = context.applicationContext
    private val apiKey by lazy { MapsKey.read(this.context) }
    private val certificate by lazy { signingCertificateSha1(this.context) }

    override suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteResult = withContext(Dispatchers.IO) {
        if (network.status.value == NetworkStatus.Offline) return@withContext RouteResult.Offline
        val key = apiKey ?: run {
            log("No Maps API key: add MAPS_API_KEY to local.properties, then rebuild.")
            return@withContext RouteResult.NotAvailable
        }
        val connection = (URL(Endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Goog-Api-Key", key)
            setRequestProperty("X-Goog-FieldMask", FieldMask)
            setRequestProperty("X-Android-Package", context.packageName)
            certificate?.let { setRequestProperty("X-Android-Cert", it) }
        }
        try {
            connection.outputStream.use { it.write(requestBody(from, to, mode).toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code in 200..299 -> parse(text, mode)
                code == 401 || code == 403 || (code == 400 && "API key" in text) -> {
                    log("Routes API refused the key ($code): ${errorMessage(text)} Enable the Routes API for this key's project and allow it in the key's API restrictions.")
                    RouteResult.NotAvailable
                }
                else -> {
                    log("Routes API failed ($code): ${errorMessage(text)}")
                    RouteResult.Failed
                }
            }
        } catch (e: IOException) {
            log("Routes API unreachable: ${e.javaClass.simpleName}")
            if (network.status.value == NetworkStatus.Offline) RouteResult.Offline else RouteResult.Failed
        } catch (e: JSONException) {
            log("Routes API answer unreadable: ${e.message}")
            RouteResult.Failed
        } finally {
            connection.disconnect()
        }
    }

    private fun requestBody(from: GeoPoint, to: GeoPoint, mode: TravelMode): String {
        fun waypoint(p: GeoPoint) = JSONObject().put(
            "location", JSONObject().put("latLng", JSONObject().put("latitude", p.latitude).put("longitude", p.longitude)),
        )
        return JSONObject()
            .put("origin", waypoint(from))
            .put("destination", waypoint(to))
            .put("travelMode", if (mode == TravelMode.Walk) "WALK" else "DRIVE")
            .apply { if (mode == TravelMode.Drive) put("routingPreference", "TRAFFIC_AWARE") } // WALK refuses it
            .put("languageCode", "en")
            .put("units", "METRIC")
            .toString()
    }

    companion object {
        private const val Endpoint = "https://routes.googleapis.com/directions/v2:computeRoutes"

        /** Only what SPOT shows: Google charges by the fields asked for. */
        private const val FieldMask = "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline," +
            "routes.legs.steps.distanceMeters,routes.legs.steps.staticDuration," +
            "routes.legs.steps.polyline.encodedPolyline,routes.legs.steps.navigationInstruction"

        /** The computeRoutes answer, as a [RouteResult]. No routes ("{}") is [RouteResult.NoRoute]. */
        internal fun parse(json: String, mode: TravelMode): RouteResult {
            val routes = JSONObject(json).optJSONArray("routes")
            val route = routes?.optJSONObject(0) ?: return RouteResult.NoRoute
            val steps = buildList {
                val legs = route.optJSONArray("legs") ?: JSONArray()
                for (l in 0 until legs.length()) {
                    val legSteps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    for (s in 0 until legSteps.length()) {
                        val step = legSteps.getJSONObject(s)
                        val instruction = step.optJSONObject("navigationInstruction")
                        add(
                            RouteStep(
                                instruction = instruction?.optString("instructions").orEmpty(),
                                maneuver = Maneuver.fromApi(instruction?.optString("maneuver")),
                                distanceMeters = step.optInt("distanceMeters"),
                                durationSeconds = seconds(step.optString("staticDuration")),
                                points = Polyline.decode(step.optJSONObject("polyline")?.optString("encodedPolyline").orEmpty()),
                            ),
                        )
                    }
                }
            }
            val points = Polyline.decode(route.optJSONObject("polyline")?.optString("encodedPolyline").orEmpty())
            if (points.size < 2) return RouteResult.NoRoute
            return RouteResult.Found(
                Route(
                    mode = mode,
                    distanceMeters = route.optInt("distanceMeters"),
                    durationSeconds = seconds(route.optString("duration")),
                    points = points,
                    steps = steps,
                ),
            )
        }

        /** "123s" or "12.5s" → 123 / 13. */
        private fun seconds(duration: String): Int =
            duration.removeSuffix("s").toDoubleOrNull()?.let { Math.round(it).toInt() } ?: 0

        private fun errorMessage(json: String): String = try {
            JSONObject(json).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: JSONException) {
            ""
        }

        /** SHA-1 of the app's signing certificate, "AB12...", for Android-restricted keys. */
        @SuppressLint("PackageManagerGetSignatures") // only read to identify this app to Google, never trusted
        private fun signingCertificateSha1(context: Context): String? = try {
            val pm = context.packageManager
            val signatures = when {
                Build.VERSION.SDK_INT >= 33 -> pm.getPackageInfo(
                    context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                ).signingInfo?.apkContentsSigners
                Build.VERSION.SDK_INT >= 28 ->
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
                else ->
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            signatures?.firstOrNull()?.toByteArray()?.let { bytes ->
                MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** The Maps API key from the manifest (MAPS_API_KEY in local.properties), or null when it's missing. */
object MapsKey {
    fun read(context: Context): String? {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getApplicationInfo(context.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        }
        return info.metaData?.getString("com.google.android.geo.API_KEY")?.takeUnless { it.isBlank() || it == "DEFAULT_API_KEY" }
    }
}

/** A made-up route for previews and DebugData: an "L" along the latitude, then the longitude. Never online. */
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
