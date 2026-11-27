package com.example.spot.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.spot.data.model.GeoPoint
import com.example.spot.data.pin.Pin
import com.example.spot.data.pin.PinSource
import com.example.spot.location.Distance
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.theme.SpotTheme

// break-ui fixtures for "My pin": realistic, long and extreme values through the card's parameters.

private const val Now = 1_800_000_000_000L
private const val Day = 24 * 60 * 60 * 1000L
private val GpsPin = Pin(13.784012, 121.074123, accuracyMeters = 8f, placedAt = Now - 20_000, source = PinSource.Gps)
private val LowPin = GpsPin.copy(accuracyMeters = 120f, placedAt = Now - 2 * Day)
private val ManualPin = Pin(13.7861, 121.0729, accuracyMeters = null, placedAt = Now - 3 * 60 * 60 * 1000L, source = PinSource.Manual)
private val ExtremePin = Pin(-89.999999, -179.999999, accuracyMeters = 4_321f, placedAt = Now - 400 * Day, source = PinSource.Gps)
private val LongNameSpot = MapSpot(
    "worst-long", "Kusina ni Aling Rosario at Kakanin sa Kanto — Golden Country", "Karinderya", null,
    GeoPoint(13.7861, 121.0729), Distance.format(8.0, fromPin = true),
)

@Composable
private fun Card(pin: Pin, nearby: MapSpot? = null, locating: Boolean = false, animations: Boolean = true) = SpotTheme {
    CompositionLocalProvider(LocalAnimationsEnabled provides animations) {
        Column(Modifier.background(Color(0xFFE8E4DF)).padding(16.dp)) {
            PinCard(pin, Now, nearby, locating, announcement = null, {}, {}, {}, {}, {}, {})
        }
    }
}

@Preview(name = "Pin card: GPS ±8 m, just now", widthDp = 360)
@Composable
private fun PinCardGpsPreview() = Card(GpsPin)

@Preview(name = "Pin card: low accuracy ±120 m, 2 days ago", widthDp = 360)
@Composable
private fun PinCardLowPreview() = Card(LowPin)

@Preview(name = "Pin card: dragged (no accuracy), on a long-named spot", widthDp = 360)
@Composable
private fun PinCardManualPreview() = Card(ManualPin, nearby = LongNameSpot)

@Preview(name = "Pin card: extreme coordinates, ±4.3 km, 400 days", widthDp = 360)
@Composable
private fun PinCardExtremePreview() = Card(ExtremePin)

@Preview(name = "Pin card: finding your location", widthDp = 360)
@Composable
private fun PinCardLocatingPreview() = Card(GpsPin, locating = true)

@Preview(name = "Pin card: font 200%", widthDp = 360, heightDp = 900, fontScale = 2f)
@Composable
private fun PinCardLargeFontPreview() = Card(LowPin, nearby = LongNameSpot)

@Preview(name = "Pin card: small phone 320dp", widthDp = 320)
@Composable
private fun PinCardSmallPreview() = Card(LowPin, nearby = LongNameSpot)

@Preview(name = "Pin card: right-to-left", widthDp = 360, locale = "ar")
@Composable
private fun PinCardRtlPreview() = Card(GpsPin)

@Preview(name = "Pin marker and buttons (idle, locating, animations off)")
@Composable
private fun PinMarkerAndButtonsPreview() = SpotTheme {
    Row(
        Modifier.background(Color(0xFFE8E4DF)).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PinMarker()
        SpotPin(selected = false) // next to a restaurant pin: clearly different
        PinButton(isLocating = false, onClick = {})
        PinButton(isLocating = true, onClick = {})
        CompositionLocalProvider(LocalAnimationsEnabled provides false) { PinButton(isLocating = true, onClick = {}) }
    }
}

@Preview(name = "Pin marker on a dark map")
@Composable
private fun PinMarkerDarkPreview() = SpotTheme {
    Row(Modifier.background(MaterialTheme.colorScheme.inverseSurface).padding(16.dp)) { PinMarker() }
}
