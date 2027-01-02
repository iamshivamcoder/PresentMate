package com.example.presentmate.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Centralized repository for all geofence-related SharedPreferences access.
 * This eliminates duplicate SharedPreferences initialization across the codebase.
 */
object GeofencePreferencesRepository {
    private const val PREFS_NAME = "geofence_prefs"

    // Keys
    const val KEY_ENABLED = "geofence_enabled"
    const val KEY_RADIUS = "geofence_radius"
    const val KEY_LATITUDE = "geofence_latitude"
    const val KEY_LONGITUDE = "geofence_longitude"
    const val KEY_LATITUDE_BITS = "geofence_latitude_bits"
    const val KEY_LONGITUDE_BITS = "geofence_longitude_bits"
    const val KEY_PLACE_ID = "geofence_place_id"
    const val KEY_PLACE_NAME = "geofence_place_name"
    const val KEY_IS_INSIDE = "geofence_is_inside"
    const val KEY_LAST_TRANSITION_TIME_MS = "geofence_last_transition_time_ms"
    const val KEY_LAST_TRANSITION_PLACE_NAME = "geofence_last_transition_place_name"
    const val KEY_AUTO_END_ON_EXIT = "geofence_auto_end_on_exit"

    // Default values
    private const val DEFAULT_RADIUS = 200f
    private const val DEFAULT_ENABLED = false
    private const val DEFAULT_PLACE_ID = -1
    private const val DEFAULT_PLACE_NAME = "Work Location"

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun notifyChanged() {
        _revision.update { it + 1 }
    }

    fun getPreferences(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // --- Enabled State ---
    fun isGeofenceEnabled(context: Context): Boolean {
        return getPreferences(context).getBoolean(KEY_ENABLED, DEFAULT_ENABLED)
    }

    fun setGeofenceEnabled(context: Context, enabled: Boolean) {
        getPreferences(context).edit { putBoolean(KEY_ENABLED, enabled) }
        notifyChanged()
    }

    // --- Radius ---
    fun getGeofenceRadius(context: Context): Float {
        return getPreferences(context).getFloat(KEY_RADIUS, DEFAULT_RADIUS)
    }

    fun setGeofenceRadius(context: Context, radius: Float) {
        getPreferences(context).edit { putFloat(KEY_RADIUS, radius) }
        notifyChanged()
    }

    // --- Location (Float API preserved for compatibility) ---
    fun getGeofenceLatitude(context: Context): Float {
        return getPreferences(context).getFloat(KEY_LATITUDE, 0f)
    }

    fun getGeofenceLongitude(context: Context): Float {
        return getPreferences(context).getFloat(KEY_LONGITUDE, 0f)
    }

    fun setGeofenceLocation(context: Context, latitude: Float, longitude: Float) {
        getPreferences(context).edit {
            putFloat(KEY_LATITUDE, latitude)
            putFloat(KEY_LONGITUDE, longitude)
            putLong(KEY_LATITUDE_BITS, java.lang.Double.doubleToRawLongBits(latitude.toDouble()))
            putLong(KEY_LONGITUDE_BITS, java.lang.Double.doubleToRawLongBits(longitude.toDouble()))
        }
        notifyChanged()
    }

    // --- Location (Double precision) ---
    fun getGeofenceLatitudeDouble(context: Context): Double {
        val prefs = getPreferences(context)
        return if (prefs.contains(KEY_LATITUDE_BITS)) {
            java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LATITUDE_BITS, 0L))
        } else {
            prefs.getFloat(KEY_LATITUDE, 0f).toDouble()
        }
    }

    fun getGeofenceLongitudeDouble(context: Context): Double {
        val prefs = getPreferences(context)
        return if (prefs.contains(KEY_LONGITUDE_BITS)) {
            java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LONGITUDE_BITS, 0L))
        } else {
            prefs.getFloat(KEY_LONGITUDE, 0f).toDouble()
        }
    }

    fun setGeofenceLocationDouble(context: Context, latitude: Double, longitude: Double) {
        getPreferences(context).edit {
            putFloat(KEY_LATITUDE, latitude.toFloat())
            putFloat(KEY_LONGITUDE, longitude.toFloat())
            putLong(KEY_LATITUDE_BITS, java.lang.Double.doubleToRawLongBits(latitude))
            putLong(KEY_LONGITUDE_BITS, java.lang.Double.doubleToRawLongBits(longitude))
        }
        notifyChanged()
    }

    // --- Place ID ---
    fun getGeofencePlaceId(context: Context): Int {
        return getPreferences(context).getInt(KEY_PLACE_ID, DEFAULT_PLACE_ID)
    }

    fun setGeofencePlaceId(context: Context, placeId: Int) {
        getPreferences(context).edit { putInt(KEY_PLACE_ID, placeId) }
        notifyChanged()
    }

    // --- Place Name ---
    fun getGeofencePlaceName(context: Context): String {
        return getPreferences(context).getString(KEY_PLACE_NAME, DEFAULT_PLACE_NAME) ?: DEFAULT_PLACE_NAME
    }

    fun setGeofencePlaceName(context: Context, placeName: String) {
        getPreferences(context).edit { putString(KEY_PLACE_NAME, placeName) }
        notifyChanged()
    }

    // --- Inside/Outside & Transition State ---
    fun isInsideGeofence(context: Context): Boolean? {
        val prefs = getPreferences(context)
        return if (prefs.contains(KEY_IS_INSIDE)) {
            prefs.getBoolean(KEY_IS_INSIDE, false)
        } else {
            null
        }
    }

    fun setInsideGeofence(context: Context, isInside: Boolean?) {
        getPreferences(context).edit {
            if (isInside == null) {
                remove(KEY_IS_INSIDE)
            } else {
                putBoolean(KEY_IS_INSIDE, isInside)
            }
        }
        notifyChanged()
    }

    fun getLastTransitionTimeMs(context: Context): Long {
        return getPreferences(context).getLong(KEY_LAST_TRANSITION_TIME_MS, 0L)
    }

    fun setLastTransitionTimeMs(context: Context, timestampMs: Long) {
        getPreferences(context).edit { putLong(KEY_LAST_TRANSITION_TIME_MS, timestampMs) }
        notifyChanged()
    }

    fun getLastTransitionPlaceName(context: Context): String? {
        return getPreferences(context).getString(KEY_LAST_TRANSITION_PLACE_NAME, null)
    }

    fun setLastTransitionPlaceName(context: Context, placeName: String) {
        getPreferences(context).edit { putString(KEY_LAST_TRANSITION_PLACE_NAME, placeName) }
        notifyChanged()
    }

    // --- Exit Behavior ---
    fun isAutoEndOnExitEnabled(context: Context): Boolean {
        return getPreferences(context).getBoolean(KEY_AUTO_END_ON_EXIT, false)
    }

    fun setAutoEndOnExitEnabled(context: Context, enabled: Boolean) {
        getPreferences(context).edit { putBoolean(KEY_AUTO_END_ON_EXIT, enabled) }
        notifyChanged()
    }

    // --- Bulk save ---
    fun saveGeofenceSettings(
        context: Context,
        latitude: Float,
        longitude: Float,
        radius: Float,
        enabled: Boolean
    ) {
        getPreferences(context).edit {
            putFloat(KEY_LATITUDE, latitude)
            putFloat(KEY_LONGITUDE, longitude)
            putLong(KEY_LATITUDE_BITS, java.lang.Double.doubleToRawLongBits(latitude.toDouble()))
            putLong(KEY_LONGITUDE_BITS, java.lang.Double.doubleToRawLongBits(longitude.toDouble()))
            putFloat(KEY_RADIUS, radius)
            putBoolean(KEY_ENABLED, enabled)
        }
        notifyChanged()
    }

    fun saveGeofenceSelection(
        context: Context,
        placeId: Int,
        placeName: String,
        latitude: Double,
        longitude: Double,
        radius: Float,
        enabled: Boolean? = null
    ) {
        getPreferences(context).edit {
            putInt(KEY_PLACE_ID, placeId)
            putString(KEY_PLACE_NAME, placeName)
            putFloat(KEY_LATITUDE, latitude.toFloat())
            putFloat(KEY_LONGITUDE, longitude.toFloat())
            putLong(KEY_LATITUDE_BITS, java.lang.Double.doubleToRawLongBits(latitude))
            putLong(KEY_LONGITUDE_BITS, java.lang.Double.doubleToRawLongBits(longitude))
            putFloat(KEY_RADIUS, radius)
            if (enabled != null) {
                putBoolean(KEY_ENABLED, enabled)
            }
        }
        notifyChanged()
    }

    fun clearSelectedPlace(context: Context) {
        getPreferences(context).edit {
            putInt(KEY_PLACE_ID, DEFAULT_PLACE_ID)
            remove(KEY_PLACE_NAME)
            putFloat(KEY_LATITUDE, 0f)
            putFloat(KEY_LONGITUDE, 0f)
            remove(KEY_LATITUDE_BITS)
            remove(KEY_LONGITUDE_BITS)
            putBoolean(KEY_ENABLED, false)
            remove(KEY_IS_INSIDE)
        }
        notifyChanged()
    }
}
