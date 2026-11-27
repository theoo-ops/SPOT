package com.example.spot.ui.explore

import androidx.compose.runtime.Immutable

/**
 * The Filters sheet's choices, on top of the category chips. Defaults show everything.
 * Distance only applies when the app knows the user's precise location; otherwise it is ignored
 * (and the sheet explains why), so a filter can never hide every spot just because location is off.
 */
@Immutable
data class MapFilters(
    /** null = any rating. */
    val minRating: Double? = null,
    /** With a minimum rating: also show spots nobody has rated yet ("New"). */
    val includeUnrated: Boolean = true,
    /** null = any distance. */
    val maxDistanceMeters: Int? = null,
) {
    /** How many filters are on, for the Filters button ("Filters, 2 on"). */
    val activeCount: Int get() = (if (minRating != null) 1 else 0) + (if (maxDistanceMeters != null) 1 else 0)

    val isActive: Boolean get() = activeCount > 0

    /** [distanceMeters] is null when there is no precise location: the distance filter then doesn't apply. */
    fun matches(rating: Double?, distanceMeters: Double?): Boolean {
        val ratingOk = when {
            minRating == null -> true
            rating == null -> includeUnrated
            else -> rating >= minRating
        }
        val distanceOk = maxDistanceMeters == null || distanceMeters == null || distanceMeters <= maxDistanceMeters
        return ratingOk && distanceOk
    }

    companion object {
        val RatingOptions = listOf(3.5, 4.0, 4.5)
        val DistanceOptions = listOf(500, 1_000, 2_000)
    }
}
