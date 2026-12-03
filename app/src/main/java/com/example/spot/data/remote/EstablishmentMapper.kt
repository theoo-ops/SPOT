package com.example.spot.data.remote

import com.example.spot.data.model.FoodSpot

/**
 * The "establishments" collection: one document per place, logged by users in the app
 * (see FirestorePlaceRepository). firebase/firestore.rules checks every write.
 */
object Establishments {
    const val Collection = "establishments"

    const val Name = "name"               // text, required
    const val Category = "category"       // text, required: the main (first) category, kept for older app versions
    const val Categories = "categories"   // array of text, 1–3 of the chips; missing on older places = [category]
    const val RatingSum = "ratingSum"     // whole number ≥ 0: the sum of every user's stars (missing = 0)
    const val RatingCount = "ratingCount" // whole number ≥ 0: how many users rated it (missing = 0, "New")
    const val Latitude = "latitude"       // number -90–90, required
    const val Longitude = "longitude"     // number -180–180, required
    const val Address = "address"         // text, optional
    const val Hours = "hours"             // text, optional
    const val IsActive = "isActive"       // true/false, required; false hides the spot (also how "Remove" works)
    const val CreatedBy = "createdBy"     // text: uid of the user who logged it
    const val CreatedAt = "createdAt"     // timestamp, set by the server
    const val UpdatedAt = "updatedAt"     // timestamp, set by the server on every edit

    /** establishments/{id}/ratings/{uid} = { stars: 1–5, updatedAt }: one rating per user. */
    const val Ratings = "ratings"
    const val Stars = "stars"
}

sealed interface EstablishmentParse {
    data class Valid(val spot: FoodSpot) : EstablishmentParse

    /** isActive is false: hidden on purpose, not an error. */
    data object Inactive : EstablishmentParse

    /** Missing or wrongly typed fields; the reason names each field, for the log. */
    data class Invalid(val reason: String) : EstablishmentParse
}

/**
 * Document data (as Firestore returns it: String, Long, Double, Boolean, maps, lists...) to a
 * FoodSpot. Never throws: a document typed wrong in the console is reported as [Invalid] and
 * skipped, so one bad document can't take the list down.
 */
object EstablishmentMapper {

    fun parse(id: String, data: Map<String, Any?>?): EstablishmentParse {
        if (data == null) return EstablishmentParse.Invalid("the document has no fields")
        val problems = mutableListOf<String>()
        val reader = FieldReader(data, problems)

        val name = reader.text(Establishments.Name, required = true)
        val category = reader.text(Establishments.Category, required = true)
        val categories = reader.textList(Establishments.Categories) ?: listOfNotNull(category)
        val ratingSum = reader.wholeNumber(Establishments.RatingSum) ?: 0
        val ratingCount = reader.wholeNumber(Establishments.RatingCount) ?: 0
        val latitude = reader.number(Establishments.Latitude, required = true, range = -90.0..90.0)
        val longitude = reader.number(Establishments.Longitude, required = true, range = -180.0..180.0)
        val address = reader.text(Establishments.Address, required = false)
        val hours = reader.text(Establishments.Hours, required = false)
        val createdBy = reader.text(Establishments.CreatedBy, required = false)
        val isActive = reader.flag(Establishments.IsActive)
        // Every rating is 1–5 stars, so the sum must lie between count and 5 × count.
        if (problems.isEmpty() && ratingSum.toLong() !in ratingCount.toLong()..ratingCount * 5L) {
            problems += "${Establishments.RatingSum} is $ratingSum, impossible for ${Establishments.RatingCount} $ratingCount"
        }

        if (problems.isNotEmpty()) return EstablishmentParse.Invalid(problems.joinToString("; "))
        if (isActive != true) return EstablishmentParse.Inactive
        return EstablishmentParse.Valid(
            FoodSpot(
                id = id,
                name = name!!,
                categories = categories,
                rating = if (ratingCount > 0) ratingSum.toDouble() / ratingCount else null,
                latitude = latitude!!,
                longitude = longitude!!,
                address = address.orEmpty(),
                hours = hours.orEmpty(),
                reviewCount = ratingCount.takeIf { it > 0 },
                createdBy = createdBy,
            ),
        )
    }

    /** Reads one field at a time and records what is wrong with it. */
    private class FieldReader(private val data: Map<String, Any?>, private val problems: MutableList<String>) {

        fun text(key: String, required: Boolean): String? = when (val value = data[key]) {
            null -> missing(key, required)
            is String -> value.trim().ifEmpty { if (required) problem("$key is empty") else null }
            else -> wrongType(key, "text", value)
        }

        /** Null when missing; otherwise a non-empty array of non-empty text. */
        fun textList(key: String): List<String>? = when (val value = data[key]) {
            null -> null
            is List<*> -> value.map { (it as? String)?.trim().orEmpty() }
                .takeIf { it.isNotEmpty() && it.none(String::isEmpty) }
                ?: problem("$key should be a non-empty array of text")
            else -> wrongType(key, "an array of text", value)
        }

        fun number(key: String, required: Boolean, range: ClosedFloatingPointRange<Double>): Double? = when (val value = data[key]) {
            null -> missing(key, required)
            is Number -> value.toDouble().takeIf { it.isFinite() && it in range }
                ?: problem("$key is $value, outside ${range.start.clean()}–${range.endInclusive.clean()}")
            else -> wrongType(key, "a number", value)
        }

        fun wholeNumber(key: String): Int? = when (val value = data[key]) {
            null -> null
            is Number -> value.toDouble().takeIf { it.isFinite() && it >= 0 && it == Math.floor(it) && it <= Int.MAX_VALUE }?.toInt()
                ?: problem("$key is $value, not a whole number of 0 or more")
            else -> wrongType(key, "a whole number", value)
        }

        fun flag(key: String): Boolean? = when (val value = data[key]) {
            null -> missing(key, required = true)
            is Boolean -> value
            else -> wrongType(key, "true or false", value)
        }

        private fun <T> missing(key: String, required: Boolean): T? = if (required) problem("$key is missing") else null

        private fun <T> wrongType(key: String, expected: String, value: Any): T? =
            problem("$key should be $expected, not ${typeName(value)}")

        private fun <T> problem(message: String): T? {
            problems += message
            return null
        }

        private fun typeName(value: Any): String = when (value) {
            is String -> "text"
            is Number -> "a number"
            is Boolean -> "true/false"
            is Map<*, *> -> "a map"
            is List<*> -> "an array"
            else -> value::class.simpleName ?: "another type" // Timestamp, GeoPoint, reference...
        }

        private fun Double.clean() = if (this == Math.floor(this)) toLong().toString() else toString()
    }
}
