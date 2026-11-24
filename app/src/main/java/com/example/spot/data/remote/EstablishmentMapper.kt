package com.example.spot.data.remote

import com.example.spot.data.model.FoodSpot

/** The "establishments" collection: one document per spot, edited by hand in the Firebase console. */
object Establishments {
    const val Collection = "establishments"

    const val Name = "name"               // text, required
    const val Category = "category"       // text, required
    const val Rating = "rating"           // number 0–5, optional (missing = "New")
    const val ReviewCount = "reviewCount" // whole number ≥ 0, optional
    const val Latitude = "latitude"       // number -90–90, required
    const val Longitude = "longitude"     // number -180–180, required
    const val Address = "address"         // text, optional
    const val Hours = "hours"             // text, optional
    const val PhotoUrl = "photoUrl"       // text starting with https://, optional
    const val IsActive = "isActive"       // true/false, required; false hides the spot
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
        val rating = reader.number(Establishments.Rating, required = false, range = 0.0..5.0)
        val reviewCount = reader.wholeNumber(Establishments.ReviewCount)
        val latitude = reader.number(Establishments.Latitude, required = true, range = -90.0..90.0)
        val longitude = reader.number(Establishments.Longitude, required = true, range = -180.0..180.0)
        val address = reader.text(Establishments.Address, required = false)
        val hours = reader.text(Establishments.Hours, required = false)
        val photoUrl = reader.httpsUrl(Establishments.PhotoUrl)
        val isActive = reader.flag(Establishments.IsActive)

        if (problems.isNotEmpty()) return EstablishmentParse.Invalid(problems.joinToString("; "))
        if (isActive != true) return EstablishmentParse.Inactive
        return EstablishmentParse.Valid(
            FoodSpot(
                id = id,
                name = name!!,
                category = category!!,
                rating = rating,
                latitude = latitude!!,
                longitude = longitude!!,
                address = address.orEmpty(),
                hours = hours.orEmpty(),
                photoUrl = photoUrl,
                reviewCount = reviewCount,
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

        fun httpsUrl(key: String): String? = when (val value = data[key]) {
            null -> null
            is String -> value.trim().let { url ->
                when {
                    url.isEmpty() -> null
                    url.startsWith("https://", ignoreCase = true) && url.length > "https://".length -> url
                    else -> problem("$key must start with https://")
                }
            }
            else -> wrongType(key, "text", value)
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
