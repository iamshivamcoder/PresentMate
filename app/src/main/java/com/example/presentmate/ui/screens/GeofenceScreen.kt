package com.example.presentmate.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.presentmate.data.GeofencePreferencesRepository
import com.example.presentmate.data.SavedPlace
import com.example.presentmate.data.SavedPlacesRepository
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.geofence.GeofenceManager
import com.example.presentmate.geofence.GeofenceUtils
import com.example.presentmate.ui.components.location.MapTileSources
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.utils.LocationUtils
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import kotlin.math.abs
import kotlin.math.ln

private fun zoomForRadius(radiusMeters: Float): Double {
    // Fit circle comfortably across ~55% of viewport width on phone screens
    val safeRadius = radiusMeters.coerceIn(50f, 1000f).toDouble()
    return (16.0 - ln(safeRadius / 160.0) / ln(2.0)).coerceIn(12.5, 18.0)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun GeofenceScreen(
    navController: NavController,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isInspectionMode = LocalInspectionMode.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val db = remember { PresentMateDatabase.getDatabase(context) }
    val savedPlacesRepository = remember { SavedPlacesRepository(db.savedPlaceDao()) }
    val geofenceManager = remember { GeofenceManager(context) }
    val geofencePendingIntent = remember { GeofenceUtils.createGeofencePendingIntent(context) }

    val savedPlaces by savedPlacesRepository.getAll().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedSavedPlace by remember { mutableStateOf<SavedPlace?>(null) }
    var radiusMeters by remember { mutableFloatStateOf(GeofencePreferencesRepository.getGeofenceRadius(context)) }
    var isTrackingEnabled by remember { mutableStateOf(GeofencePreferencesRepository.isGeofenceEnabled(context)) }
    var placePendingDelete by remember { mutableStateOf<SavedPlace?>(null) }
    var hasCenteredMapOnce by remember { mutableStateOf(false) }

    // Android 11+ safe permission flow: request foreground location first
    val foregroundPermissionsState = rememberMultiplePermissionsState(
        permissions = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
    val backgroundPermissionState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        rememberPermissionState(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    } else {
        null
    }
    val notificationPermissionState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        null
    }

    var isLocationEnabled by remember { mutableStateOf(LocationUtils.isLocationEnabled(context)) }
    var hasFineLocation by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasBackgroundLocation by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val refreshEnvironment = {
        isLocationEnabled = LocationUtils.isLocationEnabled(context)
        hasFineLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        hasBackgroundLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val hasAnyForegroundLocation = foregroundPermissionsState.permissions.any { it.status.isGranted } || hasFineLocation

    var showPermissionRationale by rememberSaveable { mutableStateOf(false) }
    var hasRequestedForeground by rememberSaveable { mutableStateOf(false) }
    var showLocationServicesDialog by rememberSaveable { mutableStateOf(false) }

    // Keep selectedSavedPlace synchronized with Room list and stored place ID
    LaunchedEffect(savedPlaces) {
        if (savedPlaces.isEmpty()) {
            selectedSavedPlace = null
            return@LaunchedEffect
        }
        val currentSelectionId = selectedSavedPlace?.id
        val matchingCurrent = currentSelectionId?.let { id -> savedPlaces.find { it.id == id } }
        if (matchingCurrent != null) {
            selectedSavedPlace = matchingCurrent
            return@LaunchedEffect
        }

        val savedPlaceId = GeofencePreferencesRepository.getGeofencePlaceId(context)
        val foundPlace = if (savedPlaceId != -1) {
            savedPlaces.find { it.id == savedPlaceId }
        } else {
            val savedLat = GeofencePreferencesRepository.getGeofenceLatitudeDouble(context)
            val savedLon = GeofencePreferencesRepository.getGeofenceLongitudeDouble(context)
            savedPlaces.find {
                abs(it.latitude - savedLat) < 0.0001 && abs(it.longitude - savedLon) < 0.0001
            }
        }
        val resolved = foundPlace ?: savedPlaces.firstOrNull()
        selectedSavedPlace = resolved
        if (resolved != null && resolved.radius >= 50f) {
            radiusMeters = resolved.radius.coerceIn(50f, 1000f)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasAnyForegroundLocation && !hasRequestedForeground) {
            if (foregroundPermissionsState.shouldShowRationale) {
                showPermissionRationale = true
            } else {
                hasRequestedForeground = true
                foregroundPermissionsState.launchMultiplePermissionRequest()
            }
        }
    }

    LaunchedEffect(
        foregroundPermissionsState.permissions.map { it.status },
        backgroundPermissionState?.status,
        notificationPermissionState?.status
    ) {
        refreshEnvironment()
    }

    val openAppSettings = {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        context.startActivity(intent)
    }

    val centerPoint = selectedSavedPlace?.let { GeoPoint(it.latitude, it.longitude) }
        ?: GeoPoint(20.5937, 78.9629)

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    val circleOverlay = remember { Polygon().apply { infoWindow = null } }
    val centerMarker = remember(mapViewRef) {
        mapViewRef?.let { map ->
            Marker(map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                infoWindow = null
            }
        }
    }
    val primaryColor = colorScheme.primary

    // Update map position & zoom cleanly (no double setCenter + animateTo cancellation)
    LaunchedEffect(selectedSavedPlace?.id, mapViewRef) {
        val map = mapViewRef ?: return@LaunchedEffect
        val targetZoom = if (selectedSavedPlace != null) zoomForRadius(radiusMeters) else 5.0
        if (!hasCenteredMapOnce) {
            map.controller.setZoom(targetZoom)
            map.controller.setCenter(centerPoint)
            hasCenteredMapOnce = true
        } else {
            map.controller.setZoom(targetZoom)
            map.controller.animateTo(centerPoint)
        }
    }

    // Update circle overlay & pin marker cleanly
    DisposableEffect(mapViewRef, centerMarker, radiusMeters, centerPoint, selectedSavedPlace?.id, primaryColor) {
        val map = mapViewRef
        if (map != null) {
            val baseArgb = primaryColor.toArgb()
            val fillArgb = AndroidColor.argb(
                0x38,
                AndroidColor.red(baseArgb),
                AndroidColor.green(baseArgb),
                AndroidColor.blue(baseArgb)
            )
            circleOverlay.points = Polygon.pointsAsCircle(centerPoint, radiusMeters.toDouble())
            circleOverlay.fillPaint.color = fillArgb
            circleOverlay.outlinePaint.color = baseArgb
            circleOverlay.outlinePaint.strokeWidth = 4f

            if (selectedSavedPlace != null) {
                if (!map.overlays.contains(circleOverlay)) {
                    map.overlays.add(0, circleOverlay)
                }
                centerMarker?.let { marker ->
                    marker.position = centerPoint
                    marker.title = selectedSavedPlace?.name ?: "Geofence"
                    if (!map.overlays.contains(marker)) {
                        map.overlays.add(marker)
                    }
                }
            } else {
                map.overlays.remove(circleOverlay)
                centerMarker?.let { map.overlays.remove(it) }
            }
            map.invalidate()
        }

        onDispose {
            map?.overlays?.remove(circleOverlay)
            centerMarker?.let { map?.overlays?.remove(it) }
        }
    }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    refreshEnvironment()
                    mapViewRef?.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text("Location Access Needed") },
            text = { Text("Foreground location lets the map center on you. You can enable 'Allow all the time' separately for automatic geofencing.") },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionRationale = false
                        hasRequestedForeground = true
                        foregroundPermissionsState.launchMultiplePermissionRequest()
                    }
                ) {
                    Text("Grant Location")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) {
                    Text("Not Now")
                }
            }
        )
    }

    if (showLocationServicesDialog) {
        LocationServicesDisabledDialog(
            onDismiss = { showLocationServicesDialog = false },
            onConfirm = {
                showLocationServicesDialog = false
                val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                context.startActivity(intent)
            }
        )
    }

    placePendingDelete?.let { place ->
        AlertDialog(
            onDismissRequest = { placePendingDelete = null },
            title = { Text("Delete Saved Location?") },
            text = { Text("Remove \"${place.name}\" from your saved geofence locations?") },
            confirmButton = {
                Button(
                    onClick = {
                        placePendingDelete = null
                        scope.launch {
                            savedPlacesRepository.delete(place)
                            if (selectedSavedPlace?.id == place.id) {
                                val nextPlace = savedPlaces.firstOrNull { it.id != place.id }
                                selectedSavedPlace = nextPlace
                                if (nextPlace != null) {
                                    val nextRadius = nextPlace.radius.coerceIn(50f, 1000f)
                                    radiusMeters = nextRadius
                                    GeofencePreferencesRepository.saveGeofenceSelection(
                                        context = context,
                                        placeId = nextPlace.id,
                                        placeName = nextPlace.name,
                                        latitude = nextPlace.latitude,
                                        longitude = nextPlace.longitude,
                                        radius = nextRadius,
                                        enabled = isTrackingEnabled
                                    )
                                    if (isTrackingEnabled && hasFineLocation && hasBackgroundLocation && isLocationEnabled) {
                                        geofenceManager.addGeofence(
                                            nextPlace.id.toString(),
                                            nextPlace.latitude,
                                            nextPlace.longitude,
                                            nextRadius,
                                            geofencePendingIntent
                                        )
                                    }
                                } else {
                                    isTrackingEnabled = false
                                    GeofencePreferencesRepository.clearSelectedPlace(context)
                                    geofenceManager.removeGeofence(geofencePendingIntent)
                                }
                            }
                        }
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { placePendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val isVibrant = LocalIsVibrantTheme.current
    val isDarkTheme = isVibrant || colorScheme.background.luminance() < 0.5f
    val mapTileSource = MapTileSources.tileSourceFor(isDarkTheme)
    val sheetBgColor = if (isVibrant) Color(0xE614193D) else colorScheme.surface

    Scaffold(
        modifier = modifier,
        containerColor = if (isVibrant) Color.Transparent else colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        // Fixed top map pane + independently scrollable controls sheet (no scroll conflict over map)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                if (isInspectionMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Map Preview", color = colorScheme.onSurfaceVariant)
                    }
                } else {
                    AndroidView(
                        factory = { viewContext ->
                            MapView(viewContext).apply {
                                setMultiTouchControls(true)
                                setTileSource(mapTileSource)
                                isTilesScaledToDpi = true
                                minZoomLevel = 3.0
                                maxZoomLevel = 19.0
                                mapViewRef = this
                            }
                        },
                        update = { map ->
                            if (map.tileProvider?.tileSource?.name() != mapTileSource.name()) {
                                map.setTileSource(mapTileSource)
                                map.invalidate()
                            }
                        },
                        onRelease = { map ->
                            map.overlays.clear()
                            map.onDetach()
                            if (mapViewRef === map) {
                                mapViewRef = null
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = sheetBgColor,
                border = if (isVibrant) BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)) else null
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                ) {
                    // Inline optional permission & GPS banners (map remains visible!)
                    if (!isLocationEnabled) {
                        PermissionBannerCard(
                            icon = { Icon(Icons.Default.LocationOff, contentDescription = null, tint = colorScheme.error) },
                            title = "Location Services Off",
                            message = "Enable GPS so geofences can trigger automatically.",
                            actionLabel = "Enable",
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer,
                            onAction = { showLocationServicesDialog = true }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (!hasAnyForegroundLocation) {
                        PermissionBannerCard(
                            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = colorScheme.onSecondaryContainer) },
                            title = "Location Permission Needed",
                            message = "Grant foreground location to center the map and configure geofences.",
                            actionLabel = "Grant",
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            onAction = {
                                if (foregroundPermissionsState.shouldShowRationale) {
                                    showPermissionRationale = true
                                } else {
                                    hasRequestedForeground = true
                                    foregroundPermissionsState.launchMultiplePermissionRequest()
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    } else if (!hasBackgroundLocation) {
                        PermissionBannerCard(
                            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = colorScheme.onSecondaryContainer) },
                            title = "Background Location Optional for Map",
                            message = "Select \"Allow all the time\" so automatic tracking works while the app is closed.",
                            actionLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Settings" else "Allow",
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            onAction = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    openAppSettings()
                                } else {
                                    backgroundPermissionState?.launchPermissionRequest()
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionBannerCard(
                            icon = { Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = colorScheme.onSurfaceVariant) },
                            title = "Notifications Disabled",
                            message = "Allow notifications to get enter alerts and confirm exit times.",
                            actionLabel = "Allow",
                            containerColor = colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            contentColor = colorScheme.onSurface,
                            onAction = { notificationPermissionState?.launchPermissionRequest() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Text(
                        text = "Choose a Saved Location",
                        style = typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    if (savedPlaces.isEmpty()) {
                        Text(
                            text = "No saved locations yet. Tap \"Add New Location\" below to pin a spot on the map.",
                            style = typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            savedPlaces.forEach { place ->
                                val isSelected = selectedSavedPlace?.id == place.id
                                Card(
                                    onClick = {
                                        selectedSavedPlace = place
                                        val nextRadius = place.radius.coerceIn(50f, 1000f)
                                        radiusMeters = nextRadius
                                        GeofencePreferencesRepository.saveGeofenceSelection(
                                            context = context,
                                            placeId = place.id,
                                            placeName = place.name,
                                            latitude = place.latitude,
                                            longitude = place.longitude,
                                            radius = nextRadius
                                        )
                                        if (isTrackingEnabled && hasFineLocation && hasBackgroundLocation && isLocationEnabled) {
                                            geofenceManager.addGeofence(
                                                place.id.toString(),
                                                place.latitude,
                                                place.longitude,
                                                nextRadius,
                                                geofencePendingIntent
                                            )
                                        }
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    border = if (isSelected) {
                                        BorderStroke(1.5.dp, colorScheme.primary)
                                    } else if (isVibrant) {
                                        BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                    } else {
                                        null
                                    },
                                    colors = CardDefaults.cardColors(
                                        containerColor = when {
                                            isSelected -> colorScheme.primaryContainer.copy(alpha = 0.35f)
                                            isVibrant -> Color.Transparent
                                            else -> colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (!isSelected && isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                                                else Modifier
                                            )
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LocationOn,
                                            contentDescription = null,
                                            tint = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = place.name,
                                                style = typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = place.address,
                                                style = typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = colorScheme.primary,
                                                modifier = Modifier
                                                    .padding(horizontal = 4.dp)
                                                    .size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { placePendingDelete = place },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete ${place.name}",
                                                tint = colorScheme.error.copy(alpha = 0.85f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Radius: ${radiusMeters.toInt()} meters",
                        style = typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    Slider(
                        value = radiusMeters,
                        onValueChange = { radiusMeters = it },
                        onValueChangeFinished = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            val finalRadius = radiusMeters.coerceIn(50f, 1000f)
                            GeofencePreferencesRepository.setGeofenceRadius(context, finalRadius)
                            selectedSavedPlace?.let { place ->
                                scope.launch {
                                    savedPlacesRepository.insert(place.copy(radius = finalRadius))
                                }
                                mapViewRef?.controller?.setZoom(zoomForRadius(finalRadius))
                                if (isTrackingEnabled && hasFineLocation && hasBackgroundLocation && isLocationEnabled) {
                                    geofenceManager.addGeofence(
                                        place.id.toString(),
                                        place.latitude,
                                        place.longitude,
                                        finalRadius,
                                        geofencePendingIntent
                                    )
                                }
                            }
                        },
                        valueRange = 50f..1000f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Geofence radius slider" },
                        colors = SliderDefaults.colors(
                            thumbColor = colorScheme.primary,
                            activeTrackColor = colorScheme.primary,
                            inactiveTrackColor = colorScheme.surfaceVariant
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Geofence",
                                style = typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "Start sessions on arrival and prompt on exit",
                                style = typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isTrackingEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    val place = selectedSavedPlace
                                    when {
                                        place == null -> scope.launch {
                                            snackbarHostState.showSnackbar("Select or add a location first.")
                                        }
                                        !hasFineLocation -> scope.launch {
                                            snackbarHostState.showSnackbar("Grant location access first.")
                                        }
                                        !hasBackgroundLocation -> scope.launch {
                                            snackbarHostState.showSnackbar("Set Location permission to \"Allow all the time\" first.")
                                        }
                                        !isLocationEnabled -> showLocationServicesDialog = true
                                        else -> {
                                            isTrackingEnabled = true
                                            GeofencePreferencesRepository.saveGeofenceSelection(
                                                context = context,
                                                placeId = place.id,
                                                placeName = place.name,
                                                latitude = place.latitude,
                                                longitude = place.longitude,
                                                radius = radiusMeters,
                                                enabled = true
                                            )
                                            geofenceManager.addGeofence(
                                                place.id.toString(),
                                                place.latitude,
                                                place.longitude,
                                                radiusMeters,
                                                geofencePendingIntent
                                            )
                                        }
                                    }
                                } else {
                                    isTrackingEnabled = false
                                    GeofencePreferencesRepository.setGeofenceEnabled(context, false)
                                    geofenceManager.removeGeofence(geofencePendingIntent)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colorScheme.primary,
                                checkedTrackColor = colorScheme.primaryContainer,
                                uncheckedThumbColor = colorScheme.outline,
                                uncheckedTrackColor = colorScheme.surfaceVariant
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = { navController.navigate("locationPickerScreen") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Add New Location")
                    }

                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun PermissionBannerCard(
    icon: @Composable () -> Unit,
    title: String,
    message: String,
    actionLabel: String,
    containerColor: Color,
    contentColor: Color,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor
                )
                Text(
                    text = message,
                    style = typography.bodySmall,
                    color = contentColor.copy(alpha = 0.85f)
                )
            }
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun LocationServicesDisabledDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Location Services Disabled") },
        text = { Text("Please enable location services for automatic session tracking.") },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Enable")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

