package com.example.presentmate.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.presentmate.data.ThemePreferences

@Composable
fun ThemePreferencesScreen() {
    val context = LocalContext.current
    val selectedMode by remember { ThemePreferences.currentThemeState }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top banner card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        "App Theme",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Personalize your visual experience",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text(
            "Select Theme Mode",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
        )

        val options = listOf(
            ThemeOption(
                mode = ThemePreferences.MODE_SYSTEM,
                title = "System Default",
                description = "Syncs with your device's light or dark mode setting",
                icon = Icons.Default.Settings,
                previewBrush = Brush.linearGradient(
                    colors = listOf(Color(0xFFF8FAFC), Color(0xFF1E293B))
                )
            ),
            ThemeOption(
                mode = ThemePreferences.MODE_LIGHT,
                title = "Light Mode",
                description = "Clean, high-contrast look suitable for bright conditions",
                icon = Icons.Default.WbSunny,
                previewBrush = Brush.linearGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFDBEAFE), Color(0xFF3B82F6))
                )
            ),
            ThemeOption(
                mode = ThemePreferences.MODE_DARK,
                title = "Dark Mode",
                description = "Battery-saving, easy-on-the-eyes dark visual style",
                icon = Icons.Default.Bedtime,
                previewBrush = Brush.linearGradient(
                    colors = listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF60A5FA))
                )
            ),
            ThemeOption(
                mode = ThemePreferences.MODE_VIBRANT,
                title = "Vibrant",
                description = "Modern gradient backgrounds with electric indigo & cyan accents",
                icon = Icons.Default.AutoAwesome,
                previewBrush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0B0F2B),
                        Color(0xFF8B7BFF),
                        Color(0xFF22D3EE),
                        Color(0xFFF472B6)
                    )
                )
            )
        )

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            options.forEach { option ->
                ThemeModeCard(
                    option = option,
                    isSelected = option.mode == selectedMode,
                    onClick = {
                        ThemePreferences.setTheme(context, option.mode)
                    }
                )
            }
        }
    }
}

data class ThemeOption(
    val mode: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val previewBrush: Brush? = null
)

@Composable
private fun ThemeModeCard(
    option: ThemeOption,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isVibrantOption = option.mode == ThemePreferences.MODE_VIBRANT
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceContainer,
        label = "container_color"
    )

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.border(
                    width = 1.5.dp,
                    brush = if (isVibrantOption) {
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF8B7BFF), Color(0xFF22D3EE), Color(0xFFF472B6))
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary
                            )
                        )
                    },
                    shape = RoundedCornerShape(16.dp)
                ) else Modifier
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isVibrantOption -> Brush.linearGradient(
                                colors = listOf(Color(0xFF8B7BFF), Color(0xFF22D3EE))
                            )
                            isSelected -> Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                )
                            )
                            else -> Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                )
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    option.icon,
                    contentDescription = null,
                    tint = when {
                        isVibrantOption -> Color.White
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    option.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    option.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
                option.previewBrush?.let { swatchBrush ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (isVibrantOption) 0.72f else 0.45f)
                            .height(if (isVibrantOption) 10.dp else 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(swatchBrush)
                            .border(
                                width = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(50)
                            )
                    )
                }
            }

            if (isSelected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
