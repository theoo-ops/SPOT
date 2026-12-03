package com.example.spot.ui.place

import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.model.FoodSpot
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.places.PlaceDraft
import com.example.spot.data.places.PlaceProblem
import com.example.spot.data.places.PlaceRepository
import com.example.spot.data.places.PlaceRules
import com.example.spot.data.places.PlaceWriteResult
import com.example.spot.di.AppGraph
import com.example.spot.location.LocationState
import com.example.spot.location.ReferencePoint
import com.example.spot.location.SpotGeo
import com.example.spot.location.UserLocationProvider
import com.example.spot.location.origin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PlaceFormStep { Location, Details }

/** What the user has typed and picked. Saved in the SavedStateHandle, so it survives process death. */
@Immutable
data class PlaceForm(
    val step: PlaceFormStep,
    val name: String = "",
    val categories: List<String> = emptyList(),
    val address: String = "",
    val hours: String = "",
    val stars: Int? = null,
    /** Null until the user confirms a spot on the map. */
    val location: GeoPoint? = null,
    /** After the first Save: errors show from then on, not while typing the first letters. */
    val showErrors: Boolean = false,
    /** The user changed something (an edit restored after process death keeps their changes). */
    val edited: Boolean = false,
) {
    fun toDraft(): PlaceDraft? = location?.let { PlaceDraft(name, categories, it.latitude, it.longitude, address, hours) }

    /** Only what gets saved, to tell "changed" from "the same as before". */
    fun sameFields() = copy(step = PlaceFormStep.Details, showErrors = false, edited = false, stars = null)

    /** Something typed or picked that would be lost by leaving. */
    fun isStarted() = name.isNotBlank() || categories.isNotEmpty() || address.isNotBlank() || hours.isNotBlank() || stars != null

    fun toBundle() = Bundle().apply {
        putString("step", step.name); putString("name", name); putStringArrayList("categories", ArrayList(categories))
        putString("address", address); putString("hours", hours); putInt("stars", stars ?: 0)
        location?.let { putDouble("lat", it.latitude); putDouble("lng", it.longitude) }
        putBoolean("showErrors", showErrors); putBoolean("edited", edited)
    }

    companion object {
        fun fromBundle(b: Bundle) = PlaceForm(
            step = PlaceFormStep.valueOf(b.getString("step") ?: PlaceFormStep.Details.name),
            name = b.getString("name").orEmpty(),
            categories = b.getStringArrayList("categories").orEmpty(),
            address = b.getString("address").orEmpty(),
            hours = b.getString("hours").orEmpty(),
            stars = b.getInt("stars").takeIf { it in 1..5 },
            location = if (b.containsKey("lat")) GeoPoint(b.getDouble("lat"), b.getDouble("lng")) else null,
            showErrors = b.getBoolean("showErrors"),
            edited = b.getBoolean("edited"),
        )
    }
}

@Immutable
data class DuplicateHint(val id: String, val name: String, val meters: Double)

sealed interface PlaceFormUiState {
    data object Loading : PlaceFormUiState

    /** Edit: the place is gone, or it isn't this user's. */
    data object Unavailable : PlaceFormUiState

    @Immutable
    data class Ready(
        val isEdit: Boolean,
        val form: PlaceForm,
        /** Where the map picker opens. */
        val camera: GeoPoint,
        /** The live fix, for "My location" (null without a precise one). */
        val here: GeoPoint?,
        val problems: Set<PlaceProblem>,
        val duplicate: DuplicateHint?,
        /** Every other spot, so the picker shows what is already on SPOT. */
        val others: List<FoodSpot>,
        val saving: Boolean,
        val hasChanges: Boolean,
    ) : PlaceFormUiState
}

sealed interface PlaceFormEvent {
    data class Saved(val id: String, val pending: Boolean, val isEdit: Boolean) : PlaceFormEvent
    data object NotAllowed : PlaceFormEvent
    data object Failed : PlaceFormEvent
}

class PlaceFormViewModel(
    private val handle: SavedStateHandle,
    private val editId: String?,
    prefillName: String?,
    prefillLocation: GeoPoint?,
    spots: FoodSpotRepository,
    private val places: PlaceRepository,
    referencePoints: Flow<ReferencePoint>,
    location: UserLocationProvider,
) : ViewModel() {

    private val form = MutableStateFlow(
        handle.get<Bundle>(FormKey)?.let(PlaceForm::fromBundle) ?: PlaceForm(
            // A place added at the pin (or a long-press) already has its location: straight to the details.
            step = if (editId != null || prefillLocation != null) PlaceFormStep.Details else PlaceFormStep.Location,
            name = prefillName.orEmpty().take(PlaceRules.NameMax),
            location = prefillLocation,
        ),
    )

    /** The place as it was before editing (null when adding); "changes" are measured against it. */
    private val original = MutableStateFlow<PlaceForm?>(null)
    private val loaded = MutableStateFlow(editId == null)
    private val unavailable = MutableStateFlow(false)
    private val saving = MutableStateFlow(false)
    private val events = Channel<PlaceFormEvent>(Channel.BUFFERED)
    val formEvents: Flow<PlaceFormEvent> = events.receiveAsFlow()

    init {
        if (editId != null) viewModelScope.launch { loadForEdit(editId, spots) }
        viewModelScope.launch { form.collect { handle[FormKey] = it.toBundle() } }
    }

    private suspend fun loadForEdit(id: String, spots: FoodSpotRepository) {
        val spot = spots.getSpot(id)
        val uid = places.currentUid.firstOrNull()
        if (spot == null || uid == null || spot.createdBy != uid) {
            unavailable.value = true
            return
        }
        val fromSpot = PlaceForm(
            step = PlaceFormStep.Details, name = spot.name, categories = spot.categories,
            address = spot.address, hours = spot.hours, location = spot.location,
        )
        original.value = fromSpot
        // A restored form (process death) keeps the user's unsaved edits.
        if (!form.value.edited) form.value = fromSpot
        loaded.value = true
    }

    private val start = MutableStateFlow<GeoPoint?>(prefillLocation)

    init {
        viewModelScope.launch {
            // The picker opens on the pin or live location if there is one, else the reference point.
            if (start.value == null) start.value = referencePoints.first().origin ?: SpotGeo.ReferencePoint
        }
    }

    private val inputs = combine(form, original, loaded, unavailable, saving) { f, o, l, u, s -> Inputs(f, o, l, u, s) }

    val uiState: StateFlow<PlaceFormUiState> = combine(inputs, spots.observeSpots().onStart { emit(emptyList()) }, start, location.state) { input, all, camera, here ->
        when {
            input.unavailable -> PlaceFormUiState.Unavailable
            !input.loaded -> PlaceFormUiState.Loading
            else -> {
                val f = input.form
                val others = all.filter { it.id != editId }
                val draft = f.toDraft()
                PlaceFormUiState.Ready(
                    isEdit = editId != null,
                    form = f,
                    camera = f.location ?: camera ?: SpotGeo.ReferencePoint,
                    here = (here as? LocationState.Available)?.takeIf { it.isPrecise }?.point,
                    problems = draft?.let(PlaceRules::problems) ?: setOf(PlaceProblem.BadLocation),
                    duplicate = f.location?.let { at ->
                        PlaceRules.possibleDuplicate(others, f.name, at)?.let { (spot, m) -> DuplicateHint(spot.id, spot.name, m) }
                    },
                    others = others,
                    saving = input.saving,
                    hasChanges = if (editId == null) f.isStarted() else input.original?.let { it.sameFields() != f.sameFields() } ?: false,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaceFormUiState.Loading)

    fun setName(value: String) = edit { it.copy(name = value) }
    /** Tapping a picked category un-picks it; a 4th can't be picked (the chips are disabled). */
    fun toggleCategory(value: String) = edit {
        when {
            value in it.categories -> it.copy(categories = it.categories - value)
            it.categories.size >= PlaceRules.CategoriesMax -> it
            else -> it.copy(categories = it.categories + value)
        }
    }
    fun setAddress(value: String) = edit { it.copy(address = value) }
    fun setHours(value: String) = edit { it.copy(hours = value) }

    /** Tapping the current number of stars again clears the rating (it is optional). */
    fun setStars(value: Int) = edit { it.copy(stars = if (it.stars == value) null else value.coerceIn(1, 5)) }

    /** "Next" on the map picker, or "Done" after "Change location". */
    fun confirmLocation(latitude: Double, longitude: Double) =
        edit { it.copy(location = GeoPoint(latitude, longitude), step = PlaceFormStep.Details) }

    fun changeLocation() = form.update { it.copy(step = PlaceFormStep.Location) }

    /** Back from the picker to the details, when a location was already set. */
    fun backToDetails() = form.update { if (it.location != null) it.copy(step = PlaceFormStep.Details) else it }

    private fun edit(change: (PlaceForm) -> PlaceForm) = form.update { change(it).copy(edited = true) }

    fun save() {
        if (saving.value) return // a second tap while saving does nothing
        val f = form.value
        val draft = f.toDraft()
        if (draft == null || PlaceRules.problems(draft).isNotEmpty()) {
            form.update { it.copy(showErrors = true) }
            return
        }
        saving.value = true
        viewModelScope.launch {
            val result = if (editId == null) places.add(draft, f.stars) else places.update(editId, draft)
            saving.value = false
            events.send(
                when (result) {
                    is PlaceWriteResult.Saved -> PlaceFormEvent.Saved(result.id, result.pending, isEdit = editId != null)
                    PlaceWriteResult.NotAllowed -> PlaceFormEvent.NotAllowed
                    PlaceWriteResult.Invalid, PlaceWriteResult.Failed -> PlaceFormEvent.Failed
                },
            )
        }
    }

    private data class Inputs(
        val form: PlaceForm,
        val original: PlaceForm?,
        val loaded: Boolean,
        val unavailable: Boolean,
        val saving: Boolean,
    )

    companion object {
        private const val FormKey = "placeForm"

        val Factory = viewModelFactory {
            initializer {
                val handle = createSavedStateHandle()
                val lat = handle.get<String>("lat")?.toDoubleOrNull()
                val lng = handle.get<String>("lng")?.toDoubleOrNull()
                PlaceFormViewModel(
                    handle = handle,
                    editId = handle.get<String>("id")?.takeIf { it.isNotBlank() },
                    prefillName = handle.get<String>("name")?.takeIf { it.isNotBlank() },
                    prefillLocation = if (lat != null && lng != null) GeoPoint(lat, lng) else null,
                    spots = AppGraph.foodSpotRepository,
                    places = AppGraph.placeRepository,
                    referencePoints = AppGraph.referencePoints.state,
                    location = AppGraph.userLocationProvider,
                )
            }
        }
    }
}
