package com.example.spot.ui.place

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.places.PlaceProblem
import com.example.spot.data.places.PlaceRules
import com.example.spot.location.Distance
import com.example.spot.ui.components.CategoryChip
import com.example.spot.ui.explore.ExploreMotion
import com.example.spot.ui.explore.MutedMapStyle
import com.example.spot.ui.explore.SpotNameMarker
import com.example.spot.ui.explore.SpotPin
import com.example.spot.ui.explore.pinCoordinates
import com.example.spot.ui.explore.toLatLng
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.motion.rememberPressScale
import com.example.spot.ui.theme.StarYellow
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.launch

/** What the place form tells the screen it returns to. */
enum class PlaceMessage { Added, AddedPending, Updated, UpdatedPending }

@Composable
fun PlaceFormRoute(
    onClose: () -> Unit,
    onSaved: (id: String, message: PlaceMessage) -> Unit,
    onOpenSpot: (String) -> Unit,
    viewModel: PlaceFormViewModel = viewModel(factory = PlaceFormViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val msgNotAllowed = stringResource(R.string.place_msg_not_allowed)
    val msgFailed = stringResource(R.string.place_msg_failed)
    LaunchedEffect(viewModel) {
        viewModel.formEvents.collect { event ->
            when (event) {
                is PlaceFormEvent.Saved -> onSaved(
                    event.id,
                    when {
                        event.isEdit && event.pending -> PlaceMessage.UpdatedPending
                        event.isEdit -> PlaceMessage.Updated
                        event.pending -> PlaceMessage.AddedPending
                        else -> PlaceMessage.Added
                    },
                )
                PlaceFormEvent.NotAllowed -> launch { snackbarHost.showSnackbar(msgNotAllowed, withDismissAction = true) }
                PlaceFormEvent.Failed -> launch { snackbarHost.showSnackbar(msgFailed, withDismissAction = true) }
            }
        }
    }
    PlaceFormScreen(
        state = state,
        snackbarHost = snackbarHost,
        onClose = onClose,
        onName = viewModel::setName,
        onCategory = viewModel::setCategory,
        onAddress = viewModel::setAddress,
        onHours = viewModel::setHours,
        onStars = viewModel::setStars,
        onConfirmLocation = viewModel::confirmLocation,
        onChangeLocation = viewModel::changeLocation,
        onBackToDetails = viewModel::backToDetails,
        onSave = viewModel::save,
        onOpenSpot = onOpenSpot,
    )
}

@Composable
fun PlaceFormScreen(
    state: PlaceFormUiState,
    snackbarHost: SnackbarHostState,
    onClose: () -> Unit,
    onName: (String) -> Unit,
    onCategory: (String) -> Unit,
    onAddress: (String) -> Unit,
    onHours: (String) -> Unit,
    onStars: (Int) -> Unit,
    onConfirmLocation: (Double, Double) -> Unit,
    onChangeLocation: () -> Unit,
    onBackToDetails: () -> Unit,
    onSave: () -> Unit,
    onOpenSpot: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val ready = state as? PlaceFormUiState.Ready
    // Leaving with something typed asks first; an untouched form just closes.
    val close: () -> Unit = { if (ready?.hasChanges == true) confirmDiscard = true else onClose() }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (state) {
            PlaceFormUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            PlaceFormUiState.Unavailable -> UnavailableContent(onClose)
            is PlaceFormUiState.Ready -> when (state.form.step) {
                PlaceFormStep.Location -> {
                    val back = if (state.form.location != null) onBackToDetails else close
                    BackHandler(onBack = back)
                    LocationStep(state, onBack = back, onConfirm = onConfirmLocation)
                }
                PlaceFormStep.Details -> {
                    BackHandler(onBack = close)
                    DetailsStep(
                        state, onClose = close, onName = onName, onCategory = onCategory, onAddress = onAddress,
                        onHours = onHours, onStars = onStars, onChangeLocation = onChangeLocation, onSave = onSave,
                        onOpenSpot = onOpenSpot,
                    )
                }
            }
        }
        SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).imePadding().padding(8.dp))
    }

    if (confirmDiscard) {
        val isEdit = ready?.isEdit == true
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(if (isEdit) R.string.place_discard_edit_title else R.string.place_discard_title)) },
            text = { Text(stringResource(R.string.place_discard_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onClose() }) {
                    Text(stringResource(R.string.place_discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.place_keep_editing)) } },
        )
    }
}

// ---------- Step 1: where is it? ----------

/**
 * The map moves under a fixed pin, so the pin's tip is always exactly the chosen point (no fiddly
 * dragging). The pin lifts while the map moves and settles when it stops. Existing spots show, so a
 * place that is already on SPOT is easy to notice.
 */
@Composable
private fun LocationStep(state: PlaceFormUiState.Ready, onBack: () -> Unit, onConfirm: (Double, Double) -> Unit) {
    val animate = LocalAnimationsEnabled.current
    val scope = rememberCoroutineScope()
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(state.camera.toLatLng(), PickerZoom)
    }
    val showNames by remember { derivedStateOf { camera.position.zoom >= ExploreMotion.NameZoom } }
    Column(Modifier.fillMaxSize()) {
        FormTopBar(
            title = R.string.place_pick_title,
            onNavigate = onBack,
            navigateIsBack = state.form.location != null,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (LocalInspectionMode.current) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh))
            } else {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = camera,
                    contentDescription = stringResource(R.string.place_pick_map_description),
                    properties = remember { MapProperties(mapStyleOptions = MapStyleOptions(MutedMapStyle)) },
                    uiSettings = remember {
                        MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = false, mapToolbarEnabled = false, indoorLevelPickerEnabled = false)
                    },
                ) {
                    state.others.forEach { spot ->
                        key(spot.id) {
                            MarkerComposable(
                                spot.id,
                                state = rememberUpdatedMarkerState(spot.location.toLatLng()),
                                title = spot.name,
                                contentDescription = spot.name,
                                alpha = 0.6f, // context, not targets
                                onClick = { false }, // shows the name
                            ) { SpotPin(selected = false) }
                            if (showNames) SpotNameMarker(spot.id, spot.name, spot.location.toLatLng(), alpha = 0.6f, onClick = { false })
                        }
                    }
                }
            }
            // The fixed pin: its tip (bottom center of the icon) sits on the map's center.
            val lift by animateDpAsState(
                targetValue = if (camera.isMoving && animate) 10.dp else 0.dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "pinLift",
            )
            Box(Modifier.align(Alignment.Center).size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)))
            Icon(
                Icons.Filled.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, (-(PinIconSize / 2) - lift + 4.dp).roundToPx()) } // read while placing: no recomposition per frame
                    .size(PinIconSize),
            )
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.place_pick_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    state.here?.let { here ->
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val update = CameraUpdateFactory.newLatLngZoom(here.toLatLng(), PickerZoom)
                                    if (animate) camera.animate(update) else camera.move(update)
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_my_location), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.place_my_location))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    PrimaryButton(
                        text = stringResource(if (state.form.location != null) R.string.place_pick_done else R.string.place_pick_next),
                        onClick = { camera.position.target.let { onConfirm(it.latitude, it.longitude) } },
                    )
                }
            }
        }
    }
}

// ---------- Step 2: the details ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsStep(
    state: PlaceFormUiState.Ready,
    onClose: () -> Unit,
    onName: (String) -> Unit,
    onCategory: (String) -> Unit,
    onAddress: (String) -> Unit,
    onHours: (String) -> Unit,
    onStars: (Int) -> Unit,
    onChangeLocation: () -> Unit,
    onSave: () -> Unit,
    onOpenSpot: (String) -> Unit,
) {
    val form = state.form
    val problems = if (form.showErrors) state.problems else emptySet()
    val nameFocus = remember { FocusRequester() }
    // The first Save with a bad name puts the cursor there (TalkBack reads its error).
    LaunchedEffect(form.showErrors, state.problems) {
        if (form.showErrors && state.problems.any { it.isNameProblem() }) nameFocus.requestFocus()
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        FormTopBar(title = if (state.isEdit) R.string.place_edit_title else R.string.place_add_title, onNavigate = onClose, navigateIsBack = false)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            form.location?.let { LocationRow(it, onChangeLocation) }

            LimitedField(
                value = form.name,
                onValueChange = onName,
                label = R.string.place_name,
                placeholder = R.string.place_name_hint,
                max = PlaceRules.NameMax,
                error = problems.firstOrNull { it.isNameProblem() },
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.focusRequester(nameFocus),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.place_category), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlaceRules.categories.forEach { c -> CategoryChip(c, selected = c == form.category, onClick = { onCategory(c) }) }
                }
                if (PlaceProblem.CategoryMissing in problems) ErrorText(R.string.place_error_category)
            }

            LimitedField(
                value = form.address,
                onValueChange = onAddress,
                label = R.string.place_address,
                placeholder = R.string.place_address_hint,
                max = PlaceRules.AddressMax,
                error = PlaceProblem.AddressTooLong.takeIf { it in problems },
                capitalization = KeyboardCapitalization.Sentences,
            )
            LimitedField(
                value = form.hours,
                onValueChange = onHours,
                label = R.string.place_hours,
                placeholder = R.string.place_hours_hint,
                max = PlaceRules.HoursMax,
                error = PlaceProblem.HoursTooLong.takeIf { it in problems },
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Done,
            )

            if (!state.isEdit) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.place_rating), style = MaterialTheme.typography.titleSmall)
                    StarPicker(stars = form.stars, onStars = onStars)
                }
            }

            state.duplicate?.let { DuplicateCard(it, onOpenSpot) }
            Spacer(Modifier.height(8.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton(
                text = stringResource(
                    when {
                        state.saving -> R.string.place_saving
                        state.isEdit -> R.string.place_save_edit
                        else -> R.string.place_save
                    },
                ),
                onClick = onSave,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun PlaceProblem.isNameProblem() =
    this == PlaceProblem.NameMissing || this == PlaceProblem.NameTooShort || this == PlaceProblem.NameTooLong

@Composable
private fun LocationRow(at: GeoPoint, onChange: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_place), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.place_location_set), style = MaterialTheme.typography.titleSmall)
            Text(pinCoordinates(at.latitude, at.longitude), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onChange, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.place_change_location)) }
    }
}

/**
 * A text field with a limit in visible characters. Typing past it is allowed (pasting a long text
 * must not silently cut it); the counter turns red and Save explains. The counter appears near the end.
 */
@Composable
private fun LimitedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    placeholder: Int,
    max: Int,
    error: PlaceProblem?,
    capitalization: KeyboardCapitalization,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
) {
    val length = PlaceRules.length(value)
    val over = length > max
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        placeholder = { Text(stringResource(placeholder)) },
        singleLine = true,
        isError = error != null || over,
        supportingText = when {
            error != null -> ({ Text(problemText(error, max)) })
            length >= max * 3 / 4 -> ({ Text(stringResource(R.string.place_counter, length, max)) })
            else -> null
        },
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun problemText(problem: PlaceProblem, max: Int): String = when (problem) {
    PlaceProblem.NameMissing -> stringResource(R.string.place_error_name_missing)
    PlaceProblem.NameTooShort -> pluralStringResource(R.plurals.place_error_name_short, PlaceRules.NameMin, PlaceRules.NameMin)
    PlaceProblem.NameTooLong, PlaceProblem.AddressTooLong, PlaceProblem.HoursTooLong -> pluralStringResource(R.plurals.place_error_too_long, max, max)
    PlaceProblem.CategoryMissing -> stringResource(R.string.place_error_category)
    PlaceProblem.BadLocation -> stringResource(R.string.place_msg_failed)
}

@Composable
private fun ErrorText(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

/** Five 48dp stars. Tapping the current number again clears it. */
@Composable
internal fun StarPicker(stars: Int?, onStars: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(modifier) {
        for (n in 1..5) {
            val on = stars != null && n <= stars
            val description = pluralStringResource(R.plurals.place_cd_star, n, n)
            IconButton(
                onClick = { onStars(n) },
                enabled = enabled,
                modifier = Modifier.semantics {
                    contentDescription = description
                    selected = stars == n
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = if (on) StarYellow else MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

@Composable
private fun DuplicateCard(hint: DuplicateHint, onOpenSpot: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(
            stringResource(R.string.place_duplicate_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Text(
            stringResource(R.string.place_duplicate_body, hint.name, Distance.formatShort(hint.meters)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 8.dp),
        )
        Row(
            Modifier
                .align(Alignment.End)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { onOpenSpot(hint.id) }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.place_duplicate_open), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

// ---------- Shared ----------

@Composable
private fun FormTopBar(title: Int, onNavigate: () -> Unit, navigateIsBack: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onNavigate) {
            Icon(
                if (navigateIsBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                contentDescription = stringResource(if (navigateIsBack) R.string.cd_back else R.string.place_cd_close),
            )
        }
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        interactionSource = interaction,
        contentPadding = PaddingValues(horizontal = 24.dp),
        modifier = modifier.heightIn(min = 52.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun UnavailableContent(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.place_unavailable_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.place_unavailable_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onClose, shape = CircleShape) { Text(stringResource(R.string.details_go_back)) }
    }
}

private const val PickerZoom = 18f
private val PinIconSize = 48.dp
