package com.example.spot.ui.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.spot.R
import com.example.spot.ui.components.CategoryChip
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The map's Filters sheet. Choices apply as they are tapped (the pins behind the sheet update and the
 * button shows the live count), so there is no separate "Apply": the button only closes the sheet.
 * Default Material sheet motion, like Edit name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FiltersSheet(
    filters: MapFilters,
    distanceAvailable: Boolean,
    matchingCount: Int,
    onMinRating: (Double?) -> Unit,
    onIncludeUnrated: (Boolean) -> Unit,
    onMaxDistance: (Int?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        FiltersContent(
            filters = filters,
            distanceAvailable = distanceAvailable,
            matchingCount = matchingCount,
            onMinRating = onMinRating,
            onIncludeUnrated = onIncludeUnrated,
            onMaxDistance = onMaxDistance,
            onReset = onReset,
            onDone = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
        )
    }
}

/** The sheet's content without the sheet, for previews. Scrolls at 200% font. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FiltersContent(
    filters: MapFilters,
    distanceAvailable: Boolean,
    matchingCount: Int,
    onMinRating: (Double?) -> Unit,
    onIncludeUnrated: (Boolean) -> Unit,
    onMaxDistance: (Int?) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val any = stringResource(R.string.explore_filters_any)
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.explore_filters_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = onReset, enabled = filters.isActive) { Text(stringResource(R.string.explore_filters_reset)) }
        }

        SectionTitle(R.string.explore_filters_rating)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryChip(any, filters.minRating == null) { onMinRating(null) }
            MapFilters.RatingOptions.forEach { rating ->
                CategoryChip(stringResource(R.string.explore_filters_rating_value, ratingLabel(rating)), filters.minRating == rating) {
                    onMinRating(rating)
                }
            }
        }
        // Only meaningful with a minimum rating: without one, unrated spots are shown anyway.
        val unratedEnabled = filters.minRating != null
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .toggleable(
                    value = filters.includeUnrated,
                    enabled = unratedEnabled,
                    role = Role.Switch,
                    onValueChange = onIncludeUnrated,
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.explore_filters_include_new),
                style = MaterialTheme.typography.bodyLarge,
                color = if (unratedEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.weight(1f).padding(end = 16.dp),
            )
            Switch(checked = filters.includeUnrated, onCheckedChange = null, enabled = unratedEnabled) // the row handles taps
        }

        SectionTitle(R.string.explore_filters_distance)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryChip(any, filters.maxDistanceMeters == null, enabled = distanceAvailable) { onMaxDistance(null) }
            MapFilters.DistanceOptions.forEach { meters ->
                CategoryChip(
                    label = stringResource(R.string.explore_filters_distance_value, distanceLabel(meters)),
                    selected = filters.maxDistanceMeters == meters,
                    enabled = distanceAvailable,
                ) { onMaxDistance(meters) }
            }
        }
        if (!distanceAvailable) {
            Text(
                text = stringResource(R.string.explore_filters_distance_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                if (matchingCount == 0) stringResource(R.string.explore_filters_show_none)
                else pluralStringResource(R.plurals.explore_filters_show, matchingCount, matchingCount),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** "3.5", "4.0" (always one decimal, like the ratings on the cards). */
internal fun ratingLabel(rating: Double): String = String.format(Locale.US, "%.1f", rating)

/** "500 m", "1 km", "2 km": round numbers, unlike Distance.formatShort's "1.0 km". */
internal fun distanceLabel(meters: Int): String = if (meters < 1_000) "$meters\u00A0m" else "${meters / 1_000}\u00A0km"
