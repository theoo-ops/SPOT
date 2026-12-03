package com.example.spot.data.places

import com.example.spot.data.fake.FakeFoodSpotRepository
import com.example.spot.data.model.FoodSpot
import com.example.spot.data.model.GeoPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** break-ui for what users type when they log a place. */
class PlaceRulesTest {

    private val good = PlaceDraft("Kusina ni Aling Rosario", listOf("Karinderya"), 13.785169, 121.072485, "Neptune St", "8 AM – 9 PM")

    @Test fun aNormalPlaceIsFine() = assertEquals(emptySet<PlaceProblem>(), PlaceRules.problems(good))

    @Test fun onlyTheNameAndCategoryAreRequired() =
        assertEquals(emptySet<PlaceProblem>(), PlaceRules.problems(good.copy(address = "", hours = "")))

    @Test fun nameLimits() {
        assertEquals(setOf(PlaceProblem.NameMissing), PlaceRules.problems(good.copy(name = "   \n ")))
        assertEquals(setOf(PlaceProblem.NameTooShort), PlaceRules.problems(good.copy(name = " J ")))
        assertTrue(PlaceRules.problems(good.copy(name = "Jo")).isEmpty())
        assertTrue(PlaceRules.problems(good.copy(name = "a".repeat(60))).isEmpty())
        assertEquals(setOf(PlaceProblem.NameTooLong), PlaceRules.problems(good.copy(name = "a".repeat(61))))
    }

    @Test fun emojiCountAsOneCharacter() {
        assertTrue(PlaceRules.problems(good.copy(name = "🍜".repeat(60))).isEmpty()) // 120 units: fits the rules' 240
        val family = "👨‍👩‍👧" // 8 UTF-16 units, 1 visible character
        assertTrue(PlaceRules.problems(good.copy(name = family.repeat(30))).isEmpty()) // 240 units: exactly the limit
        // 60 visible characters but 480 units: the rules would refuse it, so the form says so first.
        assertEquals(setOf(PlaceProblem.NameTooLong), PlaceRules.problems(good.copy(name = family.repeat(60))))
    }

    @Test fun spacesAndLineBreaksAreCollapsed() {
        val cleaned = PlaceRules.clean(good.copy(name = "  Kape \n\n  ni   Juan ", hours = "\t8 AM  "))
        assertEquals("Kape ni Juan", cleaned.name)
        assertEquals("8 AM", cleaned.hours)
    }

    @Test fun categoryMustBeOneOfTheChips() {
        assertEquals(setOf(PlaceProblem.CategoryMissing), PlaceRules.problems(good.copy(categories = emptyList())))
        assertEquals(setOf(PlaceProblem.CategoryMissing), PlaceRules.problems(good.copy(categories = listOf("Dessert"))))
        assertEquals(setOf(PlaceProblem.CategoryMissing), PlaceRules.problems(good.copy(categories = listOf("Café", "Dessert"))))
    }

    @Test fun upToThreeCategories() {
        assertEquals(emptySet<PlaceProblem>(), PlaceRules.problems(good.copy(categories = listOf("Drinks"))))
        assertEquals(emptySet<PlaceProblem>(), PlaceRules.problems(good.copy(categories = listOf("Café", "Drinks", "Bakery"))))
        assertEquals(
            setOf(PlaceProblem.TooManyCategories),
            PlaceRules.problems(good.copy(categories = listOf("Café", "Drinks", "Bakery", "Pizza"))),
        )
    }

    @Test fun categoriesAreSavedInChipOrderWithoutRepeats() {
        val cleaned = PlaceRules.clean(good.copy(categories = listOf("Bakery", "Café", "Drinks", "Café")))
        assertEquals(listOf("Café", "Drinks", "Bakery"), cleaned.categories)
    }

    @Test fun longAddressAndHours() {
        assertEquals(setOf(PlaceProblem.AddressTooLong), PlaceRules.problems(good.copy(address = "x".repeat(121))))
        assertEquals(setOf(PlaceProblem.HoursTooLong), PlaceRules.problems(good.copy(hours = "x".repeat(61))))
    }

    @Test fun impossibleLocations() {
        assertEquals(setOf(PlaceProblem.BadLocation), PlaceRules.problems(good.copy(latitude = 91.0)))
        assertEquals(setOf(PlaceProblem.BadLocation), PlaceRules.problems(good.copy(longitude = Double.NaN)))
    }

    private fun spot(id: String, name: String, lat: Double) =
        FoodSpot(id, name, listOf("Café"), null, lat, 121.072485, "", "")

    @Test fun duplicates() {
        val here = GeoPoint(13.785169, 121.072485)
        val near = spot("near", "Something Else", 13.785169 + 20 / 110_574.0)     // 20 m away
        val sameName = spot("same", "Café Dulce", 13.785169 + 200 / 110_574.0)    // 200 m, same name
        val far = spot("far", "Café Dulce", 13.785169 + 900 / 110_574.0)          // 900 m, same name
        assertEquals("near", PlaceRules.possibleDuplicate(listOf(near, sameName, far), "New place", here)?.first?.id)
        assertEquals("same", PlaceRules.possibleDuplicate(listOf(sameName, far), "cafe  dulce", here)?.first?.id) // case, accents
        assertNull(PlaceRules.possibleDuplicate(listOf(sameName, far), "Pizza House", here))
        assertNull(PlaceRules.possibleDuplicate(listOf(near), "x", here, ignoreId = "near")) // the place being edited
    }

    @Test fun inMemoryRatingsKeepTheAverage() = runBlocking {
        val spots = FakeFoodSpotRepository(emptyList())
        val places = InMemoryPlaceRepository(spots, uid = "me")
        val id = (places.add(good, stars = 4) as PlaceWriteResult.Saved).id
        assertEquals(4.0, spots.getSpot(id)!!.rating!!, 0.0)
        assertEquals(RateResult.Saved, places.rate(id, 2)) // changing my rating, not adding a second one
        assertEquals(1, spots.getSpot(id)!!.reviewCount)
        assertEquals(2.0, spots.getSpot(id)!!.rating!!, 0.0)
        assertEquals(2, places.myRating(id).first())
        assertEquals(RateResult.Gone, places.rate("missing", 5))
    }

    @Test fun onlyTheCreatorEditsAndRemoves() = runBlocking {
        val spots = FakeFoodSpotRepository(listOf(spot("theirs", "Theirs", 13.78).copy(createdBy = "someone")))
        val places = InMemoryPlaceRepository(spots, uid = "me")
        assertEquals(PlaceWriteResult.NotAllowed, places.update("theirs", good))
        assertEquals(PlaceWriteResult.NotAllowed, places.remove("theirs"))
        val mine = (places.add(good, stars = null) as PlaceWriteResult.Saved).id
        assertNull(spots.getSpot(mine)!!.rating) // "New"
        assertTrue(places.update(mine, good.copy(name = "Renamed")) is PlaceWriteResult.Saved)
        assertEquals("Renamed", spots.getSpot(mine)!!.name)
        assertTrue(places.remove(mine) is PlaceWriteResult.Saved)
        assertNull(spots.getSpot(mine))
        assertEquals(PlaceWriteResult.Invalid, places.add(good.copy(name = ""), stars = null))
    }
}
