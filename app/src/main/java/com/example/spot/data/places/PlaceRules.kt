package com.example.spot.data.places

import com.example.spot.data.FoodCategories
import com.example.spot.data.SearchMatching
import com.example.spot.data.model.FoodSpot
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.profile.ProfileName
import com.example.spot.location.Distance

/** What the user fills in on Add a place / Edit place. */
data class PlaceDraft(
    val name: String,
    /** In the order picked; [PlaceRules.clean] puts them in chip order. */
    val categories: List<String>,
    val latitude: Double,
    val longitude: Double,
    val address: String = "",
    val hours: String = "",
) {
    val location: GeoPoint get() = GeoPoint(latitude, longitude)
}

enum class PlaceProblem { NameMissing, NameTooShort, NameTooLong, CategoryMissing, TooManyCategories, AddressTooLong, HoursTooLong, BadLocation }

/**
 * The limits for a logged place, in VISIBLE characters (an emoji counts as one, as in profile names).
 * firebase/firestore.rules counts UTF-16 units instead, so it allows [StorageUnitsPerCharacter] per character.
 */
object PlaceRules {
    const val NameMin = 2
    const val NameMax = 60
    const val AddressMax = 120
    const val HoursMax = 60
    const val CategoriesMax = 3
    const val StorageUnitsPerCharacter = 4

    /** Within this distance, any existing spot may be the same place. */
    const val DuplicateMeters = 40.0

    /** Within this distance, a spot with the same name probably is. */
    const val SameNameMeters = 300.0

    val categories: List<String> get() = FoodCategories.all

    private val Whitespace = "\\s+".toRegex()

    /** Trimmed, inner runs of spaces and line breaks collapsed to one space. */
    fun clean(draft: PlaceDraft) = draft.copy(
        name = cleanText(draft.name),
        address = cleanText(draft.address),
        hours = cleanText(draft.hours),
        categories = draft.categories.distinct().sortedBy { categories.indexOf(it) },
    )

    fun cleanText(text: String) = text.replace(Whitespace, " ").trim()

    fun length(text: String) = ProfileName.length(text)

    /** Over [max] visible characters, or too long for the rules (a name of 60 family emoji is 480 units). */
    private fun tooLong(text: String, max: Int) = length(text) > max || text.length > max * StorageUnitsPerCharacter

    /** Checked on the cleaned draft; empty = ready to save. */
    fun problems(draft: PlaceDraft): Set<PlaceProblem> = buildSet {
        val d = clean(draft)
        val nameLength = length(d.name)
        when {
            nameLength == 0 -> add(PlaceProblem.NameMissing)
            nameLength < NameMin -> add(PlaceProblem.NameTooShort)
            tooLong(d.name, NameMax) -> add(PlaceProblem.NameTooLong)
        }
        if (d.categories.isEmpty() || d.categories.any { it !in categories }) add(PlaceProblem.CategoryMissing)
        if (d.categories.size > CategoriesMax) add(PlaceProblem.TooManyCategories)
        if (tooLong(d.address, AddressMax)) add(PlaceProblem.AddressTooLong)
        if (tooLong(d.hours, HoursMax)) add(PlaceProblem.HoursTooLong)
        val validPoint = d.latitude.isFinite() && d.longitude.isFinite() &&
            d.latitude in -90.0..90.0 && d.longitude in -180.0..180.0
        if (!validPoint) add(PlaceProblem.BadLocation)
    }

    /**
     * The spot this draft most likely duplicates, or null: any spot within [DuplicateMeters], or one with
     * the same name (ignoring case and accents) within [SameNameMeters]. The nearest one wins.
     * [ignoreId] is the place being edited.
     */
    fun possibleDuplicate(spots: List<FoodSpot>, name: String, at: GeoPoint, ignoreId: String? = null): Pair<FoodSpot, Double>? {
        val wanted = SearchMatching.normalize(name)
        return spots.asSequence()
            .filter { it.id != ignoreId }
            .map { it to Distance.meters(at, it.location) }
            .filter { (spot, meters) ->
                meters <= DuplicateMeters ||
                    (wanted.isNotEmpty() && meters <= SameNameMeters && SearchMatching.normalize(spot.name) == wanted)
            }
            .minByOrNull { it.second }
    }
}
