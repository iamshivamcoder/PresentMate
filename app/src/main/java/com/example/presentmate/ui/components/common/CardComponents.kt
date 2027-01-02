package com.example.presentmate.ui.components.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CardShape = RoundedCornerShape(16.dp)

@Composable
private fun cardBorderStroke(): BorderStroke? {
    val isVibrant = LocalIsVibrantTheme.current
    return if (isVibrant) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    } else {
        null
    }
}

@Composable
private fun cardBackgroundModifier(): Modifier {
    val isVibrant = LocalIsVibrantTheme.current
    return if (isVibrant) {
        Modifier.background(PresentMateVibrantGradients.cardBrush)
    } else {
        Modifier
    }
}

@Composable
fun CurrentStatusCard(
    isTracking: Boolean,
    location: String,
    modifier: Modifier = Modifier,
    hasLocationSelected: Boolean = location.isNotBlank() && location != "No location selected",
    isInsideArea: Boolean? = null,
    lastTransitionTimeMs: Long = 0L,
    isLocationEnabled: Boolean = true,
    hasLocationPermissions: Boolean = true
) {
    val isVibrant = LocalIsVibrantTheme.current
    val formattedTransitionTime = remember(lastTransitionTimeMs) {
        if (lastTransitionTimeMs > 0L) {
            Instant.ofEpochMilli(lastTransitionTimeMs)
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
                .format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()))
        } else {
            null
        }
    }

    val (dotColor, headline, subtitle) = when {
        !hasLocationSelected -> Triple(
            colorScheme.outline,
            "No Location Selected",
            "Add or choose a location to enable automatic tracking."
        )
        !hasLocationPermissions -> Triple(
            colorScheme.error,
            "Permission Required",
            "Grant location access (Allow all the time) to track $location automatically."
        )
        !isLocationEnabled -> Triple(
            colorScheme.error,
            "GPS Disabled",
            "Turn on Location Services to monitor arrivals and exits at $location."
        )
        !isTracking -> Triple(
            colorScheme.outline,
            "Tracking Paused",
            "Automatic tracking for $location is currently turned off."
        )
        isInsideArea == true -> Triple(
            Color(0xFF4CAF50),
            "Inside $location",
            buildString {
                append("Automatic tracking is active.")
                if (formattedTransitionTime != null) {
                    append(" Entered at ")
                    append(formattedTransitionTime)
                    append(".")
                }
            }
        )
        isInsideArea == false -> Triple(
            colorScheme.secondary,
            "Outside $location",
            buildString {
                append("Monitoring for arrival.")
                if (formattedTransitionTime != null) {
                    append(" Last left at ")
                    append(formattedTransitionTime)
                    append(".")
                }
            }
        )
        else -> Triple(
            Color(0xFF4CAF50),
            "Tracking Active — Waiting",
            "Monitoring $location for enter and exit events."
        )
    }

    Card(
        modifier = modifier.semantics {
            contentDescription = "Current tracking status: $headline. $subtitle"
        },
        shape = CardShape,
        border = cardBorderStroke(),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(cardBackgroundModifier())
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = "Current Status",
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = headline,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AutomaticTrackingCard(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current
    Card(
        modifier = modifier.semantics {
            contentDescription = "Automatic session tracking ${if (isEnabled) "enabled" else "disabled"}"
        },
        shape = CardShape,
        border = cardBorderStroke(),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(cardBackgroundModifier())
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (isVibrant) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = null,
                    tint = if (isEnabled) colorScheme.primary
                    else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Automatic Session Tracking",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isEnabled) "Geofencing is enabled" else "Enable to track automatically",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Switch(
                checked = isEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colorScheme.primary,
                    checkedTrackColor = colorScheme.primaryContainer,
                    uncheckedThumbColor = colorScheme.outline,
                    uncheckedTrackColor = colorScheme.surfaceVariant
                )
            )
        }
    }
}

@Composable
fun ManageGeofencesCard(
    savedLocations: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current
    val locationLabel = if (savedLocations == 1) "1 location saved" else "$savedLocations locations saved"

    Card(
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = "Manage geofences, $locationLabel"
        },
        shape = CardShape,
        border = cardBorderStroke(),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(cardBackgroundModifier())
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Manage Geofences",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = locationLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun AddGeofenceCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current
    Card(
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = "Add a new geofence"
        },
        shape = CardShape,
        border = cardBorderStroke(),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(cardBackgroundModifier())
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = "Add New Geofence",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
