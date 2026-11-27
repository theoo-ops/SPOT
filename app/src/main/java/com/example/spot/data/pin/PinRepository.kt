package com.example.spot.data.pin

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.spot.data.auth.AuthState
import com.example.spot.data.model.GeoPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** How the pin got where it is. A dragged or long-pressed pin has no GPS accuracy. */
enum class PinSource { Gps, Manual }

/** The user's one pin. [accuracyMeters] is only known for GPS pins (and not always then). */
@Immutable
data class Pin(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val placedAt: Long,
    val source: PinSource,
) {
    val point: GeoPoint get() = GeoPoint(latitude, longitude)
}

/**
 * One pin at a time, kept on this phone only: no Firestore, no network. Coordinates are never logged.
 * The pin belongs to the account that placed it: signing out clears it, and another account on the same
 * phone never sees it.
 */
interface PinRepository {
    val pin: Flow<Pin?>

    /** "Tip: long-press the map…" was shown. Per phone, not per account: shown once ever. */
    val tipShown: Flow<Boolean>

    suspend fun set(pin: Pin)
    suspend fun clear()
    suspend fun markTipShown()
}

val Context.pinDataStore: DataStore<Preferences> by preferencesDataStore(name = "pin")

/**
 * Preferences DataStore. The pin is stored with the uid that placed it and only shown to that account,
 * so even if a sign-out clear were missed (the app killed at that moment), nothing leaks between accounts.
 */
class DataStorePinRepository(
    private val store: DataStore<Preferences>,
    private val authState: StateFlow<AuthState>,
) : PinRepository {

    private val data = store.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    override val pin: Flow<Pin?> = combine(data, authState) { prefs, auth ->
        val owner = (auth as? AuthState.SignedIn)?.uid
        if (owner == null || prefs[Keys.Owner] != owner) null else prefs.toPin()
    }.distinctUntilChanged()

    override val tipShown: Flow<Boolean> = data.map { it[Keys.TipShown] == true }.distinctUntilChanged()

    override suspend fun set(pin: Pin) {
        val owner = (authState.value as? AuthState.SignedIn)?.uid ?: return
        store.edit { prefs ->
            prefs[Keys.Owner] = owner
            prefs[Keys.Latitude] = pin.latitude
            prefs[Keys.Longitude] = pin.longitude
            prefs[Keys.PlacedAt] = pin.placedAt
            prefs[Keys.Source] = pin.source.name
            if (pin.accuracyMeters != null) prefs[Keys.Accuracy] = pin.accuracyMeters else prefs.remove(Keys.Accuracy)
        }
    }

    override suspend fun clear() {
        store.edit { prefs -> Keys.PinKeys.forEach { prefs.remove(it) } } // the tip flag stays
    }

    override suspend fun markTipShown() {
        store.edit { it[Keys.TipShown] = true }
    }

    private fun Preferences.toPin(): Pin? {
        val lat = this[Keys.Latitude] ?: return null
        val lng = this[Keys.Longitude] ?: return null
        return Pin(
            latitude = lat,
            longitude = lng,
            accuracyMeters = this[Keys.Accuracy],
            placedAt = this[Keys.PlacedAt] ?: 0L,
            source = PinSource.entries.firstOrNull { it.name == this[Keys.Source] } ?: PinSource.Manual,
        )
    }

    private object Keys {
        val Owner = stringPreferencesKey("pin_owner_uid")
        val Latitude = doublePreferencesKey("pin_lat")
        val Longitude = doublePreferencesKey("pin_lng")
        val Accuracy = floatPreferencesKey("pin_accuracy_m")
        val PlacedAt = longPreferencesKey("pin_placed_at")
        val Source = stringPreferencesKey("pin_source")
        val TipShown = booleanPreferencesKey("pin_tip_shown")
        val PinKeys = listOf(Owner, Latitude, Longitude, Accuracy, PlacedAt, Source)
    }
}

/** Previews, tests and the debug data set. */
class InMemoryPinRepository(initial: Pin? = null, tipShown: Boolean = true) : PinRepository {
    private val current = MutableStateFlow(initial)
    private val tip = MutableStateFlow(tipShown)
    override val pin: Flow<Pin?> = current
    override val tipShown: Flow<Boolean> = tip
    override suspend fun set(pin: Pin) {
        current.value = pin
    }
    override suspend fun clear() {
        current.value = null
    }
    override suspend fun markTipShown() {
        tip.value = true
    }
}
