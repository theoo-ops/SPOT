package com.example.spot.data.model

data class GeoPoint(val latitude: Double, val longitude: Double)

data class FoodSpot(
    val id: String,
    val name: String,
    /** One or more of FoodCategories.all, in chip order; the first is the main one. */
    val categories: List<String>,
    /** Average of the users' 1–5 star ratings, or null when nobody has rated the spot yet ("New"). */
    val rating: Double?,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    /** Free text ("8:00 AM – 9:00 PM"); empty when unknown (the Details row is hidden then). */
    val hours: String,
    /** Number of ratings behind [rating]; null when nobody has rated it. */
    val reviewCount: Int? = null,
    /** uid of the user who logged the place; only they can edit or remove it. Null for console-made spots. */
    val createdBy: String? = null,
) {
    val location: GeoPoint get() = GeoPoint(latitude, longitude)

    /** "Café, Drinks": what cards and search show. */
    val categoryLabel: String get() = categories.joinToString(", ")
}
