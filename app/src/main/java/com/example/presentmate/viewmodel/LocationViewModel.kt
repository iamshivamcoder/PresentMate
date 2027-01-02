package com.example.presentmate.viewmodel

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.presentmate.data.GeofencePreferencesRepository
import com.example.presentmate.data.SavedPlace
import com.example.presentmate.data.SavedPlacesRepository
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.geofence.GeofenceManager
import com.example.presentmate.geofence.GeofenceUtils
import com.example.presentmate.utils.LocationUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GeofenceStatusState(
    val isTrackingEnabled: Boolean = false,
    val selectedPlaceId: Int = -1,
    val selectedPlaceName: String? = null,
    val selectedPlace: SavedPlace? = null,
    val savedPlaces: List<SavedPlace> = emptyList(),
    val radiusMeters: Float = 200f,
    val hasFineLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isLocationEnabled: Boolean = false,
    val isInsideGeofence: Boolean? = null,
    val lastTransitionTimeMs: Long = 0L,
    val lastTransitionPlaceName: String? = null,
    val errorMessage: String? = null
) {
    val hasRequiredLocationPermissions: Boolean
        get() = hasFineLocationPermission && hasBackgroundLocationPermission
}

class LocationViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application
    private val prefs = GeofencePreferencesRepository.getPreferences(context)

    private val _isTrackingEnabled = MutableStateFlow(GeofencePreferencesRepository.isGeofenceEnabled(context))
    val isTrackingEnabled: StateFlow<Boolean> = _isTrackingEnabled.asStateFlow()

    private val _statusState = MutableStateFlow(buildStatusState(emptyList()))
    val statusState: StateFlow<GeofenceStatusState> = _statusState.asStateFlow()

    private var latestSavedPlaces: List<SavedPlace> = emptyList()

    // Listener to sync state when preferences change from other screens or direct pref writes
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        syncFromPreferences()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefListener)

        viewModelScope.launch {
            GeofencePreferencesRepository.revision.collect {
                syncFromPreferences()
            }
        }

        viewModelScope.launch {
            runCatching {
                val db = PresentMateDatabase.getDatabase(context)
                SavedPlacesRepository(db.savedPlaceDao())
            }.onSuccess { repo ->
                runCatching {
                    repo.getAll().collect { places ->
                        latestSavedPlaces = places
                        syncFromPreferences()
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
    }

    fun refreshEnvironmentState() {
        syncFromPreferences()
    }

    fun clearError() {
        _statusState.update { it.copy(errorMessage = null) }
    }

    private fun syncFromPreferences() {
        val enabled = runCatching {
            GeofencePreferencesRepository.isGeofenceEnabled(context)
        }.getOrDefault(_isTrackingEnabled.value)
        _isTrackingEnabled.value = enabled
        val existingError = _statusState.value.errorMessage
        _statusState.value = buildStatusState(latestSavedPlaces, existingError)
    }

    private fun buildStatusState(
        savedPlaces: List<SavedPlace>,
        errorMessage: String? = null
    ): GeofenceStatusState {
        val enabled = runCatching {
            GeofencePreferencesRepository.isGeofenceEnabled(context)
        }.getOrDefault(false)
        val placeId = runCatching {
            GeofencePreferencesRepository.getGeofencePlaceId(context)
        }.getOrDefault(-1)
        val prefPlaceName = runCatching {
            if (prefs.contains(GeofencePreferencesRepository.KEY_PLACE_NAME)) {
                GeofencePreferencesRepository.getGeofencePlaceName(context)
            } else {
                null
            }
        }.getOrNull()
        val radius = runCatching {
            GeofencePreferencesRepository.getGeofenceRadius(context)
        }.getOrDefault(200f)
        val isInside = runCatching {
            GeofencePreferencesRepository.isInsideGeofence(context)
        }.getOrNull()
        val lastTransitionTimeMs = runCatching {
            GeofencePreferencesRepository.getLastTransitionTimeMs(context)
        }.getOrDefault(0L)
        val lastTransitionPlaceName = runCatching {
            GeofencePreferencesRepository.getLastTransitionPlaceName(context)
        }.getOrNull()

        val resolvedPlace = if (placeId != -1) {
            savedPlaces.find { it.id == placeId }
        } else {
            null
        } ?: savedPlaces.firstOrNull()

        val resolvedPlaceName = resolvedPlace?.name ?: prefPlaceName

        return GeofenceStatusState(
            isTrackingEnabled = enabled,
            selectedPlaceId = resolvedPlace?.id ?: placeId,
            selectedPlaceName = resolvedPlaceName,
            selectedPlace = resolvedPlace,
            savedPlaces = savedPlaces,
            radiusMeters = radius,
            hasFineLocationPermission = hasFinePermission(),
            hasBackgroundLocationPermission = hasBackgroundPermission(),
            hasNotificationPermission = hasNotificationPermission(),
            isLocationEnabled = isLocationServicesEnabled(),
            isInsideGeofence = isInside,
            lastTransitionTimeMs = lastTransitionTimeMs,
            lastTransitionPlaceName = lastTransitionPlaceName,
            errorMessage = errorMessage
        )
    }

    private fun hasFinePermission(): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private fun hasBackgroundPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            true
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            true
        }
    }

    private fun isLocationServicesEnabled(): Boolean {
        return runCatching {
            LocationUtils.isLocationEnabled(context)
        }.getOrDefault(false)
    }

    fun setTrackingEnabled(isEnabled: Boolean) {
        val geofenceManager = GeofenceManager(context)
        val pendingIntent = GeofenceUtils.createGeofencePendingIntent(context)

        if (isEnabled) {
            val savedPlaceId = runCatching {
                GeofencePreferencesRepository.getGeofencePlaceId(context)
            }.getOrDefault(-1)
            val fallbackPlace = latestSavedPlaces.firstOrNull()
            val effectivePlaceId = if (savedPlaceId != -1) savedPlaceId else (fallbackPlace?.id ?: -1)

            val lat = if (savedPlaceId != -1) {
                runCatching { GeofencePreferencesRepository.getGeofenceLatitudeDouble(context) }.getOrDefault(0.0)
            } else {
                fallbackPlace?.latitude ?: 0.0
            }
            val lon = if (savedPlaceId != -1) {
                runCatching { GeofencePreferencesRepository.getGeofenceLongitudeDouble(context) }.getOrDefault(0.0)
            } else {
                fallbackPlace?.longitude ?: 0.0
            }
            val radius = runCatching {
                GeofencePreferencesRepository.getGeofenceRadius(context)
            }.getOrDefault(200f)

            val validationError = when {
                effectivePlaceId == -1 -> "Please select a saved location before enabling automatic tracking."
                !hasFinePermission() -> "Location permission is required. Please grant location access in Settings."
                !hasBackgroundPermission() -> "Allow background location ('Allow all the time') to enable automatic tracking."
                !isLocationServicesEnabled() -> "Location Services are disabled. Please turn on GPS in Settings."
                else -> null
            }

            if (validationError != null) {
                _isTrackingEnabled.value = false
                runCatching { GeofencePreferencesRepository.setGeofenceEnabled(context, false) }
                _statusState.value = buildStatusState(latestSavedPlaces, validationError)
                return
            }

            // Ensure pref ID/coords stay synced if we fell back to the first saved place
            if (savedPlaceId == -1 && fallbackPlace != null) {
                runCatching {
                    GeofencePreferencesRepository.saveGeofenceSelection(
                        context = context,
                        placeId = fallbackPlace.id,
                        placeName = fallbackPlace.name,
                        latitude = fallbackPlace.latitude,
                        longitude = fallbackPlace.longitude,
                        radius = radius,
                        enabled = true
                    )
                }
            } else {
                GeofencePreferencesRepository.setGeofenceEnabled(context, true)
            }

            _isTrackingEnabled.value = true
            _statusState.value = buildStatusState(latestSavedPlaces, null)

            geofenceManager.addGeofence(
                effectivePlaceId.toString(),
                lat,
                lon,
                radius,
                pendingIntent
            )
        } else {
            _isTrackingEnabled.value = false
            GeofencePreferencesRepository.setGeofenceEnabled(context, false)
            _statusState.value = buildStatusState(latestSavedPlaces, null)
            geofenceManager.removeGeofence(pendingIntent)
        }
    }

    companion object {
        fun provideFactory(context: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val application = context.applicationContext as Application
                    return LocationViewModel(application) as T
                }
            }
        }
    }
}

