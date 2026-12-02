package com.example.spot.location

import com.example.spot.data.model.GeoPoint

/**
 * The area SPOT covers: Golden Country Homes, Alangilan, Batangas City, with the Batangas State University
 * Alangilan Campus on its south edge (OSM way 489736729 lies wholly inside this outline; the map style draws it).
 * The maps that show spots (Explore, Add a place) stay inside it, and new spots must be in it.
 *
 * Outline: OpenStreetMap way 548947139, "Golden Country Village" (place=neighbourhood), November 2026.
 * Map data (c) OpenStreetMap contributors, ODbL.
 */
object SpotArea {
    /** Corners in order around the edge; the last one joins back to the first. */
    val Boundary: List<GeoPoint> = listOf(
        GeoPoint(13.7865561, 121.0692820),
        GeoPoint(13.7864812, 121.0697625),
        GeoPoint(13.7864883, 121.0713812),
        GeoPoint(13.7850244, 121.0715623),
        GeoPoint(13.7850823, 121.0723669),
        GeoPoint(13.7845144, 121.0723696),
        GeoPoint(13.7845268, 121.0731226),
        GeoPoint(13.7846388, 121.0731789),
        GeoPoint(13.7846551, 121.0733460),
        GeoPoint(13.7841428, 121.0734244),
        GeoPoint(13.7840413, 121.0734291),
        GeoPoint(13.7840438, 121.0738233),
        GeoPoint(13.7834644, 121.0738694),
        GeoPoint(13.7830877, 121.0745961),
        GeoPoint(13.7837669, 121.0752154),
        GeoPoint(13.7844937, 121.0751376),
        GeoPoint(13.7854410, 121.0751458),
        GeoPoint(13.7854846, 121.0754416),
        GeoPoint(13.7852792, 121.0754472),
        GeoPoint(13.7853839, 121.0767831),
        GeoPoint(13.7856521, 121.0767460),
        GeoPoint(13.7864644, 121.0766335),
        GeoPoint(13.7872693, 121.0764189),
        GeoPoint(13.7871326, 121.0749698),
        GeoPoint(13.7875113, 121.0748564),
        GeoPoint(13.7873993, 121.0741175),
        GeoPoint(13.7872607, 121.0741518),
        GeoPoint(13.7872391, 121.0740753),
        GeoPoint(13.7869333, 121.0740899),
        GeoPoint(13.7868431, 121.0728993),
        GeoPoint(13.7867562, 121.0715778),
        GeoPoint(13.7866303, 121.0702760),
        GeoPoint(13.7866058, 121.0701113),
        GeoPoint(13.7866162, 121.0698203),
        GeoPoint(13.7866481, 121.0694220),
        GeoPoint(13.7866597, 121.0693055),
    )

    val south: Double = Boundary.minOf { it.latitude }
    val north: Double = Boundary.maxOf { it.latitude }
    val west: Double = Boundary.minOf { it.longitude }
    val east: Double = Boundary.maxOf { it.longitude }

    /** True inside the outline (ray casting). A point exactly on the edge may go either way. */
    fun contains(point: GeoPoint): Boolean {
        if (point.latitude !in south..north || point.longitude !in west..east) return false
        var inside = false
        var j = Boundary.lastIndex
        for (i in Boundary.indices) {
            val a = Boundary[i]
            val b = Boundary[j]
            if ((a.latitude > point.latitude) != (b.latitude > point.latitude)) {
                val crossLng = a.longitude + (point.latitude - a.latitude) / (b.latitude - a.latitude) * (b.longitude - a.longitude)
                if (point.longitude < crossLng) inside = !inside
            }
            j = i
        }
        return inside
    }
}
