package com.example.spot.location

import com.example.spot.data.model.GeoPoint
import com.example.spot.data.pin.PinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Where distances are measured from. A precise live location wins, so distances follow the user as they
 * walk; the pin stands in when there is none (location off or denied, only approximate, or no fix yet).
 */
sealed interface ReferencePoint {
    data class Pin(val point: GeoPoint) : ReferencePoint
    /** A precise live fix; approximate ones are never trusted for "200 m away". */
    data class Live(val point: GeoPoint) : ReferencePoint
    data object Unavailable : ReferencePoint
}

fun referencePointOf(pin: GeoPoint?, location: LocationState): ReferencePoint =
    location.distanceOrigin?.let(ReferencePoint::Live)
        ?: pin?.let(ReferencePoint::Pin)
        ?: ReferencePoint.Unavailable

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
