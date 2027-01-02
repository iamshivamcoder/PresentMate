package com.example.presentmate.ui.screens

import android.Manifest
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.presentmate.SearchHistoryRepository
import com.example.presentmate.data.SavedPlacesRepository
import com.example.presentmate.ui.components.LocationSearchBar
import com.example.presentmate.ui.components.SearchOverlay
import com.example.presentmate.ui.components.common.InitialLoadingContent
import com.example.presentmate.ui.components.location.LocationPermissionRationaleDialog
import com.example.presentmate.ui.components.location.LocationPickerContent
import com.example.presentmate.ui.components.location.SaveLocationDialog
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.viewmodel.LocationPickerErrorAction
import com.example.presentmate.viewmodel.LocationPickerViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.android.gms.location.LocationServices
import org.osmdroid.util.GeoPoint
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun LocationPickerScreen(
    searchHistoryRepository: SearchHistoryRepository,
    savedPlacesRepository: SavedPlacesRepository,
    onLocationConfirmed: (GeoPoint) -> Unit,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val geocoder = remember { Geocoder(context, Locale.getDefault()) }
    val fusedLocationProviderClient = remember { LocationServices.getFusedLocationProviderClient(context) }

    val locationPermissionsState = rememberMultiplePermissionsState(
        permissions = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
    val hasAnyLocationPermission = locationPermissionsState.permissions.any { it.status.isGranted }

    val viewModel: LocationPickerViewModel = viewModel(
        factory = LocationPickerViewModel.provideFactory(
            geocoder,
            searchHistoryRepository,
            savedPlacesRepository,
            fusedLocationProviderClient
        )
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showPermissionRationale by rememberSaveable { mutableStateOf(false) }
    var hasRequestedPermission by rememberSaveable { mutableStateOf(false) }
    var isSavingLocation by remember { mutableStateOf(false) }

    var locationName by rememberSaveable { mutableStateOf("") }
    var geofenceRadius by rememberSaveable { mutableFloatStateOf(uiState.geofenceRadius) }
    var enableGeofencing by rememberSaveable { mutableStateOf(uiState.enableGeofencing) }

    // Keep radius synced when selecting a saved place
    LaunchedEffect(uiState.geofenceRadius) {
        geofenceRadius = uiState.geofenceRadius
    }

    // Handle errors with smart Snackbar Retry
    LaunchedEffect(uiState.error, uiState.errorAction) {
        val errorMessage = uiState.error ?: return@LaunchedEffect
        val action = uiState.errorAction
        val actionLabel = if (action != LocationPickerErrorAction.NONE) "Retry" else null
        val result = snackbarHostState.showSnackbar(
            message = errorMessage,
            actionLabel = actionLabel,
            duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            when (action) {
                LocationPickerErrorAction.RETRY_SEARCH -> viewModel.onPerformSearch()
                LocationPickerErrorAction.RETRY_CURRENT_LOCATION -> viewModel.getCurrentLocation()
                LocationPickerErrorAction.NONE -> Unit
            }
        }
        viewModel.clearError()
    }

    // Request foreground location softly on first entry without blocking the map
    LaunchedEffect(Unit) {
        if (!hasAnyLocationPermission && !hasRequestedPermission) {
            hasRequestedPermission = true
            locationPermissionsState.launchMultiplePermissionRequest()
        }
    }

    // Show permission rationale dialog (cancel dismisses dialog so user can still pan/search)
    if (showPermissionRationale) {
        LocationPermissionRationaleDialog(
            onDismiss = { showPermissionRationale = false },
            onConfirm = {
                showPermissionRationale = false
                hasRequestedPermission = true
                locationPermissionsState.launchMultiplePermissionRequest()
            }
        )
    }

    if (showSaveDialog) {
        SaveLocationDialog(
            onDismissRequest = {
                if (!isSavingLocation) showSaveDialog = false
            },
            onConfirm = { newLocationName, newGeofenceRadius, newEnableGeofencing ->
                if (isSavingLocation) return@SaveLocationDialog
                isSavingLocation = true
                viewModel.saveLocationAndGeofence(
                    context = context,
                    locationName = newLocationName,
                    geofenceRadius = newGeofenceRadius,
                    enableGeofencing = newEnableGeofencing,
                    onComplete = { savedPoint ->
                        isSavingLocation = false
                        showSaveDialog = false
                        onLocationConfirmed(savedPoint)
                    },
                    onError = {
                        isSavingLocation = false
                    }
                )
            },
            isConfirmEnabled = uiState.selectedLocation != null && !isSavingLocation,
            locationName = locationName,
            onLocationNameChange = { locationName = it },
            geofenceRadius = geofenceRadius,
            onGeofenceRadiusChange = { geofenceRadius = it },
            enableGeofencing = enableGeofencing,
            onEnableGeofencingChange = { enableGeofencing = it }
        )
    }

    val isVibrant = LocalIsVibrantTheme.current
    val showSearchOverlay = uiState.isSearchFocused || uiState.isSearching || uiState.suggestions.isNotEmpty()

    val dismissSearch = {
        focusManager.clearFocus()
        keyboardController?.hide()
        viewModel.onSearchFocusChanged(false)
    }

    val requestCurrentLocation = {
        if (hasAnyLocationPermission) {
            dismissSearch()
            viewModel.getCurrentLocation()
        } else if (locationPermissionsState.shouldShowRationale) {
            showPermissionRationale = true
        } else {
            hasRequestedPermission = true
            locationPermissionsState.launchMultiplePermissionRequest()
        }
    }

    Scaffold(
        containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isVibrant) Color.Transparent
                        else MaterialTheme.colorScheme.surface
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                LocationSearchBar(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    searchQuery = uiState.searchQuery,
                    onSearchQueryChanged = viewModel::onSearchQueryChanged,
                    onPerformSearch = { viewModel.onPerformSearch(uiState.searchQuery) },
                    onClearSearch = {
                        viewModel.onClearSearch()
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onGoToCurrentLocation = requestCurrentLocation,
                    onFocusChanged = viewModel::onSearchFocusChanged
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (uiState.isInitializing) {
                InitialLoadingContent()
            } else {
                LocationPickerContent(
                    viewModel = viewModel,
                    uiState = uiState,
                    previewRadiusMeters = geofenceRadius,
                    onRecenterClick = requestCurrentLocation,
                    onLocationConfirmed = {
                        if (locationName.isBlank()) {
                            locationName = viewModel.suggestedLocationName()
                        }
                        showSaveDialog = true
                    }
                )
            }

            // Non-blocking optional location grant chip when both fine & coarse are denied
            if (!hasAnyLocationPermission && !showSearchOverlay) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Location off — search or pan manually",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TextButton(
                            onClick = {
                                if (locationPermissionsState.shouldShowRationale) {
                                    showPermissionRationale = true
                                } else {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                }
                            }
                        ) {
                            Text("Grant")
                        }
                    }
                }
            }

            // Search suggestions, history, and saved places overlay
            SearchOverlay(
                visible = showSearchOverlay,
                isSearching = uiState.isSearching,
                suggestions = uiState.suggestions,
                history = uiState.history,
                savedPlaces = uiState.savedPlaces,
                onSuggestionClicked = { address ->
                    viewModel.onSuggestionClicked(address)
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
                onHistoryItemClicked = { query ->
                    viewModel.onHistoryItemClicked(query)
                },
                onRemoveFromHistory = viewModel::onRemoveFromHistory,
                onSavedPlaceClicked = { place ->
                    viewModel.onSavedPlaceClicked(place)
                    locationName = place.name
                    geofenceRadius = place.radius.coerceIn(50f, 1000f)
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
                onDismiss = dismissSearch
            )
        }
    }
}
