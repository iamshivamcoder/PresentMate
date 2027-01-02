package com.example.presentmate.ui.components.location

import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.presentmate.R
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import kotlinx.coroutines.delay
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon

private const val MAP_DEBOUNCE_DELAY = 300L
private const val PROGRAMMATIC_MOVE_THRESHOLD_METERS = 10.0

/**
 * A container for the osmdroid MapView.
 *
 * @param modifier The modifier to be applied to the MapView.
 * @param selectedLocation The currently selected location.
 * @param onMapMove Called when the map is moved by the user.
 * @param onMapMoveFinished Called when the map movement is finished.
 * @param zoomLevel The zoom level to apply to the map.
 * @param mapMoveDebounce The debounce delay for map movements.
 * @param previewRadiusMeters Optional geofence radius preview circle rendered around the center.
 * @param onMapViewReady Optional callback exposing the created MapView for zoom/recenter controls.
 */
@Composable
internal fun MapViewContainer(
    modifier: Modifier = Modifier,
    selectedLocation: GeoPoint?,
    onMapMove: (GeoPoint) -> Unit,
    onMapMoveFinished: () -> Unit,
    zoomLevel: Double = 15.0,
    mapMoveDebounce: Long = MAP_DEBOUNCE_DELAY,
    previewRadiusMeters: Float? = null,
    onMapViewReady: ((MapView?) -> Unit)? = null
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Map Preview",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val isDarkTheme = LocalIsVibrantTheme.current || MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tileSource = MapTileSources.tileSourceFor(isDarkTheme)

    val currentOnMapMove by rememberUpdatedState(onMapMove)
    val currentOnMapMoveFinished by rememberUpdatedState(onMapMoveFinished)
    val currentOnMapViewReady by rememberUpdatedState(onMapViewReady)
    val currentPreviewRadius by rememberUpdatedState(previewRadiusMeters)

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var isProgrammaticMove by remember { mutableStateOf(false) }
    var isUserPanning by remember { mutableStateOf(false) }
    var hasAppliedInitialZoom by remember { mutableStateOf(false) }
    var lastAppliedZoom by remember { mutableStateOf(zoomLevel) }
    var mapMoveCounter by remember { mutableIntStateOf(0) }

    val circleOverlay = remember {
        Polygon().apply {
            infoWindow = null
        }
    }

    val updatePreviewCircle: (MapView, GeoPoint) -> Unit = remember(primaryColor) {
        { map, center ->
            val radius = currentPreviewRadius
            if (radius != null && radius > 0f) {
                val baseArgb = primaryColor.toArgb()
                val fillArgb = AndroidColor.argb(
                    0x33,
                    AndroidColor.red(baseArgb),
                    AndroidColor.green(baseArgb),
                    AndroidColor.blue(baseArgb)
                )
                circleOverlay.points = Polygon.pointsAsCircle(center, radius.toDouble())
                circleOverlay.fillPaint.color = fillArgb
                circleOverlay.outlinePaint.color = baseArgb
                circleOverlay.outlinePaint.strokeWidth = 3.5f
                if (!map.overlays.contains(circleOverlay)) {
                    map.overlays.add(0, circleOverlay)
                }
            } else {
                map.overlays.remove(circleOverlay)
            }
            map.invalidate()
        }
    }

    val mapListener = remember {
        object : MapListener {
            private fun handleViewportChanged(): Boolean {
                val map = mapViewRef ?: return false
                val rawCenter = map.mapCenter ?: return false
                val center = GeoPoint(rawCenter.latitude, rawCenter.longitude)
                if (currentPreviewRadius != null) {
                    updatePreviewCircle(map, center)
                }
                if (isProgrammaticMove) {
                    return false
                }
                currentOnMapMove(center)
                mapMoveCounter++
                return true
            }

            override fun onScroll(event: ScrollEvent?): Boolean {
                if (event != null && event.x == 0 && event.y == 0 && !isUserPanning) {
                    return false
                }
                return handleViewportChanged()
            }

            override fun onZoom(event: ZoomEvent?): Boolean = handleViewportChanged()
        }
    }

    // Animate only on meaningful external target changes (never fight user drags or self-updates)
    LaunchedEffect(selectedLocation, mapViewRef) {
        val map = mapViewRef ?: return@LaunchedEffect
        val target = selectedLocation ?: return@LaunchedEffect
        if (isUserPanning) return@LaunchedEffect

        val currentCenter = map.mapCenter?.let { GeoPoint(it.latitude, it.longitude) }
        val distanceMeters = currentCenter?.distanceToAsDouble(target) ?: Double.MAX_VALUE
        if (distanceMeters > PROGRAMMATIC_MOVE_THRESHOLD_METERS) {
            isProgrammaticMove = true
            if (currentCenter == null) {
                map.controller.setCenter(target)
            } else {
                map.controller.animateTo(target)
            }
            updatePreviewCircle(map, target)
            delay(450L)
            isProgrammaticMove = false
        }
    }

    // Avoid redundant setZoom on initial mount; apply only on explicit zoomLevel updates
    LaunchedEffect(zoomLevel, mapViewRef) {
        val map = mapViewRef ?: return@LaunchedEffect
        if (!hasAppliedInitialZoom) {
            hasAppliedInitialZoom = true
            lastAppliedZoom = zoomLevel
            return@LaunchedEffect
        }
        if (kotlin.math.abs(zoomLevel - lastAppliedZoom) > 0.05) {
            lastAppliedZoom = zoomLevel
            isProgrammaticMove = true
            map.controller.setZoom(zoomLevel)
            delay(250L)
            isProgrammaticMove = false
        }
    }

    LaunchedEffect(previewRadiusMeters, mapViewRef) {
        val map = mapViewRef ?: return@LaunchedEffect
        val center = map.mapCenter?.let { GeoPoint(it.latitude, it.longitude) }
            ?: selectedLocation
            ?: return@LaunchedEffect
        updatePreviewCircle(map, center)
    }

    LaunchedEffect(mapMoveCounter) {
        if (mapMoveCounter > 0) {
            delay(mapMoveDebounce)
            currentOnMapMoveFinished()
        }
    }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val map = mapViewRef
        if (map == null) {
            return@DisposableEffect onDispose { }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    AndroidView(
        factory = { viewContext ->
            MapView(viewContext).apply {
                setMultiTouchControls(true)
                setTileSource(tileSource)
                isTilesScaledToDpi = true
                minZoomLevel = 3.0
                maxZoomLevel = 19.0
                controller.setZoom(zoomLevel)
                selectedLocation?.let {
                    controller.setCenter(GeoPoint(it.latitude, it.longitude))
                    updatePreviewCircle(this, GeoPoint(it.latitude, it.longitude))
                }
                addMapListener(mapListener)
                setOnTouchListener { view, motionEvent ->
                    when (motionEvent.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            isUserPanning = true
                            isProgrammaticMove = false
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            isUserPanning = false
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }
                mapViewRef = this
                currentOnMapViewReady?.invoke(this)
            }
        },
        update = { map ->
            if (map.tileProvider?.tileSource?.name() != tileSource.name()) {
                map.setTileSource(tileSource)
                map.invalidate()
            }
        },
        onRelease = { map ->
            map.removeMapListener(mapListener)
            map.overlays.remove(circleOverlay)
            map.onDetach()
            if (mapViewRef === map) {
                mapViewRef = null
            }
            currentOnMapViewReady?.invoke(null)
        },
        modifier = modifier.semantics {
            contentDescription = context.getString(R.string.map_content_description)
        }
    )
}

@Composable
internal fun LocationPermissionRationaleDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.MyLocation,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Location Access Needed",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "This app needs access to your device's location to provide accurate location-based features. Your location data is used only for selecting locations on the map and is not shared with third parties.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Grant Permission")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now")
            }
        }
    )
}
