package com.example.presentmate.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentmate.data.StreakCalculator
import com.example.presentmate.data.StreakMilestone
import com.example.presentmate.data.StreakPreferences
import com.example.presentmate.data.StreakSnapshot
import com.example.presentmate.ui.components.CoinGold
import com.example.presentmate.ui.components.CoinGoldDark
import com.example.presentmate.ui.components.LegendItem
import com.example.presentmate.ui.components.StreakAmber
import com.example.presentmate.ui.components.StreakFlameEnd
import com.example.presentmate.ui.components.StreakFlameStart
import com.example.presentmate.ui.components.StreakFreezeBlue
import com.example.presentmate.ui.components.StreakFreezeDeep
import com.example.presentmate.ui.components.StreakGold
import com.example.presentmate.ui.components.StreakOrange
import com.example.presentmate.ui.components.StreakSuccessGreen
import com.example.presentmate.ui.components.formatMinutesCompact
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.viewmodel.OverviewViewModel
import com.google.firebase.auth.FirebaseAuth
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

private fun safeCurrentUserId(): String {
    return try {
        FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
    } catch (_: Exception) {
        "test_user"
    }
}

@Composable
fun StreakInsightsScreen(
    viewModel: OverviewViewModel = hiltViewModel(),
    onNavigateToCoins: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snapshot = uiState.streakSnapshot
    val context = LocalContext.current
    val userId = remember { safeCurrentUserId() }
    val snackbarHostState = remember { SnackbarHostState() }

    var acknowledgedSet by remember(userId) {
        mutableStateOf(StreakPreferences.getAcknowledgedMilestones(context, userId))
    }

    val newlyUnlocked = remember(snapshot.milestones, acknowledgedSet) {
        snapshot.milestones.filter { it.isUnlocked && it.targetDays !in acknowledgedSet }
    }

    var snackbarShownKey by remember { mutableStateOf("") }
    LaunchedEffect(newlyUnlocked) {
        if (newlyUnlocked.isNotEmpty()) {
            val key = newlyUnlocked.joinToString(",") { it.targetDays.toString() }
            if (key != snackbarShownKey) {
                snackbarShownKey = key
                val totalNewPoints = newlyUnlocked.sumOf { it.rewardPoints }
                val message = if (newlyUnlocked.size == 1) {
                    "Milestone unlocked: ${newlyUnlocked.first().title} (+${totalNewPoints} pts)"
                } else {
                    "${newlyUnlocked.size} milestones unlocked! (+${totalNewPoints} pts)"
                }
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    val today = remember { LocalDate.now() }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }
    var patternRangeDays by remember { mutableIntStateOf(14) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "celebration_banner") {
                AnimatedVisibility(
                    visible = newlyUnlocked.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    CelebrationBanner(
                        milestones = newlyUnlocked,
                        onDismiss = {
                            val ids = newlyUnlocked.map { it.targetDays }
                            StreakPreferences.markMilestonesAcknowledged(context, userId, ids)
                            acknowledgedSet = acknowledgedSet + ids
                        }
                    )
                }
            }

            item(key = "hero_streak_card") {
                HeroStreakCard(
                    snapshot = snapshot,
                    coinBalance = uiState.coinBalance,
                    streakFreezes = uiState.streakFreezes,
                    onCoinsClick = onNavigateToCoins
                )
            }

            item(key = "milestone_badges") {
                MilestoneBadgesSection(milestones = snapshot.milestones)
            }

            item(key = "rewards_system") {
                RewardsSystemCard(snapshot = snapshot)
            }

            item(key = "streak_calendar") {
                StreakCalendarCard(
                    snapshot = snapshot,
                    today = today,
                    displayedMonth = displayedMonth,
                    selectedDate = selectedDate,
                    onMonthChange = { displayedMonth = it },
                    onDateSelected = { selectedDate = it }
                )
            }

            item(key = "streak_pattern_graph") {
                StreakPatternGraphCard(
                    snapshot = snapshot,
                    today = today,
                    rangeDays = patternRangeDays,
                    onRangeChange = { patternRangeDays = it }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }
}

@Composable
private fun CelebrationBanner(
    milestones: List<StreakMilestone>,
    onDismiss: () -> Unit
) {
    val pointsEarned = milestones.sumOf { it.rewardPoints }
    val titles = milestones.joinToString(", ") { it.title }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, StreakGold.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = StreakGold.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(StreakFlameStart, StreakGold))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Celebration,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "New Milestone${if (milestones.size > 1) "s" else ""} Unlocked!",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$titles • +$pointsEarned pts",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TextButton(onClick = onDismiss) {
                Text("Got it", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HeroStreakCard(
    snapshot: StreakSnapshot,
    coinBalance: Int,
    streakFreezes: Int,
    onCoinsClick: () -> Unit
) {
    val isActive = snapshot.currentStreak > 0
    val isFrozen = isActive && !snapshot.studiedToday && snapshot.isYesterdayFrozen
    val accentStart = when {
        isFrozen -> StreakFreezeBlue
        isActive -> StreakOrange
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val accentEnd = when {
        isFrozen -> StreakFreezeDeep
        isActive -> StreakAmber
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val labelAccent = when {
        isFrozen -> StreakFreezeDeep
        isActive -> StreakOrange
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val glowBrush = remember(accentStart, accentEnd) {
        Brush.radialGradient(
            colors = listOf(
                accentStart.copy(alpha = 0.55f),
                accentEnd.copy(alpha = 0.22f),
                Color.Transparent
            )
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        border = when {
            isFrozen -> BorderStroke(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(StreakFreezeBlue.copy(alpha = 0.7f), StreakFreezeDeep.copy(alpha = 0.35f))
                )
            )
            isActive -> BorderStroke(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(StreakOrange.copy(alpha = 0.55f), StreakGold.copy(alpha = 0.35f))
                )
            )
            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    when {
                        isFrozen -> Brush.verticalGradient(
                            colors = listOf(StreakFreezeBlue.copy(alpha = 0.14f), Color.Transparent)
                        )
                        isActive -> Brush.verticalGradient(
                            colors = listOf(StreakOrange.copy(alpha = 0.12f), Color.Transparent)
                        )
                        else -> Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    }
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(96.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isActive) {
                    val infiniteTransition = rememberInfiniteTransition(label = "flamePulse")
                    val glowScaleState = infiniteTransition.animateFloat(
                        initialValue = 0.94f,
                        targetValue = 1.08f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "glowScale"
                    )
                    val glowAlphaState = infiniteTransition.animateFloat(
                        initialValue = 0.32f,
                        targetValue = 0.76f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "glowAlpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .graphicsLayer {
                                scaleX = glowScaleState.value
                                scaleY = glowScaleState.value
                                alpha = glowAlphaState.value
                            }
                            .clip(CircleShape)
                            .background(glowBrush)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(accentStart, accentEnd))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFrozen) Icons.Default.AcUnit else Icons.Rounded.LocalFireDepartment,
                        contentDescription = if (isFrozen) "Streak protected by freeze" else "Current streak flame",
                        tint = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "${snapshot.currentStreak}",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (snapshot.currentStreak == 1) "day streak" else "days streak",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = labelAccent
            )

            Spacer(modifier = Modifier.height(10.dp))

            val statusColor = when {
                snapshot.studiedToday -> StreakSuccessGreen
                isFrozen -> StreakFreezeDeep
                isActive -> StreakOrange
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val statusIcon = when {
                snapshot.studiedToday -> Icons.Rounded.CheckCircle
                isFrozen -> Icons.Default.AcUnit
                else -> Icons.Rounded.Schedule
            }
            val statusText = when {
                snapshot.studiedToday -> "Studied today"
                isFrozen -> "Streak Protected!"
                isActive -> "Study today to keep your streak alive!"
                else -> "Start a study session today to ignite your streak"
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusColor.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroMetricChip(
                    icon = Icons.Rounded.EmojiEvents,
                    label = "Best Streak",
                    value = "${snapshot.longestStreak}d",
                    tint = StreakOrange,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricChip(
                    icon = Icons.Rounded.CalendarToday,
                    label = "Study Days",
                    value = "${snapshot.totalStudyDays}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricChip(
                    icon = Icons.Default.AcUnit,
                    label = "Freezes",
                    value = "$streakFreezes/${StreakCalculator.MAX_STREAK_FREEZES}",
                    tint = StreakFreezeBlue,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val isVibrant = LocalIsVibrantTheme.current
            val coinsBannerTextColor = if (isVibrant) StreakGold else CoinGoldDark
            Surface(
                onClick = onCoinsClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CoinGold.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, CoinGold.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MonetizationOn,
                            contentDescription = null,
                            tint = CoinGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "$coinBalance Coins · Open Shop",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = coinsBannerTextColor
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Coins & Shop",
                        tint = coinsBannerTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetricChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MilestoneBadgesSection(milestones: List<StreakMilestone>) {
    val unlockedCount = milestones.count { it.isUnlocked }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Milestone Badges",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "$unlockedCount/${milestones.size} Unlocked",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        val chunked = milestones.chunked(2)
        chunked.forEach { rowItems ->
            if (rowItems.size == 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MilestoneBadgeCard(milestone = rowItems[0], modifier = Modifier.weight(1f))
                    MilestoneBadgeCard(milestone = rowItems[1], modifier = Modifier.weight(1f))
                }
            } else {
                MilestoneBadgeCard(
                    milestone = rowItems[0],
                    modifier = Modifier.fillMaxWidth(),
                    isFeatured = true
                )
            }
        }
    }
}

@Composable
private fun MilestoneBadgeCard(
    milestone: StreakMilestone,
    modifier: Modifier = Modifier,
    isFeatured: Boolean = false
) {
    val animatedProgress by animateFloatAsState(
        targetValue = milestone.progress,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "milestoneProgress_${milestone.targetDays}"
    )

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        border = if (milestone.isUnlocked) {
            BorderStroke(1.2.dp, StreakGold.copy(alpha = 0.7f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        colors = CardDefaults.cardColors(
            containerColor = if (milestone.isUnlocked) {
                StreakGold.copy(alpha = 0.1f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isFeatured) 44.dp else 38.dp)
                        .clip(CircleShape)
                        .background(
                            if (milestone.isUnlocked) {
                                Brush.linearGradient(listOf(StreakFlameStart, StreakGold))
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
                        imageVector = if (milestone.isUnlocked) Icons.Rounded.EmojiEvents else Icons.Rounded.Lock,
                        contentDescription = if (milestone.isUnlocked) "Unlocked" else "Locked",
                        tint = if (milestone.isUnlocked) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(if (isFeatured) 24.dp else 20.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (milestone.isUnlocked) {
                        StreakSuccessGreen.copy(alpha = 0.15f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = "+${milestone.rewardPoints} pts",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (milestone.isUnlocked) StreakSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${milestone.targetDays} Days",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (milestone.isUnlocked) StreakFlameStart else MaterialTheme.colorScheme.primary
                )
                if (milestone.isUnlocked) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Unlocked",
                        tint = StreakSuccessGreen,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Text(
                text = milestone.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (isFeatured) {
                Text(
                    text = milestone.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (milestone.isUnlocked) {
                                Brush.horizontalGradient(listOf(StreakSuccessGreen, Color(0xFF66BB6A)))
                            } else {
                                Brush.horizontalGradient(listOf(StreakFlameStart, StreakFlameEnd))
                            }
                        )
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (milestone.isUnlocked) {
                    "Unlocked!"
                } else {
                    "${milestone.daysRemaining}d left"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (milestone.isUnlocked) StreakSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (milestone.isUnlocked) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun RewardsSystemCard(snapshot: StreakSnapshot) {
    val ratio = if (snapshot.maxRewardPoints > 0) {
        (snapshot.totalRewardPoints.toFloat() / snapshot.maxRewardPoints.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animatedRatio by animateFloatAsState(
        targetValue = ratio,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "rewardsProgress"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stars,
                        contentDescription = null,
                        tint = StreakFlameStart
                    )
                    Text(
                        text = "Rewards Progress",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "${snapshot.totalRewardPoints} / ${snapshot.maxRewardPoints} pts",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = StreakFlameStart
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedRatio)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(listOf(StreakFlameStart, StreakGold)))
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            snapshot.milestones.forEachIndexed { index, milestone ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (milestone.isUnlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (milestone.isUnlocked) StreakSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${milestone.title} (${milestone.targetDays}d)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (milestone.isUnlocked) FontWeight.SemiBold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "+${milestone.rewardPoints} pts",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (milestone.isUnlocked) StreakFlameStart else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (milestone.isUnlocked) {
                            StreakSuccessGreen.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Text(
                            text = if (milestone.isUnlocked) "Unlocked" else "Locked",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (milestone.isUnlocked) StreakSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (index < snapshot.milestones.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                }
            }
        }
    }
}

@Composable
private fun StreakCalendarCard(
    snapshot: StreakSnapshot,
    today: LocalDate,
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    onMonthChange: (YearMonth) -> Unit,
    onDateSelected: (LocalDate) -> Unit
) {
    val locale = remember { Locale.getDefault() }
    val weekFields = remember(locale) { WeekFields.of(locale) }
    val monthFormatter = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }
    val detailDateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }

    val dayHeaders = remember(weekFields, locale) {
        val firstDay = weekFields.firstDayOfWeek
        (0..6).map { offset ->
            firstDay.plus(offset.toLong()).getDisplayName(JavaTextStyle.SHORT, locale).take(2)
        }
    }

    val calendarCells = remember(displayedMonth, weekFields) {
        val firstOfMonth = displayedMonth.atDay(1)
        val firstDayIndex = ((firstOfMonth.dayOfWeek.value - weekFields.firstDayOfWeek.value) + 7) % 7
        val daysInMonth = displayedMonth.lengthOfMonth()
        val cells = mutableListOf<LocalDate?>()
        repeat(firstDayIndex) { cells.add(null) }
        for (day in 1..daysInMonth) {
            cells.add(displayedMonth.atDay(day))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        cells.chunked(7)
    }

    val emptyCellColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val heatLight = StreakFlameEnd.copy(alpha = 0.25f)
    val heatMedium = StreakFlameEnd.copy(alpha = 0.50f)
    val heatHigh = StreakFlameStart.copy(alpha = 0.72f)
    val heatPeak = StreakFlameStart

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Streak Calendar",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onMonthChange(displayedMonth.minusMonths(1)) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous month"
                    )
                }
                Text(
                    text = displayedMonth.format(monthFormatter),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { onMonthChange(displayedMonth.plusMonths(1)) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next month"
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                dayHeaders.forEach { header ->
                    Text(
                        text = header,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            calendarCells.forEach { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        } else {
                            val minutes = snapshot.dailyDurationsMinutes[date] ?: 0L
                            val isToday = date == today
                            val isSelected = date == selectedDate
                            val isFrozenDay = date in snapshot.frozenDates
                            val inActiveStreak = date in snapshot.activeStreakDates

                            val cellColor = when {
                                isFrozenDay -> StreakFreezeBlue.copy(alpha = 0.25f)
                                minutes <= 0L -> emptyCellColor
                                minutes < 30L -> heatLight
                                minutes < 90L -> heatMedium
                                minutes < 180L -> heatHigh
                                else -> heatPeak
                            }

                            val borderColor = when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isFrozenDay -> StreakFreezeBlue
                                isToday -> StreakFlameStart
                                inActiveStreak -> StreakFlameEnd.copy(alpha = 0.8f)
                                else -> Color.Transparent
                            }

                            val borderWidth = when {
                                isSelected -> 2.dp
                                isFrozenDay -> 1.5.dp
                                isToday -> 1.8.dp
                                inActiveStreak -> 1.dp
                                else -> 0.dp
                            }

                            val textColor = when {
                                isFrozenDay -> StreakFreezeDeep
                                minutes >= 90L -> Color.White
                                else -> MaterialTheme.colorScheme.onSurface
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cellColor)
                                    .then(
                                        if (borderWidth > 0.dp) {
                                            Modifier.border(borderWidth, borderColor, RoundedCornerShape(10.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { onDateSelected(date) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${date.dayOfMonth}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isToday || isSelected || inActiveStreak || isFrozenDay) FontWeight.Bold else FontWeight.Normal,
                                    color = textColor
                                )
                                if (isFrozenDay) {
                                    Icon(
                                        imageVector = Icons.Default.AcUnit,
                                        contentDescription = "Frozen day",
                                        tint = StreakFreezeDeep,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Heatmap intensity legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(StreakFreezeBlue.copy(alpha = 0.25f))
                            .border(1.dp, StreakFreezeBlue, RoundedCornerShape(3.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AcUnit,
                            contentDescription = null,
                            tint = StreakFreezeDeep,
                            modifier = Modifier.size(8.dp)
                        )
                    }
                    Text(
                        text = "Frozen",
                        style = MaterialTheme.typography.labelSmall,
                        color = StreakFreezeDeep
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Less",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    listOf(emptyCellColor, heatLight, heatMedium, heatHigh, heatPeak).forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(color)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "More",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Selected date detail card
            val selectedMinutes = snapshot.dailyDurationsMinutes[selectedDate] ?: 0L
            val selectedCounted = selectedMinutes >= 1L
            val selectedFrozen = selectedDate in snapshot.frozenDates
            val inSelectedStreak = selectedDate in snapshot.activeStreakDates

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedDate.format(detailDateFormatter),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                selectedFrozen -> "Streak Freeze used — streak protected ❄️"
                                inSelectedStreak -> "Counted toward active streak"
                                selectedCounted -> "Qualifying study day"
                                else -> "No qualifying study session"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                selectedFrozen -> StreakFreezeDeep
                                selectedCounted -> StreakSuccessGreen
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            selectedFrozen -> StreakFreezeBlue.copy(alpha = 0.18f)
                            selectedCounted -> StreakFlameStart.copy(alpha = 0.14f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        if (selectedFrozen) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AcUnit,
                                    contentDescription = null,
                                    tint = StreakFreezeDeep,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Frozen",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StreakFreezeDeep
                                )
                            }
                        } else {
                            Text(
                                text = formatMinutesCompact(selectedMinutes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedCounted) StreakFlameStart else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PatternPoint(
    val date: LocalDate,
    val label: String,
    val minutes: Long,
    val hours: Float,
    val isStreakDay: Boolean,
    val isToday: Boolean
)

@Composable
private fun StreakPatternGraphCard(
    snapshot: StreakSnapshot,
    today: LocalDate,
    rangeDays: Int,
    onRangeChange: (Int) -> Unit
) {
    val labelFormatter = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    val shortDayFormatter = remember { DateTimeFormatter.ofPattern("d", Locale.getDefault()) }

    val points = remember(snapshot.dailyDurationsMinutes, snapshot.activeStreakDates, today, rangeDays) {
        (rangeDays - 1 downTo 0).map { daysAgo ->
            val date = today.minusDays(daysAgo.toLong())
            val mins = snapshot.dailyDurationsMinutes[date] ?: 0L
            PatternPoint(
                date = date,
                label = date.format(labelFormatter),
                minutes = mins,
                hours = mins / 60f,
                isStreakDay = date in snapshot.activeStreakDates,
                isToday = date == today
            )
        }
    }

    val activeDaysInWindow = remember(points) { points.count { it.minutes >= 1L } }
    val avgHoursInWindow = remember(points) {
        if (points.isNotEmpty()) points.sumOf { it.hours.toDouble() }.toFloat() / points.size else 0f
    }
    val peakHoursInWindow = remember(points) { points.maxOfOrNull { it.hours } ?: 0f }

    var selectedIndex by remember(rangeDays) { mutableIntStateOf(-1) }
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val lineColor = MaterialTheme.colorScheme.primary
    val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val inactiveBarColor = MaterialTheme.colorScheme.surfaceVariant
    val tooltipBg = MaterialTheme.colorScheme.inverseSurface
    val tooltipFg = MaterialTheme.colorScheme.inverseOnSurface

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Study Pattern",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Drag or tap to inspect each day",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = rangeDays == 14,
                        onClick = { onRangeChange(14) },
                        label = { Text("14 Days", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = rangeDays == 30,
                        onClick = { onRangeChange(30) },
                        label = { Text("30 Days", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fh", avgHoursInWindow),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Avg / day",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$activeDaysInWindow / $rangeDays",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Active days",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fh", peakHoursInWindow),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Peak day",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            if (points.isEmpty()) return@detectTapGestures
                            val leftPad = 34.dp.toPx()
                            val rightPad = 8.dp.toPx()
                            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                            val slotW = plotW / points.size
                            val idx = ((offset.x - leftPad) / slotW).toInt().coerceIn(0, points.size - 1)
                            selectedIndex = if (selectedIndex == idx) -1 else idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    .pointerInput(points) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                if (points.isEmpty()) return@detectDragGestures
                                val leftPad = 34.dp.toPx()
                                val rightPad = 8.dp.toPx()
                                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                                val slotW = plotW / points.size
                                val idx = ((offset.x - leftPad) / slotW).toInt().coerceIn(0, points.size - 1)
                                if (selectedIndex != idx) {
                                    selectedIndex = idx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDrag = { change, _ ->
                                if (points.isEmpty()) return@detectDragGestures
                                val leftPad = 34.dp.toPx()
                                val rightPad = 8.dp.toPx()
                                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                                val slotW = plotW / points.size
                                val idx = ((change.position.x - leftPad) / slotW).toInt().coerceIn(0, points.size - 1)
                                if (selectedIndex != idx) {
                                    selectedIndex = idx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = { },
                            onDragCancel = { selectedIndex = -1 }
                        )
                    }
            ) {
                if (points.isEmpty()) return@Canvas

                val leftPad = 34.dp.toPx()
                val rightPad = 8.dp.toPx()
                val topPad = 24.dp.toPx()
                val bottomPad = 26.dp.toPx()
                val plotWidth = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val maxHours = maxOf(peakHoursInWindow, 1f)

                val axisStyle = TextStyle(color = axisTextColor, fontSize = 10.sp)
                val gridSteps = 2
                for (step in 0..gridSteps) {
                    val fraction = step.toFloat() / gridSteps.toFloat()
                    val y = topPad + plotHeight * (1f - fraction)
                    drawLine(
                        color = gridColor,
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + plotWidth, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                    val labelValue = maxHours * fraction
                    val labelText = String.format(Locale.US, "%.0fh", labelValue)
                    val measured = textMeasurer.measure(labelText, axisStyle)
                    val labelY = (y - measured.size.height / 2f)
                        .coerceIn(0f, (size.height - bottomPad - measured.size.height).coerceAtLeast(0f))
                    val labelX = (leftPad - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f)
                    drawText(measured, topLeft = Offset(labelX, labelY))
                }

                val slotWidth = plotWidth / points.size
                val barWidth = (slotWidth * 0.56f).coerceAtLeast(3.dp.toPx()).coerceAtMost(18.dp.toPx())
                val trendPath = Path()
                val dotCenters = ArrayList<Offset>(points.size)

                points.forEachIndexed { index, point ->
                    val centerX = leftPad + slotWidth * index + slotWidth / 2f
                    val barHeight = (point.hours / maxHours) * plotHeight
                    val barTop = topPad + (plotHeight - barHeight)

                    val barColor = when {
                        point.isStreakDay -> StreakFlameStart
                        point.minutes >= 1L -> StreakFlameEnd.copy(alpha = 0.75f)
                        else -> inactiveBarColor
                    }

                    val isSelected = selectedIndex == index
                    val displayBarHeight = if (point.minutes >= 1L) barHeight.coerceAtLeast(3.dp.toPx()) else 2.dp.toPx()
                    val displayBarTop = topPad + (plotHeight - displayBarHeight)

                    drawRoundRect(
                        color = if (isSelected) barColor else barColor.copy(alpha = if (point.minutes >= 1L) 0.78f else 0.5f),
                        topLeft = Offset(centerX - barWidth / 2f, displayBarTop),
                        size = Size(barWidth, displayBarHeight),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )

                    val pt = Offset(centerX, barTop)
                    dotCenters.add(pt)
                    if (index == 0) {
                        trendPath.moveTo(pt.x, pt.y)
                    } else {
                        val prev = dotCenters[index - 1]
                        val midX = (prev.x + pt.x) / 2f
                        trendPath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                    }
                }

                drawPath(
                    path = trendPath,
                    color = lineColor.copy(alpha = 0.8f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                val xLabelInterval = if (points.size > 14) 5 else 2
                points.forEachIndexed { index, point ->
                    val pt = dotCenters[index]
                    val isSelected = selectedIndex == index
                    if (point.isStreakDay || isSelected || point.minutes >= 1L) {
                        val radius = when {
                            isSelected -> 5.dp.toPx()
                            point.isStreakDay -> 3.5.dp.toPx()
                            else -> 2.5.dp.toPx()
                        }
                        drawCircle(
                            color = if (point.isStreakDay) StreakFlameStart else lineColor,
                            radius = radius,
                            center = pt
                        )
                        drawCircle(color = Color.White, radius = radius * 0.45f, center = pt)
                    }

                    if (index % xLabelInterval == 0 || index == points.lastIndex) {
                        val dayText = if (index == points.lastIndex) "Today" else point.date.format(shortDayFormatter)
                        val measured = textMeasurer.measure(dayText, axisStyle)
                        val x = (pt.x - measured.size.width / 2f)
                            .coerceIn(leftPad, (size.width - measured.size.width).coerceAtLeast(leftPad))
                        drawText(measured, topLeft = Offset(x, size.height - bottomPad + 6.dp.toPx()))
                    }
                }

                if (selectedIndex in points.indices) {
                    val point = points[selectedIndex]
                    val pt = dotCenters[selectedIndex]

                    drawLine(
                        color = lineColor.copy(alpha = 0.45f),
                        start = Offset(pt.x, topPad),
                        end = Offset(pt.x, topPad + plotHeight),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )

                    val tooltipText = "${point.label}\n${formatMinutesCompact(point.minutes)}" +
                        if (point.isStreakDay) " 🔥" else ""
                    val tooltipStyle = TextStyle(
                        color = tooltipFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val measured = textMeasurer.measure(tooltipText, tooltipStyle)
                    val hPad = 8.dp.toPx()
                    val vPad = 5.dp.toPx()
                    val boxW = measured.size.width + hPad * 2
                    val boxH = measured.size.height + vPad * 2
                    val boxX = (pt.x - boxW / 2f).coerceIn(leftPad, (size.width - boxW).coerceAtLeast(leftPad))
                    val boxY = (pt.y - boxH - 10.dp.toPx()).coerceIn(0f, (topPad + plotHeight - boxH).coerceAtLeast(0f))

                    drawRoundRect(
                        color = tooltipBg,
                        topLeft = Offset(boxX, boxY),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    drawText(measured, topLeft = Offset(boxX + hPad, boxY + vPad))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendItem(color = StreakFlameStart, label = "Active streak day")
                LegendItem(color = StreakFlameEnd.copy(alpha = 0.75f), label = "Study day")
                LegendItem(color = lineColor, label = "Trend")
            }
        }
    }
}
