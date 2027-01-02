package com.example.presentmate.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import kotlinx.coroutines.delay

private val MOTIVATIONAL_EMOJIS = listOf("🎯", "💪", "🔥", "⭐", "🚀", "✨")

@Composable
fun MotivationalAnimation(
    modifier: Modifier = Modifier,
    tagline: String = "Keep going! You're doing great!",
    subtitle: String? = null
) {
    val isVibrant = LocalIsVibrantTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "motivational")
    val scaleState = infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val rotationState = infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rotation"
    )
    var currentEmoji by remember { mutableStateOf(MOTIVATIONAL_EMOJIS.random()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3200)
            currentEmoji = MOTIVATIONAL_EMOJIS.filter { it != currentEmoji }.random()
        }
    }

    val borderStroke = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .padding(horizontal = 20.dp, vertical = 22.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isVibrant) 0.16f else 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = currentEmoji,
                    transitionSpec = {
                        (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.7f)) togetherWith
                            (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.7f))
                    },
                    label = "emoji_switch"
                ) { emoji ->
                    Text(
                        text = emoji,
                        style = MaterialTheme.typography.displaySmall,
                        modifier = Modifier.graphicsLayer {
                            scaleX = scaleState.value
                            scaleY = scaleState.value
                            rotationZ = rotationState.value
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
            Text(
                text = tagline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
