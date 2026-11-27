package com.example.spot.data.places

import com.example.spot.data.fake.FakeFoodSpotRepository
import com.example.spot.data.model.FoodSpot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

sealed interface PlaceWriteResult {
    /** @param pending true when it is saved on the phone only, and uploads once the phone is back online. */
    data class Saved(val id: String, val pending: Boolean) : PlaceWriteResult

    /** The rules refused: signed out, unverified email, or (edit, remove) not the person who logged it. */
    data object NotAllowed : PlaceWriteResult

    /** The draft broke a limit (the form checks first, so this means the form and the rules disagree). */
    data object Invalid : PlaceWriteResult

    data object Failed : PlaceWriteResult
}

enum class RateResult { Saved, Offline, NotAllowed, Gone, Failed }

/** Logging places and rating them. Reading them stays in FoodSpotRepository. */
interface PlaceRepository {
    /** The signed-in user's uid, to know whose places they are. */
    val currentUid: Flow<String?>

    /** A new place, optionally with the user's own first rating (1–5). */
    suspend fun add(draft: PlaceDraft, stars: Int?): PlaceWriteResult

    /** Only the person who logged it. */
    suspend fun update(id: String, draft: PlaceDraft): PlaceWriteResult

    /** Only the person who logged it. Hides the place for everyone (isActive = false); its ratings stay. */
    suspend fun remove(id: String): PlaceWriteResult

    /** The signed-in user's stars for this spot, or null if they haven't rated it. */
    fun myRating(spotId: String): Flow<Int?>

    /** Needs the internet: the average is updated in one transaction with the rating. */
    suspend fun rate(spotId: String, stars: Int): RateResult
}

/** For DebugData and previews: writes go straight into the fake spot list. */
class InMemoryPlaceRepository(
    private val spots: FakeFoodSpotRepository,
    private val uid: String = "debug-user",
) : PlaceRepository {
    private val ratings = MutableStateFlow<Map<String, Int>>(emptyMap())
    private var nextId = 1

    override val currentUid: Flow<String?> = flowOf(uid)

    override suspend fun add(draft: PlaceDraft, stars: Int?): PlaceWriteResult {
        if (PlaceRules.problems(draft).isNotEmpty()) return PlaceWriteResult.Invalid
        val id = "local-${nextId++}"
        spots.put(draft.toSpot(id, uid, rating = stars?.toDouble(), count = if (stars != null) 1 else null))
        if (stars != null) ratings.value += id to stars
        return PlaceWriteResult.Saved(id, pending = false)
    }

    override suspend fun update(id: String, draft: PlaceDraft): PlaceWriteResult {
        val old = spots.getSpot(id) ?: return PlaceWriteResult.Failed
        if (old.createdBy != uid) return PlaceWriteResult.NotAllowed
        if (PlaceRules.problems(draft).isNotEmpty()) return PlaceWriteResult.Invalid
        spots.put(draft.toSpot(id, uid, old.rating, old.reviewCount))
        return PlaceWriteResult.Saved(id, pending = false)
    }

    override suspend fun remove(id: String): PlaceWriteResult {
        val old = spots.getSpot(id) ?: return PlaceWriteResult.Failed
        if (old.createdBy != uid) return PlaceWriteResult.NotAllowed
        spots.delete(id)
        return PlaceWriteResult.Saved(id, pending = false)
    }

    override fun myRating(spotId: String): Flow<Int?> = ratings.map { it[spotId] }

    override suspend fun rate(spotId: String, stars: Int): RateResult {
        val spot = spots.getSpot(spotId) ?: return RateResult.Gone
        val old = ratings.value[spotId]
        val oldCount = spot.reviewCount ?: 0
        val count = oldCount + if (old == null) 1 else 0
        val sum = (spot.rating ?: 0.0) * oldCount + stars - (old ?: 0)
        spots.put(spot.copy(rating = sum / count, reviewCount = count))
        ratings.value += spotId to stars
        return RateResult.Saved
    }
}

internal fun PlaceDraft.toSpot(id: String, createdBy: String, rating: Double?, count: Int?): FoodSpot {
    val d = PlaceRules.clean(this)
    return FoodSpot(
        id = id, name = d.name, category = d.category.orEmpty(), rating = rating,
        latitude = d.latitude, longitude = d.longitude, address = d.address, hours = d.hours,
        reviewCount = count, createdBy = createdBy,
    )
}
