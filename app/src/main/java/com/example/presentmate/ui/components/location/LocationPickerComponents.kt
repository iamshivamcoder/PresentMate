package com.example.presentmate.ui.components.location

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.presentmate.viewmodel.LocationPickerUiState
import com.example.presentmate.viewmodel.LocationPickerViewModel
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.util.Locale

@Composable
fun SelectedAddressCard(
    modifier: Modifier = Modifier,
    addressText: String,
    isVisible: Boolean,
    elevation: Dp = 4.dp
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Selected address: $addressText" },
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.GpsFixed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = addressText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun LocationPickerContent(
    viewModel: LocationPickerViewModel,
    uiState: LocationPickerUiState,
    onLocationConfirmed: (GeoPoint) -> Unit,
    previewRadiusMeters: Float = uiState.geofenceRadius,
    onRecenterClick: (() -> Unit)? = null
) {
    var mapView by remember { mutableStateOf<MapView?>(null) }

    val displayAddress = remember(uiState.addressText, uiState.selectedLocation) {
        uiState.addressText.takeIf { it.isNotBlank() }
            ?: uiState.selectedLocation?.let {
                String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude)
            }.orEmpty()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Map View - Full screen with live radius preview circle
        MapViewContainer(
            modifier = Modifier.fillMaxSize(),
            selectedLocation = uiState.selectedLocation,
            onMapMove = viewModel::onMapMove,
            onMapMoveFinished = viewModel::onMapMoveFinished,
            previewRadiusMeters = previewRadiusMeters,
            onMapViewReady = { mapView = it }
        )

        // Exact-center teardrop pin (tip sits directly on map center)
        Box(
            modifier = Modifier.align(Alignment.Center),
            contentAlignment = Alignment.Center
        ) {
            CenterIcon(
                isMapMoving = uiState.isMapMoving,
                isFetchingLocation = uiState.isFetchingLocation
            )
        }

        // Right-edge floating map controls (zoom +/- and recenter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SmallFloatingActionButton(
                        onClick = { mapView?.controller?.zoomIn() },
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Zoom in",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.width(24.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    SmallFloatingActionButton(
                        onClick = { mapView?.controller?.zoomOut() },
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Zoom out",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            SmallFloatingActionButton(
                onClick = {
                    if (onRecenterClick != null) {
                        onRecenterClick()
                    } else {
                        uiState.selectedLocation?.let { mapView?.controller?.animateTo(it) }
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                contentColor = MaterialTheme.colorScheme.primary,
                shape = CircleShape
            ) {
                if (uiState.isFetchingLocation) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = "Recenter on current location",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Bottom Address + Confirm bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.isMapMoving || uiState.isFetchingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.GpsFixed,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.isMapMoving) "Selecting location..." else "Selected Location",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (displayAddress.isNotEmpty()) displayAddress else "Move map to select location",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Button(
                    onClick = { uiState.selectedLocation?.let(onLocationConfirmed) },
                    enabled = uiState.selectedLocation != null && !uiState.isMapMoving,
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Text(
                        text = "Confirm",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

private val PIN_WIDTH = 40.dp
private val PIN_HEIGHT = 50.dp

@Composable
internal fun CenterIcon(isMapMoving: Boolean, isFetchingLocation: Boolean) {
    val isLoading = isMapMoving || isFetchingLocation
    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val surfaceColor = MaterialTheme.colorScheme.surface

    val liftPx = with(density) { if (isLoading) (-10).dp.toPx() else 0f }
    val animatedLift by animateFloatAsState(
        targetValue = liftPx,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pin_lift"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isLoading) 1.08f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pin_scale"
    )
    val shadowScale by animateFloatAsState(
        targetValue = if (isLoading) 0.7f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pin_shadow_scale"
    )

    val halfPinHeightPx = with(density) { (PIN_HEIGHT / 2).toPx() }

    Box(
        modifier = Modifier
            .size(width = PIN_WIDTH, height = PIN_HEIGHT)
            .semantics {
                contentDescription = if (isLoading) "Loading location" else "Location marker"
            },
        contentAlignment = Alignment.Center
    ) {
        // Ground contact dot positioned exactly at map center
        Canvas(
            modifier = Modifier
                .size(12.dp)
                .graphicsLayer {
                    scaleX = shadowScale
                    scaleY = shadowScale
                }
        ) {
            drawOval(color = Color.Black.copy(alpha = 0.28f))
        }

        // Teardrop pin shifted up by half its height so its tip rests directly on map center
        Box(
            modifier = Modifier
                .size(width = PIN_WIDTH, height = PIN_HEIGHT)
                .graphicsLayer {
                    translationY = -halfPinHeightPx + animatedLift
                    scaleX = animatedScale
                    scaleY = animatedScale
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val headRadius = w * 0.42f
                val headCenter = Offset(w / 2f, headRadius + w * 0.06f)

                val pinPath = Path().apply {
                    moveTo(w / 2f, h)
                    cubicTo(
                        w * 0.42f, h * 0.78f,
                        headCenter.x - headRadius, headCenter.y + headRadius * 0.85f,
                        headCenter.x - headRadius, headCenter.y
                    )
                    cubicTo(
                        headCenter.x - headRadius, headCenter.y - headRadius * 1.15f,
                        headCenter.x + headRadius, headCenter.y - headRadius * 1.15f,
                        headCenter.x + headRadius, headCenter.y
                    )
                    cubicTo(
                        headCenter.x + headRadius, headCenter.y + headRadius * 0.85f,
                        w * 0.58f, h * 0.78f,
                        w / 2f, h
                    )
                    close()
                }

                drawPath(path = pinPath, color = primaryColor, style = Fill)
                drawPath(
                    path = pinPath,
                    color = surfaceColor,
                    style = Stroke(width = w * 0.06f)
                )
                drawCircle(
                    color = onPrimaryColor,
                    radius = headRadius * 0.38f,
                    center = headCenter
                )
            }
        }
    }
}
