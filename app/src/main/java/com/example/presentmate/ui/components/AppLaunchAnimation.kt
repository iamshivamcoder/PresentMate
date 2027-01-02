package com.example.presentmate.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.presentmate.data.ThemePreferences
import com.example.presentmate.ui.theme.DarkBackground
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.ui.theme.Primary
import com.example.presentmate.ui.theme.Secondary
import com.example.presentmate.ui.theme.SpaceGrotesk
import com.example.presentmate.ui.theme.VibrantPrimary
import com.example.presentmate.ui.theme.VibrantSecondary
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lightweight, GPU-accelerated cold-launch splash overlay (~850ms total)
 * that uses only graphicsLayer transforms and respects system animator settings.
 */
@Composable
fun AppLaunchAnimation(onFinished: () -> Unit) {
    val context = LocalContext.current
    val animationsDisabled = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }

    if (animationsDisabled) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }

    val isVibrant = LocalIsVibrantTheme.current
    val themeMode by remember { ThemePreferences.currentThemeState }
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemePreferences.MODE_LIGHT -> false
        ThemePreferences.MODE_DARK, ThemePreferences.MODE_VIBRANT -> true
        else -> isSystemDark
    }

    val backgroundBrush = remember(isVibrant, isDark) {
        when {
            isVibrant -> PresentMateVibrantGradients.backgroundBrush
            isDark -> Brush.verticalGradient(listOf(DarkBackground, Color(0xFF141E33)))
            else -> Brush.verticalGradient(listOf(Color(0xFFF8FAFC), Color(0xFFEEF2FF)))
        }
    }
    val emblemBrush = remember(isVibrant) {
        if (isVibrant) {
            Brush.linearGradient(listOf(VibrantPrimary, VibrantSecondary))
        } else {
            Brush.linearGradient(listOf(Primary, Secondary))
        }
    }
    val ringColor = if (isVibrant) VibrantSecondary else Primary
    val titleColor = if (isDark) Color(0xFFF4F6FF) else Color(0xFF0F172A)
    val subtitleColor = if (isDark) Color(0xFFA6B0D8) else Color(0xFF475569)
    val checkBadgeBg = if (isDark) Color(0xFF0B0F2B) else Color(0xFFFFFFFF)
    val checkBadgeTint = if (isVibrant) VibrantSecondary else Color(0xFF10B981)

    val emblemScale = remember { Animatable(0.6f) }
    val emblemAlpha = remember { Animatable(0f) }
    val ringProgress = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    val exitProgress = remember { Animatable(0f) }

    val density = LocalDensity.current
    val textSlidePx = remember(density) { with(density) { 18.dp.toPx() } }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch {
                emblemAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                )
            }
            launch {
                emblemScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                ringProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                )
            }
            launch {
                delay(90)
                textProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                )
            }
        }
        delay(220)
        exitProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val exit = exitProgress.value
                alpha = 1f - exit
                val scale = 1f + exit * 0.05f
                scaleX = scale
                scaleY = scale
            }
            .background(backgroundBrush)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                // Expanding concentric ring
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .graphicsLayer {
                            val p = ringProgress.value
                            val s = 0.85f + p * 1.15f
                            scaleX = s
                            scaleY = s
                            alpha = (1f - p) * 0.6f
                        }
                        .border(
                            width = 2.5.dp,
                            color = ringColor,
                            shape = CircleShape
                        )
                )

                // Emblem badge with stylized clock + checkmark
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            val s = emblemScale.value
                            scaleX = s
                            scaleY = s
                            alpha = emblemAlpha.value
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(emblemBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = "PresentMate",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(checkBadgeBg)
                            .padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = checkBadgeTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    val t = textProgress.value
                    alpha = t
                    translationY = (1f - t) * textSlidePx
                }
            ) {
                Text(
                    text = "PresentMate",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    color = titleColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Track your focus. Build your streak.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Medium
                    ),
                    color = subtitleColor
                )
            }
        }
    }
}
