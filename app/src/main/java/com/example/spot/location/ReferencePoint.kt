package com.example.spot.location

import com.example.spot.data.model.GeoPoint
import com.example.spot.data.pin.PinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Where distances are measured from. A pin wins over the live location: the user put it there on purpose
 * (their dorm, a meeting point), and it works even with location permission off.
 */
sealed interface ReferencePoint {
    data class Pin(val point: GeoPoint) : ReferencePoint
    /** A precise live fix; approximate ones are never trusted for "200 m away". */
    data class Live(val point: GeoPoint) : ReferencePoint
    data object Unavailable : ReferencePoint
}

fun referencePointOf(pin: GeoPoint?, location: LocationState): ReferencePoint = when {
    pin != null -> ReferencePoint.Pin(pin)
    else -> location.distanceOrigin?.let(ReferencePoint::Live) ?: ReferencePoint.Unavailable
}

val ReferencePoint.origin: GeoPoint?
    get() = when (this) {
        is ReferencePoint.Pin -> point
        is ReferencePoint.Live -> point
        ReferencePoint.Unavailable -> null
    }

val ReferencePoint.isPin: Boolean get() = this is ReferencePoint.Pin

/** "200 m from pin" / "200 m away", or null when there is nothing trustworthy to measure from. */
fun Distance.label(reference: ReferencePoint, to: GeoPoint): String? =
    reference.origin?.let { format(meters(it, to), fromPin = reference.isPin) }

/** The one shared reference point for every screen (Home, Search, Saved, Details, the map). */
class ReferencePoints(pins: PinRepository, location: UserLocationProvider, scope: CoroutineScope) {
    val state: StateFlow<ReferencePoint> = combine(pins.pin, location.state) { pin, live -> referencePointOf(pin?.point, live) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), ReferencePoint.Unavailable)
}
