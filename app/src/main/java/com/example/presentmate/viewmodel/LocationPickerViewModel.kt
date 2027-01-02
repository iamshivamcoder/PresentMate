package com.example.presentmate.viewmodel

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.presentmate.SearchHistoryRepository
import com.example.presentmate.data.GeofencePreferencesRepository
import com.example.presentmate.data.SavedPlace
import com.example.presentmate.data.SavedPlacesRepository
import com.example.presentmate.geofence.GeofenceManager
import com.example.presentmate.geofence.GeofenceUtils
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

enum class LocationPickerErrorAction {
    NONE,
    RETRY_SEARCH,
    RETRY_CURRENT_LOCATION
}

/**
 * Represents the UI state for the location picker screen.
 */
@androidx.compose.runtime.Stable
data class LocationPickerUiState(
    val selectedLocation: GeoPoint? = null,
    val addressText: String = "",
    val searchQuery: String = "",
    val suggestions: List<Address> = emptyList(),
    val history: List<String> = emptyList(),
    val savedPlaces: List<SavedPlace> = emptyList(),
    val isSearching: Boolean = false,
    val isSearchFocused: Boolean = false,
    val isMapMoving: Boolean = false,
    val isFetchingLocation: Boolean = false,
    val isInitializing: Boolean = true,
    val error: String? = null,
    val errorAction: LocationPickerErrorAction = LocationPickerErrorAction.NONE,
    val locationName: String = "",
    val geofenceRadius: Float = 200f,
    val enableGeofencing: Boolean = true,
)

/**
 * ViewModel for the location picker screen.
 *
 * @param geocoder The geocoder to use for reverse geocoding.
 * @param searchHistoryRepository The repository for search history.
 * @param savedPlacesRepository The repository for saved places.
 * @param fusedLocationProviderClient The client for getting the current location.
 */
class LocationPickerViewModel(
    private val geocoder: Geocoder,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val savedPlacesRepository: SavedPlacesRepository,
    private val fusedLocationProviderClient: FusedLocationProviderClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(LocationPickerUiState())
    val uiState = _uiState.asStateFlow()

    private val searchCache = createBoundedCache<String, List<Address>>(MAX_CACHE_SIZE)
    private val addressCache = createBoundedCache<String, String>(MAX_CACHE_SIZE)
    private var searchJob: Job? = null
    private var reverseGeocodeJob: Job? = null

    init {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    history = searchHistoryRepository.getSearchHistory()
                )
            }
            savedPlacesRepository.getAll().collect { savedPlaces ->
                _uiState.update { it.copy(savedPlaces = savedPlaces) }
            }
        }

        viewModelScope.launch {
            val startingLocation = GeoPoint(19.0760, 72.8777) // Default to Mumbai
            _uiState.update {
                it.copy(
                    isMapMoving = true,
                    selectedLocation = startingLocation
                )
            }
            val address = getAddressText(startingLocation)
            _uiState.update {
                it.copy(
                    addressText = address,
                    locationName = deriveShortLocationName(address),
                    isInitializing = false,
                    isMapMoving = false
                )
            }
        }
    }

    /**
     * Gets the current location of the device.
     */
    @SuppressLint("MissingPermission")
    fun getCurrentLocation() {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingLocation = true, error = null, errorAction = LocationPickerErrorAction.NONE) }
            try {
                fusedLocationProviderClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    CancellationTokenSource().token
                ).addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val location = task.result
                        if (location != null) {
                            val currentLocation = GeoPoint(location.latitude, location.longitude)
                            onMapMove(currentLocation)
                            onMapMoveFinished(currentLocation)
                        } else {
                            _uiState.update {
                                it.copy(
                                    error = "Could not determine current location. Try turning on GPS or panning the map.",
                                    errorAction = LocationPickerErrorAction.RETRY_CURRENT_LOCATION
                                )
                            }
                        }
                    } else {
                        Log.e(TAG, "Failed to get current location", task.exception)
                        _uiState.update {
                            it.copy(
                                error = "Failed to get current location. Please ensure GPS is enabled.",
                                errorAction = LocationPickerErrorAction.RETRY_CURRENT_LOCATION
                            )
                        }
                    }
                    _uiState.update { it.copy(isFetchingLocation = false) }
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "Missing location permission for getCurrentLocation", e)
                _uiState.update {
                    it.copy(
                        isFetchingLocation = false,
                        error = "Location permission is required to jump to your current position.",
                        errorAction = LocationPickerErrorAction.NONE
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error getting current location", e)
                _uiState.update {
                    it.copy(
                        isFetchingLocation = false,
                        error = "Failed to get current location.",
                        errorAction = LocationPickerErrorAction.RETRY_CURRENT_LOCATION
                    )
                }
            }
        }
    }

    /**
     * Called when the search query changes.
     *
     * @param query The new search query.
     */
    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query, isSearchFocused = true) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    suggestions = emptyList(),
                    isSearching = false,
                    history = searchHistoryRepository.getSearchHistory()
                )
            }
        } else if (trimmed.length >= 2) {
            searchJob = viewModelScope.launch {
                delay(SEARCH_DEBOUNCE_MS)
                performSearch(trimmed, isExplicitSubmit = false)
            }
        } else {
            _uiState.update { it.copy(suggestions = emptyList(), isSearching = false) }
        }
    }

    /**
     * Called when the search bar focus changes.
     *
     * @param isFocused Whether the search bar is focused.
     */
    fun onSearchFocusChanged(isFocused: Boolean) {
        _uiState.update { it.copy(isSearchFocused = isFocused) }
        if (isFocused) {
            _uiState.update { it.copy(history = searchHistoryRepository.getSearchHistory()) }
        }
    }

    /**
     * Performs a search for the given query.
     *
     * @param query The query to search for.
     */
    fun onPerformSearch(query: String = _uiState.value.searchQuery) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            performSearch(trimmed, isExplicitSubmit = true)
        }
    }

    private suspend fun performSearch(trimmedQuery: String, isExplicitSubmit: Boolean) {
        if (isExplicitSubmit) {
            addSearchToHistory(trimmedQuery)
        }

        // Direct coordinate entry (e.g. "19.0760, 72.8777")
        val directCoords = parseCoordinates(trimmedQuery)
        if (directCoords != null) {
            val formatted = formatCoordinates(directCoords)
            val coordAddress = Address(Locale.getDefault()).apply {
                latitude = directCoords.latitude
                longitude = directCoords.longitude
                setAddressLine(0, formatted)
                featureName = formatted
            }
            _uiState.update {
                it.copy(
                    suggestions = listOf(coordAddress),
                    isSearching = false,
                    error = null,
                    errorAction = LocationPickerErrorAction.NONE
                )
            }
            if (isExplicitSubmit) {
                onSuggestionClicked(coordAddress)
            }
            return
        }

        val cacheKey = trimmedQuery.lowercase(Locale.US)
        searchCache[cacheKey]?.let { cached ->
            _uiState.update {
                it.copy(
                    suggestions = cached,
                    isSearching = false
                )
            }
            return
        }

        _uiState.update { it.copy(isSearching = true) }
        try {
            var addresses = geocodeByName(trimmedQuery)
            if (addresses.isEmpty()) {
                addresses = nominatimForwardSearch(trimmedQuery)
            }

            if (addresses.isNotEmpty()) {
                searchCache[cacheKey] = addresses
                _uiState.update {
                    it.copy(
                        suggestions = addresses,
                        error = null,
                        errorAction = LocationPickerErrorAction.NONE
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        suggestions = emptyList(),
                        error = if (isExplicitSubmit) "No results found for \"$trimmedQuery\"" else it.error,
                        errorAction = if (isExplicitSubmit) LocationPickerErrorAction.NONE else it.errorAction
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Search failed for '$trimmedQuery'", e)
            if (isExplicitSubmit) {
                _uiState.update {
                    it.copy(
                        suggestions = emptyList(),
                        error = "Search failed. Check your connection and try again.",
                        errorAction = LocationPickerErrorAction.RETRY_SEARCH
                    )
                }
            } else {
                _uiState.update { it.copy(suggestions = emptyList()) }
            }
        } finally {
            _uiState.update { it.copy(isSearching = false) }
        }
    }

    /**
     * Called when the map is moved.
     *
     * @param geoPoint The new center of the map.
     */
    fun onMapMove(geoPoint: GeoPoint) {
        _uiState.update {
            it.copy(
                selectedLocation = geoPoint,
                isMapMoving = true
            )
        }
    }

    /**
     * Called when the map movement is finished.
     *
     * @param geoPoint The GeoPoint to get the address for. Defaults to the current selected location.
     */
    fun onMapMoveFinished(geoPoint: GeoPoint? = _uiState.value.selectedLocation) {
        val targetPoint = geoPoint ?: return
        reverseGeocodeJob?.cancel()
        reverseGeocodeJob = viewModelScope.launch {
            val address = getAddressText(targetPoint)
            _uiState.update { state ->
                val updatedName = if (state.locationName.isBlank()) {
                    deriveShortLocationName(address)
                } else {
                    state.locationName
                }
                state.copy(
                    selectedLocation = targetPoint,
                    addressText = address,
                    locationName = updatedName,
                    isMapMoving = false
                )
            }
        }
    }

    /**
     * Called when a search suggestion is clicked.
     *
     * @param address The selected address.
     */
    fun onSuggestionClicked(address: Address) {
        searchJob?.cancel()
        val newLocation = GeoPoint(address.latitude, address.longitude)
        val rawLine = address.getAddressLine(0)?.trim().orEmpty()
        val resolvedLabel = rawLine.ifEmpty { formatCoordinates(newLocation) }
        val suggestedName = address.featureName?.trim()?.takeIf { it.isNotEmpty() && !it.equals(rawLine, ignoreCase = true) }
            ?: deriveShortLocationName(resolvedLabel)

        addSearchToHistory(resolvedLabel)
        _uiState.update {
            it.copy(
                selectedLocation = newLocation,
                searchQuery = resolvedLabel,
                addressText = resolvedLabel,
                locationName = suggestedName.ifBlank { it.locationName },
                isSearchFocused = false,
                isSearching = false,
                isMapMoving = false,
                suggestions = emptyList(),
                error = null,
                errorAction = LocationPickerErrorAction.NONE
            )
        }

        // If the selected address had no line text, fetch a proper reverse-geocoded address
        if (rawLine.isEmpty()) {
            onMapMoveFinished(newLocation)
        }
    }

    /**
     * Called when a search history item is clicked.
     *
     * @param query The selected query.
     */
    fun onHistoryItemClicked(query: String) {
        val trimmed = query.trim()
        _uiState.update { it.copy(searchQuery = trimmed, isSearchFocused = true) }
        onPerformSearch(trimmed)
    }

    /**
     * Called when a saved place is clicked.
     *
     * @param place The selected place.
     */
    fun onSavedPlaceClicked(place: SavedPlace) {
        searchJob?.cancel()
        val newLocation = GeoPoint(place.latitude, place.longitude)
        val displayAddress = place.address.ifBlank { formatCoordinates(newLocation) }
        _uiState.update {
            it.copy(
                selectedLocation = newLocation,
                searchQuery = place.name,
                addressText = displayAddress,
                locationName = place.name,
                geofenceRadius = place.radius.coerceIn(50f, 1000f),
                isSearchFocused = false,
                isSearching = false,
                isMapMoving = false,
                suggestions = emptyList(),
                error = null,
                errorAction = LocationPickerErrorAction.NONE
            )
        }
    }

    /**
     * Clears the search query.
     */
    fun onClearSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                suggestions = emptyList(),
                isSearching = false,
                isSearchFocused = false
            )
        }
    }

    /**
     * Removes a query from the search history.
     *
     * @param query The query to remove.
     */
    fun onRemoveFromHistory(query: String) {
        viewModelScope.launch {
            searchHistoryRepository.removeFromSearchHistory(query)
            _uiState.update { it.copy(history = searchHistoryRepository.getSearchHistory()) }
        }
    }

    /**
     * Adds a query to the search history.
     *
     * @param query The query to add.
     */
    private fun addSearchToHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            searchHistoryRepository.addToSearchHistory(trimmed)
            _uiState.update { it.copy(history = searchHistoryRepository.getSearchHistory()) }
        }
    }

    /**
     * Clears the error message.
     */
    fun clearError() {
        _uiState.update { it.copy(error = null, errorAction = LocationPickerErrorAction.NONE) }
    }

    /**
     * Pre-fills location name when opening the save dialog if currently blank.
     */
    fun suggestedLocationName(): String {
        val state = _uiState.value
        return state.locationName.ifBlank { deriveShortLocationName(state.addressText) }
    }

    /**
     * Saves the currently selected location and geofence settings.
     *
     * @param context The application context.
     * @param locationName The name of the location.
     * @param geofenceRadius The radius of the geofence.
     * @param enableGeofencing Whether to enable geofencing.
     * @param onComplete Optional callback invoked on Main after saving completes.
     */
    fun saveLocationAndGeofence(
        context: Context,
        locationName: String,
        geofenceRadius: Float,
        enableGeofencing: Boolean,
        onComplete: ((GeoPoint) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        val stateSnapshot = _uiState.value
        val location = stateSnapshot.selectedLocation ?: return
        val trimmedName = locationName.trim().ifEmpty {
            deriveShortLocationName(stateSnapshot.addressText).ifEmpty { "Saved Location" }
        }
        val resolvedAddress = stateSnapshot.addressText
            .takeIf { it.isNotBlank() && it != UNKNOWN_LOCATION }
            ?: formatCoordinates(location)

        viewModelScope.launch {
            try {
                val newId = withContext(NonCancellable + Dispatchers.IO) {
                    val savedPlace = SavedPlace(
                        name = trimmedName,
                        address = resolvedAddress,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        radius = geofenceRadius
                    )
                    Log.d(TAG, "Saving location: $savedPlace")
                    val insertedId = savedPlacesRepository.insertAndReturnId(savedPlace).toInt()

                    GeofencePreferencesRepository.saveGeofenceSelection(
                        context = appContext,
                        placeId = insertedId,
                        placeName = trimmedName,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        radius = geofenceRadius,
                        enabled = enableGeofencing
                    )
                    insertedId
                }

                val geofenceManager = GeofenceManager(appContext)
                val pendingIntent = GeofenceUtils.createGeofencePendingIntent(appContext)
                if (enableGeofencing) {
                    geofenceManager.addGeofence(
                        id = newId.toString(),
                        latitude = location.latitude,
                        longitude = location.longitude,
                        radius = geofenceRadius,
                        pendingIntent = pendingIntent
                    )
                } else {
                    geofenceManager.removeGeofence(pendingIntent)
                }
                onComplete?.invoke(location)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save location and geofence", e)
                val message = "Failed to save location: ${e.message ?: "unknown error"}"
                _uiState.update { it.copy(error = message, errorAction = LocationPickerErrorAction.NONE) }
                onError?.invoke(message)
            }
        }
    }

    private suspend fun geocodeByName(query: String): List<Address> {
        if (!Geocoder.isPresent()) return emptyList()
        return withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
            if (Build.VERSION.SDK_INT >= 33) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        geocoder.getFromLocationName(
                            query,
                            6,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (continuation.isActive) {
                                        continuation.resume(addresses)
                                    }
                                }

                                override fun onError(errorMessage: String?) {
                                    Log.w(TAG, "Geocoder forward error: $errorMessage")
                                    if (continuation.isActive) {
                                        continuation.resume(emptyList())
                                    }
                                }
                            }
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Geocoder forward exception", e)
                        if (continuation.isActive) {
                            continuation.resume(emptyList())
                        }
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    try {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocationName(query, 6) ?: emptyList()
                    } catch (e: Exception) {
                        Log.w(TAG, "Legacy Geocoder forward exception", e)
                        emptyList()
                    }
                }
            }
        } ?: emptyList()
    }

    private suspend fun reverseGeocode(geoPoint: GeoPoint): String? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
            if (Build.VERSION.SDK_INT >= 33) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        geocoder.getFromLocation(
                            geoPoint.latitude,
                            geoPoint.longitude,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (continuation.isActive) {
                                        continuation.resume(
                                            addresses.firstOrNull()?.getAddressLine(0)?.takeIf { it.isNotBlank() }
                                        )
                                    }
                                }

                                override fun onError(errorMessage: String?) {
                                    Log.w(TAG, "Geocoder reverse error: $errorMessage")
                                    if (continuation.isActive) {
                                        continuation.resume(null)
                                    }
                                }
                            }
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Geocoder reverse exception", e)
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    try {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(geoPoint.latitude, geoPoint.longitude, 1)
                            ?.firstOrNull()
                            ?.getAddressLine(0)
                            ?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        Log.w(TAG, "Legacy Geocoder reverse exception", e)
                        null
                    }
                }
            }
        }
    }

    private suspend fun nominatimForwardSearch(query: String): List<Address> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=6&q=$encoded")
        val conn = (url.openConnection() as? HttpURLConnection) ?: return@withContext emptyList()
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = HTTP_CONNECT_TIMEOUT_MS
            conn.readTimeout = HTTP_READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", NOMINATIM_USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")

            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Nominatim search returned HTTP ${conn.responseCode}")
                return@withContext emptyList()
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val jsonArray = JSONArray(body)
            buildList {
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.optJSONObject(i) ?: continue
                    val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                    val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                    val displayName = obj.optString("display_name").trim()
                    val name = obj.optString("name").trim()
                    val address = Address(Locale.getDefault()).apply {
                        latitude = lat
                        longitude = lon
                        setAddressLine(0, displayName.ifEmpty { formatCoordinates(GeoPoint(lat, lon)) })
                        featureName = name.ifEmpty { deriveShortLocationName(displayName) }
                    }
                    add(address)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim forward search failed", e)
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun nominatimReverseGeocode(geoPoint: GeoPoint): String? = withContext(Dispatchers.IO) {
        val latStr = String.format(Locale.US, "%.6f", geoPoint.latitude)
        val lonStr = String.format(Locale.US, "%.6f", geoPoint.longitude)
        val url = URL("https://nominatim.openstreetmap.org/reverse?format=json&lat=$latStr&lon=$lonStr")
        val conn = (url.openConnection() as? HttpURLConnection) ?: return@withContext null
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = HTTP_CONNECT_TIMEOUT_MS
            conn.readTimeout = HTTP_READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", NOMINATIM_USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")

            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Nominatim reverse returned HTTP ${conn.responseCode}")
                return@withContext null
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            json.optString("display_name").trim().takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim reverse geocode failed", e)
            null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Gets the address text for a given GeoPoint.
     *
     * @param geoPoint The GeoPoint to get the address for.
     * @return The address text.
     */
    private suspend fun getAddressText(geoPoint: GeoPoint): String {
        val cacheKey = String.format(Locale.US, "%.5f,%.5f", geoPoint.latitude, geoPoint.longitude)
        addressCache[cacheKey]?.let { return it }

        val resolved = try {
            reverseGeocode(geoPoint) ?: nominatimReverseGeocode(geoPoint)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Get address failed", e)
            null
        }

        val finalAddress = resolved ?: formatCoordinates(geoPoint)
        if (resolved != null) {
            addressCache[cacheKey] = resolved
        }
        return finalAddress
    }

    internal fun parseCoordinates(input: String): GeoPoint? {
        val match = COORD_REGEX.matchEntire(input.trim()) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return GeoPoint(lat, lon)
    }

    private fun formatCoordinates(geoPoint: GeoPoint): String {
        return String.format(Locale.US, "%.5f, %.5f", geoPoint.latitude, geoPoint.longitude)
    }

    private fun deriveShortLocationName(address: String): String {
        val trimmed = address.trim()
        if (trimmed.isEmpty() || trimmed == UNKNOWN_LOCATION) return ""
        val firstSegment = trimmed.substringBefore(",").trim()
        return if (firstSegment.length > 40) firstSegment.take(40).trimEnd() else firstSegment
    }

    private fun <K, V> createBoundedCache(maxSize: Int): MutableMap<K, V> {
        return object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxSize
            }
        }
    }

    companion object {
        private const val TAG = "LocationPickerVM"
        private const val MAX_CACHE_SIZE = 50
        private const val SEARCH_DEBOUNCE_MS = 350L
        private const val GEOCODER_TIMEOUT_MS = 8_000L
        private const val HTTP_CONNECT_TIMEOUT_MS = 6_000
        private const val HTTP_READ_TIMEOUT_MS = 8_000
        private const val NOMINATIM_USER_AGENT = "PresentMate/2.2.0.4 (Android; https://github.com/iamshivamcoder/PresentMate)"
        private const val UNKNOWN_LOCATION = "Unknown location"
        private val COORD_REGEX = Regex("""^([-+]?\d+(?:\.\d+)?)\s*[,\s]\s*([-+]?\d+(?:\.\d+)?)$""")

        fun provideFactory(
            geocoder: Geocoder,
            searchHistoryRepository: SearchHistoryRepository,
            savedPlacesRepository: SavedPlacesRepository,
            fusedLocationProviderClient: FusedLocationProviderClient
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LocationPickerViewModel(
                    geocoder,
                    searchHistoryRepository,
                    savedPlacesRepository,
                    fusedLocationProviderClient
                ) as T
            }
        }
    }
}
