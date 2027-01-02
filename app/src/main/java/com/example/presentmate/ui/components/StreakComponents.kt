package com.example.presentmate.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.presentmate.data.StreakSnapshot

internal val StreakFlameStart = Color(0xFFFF6D00)
internal val StreakFlameEnd = Color(0xFFFFB300)
internal val StreakAmber = Color(0xFFFF9600)
internal val StreakOrange = Color(0xFFFF6B00)
internal val StreakFreezeBlue = Color(0xFF38BDF8)
internal val StreakFreezeDeep = Color(0xFF0284C7)
internal val StreakGold = Color(0xFFFFC107)
internal val CoinGold = Color(0xFFF59E0B)
internal val CoinGoldDark = Color(0xFFB45309)
internal val StreakSuccessGreen = Color(0xFF2E7D32)

internal fun formatMinutesCompact(minutes: Long): String {
    if (minutes <= 0L) return "0m"
    val hours = minutes / 60L
    val mins = minutes % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours}h ${mins}m"
        hours > 0L -> "${hours}h"
        else -> "${mins}m"
    }
}

private fun formatCoinCountCompact(coins: Int): String {
    return if (coins >= 10_000) "${coins / 1000}k" else coins.toString()
}

@Composable
fun TopBarStreakActions(
    currentStreak: Int,
    coinBalance: Int,
    studiedToday: Boolean,
    isFrozen: Boolean,
    onClick: () -> Unit = {},
    onCoinClick: () -> Unit = onClick,
    onStreakClick: () -> Unit = onClick,
    modifier: Modifier = Modifier
) {
    val streakBg = when {
        studiedToday -> StreakAmber.copy(alpha = 0.18f)
        isFrozen -> StreakFreezeBlue.copy(alpha = 0.18f)
        else -> Color.Transparent
    }
    val streakBorder = when {
        studiedToday -> BorderStroke(1.2.dp, StreakOrange.copy(alpha = 0.65f))
        isFrozen -> BorderStroke(1.2.dp, StreakFreezeBlue.copy(alpha = 0.75f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val streakIconTint = when {
        studiedToday -> StreakOrange
        isFrozen -> StreakFreezeBlue
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val streakTextColor = when {
        studiedToday || isFrozen -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier.padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onCoinClick,
            shape = RoundedCornerShape(999.dp),
            color = CoinGold.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, CoinGold.copy(alpha = 0.5f)),
            modifier = Modifier.semantics {
                contentDescription = "Coins balance: $coinBalance"
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.MonetizationOn,
                    contentDescription = null,
                    tint = CoinGold,
                    modifier = Modifier.size(16.dp)
                )
                AnimatedContent(
                    targetState = formatCoinCountCompact(coinBalance),
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn(tween(180))) togetherWith
                            (slideOutVertically { -it / 2 } + fadeOut(tween(140)))
                    },
                    label = "coins_roll"
                ) { coinsText ->
                    Text(
                        text = coinsText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Surface(
            onClick = onStreakClick,
            shape = RoundedCornerShape(999.dp),
            color = streakBg,
            border = streakBorder,
            modifier = Modifier.semantics {
                contentDescription = when {
                    studiedToday -> "$currentStreak day streak active"
                    isFrozen -> "$currentStreak day streak protected"
                    else -> "$currentStreak day streak waiting for today"
                }
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalFireDepartment,
                    contentDescription = null,
                    tint = streakIconTint,
                    modifier = Modifier.size(16.dp)
                )
                AnimatedContent(
                    targetState = currentStreak,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn(tween(180))) togetherWith
                            (slideOutVertically { -it / 2 } + fadeOut(tween(140)))
                    },
                    label = "streak_roll"
                ) { streakCount ->
                    Text(
                        text = streakCount.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = streakTextColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun HomeStreakCard(
    snapshot: StreakSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = snapshot.currentStreak > 0
    val nextMilestone = snapshot.nextMilestone
    val progressTarget = nextMilestone?.progress ?: 1f
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "homeStreakProgress"
    )

    val borderStroke = if (isActive) {
        BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    StreakFlameStart.copy(alpha = 0.45f),
                    StreakFlameEnd.copy(alpha = 0.25f)
                )
            )
        )
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isActive) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) {
                                Brush.linearGradient(listOf(StreakFlameStart, StreakFlameEnd))
                            } else {
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = "Study streak",
                        tint = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "${snapshot.currentStreak}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (snapshot.currentStreak == 1) "day streak" else "days streak",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isActive) StreakFlameStart else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Best ${snapshot.longestStreak}d",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = StreakGold.copy(alpha = 0.18f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stars,
                                    contentDescription = null,
                                    tint = StreakFlameStart,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${snapshot.totalRewardPoints} pts",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "View Insights",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "View streak insights",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val progressLabel = when {
                nextMilestone == null -> "All milestones unlocked!"
                snapshot.longestStreak > snapshot.currentStreak ->
                    "Best ${snapshot.longestStreak}/${nextMilestone.targetDays} days to ${nextMilestone.title}"
                else ->
                    "${snapshot.currentStreak}/${nextMilestone.targetDays} days to ${nextMilestone.title}"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = progressLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (nextMilestone != null && !snapshot.studiedToday && isActive) {
                    Text(
                        text = "Study today",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = StreakFlameStart
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            brush = if (nextMilestone == null) {
                                Brush.horizontalGradient(listOf(StreakSuccessGreen, Color(0xFF66BB6A)))
                            } else {
                                Brush.horizontalGradient(listOf(StreakFlameStart, StreakFlameEnd))
                            }
                        )
                )
            }
        }
    }
}
