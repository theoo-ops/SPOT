package com.example.spot.data.directions

import com.example.spot.data.model.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Google's encoded polyline format (the Routes API's `encodedPolyline`), decoded to points. */
object Polyline {
    fun decode(encoded: String): List<GeoPoint> {
        val points = ArrayList<GeoPoint>(encoded.length / 4)
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            lat += nextValue(encoded, index).also { index = it.second }.first
            if (index >= encoded.length) break // truncated: keep what was whole
            lng += nextValue(encoded, index).also { index = it.second }.first
            points += GeoPoint(lat / 1e5, lng / 1e5)
        }
        return points
    }

    /** One zig-zag varint: (value, index after it). */
    private fun nextValue(encoded: String, start: Int): Pair<Int, Int> {
        var index = start
        var result = 0
        var shift = 0
        while (index < encoded.length) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val value = if (result and 1 != 0) (result shr 1).inv() else result shr 1
        return value to index
    }
}

/** Where the user is along a route, recomputed on every location update. */
data class RouteProgress(
    /** The step the user is on now. */
    val stepIndex: Int,
    /** How far the user is along that step. */
    val metersIntoStep: Double,
    /** Distance from the user to the nearest point of the route line. */
    val metersFromRoute: Double,
    val remainingMeters: Int,
    val remainingSeconds: Int,
) {
    /** Metres until the next turn: the end of the current step. */
    fun metersToNextTurn(route: Route): Int =
        (route.steps[stepIndex].distanceMeters - metersIntoStep).roundToInt().coerceAtLeast(0)
}

object RouteMath {
    /** Further than this from the line (or the fix's own accuracy, if worse) counts as off the route. */
    const val OffRouteMeters = 50.0

    /** Within this of the end, the user has arrived. */
    const val ArrivedMeters = 30.0

    fun progress(route: Route, at: GeoPoint): RouteProgress? {
        if (route.steps.isEmpty()) return null
        var best: Nearest? = null
        var bestStep = 0
        route.steps.forEachIndexed { i, step ->
            val n = nearest(step.points, at) ?: return@forEachIndexed
            if (best == null || n.meters < best!!.meters) {
                best = n
                bestStep = i
            }
        }
        val nearest = best ?: return null
        val step = route.steps[bestStep]
        // The step's own length from Google, scaled by how far along its line the user is.
        val fraction = if (nearest.lineLength > 0) (nearest.along / nearest.lineLength).coerceIn(0.0, 1.0) else 0.0
        val left = 1 - fraction
        val later = route.steps.drop(bestStep + 1)
        return RouteProgress(
            stepIndex = bestStep,
            metersIntoStep = step.distanceMeters * fraction,
            metersFromRoute = nearest.meters,
            remainingMeters = (step.distanceMeters * left + later.sumOf { it.distanceMeters }).roundToInt(),
            remainingSeconds = (step.durationSeconds * left + later.sumOf { it.durationSeconds }).roundToInt(),
        )
    }

    fun isOffRoute(progress: RouteProgress, accuracyMeters: Float?): Boolean =
        progress.metersFromRoute > maxOf(OffRouteMeters, (accuracyMeters ?: 0f).toDouble())

    /** Near the end of the line, or close to the spot itself (the road may end a little before it). */
    fun hasArrived(route: Route, progress: RouteProgress, at: GeoPoint, destination: GeoPoint): Boolean =
        (progress.remainingMeters <= ArrivedMeters && progress.metersFromRoute <= OffRouteMeters) ||
            metersBetween(destination, at) <= ArrivedMeters ||
            route.points.lastOrNull()?.let { metersBetween(it, at) <= ArrivedMeters } == true

    /** Distance from [at] to the nearest point of [line], and how far along the line that point is. */
    private fun nearest(line: List<GeoPoint>, at: GeoPoint): Nearest? {
        if (line.isEmpty()) return null
        if (line.size == 1) return Nearest(metersBetween(line[0], at), 0.0, 0.0)
        var bestMeters = Double.MAX_VALUE
        var bestAlong = 0.0
        var length = 0.0
        for (i in 0 until line.size - 1) {
            // Flat (equirectangular) metres around the segment's start: exact enough over a few hundred metres.
            val a = line[i]
            val (bx, by) = local(a, line[i + 1])
            val (px, py) = local(a, at)
            val segment = hypot(bx, by)
            val t = if (segment == 0.0) 0.0 else ((px * bx + py * by) / (segment * segment)).coerceIn(0.0, 1.0)
            val d = hypot(px - t * bx, py - t * by)
            if (d < bestMeters) {
                bestMeters = d
                bestAlong = length + t * segment
            }
            length += segment
        }
        return Nearest(bestMeters, bestAlong, length)
    }

    private data class Nearest(val meters: Double, val along: Double, val lineLength: Double)

    private const val MetersPerDegree = 111_195.0

    private fun local(origin: GeoPoint, p: GeoPoint): Pair<Double, Double> {
        val x = (p.longitude - origin.longitude) * MetersPerDegree * cos(Math.toRadians(origin.latitude))
        val y = (p.latitude - origin.latitude) * MetersPerDegree
        return x to y
    }

    private fun metersBetween(a: GeoPoint, b: GeoPoint): Double = local(a, b).let { (x, y) -> hypot(x, y) }
}

/** "1 min", "12 min", "1 h 5 min": a route's travel time. Never "0 min". */
object TravelTime {
    fun format(seconds: Int): String {
        val minutes = ((seconds + 30) / 60).coerceAtLeast(1)
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "$m${Nbsp}min"
            m == 0 -> "$h${Nbsp}h"
            else -> "$h${Nbsp}h $m${Nbsp}min"
        }
    }

    private const val Nbsp = ' '
}
