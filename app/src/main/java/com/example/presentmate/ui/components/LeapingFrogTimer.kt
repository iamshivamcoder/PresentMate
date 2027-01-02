package com.example.presentmate.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import kotlinx.coroutines.delay
import java.util.Locale

private const val TOTAL_PADS = 10
private const val TEN_HOURS_MILLIS = 10L * 60L * 60L * 1000L
private val PadSize = 24.dp
private val FrogBoxWidth = 44.dp
private val ReachedPadGreen = Color(0xFF4CAF50)
private val ActivePadHaloGreen = Color(0xFF66BB6A)

@Composable
private fun ElapsedTimeDisplay(startTimeMillis: Long) {
    var elapsedMillis by remember(startTimeMillis) {
        mutableLongStateOf((System.currentTimeMillis() - startTimeMillis).coerceAtLeast(0L))
    }

    // Align ticks to the exact second boundary so only this text recomposes per second.
    LaunchedEffect(startTimeMillis) {
        while (true) {
            val currentElapsed = (System.currentTimeMillis() - startTimeMillis).coerceAtLeast(0L)
            elapsedMillis = currentElapsed
            val delayMs = 1000L - (currentElapsed % 1000L)
            delay(delayMs.coerceAtLeast(50L))
        }
    }

    val elapsedHours = elapsedMillis / (1000L * 60L * 60L)
    val elapsedMinutes = (elapsedMillis / (1000L * 60L)) % 60L
    val elapsedSeconds = (elapsedMillis / 1000L) % 60L

    val formattedTime = remember(elapsedHours, elapsedMinutes, elapsedSeconds) {
        String.format(Locale.US, "%02d:%02d:%02d", elapsedHours, elapsedMinutes, elapsedSeconds)
    }

    Text(
        text = formattedTime,
        style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer
    )
}

@Composable
fun LeapingFrogTimer(
    startTimeMillis: Long,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current

    // Update macro progress only once per minute so the card and lily pads never recompose every second.
    var currentMinuteMillis by remember(startTimeMillis) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(startTimeMillis) {
        while (true) {
            val now = System.currentTimeMillis()
            currentMinuteMillis = now
            val elapsed = (now - startTimeMillis).coerceAtLeast(0L)
            val delayMs = 60_000L - (elapsed % 60_000L)
            delay(delayMs.coerceAtLeast(1000L))
        }
    }

    val elapsedMillis = (currentMinuteMillis - startTimeMillis).coerceAtLeast(0L)
    val elapsedHours = elapsedMillis / (1000L * 60L * 60L)

    // Number of lily pads (10 pads for a 10-hour focus day)
    val progress = (elapsedMillis.toFloat() / TEN_HOURS_MILLIS.toFloat()).coerceIn(0f, 1f)
    val currentPadIndex = (progress * (TOTAL_PADS - 1)).toInt().coerceIn(0, TOTAL_PADS - 1)

    val animatedProgressState = animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "frog_progress"
    )

    // Playful arc leap using State<Float> read only inside graphicsLayer (zero recompositions/frame).
    val infiniteTransition = rememberInfiniteTransition(label = "frog_hop")
    val hopYState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2200
                0f at 0 using FastOutSlowInEasing
                2f at 160 using FastOutSlowInEasing
                -7f at 300 using FastOutSlowInEasing
                -14f at 580 using FastOutSlowInEasing
                -4f at 860 using FastOutSlowInEasing
                1.5f at 980 using FastOutSlowInEasing
                0f at 1160
                0f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "frog_hop_y"
    )
    val hopScaleXState = infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2200
                1f at 0
                1.12f at 160
                0.88f at 300
                1.02f at 580
                0.92f at 860
                1.14f at 980
                1f at 1160
                1f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "frog_scale_x"
    )
    val hopScaleYState = infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2200
                1f at 0
                0.88f at 160
                1.14f at 300
                1.02f at 580
                1.1f at 860
                0.86f at 980
                1f at 1160
                1f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "frog_scale_y"
    )
    val haloScaleState = infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pad_halo_scale"
    )
    val haloAlphaState = infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pad_halo_alpha"
    )

    val cardBorder = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    }
    val riverFillBrush = remember(isVibrant) {
        if (isVibrant) {
            Brush.horizontalGradient(listOf(Color(0xFF22D3EE), Color(0xFF4CAF50)))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF26A69A), ReachedPadGreen))
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = cardBorder,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Session Time",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            ElapsedTimeDisplay(startTimeMillis = startTimeMillis)

            Spacer(modifier = Modifier.height(16.dp))

            // Progress tracking with lily pads (76.dp height prevents crown clipping above the frog)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
            ) {
                val density = LocalDensity.current
                val maxWidthPx = with(density) { maxWidth.toPx() }
                val padSizePx = with(density) { PadSize.toPx() }
                val frogWidthPx = with(density) { FrogBoxWidth.toPx() }
                val travelPx = (maxWidthPx - padSizePx).coerceAtLeast(0f)

                // Background river + animated filled progress bar aligned with pad centers
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = PadSize / 2, vertical = 12.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = animatedProgressState.value
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(riverFillBrush)
                    )
                }

                // Lily pads
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(TOTAL_PADS) { index ->
                        val isReached = index <= currentPadIndex
                        val isActive = index == currentPadIndex
                        val padColor by animateColorAsState(
                            targetValue = if (isReached) ReachedPadGreen else MaterialTheme.colorScheme.outlineVariant,
                            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                            label = "pad_color_$index"
                        )

                        Box(
                            modifier = Modifier.size(PadSize),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isActive) {
                                Box(
                                    modifier = Modifier
                                        .size(PadSize)
                                        .graphicsLayer {
                                            scaleX = haloScaleState.value
                                            scaleY = haloScaleState.value
                                            alpha = haloAlphaState.value
                                        }
                                        .clip(CircleShape)
                                        .background(ActivePadHaloGreen)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(PadSize)
                                    .clip(CircleShape)
                                    .background(padColor),
                                contentAlignment = Alignment.Center
                            ) {
                                if (index == 0) {
                                    Text("S", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                } else if (index == TOTAL_PADS - 1) {
                                    Text("G", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                        }
                    }
                }

                // The Leaping Frog smoothly arcing from pad center to pad center
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 14.dp)
                        .width(FrogBoxWidth)
                        .graphicsLayer {
                            translationX = animatedProgressState.value * travelPx - (frogWidthPx - padSizePx) / 2f
                            translationY = hopYState.value.dp.toPx()
                            scaleX = hopScaleXState.value
                            scaleY = hopScaleYState.value
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (elapsedHours >= 4) {
                            Text("👑", fontSize = 13.sp, lineHeight = 14.sp) // Crown for 4+ hours
                        }
                        Text("🐸", fontSize = 26.sp, lineHeight = 28.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = when {
                    elapsedHours >= 4 -> "Incredible focus! Keep it up! 👑"
                    elapsedHours >= 1 -> "Off to a great start! Hop along! 🐸"
                    else -> "Deep focus mode... 📚"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
            )
        }
    }
}
