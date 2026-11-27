package com.example.spot.data.model

data class GeoPoint(val latitude: Double, val longitude: Double)

data class FoodSpot(
    val id: String,
    val name: String,
    val category: String,
    /** Average rating, or null when nobody has rated the spot yet. */
    val rating: Double?,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    /** Free text ("8:00 AM – 9:00 PM"); empty when unknown (the Details row is hidden then). */
    val hours: String,
    /** An https image URL (Firebase Storage or any host). Null = no photo: the fork-and-knife placeholder. */
    val photoUrl: String? = null,
    /** Number of ratings behind [rating]; null when unknown (Details hides "(120 reviews)"). */
    val reviewCount: Int? = null,
) {
    val location: GeoPoint get() = GeoPoint(latitude, longitude)
}
