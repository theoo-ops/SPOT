package com.example.spot.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spot.R
import com.example.spot.data.places.RateResult
import com.example.spot.ui.place.PlaceMessage
import kotlinx.coroutines.launch

@Composable
fun DetailsRoute(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    message: PlaceMessage?,
    onMessageShown: () -> Unit,
    viewModel: DetailsViewModel = viewModel(factory = DetailsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noMapsApp = stringResource(R.string.details_no_maps_app)
    val resources = LocalResources.current

    // "Place added" and friends, handed over by the place form.
    LaunchedEffect(message) {
        if (message != null) {
            onMessageShown() // first: a rotation mid-snackbar must not show it twice
            scope.launch { snackbarHost.showSnackbar(resources.getString(message.text()), withDismissAction = true) }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.detailsEvents.collect { event ->
            when (event) {
                is DetailsEvent.Rated -> {
                    snackbarHost.currentSnackbarData?.dismiss()
                    launch { snackbarHost.showSnackbar(resources.getString(event.result.text()), withDismissAction = true) }
                }
                DetailsEvent.Removed -> onBack()
                DetailsEvent.RemoveFailed -> launch {
                    snackbarHost.showSnackbar(resources.getString(R.string.details_msg_remove_failed), withDismissAction = true)
                }
            }
        }
    }
    DetailsScreen(
        state = state,
        snackbarHost = snackbarHost,
        onBack = onBack,
        onToggleSaved = viewModel::toggleSaved,
        onGetDirections = { spot ->
            if (!openDirections(context, spot.latitude, spot.longitude)) {
                scope.launch { snackbarHost.showSnackbar(noMapsApp) }
            }
        },
        onRate = viewModel::rate,
        onEdit = { (state as? DetailsUiState.Loaded)?.let { onEdit(it.spot.id) } },
        onRemove = viewModel::remove,
    )
}

private fun PlaceMessage.text() = when (this) {
    PlaceMessage.Added -> R.string.place_msg_added
    PlaceMessage.AddedPending -> R.string.place_msg_added_pending
    PlaceMessage.Updated -> R.string.place_msg_updated
    PlaceMessage.UpdatedPending -> R.string.place_msg_updated_pending
}

private fun RateResult.text() = when (this) {
    RateResult.Saved -> R.string.details_msg_rated
    RateResult.Offline -> R.string.details_msg_rate_offline
    RateResult.Gone -> R.string.details_msg_gone
    RateResult.NotAllowed, RateResult.Failed -> R.string.details_msg_rate_failed
}

/**
 * Full screen, edge to edge: the map runs behind the status bar, so this screen handles its own
 * insets (SpotApp gives it no padding). Map and details scroll; Get Directions stays pinned.
 */
@Composable
fun DetailsScreen(
    state: DetailsUiState,
    snackbarHost: SnackbarHostState,
    onBack: () -> Unit,
    onToggleSaved: () -> Unit,
    onGetDirections: (SpotDetails) -> Unit,
    modifier: Modifier = Modifier,
    onRate: (Int) -> Unit = {},
    onEdit: () -> Unit = {},
    onRemove: () -> Unit = {},
) {
    val horizontalSafe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topBarHeight = statusTop + TopBarHeight
    val loaded = state as? DetailsUiState.Loaded
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        val heroHeight = maxHeight * HeroFraction // landscape and split screen: shorter map, more room for details
        val scroll = rememberScrollState()
        val density = LocalDensity.current
        // Once the map has scrolled up under the buttons, give the status bar a plain background.
        val collapsed by remember(heroHeight, topBarHeight) {
            derivedStateOf { scroll.value >= with(density) { (heroHeight - topBarHeight).toPx() } }
        }

        when (state) {
            DetailsUiState.NotFound -> NotFoundContent(onBack, Modifier.windowInsetsPadding(horizontalSafe))
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        if (loaded != null) {
                            DetailsHero(loaded.spot, heroHeight)
                            DetailsBody(
                                spot = loaded.spot,
                                myStars = loaded.myStars,
                                rating = loaded.rating,
                                isMine = loaded.isMine,
                                onRate = onRate,
                                onEdit = onEdit,
                                onRemove = { confirmRemove = true },
                                modifier = Modifier.windowInsetsPadding(horizontalSafe),
                            )
                        } else {
                            LoadingContent(heroHeight, Modifier.windowInsetsPadding(horizontalSafe))
                        }
                    }
                    SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(horizontalSafe).padding(8.dp))
                }
                if (loaded != null) {
                    DetailsActions(
                        showTopDivider = scroll.canScrollForward, // more content hides behind the actions
                        onGetDirections = { onGetDirections(loaded.spot) },
                        modifier = Modifier.windowInsetsPadding(horizontalSafe),
                    )
                }
            }
        }

        // Pinned back and heart, over the map (or over a plain bar once it scrolled away).
        if (collapsed && state !is DetailsUiState.NotFound) {
            Box(
                Modifier.fillMaxWidth().height(topBarHeight).background(MaterialTheme.colorScheme.surfaceContainerLowest),
            ) {
                HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(horizontalSafe)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BackButton(onBack)
            if (loaded != null) {
                HeartButton(saved = loaded.isSaved, name = loaded.spot.name, onToggle = onToggleSaved)
            } else {
                Spacer(Modifier)
            }
        }
    }

    if (confirmRemove && loaded != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.details_remove_title)) },
            text = { Text(stringResource(R.string.details_remove_body, loaded.spot.name)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemove() }) {
                    Text(stringResource(R.string.details_remove_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.details_cancel)) } },
        )
    }
}

private const val HeroFraction = 0.4f
private val TopBarHeight = 64.dp // 48dp buttons + 8dp above and below
