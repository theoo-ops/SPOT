package com.example.spot.ui.explore

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.spot.R
import com.example.spot.data.pin.Pin
import com.example.spot.data.pin.PinSource
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.motion.rememberPressScale
import com.example.spot.ui.theme.Burgundy
import java.util.Locale
import kotlin.math.roundToInt

/** The pin's own colour: neutral charcoal, so it never reads as a burgundy restaurant pin or the blue live dot. */
internal val PinCharcoal = Color(0xFF2F2A2C)
internal val PinAccuracyFill = Burgundy.copy(alpha = 0.15f)
internal val PinAccuracyStroke = Burgundy.copy(alpha = 0.35f)

object PinRules {
    /** Worse than this, the card says so and suggests dragging or trying outside. GPS outdoors is usually 3–15 m. */
    const val LowAccuracyMeters = 50f
    /** MapLibre zoom (one less than Google's for the same scale). */
    const val Zoom = 17.0
    /** A restaurant this close to the pin is offered on the card, so it stays reachable if the pin covers it. */
    const val NearbySpotMeters = 25.0
    const val AccuracyCircleMs = 300
    const val CardMs = 180
}

// ---------- Plain functions (unit tested) ----------

/** "13.784012, 121.074123": 6 decimals is about 10 cm, more than any phone can measure. */
fun pinCoordinates(latitude: Double, longitude: Double): String = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

/** "±8 m", "±120 m", "±1.5 km". */
fun accuracyLabel(meters: Float): String {
    val rounded = meters.roundToInt().coerceAtLeast(1)
    return if (rounded < 1_000) "±$rounded m" else String.format(Locale.US, "±%.1f km", rounded / 1_000.0)
}

fun Pin.isLowAccuracy(): Boolean = source == PinSource.Gps && accuracyMeters != null && accuracyMeters > PinRules.LowAccuracyMeters

/** How long ago, in steps a person would say. A clock set backwards reads as "just now". */
sealed interface PlacedAgo {
    data object JustNow : PlacedAgo
    data class Minutes(val count: Int) : PlacedAgo
    data class Hours(val count: Int) : PlacedAgo
    data class Days(val count: Int) : PlacedAgo
}

fun placedAgo(placedAt: Long, now: Long): PlacedAgo {
    val minutes = ((now - placedAt).coerceAtLeast(0) / 60_000).toInt()
    return when {
        minutes < 1 -> PlacedAgo.JustNow
        minutes < 60 -> PlacedAgo.Minutes(minutes)
        minutes < 24 * 60 -> PlacedAgo.Hours(minutes / 60)
        else -> PlacedAgo.Days(minutes / (24 * 60))
    }
}

@Composable
private fun PlacedAgo.text(): String = when (this) {
    PlacedAgo.JustNow -> stringResource(R.string.pin_placed_just_now)
    is PlacedAgo.Minutes -> pluralStringResource(R.plurals.pin_placed_minutes, count, count)
    is PlacedAgo.Hours -> pluralStringResource(R.plurals.pin_placed_hours, count, count)
    is PlacedAgo.Days -> pluralStringResource(R.plurals.pin_placed_days, count, count)
}

// ---------- Marker (placed on the map with mapAnchor) ----------

/** A charcoal teardrop with a white person, outlined in white so it reads on any map colour. Tip at the bottom. */
@Composable
internal fun PinMarker() {
    Box(Modifier.size(width = 36.dp, height = 46.dp), contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val r = w / 2f
            val path = Path().apply {
                moveTo(w / 2f, h)                                         // the tip, on the exact point
                cubicTo(w * 0.36f, h * 0.80f, 0f, h * 0.58f, 0f, r)       // left side up to the head
                arcTo(Rect(0f, 0f, w, w), 180f, 180f, false)
                cubicTo(w, h * 0.58f, w * 0.64f, h * 0.80f, w / 2f, h)    // right side back to the tip
                close()
            }
            drawPath(path, PinCharcoal)
            drawPath(path, Color.White, style = Stroke(width = 2.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.12f), radius = r * 0.62f, center = Offset(w / 2f, r))
        }
        Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.padding(top = 6.dp).size(24.dp),
        )
    }
}

// ---------- "Pin my location" button ----------

/** Same size and style as the locate button. While a fix is on its way it shows progress and ignores taps. */
@Composable
internal fun PinButton(isLocating: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    val animate = LocalAnimationsEnabled.current
    val label = stringResource(if (isLocating) R.string.pin_cd_locating else R.string.pin_cd_button)
    Box(
        modifier = modifier
            .size(56.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(interaction, ripple(), enabled = !isLocating, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite // "Finding your location" is spoken when it starts
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isLocating) {
            if (animate) {
                CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 2.dp, color = PinCharcoal)
            } else {
                // Animations off: a still ring instead of a spinning one.
                CircularProgressIndicator(progress = { 0.75f }, modifier = Modifier.size(30.dp), strokeWidth = 2.dp, color = PinCharcoal)
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_person_pin),
            contentDescription = null,
            tint = PinCharcoal,
            modifier = Modifier.size(if (isLocating) 16.dp else 26.dp),
        )
    }
}

// ---------- Pin card ----------

/**
 * "My pin": where it is, how sure we are, when it was placed, and every pin action as a button (so nothing
 * needs a long-press or a drag). Non-modal: the map stays usable behind it; × or a map tap closes it.
 * Scrolls when it gets tall (200% font, small phones).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PinCard(
    pin: Pin,
    now: Long,
    nearbySpot: MapSpot?,
    isLocating: Boolean,
    announcement: String?,
    onClose: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onMoveHere: () -> Unit,
    onRemove: () -> Unit,
    onOpenSpot: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAddPlace: () -> Unit = {},
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        ) {
            // Spoken once when a pin is placed; invisible otherwise.
            if (announcement != null) {
                Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = announcement })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(PinCharcoal),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.pin_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pin_cd_close))
                }
            }
            Column(Modifier.padding(end = 12.dp)) {
                Text(
                    text = pinCoordinates(pin.latitude, pin.longitude),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val meta = listOfNotNull(
                    pin.accuracyMeters?.takeIf { pin.source == PinSource.Gps }?.let(::accuracyLabel),
                    stringResource(R.string.pin_placed, placedAgo(pin.placedAt, now).text()),
                ).joinToString("  •  ")
                Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pin.isLowAccuracy()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.pin_low_accuracy, accuracyLabel(pin.accuracyMeters ?: 0f)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                nearbySpot?.let { spot ->
                    // The pin can sit on top of a restaurant's marker; this keeps that restaurant one tap away.
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable(role = Role.Button) { onOpenSpot(spot.id) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.pin_nearby, spot.name),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                PinAction(painterResource(R.drawable.ic_place), R.string.pin_add_place, onClick = onAddPlace)
                PinAction(painterResource(R.drawable.ic_content_copy), R.string.pin_copy, onClick = onCopy)
                PinAction(rememberVectorPainter(Icons.Filled.Share), R.string.pin_share, onClick = onShare)
                PinAction(
                    painterResource(R.drawable.ic_my_location),
                    if (isLocating) R.string.pin_move_here_locating else R.string.pin_move_here,
                    enabled = !isLocating,
                    onClick = onMoveHere,
                )
                PinAction(rememberVectorPainter(Icons.Outlined.Delete), R.string.pin_remove, destructive = true, onClick = onRemove)
            }
        }
    }
}

/** Icon + label, a 48dp touch target; TalkBack reads the label. */
@Composable
private fun PinAction(
    icon: Painter,
    @StringRes label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(icon, contentDescription = null, tint = if (enabled) color else color.copy(alpha = 0.38f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(label), color = if (enabled) color else color.copy(alpha = 0.38f))
    }
}
