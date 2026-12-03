package com.example.spot.data.fake

import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.SearchMatching
import com.example.spot.data.model.FoodSpot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for the real backend (previews, tests, DebugData).
 * @param latencyMs simulated network delay; raise it (e.g. 1500) to see Home's loading state.
 */
class FakeFoodSpotRepository(
    spots: List<FoodSpot> = SeedFoodSpots,
    private val latencyMs: Long = 0,
) : FoodSpotRepository {
    private val state = MutableStateFlow(spots)

    override fun observeSpots(): Flow<List<FoodSpot>> = flow {
        if (latencyMs > 0) delay(latencyMs)
        emitAll(state)
    }

    override suspend fun getSpot(id: String): FoodSpot? = state.value.firstOrNull { it.id == id }

    override suspend fun search(query: String, category: String?): List<FoodSpot> {
        if (latencyMs > 0) delay(latencyMs)
        return state.value.filter { (category == null || category in it.categories) && SearchMatching.matches(it, query) }
    }

    /** Adds the spot, or replaces the one with the same id (InMemoryPlaceRepository). */
    fun put(spot: FoodSpot) = state.update { list ->
        if (list.any { it.id == spot.id }) list.map { if (it.id == spot.id) spot else it } else list + spot
    }

    fun delete(id: String) = state.update { list -> list.filterNot { it.id == id } }
}

/**
 * Preview and test data only: never shown to users (the app's places come from Firestore, logged by
 * users). Laid out around SpotGeo.ReferencePoint so the distances look realistic.
 */
val SeedFoodSpots = listOf(
    FoodSpot(
        id = "mang-juans-carinderia", name = "Mang Juan's Carinderia", categories = listOf("Filipino"), rating = 4.6,
        latitude = 13.78581, longitude = 121.07400, // ~200 m N
        address = "Golden Country Homes, BatStateU Alangilan", hours = "8:00 AM – 9:00 PM",
    ),
    FoodSpot(
        id = "cafe-dulce", name = "Café Dulce", categories = listOf("Café"), rating = 4.8,
        latitude = 13.78400, longitude = 121.07724, // ~350 m E
        address = "Alangilan, Batangas City", hours = "7:00 AM – 10:00 PM",
    ),
    FoodSpot(
        id = "pizza-house", name = "Pizza House", categories = listOf("Pizza"), rating = 4.7,
        latitude = 13.78129, longitude = 121.07400, // ~300 m S
        address = "Alangilan, Batangas City", hours = "10:00 AM – 10:00 PM",
    ),
    FoodSpot(
        id = "slice-and-more", name = "Slice & More", categories = listOf("Pizza"), rating = 4.5,
        latitude = 13.78400, longitude = 121.06984, // ~450 m W
        address = "Alangilan, Batangas City", hours = "11:00 AM – 9:00 PM",
    ),
    FoodSpot(
        id = "ricos-pizza", name = "Rico's Pizza", categories = listOf("Pizza"), rating = 4.4,
        latitude = 13.78720, longitude = 121.07727, // ~500 m NE
        address = "Alangilan, Batangas City", hours = "11:00 AM – 11:00 PM",
    ),
    FoodSpot(
        id = "lola-nenas", name = "Lola Nena's Lutong Bahay", categories = listOf("Karinderya"), rating = 4.3,
        latitude = 13.77984, longitude = 121.06975, // ~650 m SW
        address = "Alangilan, Batangas City", hours = "6:00 AM – 2:00 PM",
    ),
    FoodSpot(
        id = "tea-haus", name = "Tea Haus Alangilan", categories = listOf("Milk Tea"), rating = 4.2,
        latitude = 13.79214, longitude = 121.07400, // ~900 m N
        address = "Alangilan, Batangas City", hours = "12:00 PM – 10:00 PM",
    ),
    FoodSpot(
        id = "ihaw-ihaw", name = "Ihaw-Ihaw sa Kanto", categories = listOf("Grill"), rating = 4.1,
        latitude = 13.78400, longitude = 121.08510, // ~1.2 km E
        address = "Alangilan, Batangas City", hours = "4:00 PM – 12:00 AM",
    ),
)
