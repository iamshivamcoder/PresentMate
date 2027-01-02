package com.example.presentmate.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

enum class GraphViewType { WEEKLY, MONTHLY, YEARLY }

@androidx.compose.runtime.Stable
data class GraphDataPoint(
    val label: String,
    val value: Float, // Total hours
    val rawMillis: Long = 0L,
    val isToday: Boolean = false,
    val hasGoal: Boolean = false,
    val goalValue: Float = 0f,
    val isFuture: Boolean = false
)

@androidx.compose.runtime.Stable
data class GraphStats(
    val totalHours: Float,
    val averageHours: Float,
    val bestDay: String,
    val goalProgress: Float
)

fun formatMillisToHours(millis: Long): Float {
    return millis / (1000f * 60 * 60)
}

internal fun Float.formatClean(): String {
    val rounded = (this * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun shouldShowTickLabel(index: Int, size: Int, isDense: Boolean): Boolean {
    if (!isDense) return true
    if (index == 0 || index == size - 1) return true
    val dayNum = index + 1
    return dayNum % 5 == 0 && (size - 1 - index) >= 2
}

@Composable
private fun isDarkPalette(): Boolean {
    return LocalIsVibrantTheme.current || MaterialTheme.colorScheme.background.luminance() < 0.5f
}

@Composable
fun GraphSection(
    viewType: GraphViewType,
    displayDate: LocalDate,
    data: List<GraphDataPoint>,
    stats: GraphStats,
    onViewTypeChange: (GraphViewType) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    weeklyGoalHours: Float = 40f // Default weekly study goal
) {
    val isVibrant = LocalIsVibrantTheme.current
    val today = remember { LocalDate.now() }
    val weekFields = remember { WeekFields.of(Locale.getDefault()) }
    val mediumDateFmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val monthYearFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val yearFmt = remember { DateTimeFormatter.ofPattern("yyyy", Locale.getDefault()) }

    val nextPeriodStart = remember(viewType, displayDate, weekFields) {
        when (viewType) {
            GraphViewType.WEEKLY -> displayDate.with(weekFields.dayOfWeek(), 1L).plusWeeks(1)
            GraphViewType.MONTHLY -> displayDate.withDayOfMonth(1).plusMonths(1)
            GraphViewType.YEARLY -> displayDate.withDayOfYear(1).plusYears(1)
        }
    }
    val canGoNext = !nextPeriodStart.isAfter(today)

    val cardBorder = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isVibrant) 0.4f else 0.2f)
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = cardBorder,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isVibrant) 0.dp else 1.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.surface
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Study Progress",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val avgUnit = if (viewType == GraphViewType.YEARLY) "mo" else "day"
                        Text(
                            text = "${stats.totalHours.formatClean()}h total • ${stats.averageHours.formatClean()}h avg/$avgUnit",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = "Analytics",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GraphViewType.entries.forEach { type ->
                        FilterChip(
                            selected = viewType == type,
                            onClick = { onViewTypeChange(type) },
                            label = {
                                Text(
                                    type.name.lowercase().replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val newDate = when (viewType) {
                                GraphViewType.WEEKLY -> displayDate.minusWeeks(1)
                                GraphViewType.MONTHLY -> displayDate.minusMonths(1)
                                GraphViewType.YEARLY -> displayDate.minusYears(1)
                            }
                            onDateChange(newDate)
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous Period"
                        )
                    }
                    Text(
                        text = when (viewType) {
                            GraphViewType.WEEKLY -> {
                                val startOfWeek = displayDate.with(weekFields.dayOfWeek(), 1L)
                                "Week of ${startOfWeek.format(mediumDateFmt)}"
                            }
                            GraphViewType.MONTHLY -> displayDate.format(monthYearFmt)
                            GraphViewType.YEARLY -> displayDate.format(yearFmt)
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        enabled = canGoNext,
                        onClick = {
                            val newDate = when (viewType) {
                                GraphViewType.WEEKLY -> displayDate.plusWeeks(1)
                                GraphViewType.MONTHLY -> displayDate.plusMonths(1)
                                GraphViewType.YEARLY -> displayDate.plusYears(1)
                            }
                            onDateChange(newDate)
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next Period"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (data.isEmpty() || data.all { it.rawMillis == 0L }) {
                    EmptyStateCard(
                        title = "No data for this period",
                        subtitle = "Try switching to another period or log a session"
                    )
                } else {
                    EnhancedBarChart(
                        data = data,
                        animationPlayed = true,
                        studyGoal = if (viewType == GraphViewType.YEARLY) {
                            (weeklyGoalHours * 52f) / 12f
                        } else {
                            weeklyGoalHours / 7f
                        },
                        goalLabel = if (viewType == GraphViewType.YEARLY) "Monthly Goal" else "Daily Goal"
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                GoalProgressIndicator(
                    currentProgress = stats.totalHours,
                    goal = when (viewType) {
                        GraphViewType.WEEKLY -> weeklyGoalHours
                        GraphViewType.MONTHLY -> weeklyGoalHours * (displayDate.lengthOfMonth() / 7f)
                        GraphViewType.YEARLY -> weeklyGoalHours * 52f
                    },
                    viewType = viewType,
                    displayDate = displayDate
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String = "No study data yet",
    subtitle: String = "Start tracking your study sessions"
) {
    val isVibrant = LocalIsVibrantTheme.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isVibrant) 0.35f else 0.2f)
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isVibrant) 0.28f else 0.3f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Analytics,
                    contentDescription = title,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun GoalProgressIndicator(
    currentProgress: Float,
    goal: Float,
    viewType: GraphViewType,
    displayDate: LocalDate = LocalDate.now()
) {
    val isDark = isDarkPalette()
    val rawRatio = if (goal > 0f) currentProgress / goal else 0f
    val progressPercentage = rawRatio.coerceIn(0f, 1f)
    val isGoalMet = goal > 0f && currentProgress >= goal
    val metColor = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    val animatedProgress by animateFloatAsState(
        targetValue = progressPercentage,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "progress"
    )

    val daysRemainingText = remember(viewType, displayDate) {
        if (viewType == GraphViewType.WEEKLY) {
            val today = LocalDate.now()
            val weekFields = WeekFields.of(Locale.getDefault())
            val startOfWeek = displayDate.with(weekFields.dayOfWeek(), 1L)
            val endOfWeek = startOfWeek.plusDays(6)
            if (!today.isBefore(startOfWeek) && !today.isAfter(endOfWeek)) {
                val daysLeft = ChronoUnit.DAYS.between(today, endOfWeek).toInt()
                if (daysLeft == 0) "Last day of this week"
                else "$daysLeft day${if (daysLeft != 1) "s" else ""} remaining this week"
            } else {
                null
            }
        } else {
            null
        }
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "${viewType.name.lowercase().replaceFirstChar { it.uppercase() }} Goal Progress",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isGoalMet) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(metColor.copy(alpha = if (isDark) 0.22f else 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Goal met! 🎉",
                            style = MaterialTheme.typography.labelSmall,
                            color = metColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            val summaryText = "${currentProgress.formatClean()}h / ${goal.formatClean()}h"
            Text(
                text = summaryText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isGoalMet) metColor else MaterialTheme.colorScheme.primary
            )
        }

        if (daysRemainingText != null && !isGoalMet) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = daysRemainingText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 1f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = if (isGoalMet) {
                                listOf(metColor, metColor.copy(alpha = 0.8f))
                            } else {
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                )
                            }
                        )
                    )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnhancedBarChart(
    data: List<GraphDataPoint>,
    animationPlayed: Boolean,
    studyGoal: Float,
    modifier: Modifier = Modifier,
    goalLabel: String = "Daily Goal"
) {
    if (data.isEmpty()) return

    val isDark = isDarkPalette()
    val maxVal = maxOf(data.maxOfOrNull { it.value } ?: 1f, studyGoal, 1f)
    var selectedBarIndex by remember { mutableIntStateOf(-1) }

    // Single Animatable driving all bars inside onDraw (no per-bar coroutines or frame recompositions).
    val progressAnim = remember { Animatable(0f) }
    LaunchedEffect(data, animationPlayed) {
        selectedBarIndex = -1
        if (animationPlayed) {
            progressAnim.snapTo(0f)
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
            )
        } else {
            progressAnim.snapTo(0f)
        }
    }

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val metGoalColor = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    val missedGoalColor = if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    val neutralBarColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.7f)
    val goalLineColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val themePrimaryColor = MaterialTheme.colorScheme.primary
    val themeOnSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.12f else 0.08f)

    val tooltipBg = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val tooltipFg = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val maxBadgeBg = Color(0xFFFBBF24)
    val maxBadgeFg = Color(0xFF1F2937)
    val minBadgeBg = if (isDark) Color(0xFF475569) else Color(0xFFE2E8F0)
    val minBadgeFg = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1E293B)

    val isDenseChart = data.size > 14
    val maxDataValue = remember(data) { data.filter { !it.isFuture }.maxOfOrNull { it.value } ?: 0f }
    val minActiveValue = remember(data) { data.filter { !it.isFuture && it.value > 0f }.minOfOrNull { it.value } ?: 0f }

    val totalForA11y = remember(data) { data.sumOf { it.value.toDouble() }.toFloat() }
    val bestForA11y = remember(data) { data.filter { it.value > 0f }.maxByOrNull { it.value } }
    val a11yDescription = remember(data, totalForA11y, bestForA11y, goalLabel, studyGoal) {
        buildString {
            append("Study hours bar chart with ${data.size} entries, total ${totalForA11y.formatClean()} hours")
            if (bestForA11y != null) {
                append(", highest ${bestForA11y.label} with ${bestForA11y.value.formatClean()} hours")
            }
            if (studyGoal > 0f) {
                append(", $goalLabel ${studyGoal.formatClean()} hours")
            }
        }
    }

    val yAxisPx = with(density) { 34.dp.toPx() }
    val gridDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(4.dp.toPx(), 4.dp.toPx()) })
    }
    val goalDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(7.dp.toPx(), 4.dp.toPx()) })
    }

    val yLabelStyle = TextStyle(color = themeOnSurfaceVariantColor, fontSize = 9.sp, fontWeight = FontWeight.Medium)
    val xLabelFontSize = if (data.size >= 12) 9.sp else 10.sp
    val xLabelStyle = TextStyle(color = themeOnSurfaceVariantColor, fontSize = xLabelFontSize, fontWeight = FontWeight.Normal)
    val xSelectedLabelStyle = TextStyle(color = themePrimaryColor, fontSize = xLabelFontSize, fontWeight = FontWeight.Bold)
    val maxBadgeStyle = TextStyle(color = maxBadgeFg, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    val minBadgeStyle = TextStyle(color = minBadgeFg, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    val tooltipStyle = MaterialTheme.typography.labelMedium.copy(color = tooltipFg, fontWeight = FontWeight.Bold)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(256.dp)
                .semantics { contentDescription = a11yDescription }
                .pointerInput(data, yAxisPx) {
                    detectTapGestures(
                        onTap = { offset ->
                            val chartWidth = (size.width - yAxisPx).coerceAtLeast(1f)
                            if (offset.x < yAxisPx) {
                                selectedBarIndex = -1
                            } else {
                                val slotWidth = chartWidth / data.size.toFloat()
                                val index = ((offset.x - yAxisPx) / slotWidth)
                                    .toInt()
                                    .coerceIn(0, data.size - 1)
                                selectedBarIndex = if (selectedBarIndex == index) -1 else index
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    )
                }
                .pointerInput(data, yAxisPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val chartWidth = (size.width - yAxisPx).coerceAtLeast(1f)
                            val index = (((offset.x - yAxisPx) / chartWidth) * data.size)
                                .toInt()
                                .coerceIn(0, data.size - 1)
                            if (selectedBarIndex != index) {
                                selectedBarIndex = index
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            val chartWidth = (size.width - yAxisPx).coerceAtLeast(1f)
                            val index = (((change.position.x - yAxisPx) / chartWidth) * data.size)
                                .toInt()
                                .coerceIn(0, data.size - 1)
                            if (selectedBarIndex != index) {
                                selectedBarIndex = index
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragCancel = { selectedBarIndex = -1 }
                    )
                }
        ) {
            val chartStartX = yAxisPx
            val chartWidth = (size.width - chartStartX).coerceAtLeast(1f)
            val topReserve = 40.dp.toPx()
            val bottomReserve = 24.dp.toPx()
            val chartHeight = (size.height - topReserve - bottomReserve).coerceAtLeast(1f)
            val baseY = topReserve + chartHeight

            val slotWidth = chartWidth / data.size.toFloat()
            val maxBarWidth = 36.dp.toPx()
            val barWidth = minOf(slotWidth * 0.68f, maxBarWidth).coerceAtLeast(3.dp.toPx())
            val barCorner = CornerRadius(minOf(4.dp.toPx(), barWidth / 2f))

            // Horizontal gridlines & Y-axis labels (0, mid, max)
            val yTicks = listOf(0f, 0.5f, 1f)
            yTicks.forEach { fraction ->
                val yLine = baseY - chartHeight * fraction
                drawLine(
                    color = gridColor,
                    start = Offset(chartStartX, yLine),
                    end = Offset(size.width, yLine),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (fraction == 0f) null else gridDashEffect
                )
                val labelVal = maxVal * fraction
                val yLayout = textMeasurer.measure("${labelVal.formatClean()}h", yLabelStyle)
                val labelX = (chartStartX - yLayout.size.width - 6.dp.toPx()).coerceAtLeast(0f)
                val labelY = (yLine - yLayout.size.height / 2f)
                    .coerceIn(0f, (size.height - yLayout.size.height).coerceAtLeast(0f))
                drawText(textLayoutResult = yLayout, topLeft = Offset(labelX, labelY))
            }

            // Goal dashed reference line
            if (studyGoal > 0f) {
                val goalY = baseY - (studyGoal / maxVal) * chartHeight
                if (goalY in topReserve..baseY) {
                    drawLine(
                        color = goalLineColor.copy(alpha = 0.85f),
                        start = Offset(chartStartX, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = 1.75.dp.toPx(),
                        pathEffect = goalDashEffect
                    )
                }
            }

            val progress = progressAnim.value
            val staggerSpread = 0.28f
            val denom = (data.size - 1).coerceAtLeast(1).toFloat()

            var maxBadgeDrawn = false
            var minBadgeDrawn = false
            var selectedTooltipRect: Pair<Offset, Size>? = null
            var selectedTooltipLayout: androidx.compose.ui.text.TextLayoutResult? = null

            data.forEachIndexed { index, dataPoint ->
                val start = (index / denom) * staggerSpread
                val localT = ((progress - start) / (1f - staggerSpread)).coerceIn(0f, 1f)
                val eased = 1f - (1f - localT) * (1f - localT) * (1f - localT)

                val slotCenterX = chartStartX + (index + 0.5f) * slotWidth
                val x = slotCenterX - barWidth / 2f
                val isEmptyOrFuture = dataPoint.isFuture || (dataPoint.rawMillis <= 0L && dataPoint.value <= 0f)
                val isSelected = selectedBarIndex == index

                val baseColor = when {
                    isEmptyOrFuture -> neutralBarColor
                    studyGoal > 0f && dataPoint.value >= studyGoal -> metGoalColor
                    studyGoal > 0f -> missedGoalColor
                    else -> themePrimaryColor
                }

                val barActualHeight = if (isEmptyOrFuture) {
                    2.5.dp.toPx()
                } else {
                    ((dataPoint.value / maxVal) * chartHeight * eased).coerceAtLeast(0f)
                }
                val y = baseY - barActualHeight

                if (isEmptyOrFuture) {
                    drawRoundRect(
                        color = if (isSelected) themePrimaryColor.copy(alpha = 0.7f) else baseColor.copy(alpha = 0.55f),
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barActualHeight),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                } else {
                    val topColor = if (isSelected) baseColor else baseColor.copy(alpha = 0.92f)
                    val bottomColor = if (isSelected) baseColor.copy(alpha = 0.72f) else baseColor.copy(alpha = 0.55f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(topColor, bottomColor),
                            startY = y,
                            endY = baseY
                        ),
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barActualHeight),
                        cornerRadius = barCorner
                    )
                }

                if (isSelected) {
                    drawRoundRect(
                        color = if (isDark) Color.White.copy(alpha = 0.85f) else themePrimaryColor,
                        topLeft = Offset(x - 1.dp.toPx(), y - 1.dp.toPx()),
                        size = Size(barWidth + 2.dp.toPx(), barActualHeight + 2.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx()),
                        cornerRadius = CornerRadius(minOf(5.dp.toPx(), barWidth / 2f + 1.dp.toPx()))
                    )
                    val tooltipText = if (dataPoint.isFuture) {
                        "${dataPoint.label} · Upcoming"
                    } else {
                        "${dataPoint.label} · ${dataPoint.value.formatClean()}h"
                    }
                    val ttLayout = textMeasurer.measure(tooltipText, tooltipStyle)
                    val hPad = 8.dp.toPx()
                    val vPad = 4.dp.toPx()
                    val boxW = ttLayout.size.width + hPad * 2
                    val boxH = ttLayout.size.height + vPad * 2
                    val boxX = (slotCenterX - boxW / 2f)
                        .coerceIn(chartStartX, (size.width - boxW).coerceAtLeast(chartStartX))
                    val boxY = (y - boxH - 8.dp.toPx())
                        .coerceIn(2.dp.toPx(), (baseY - boxH).coerceAtLeast(2.dp.toPx()))
                    selectedTooltipRect = Offset(boxX, boxY) to Size(boxW, boxH)
                    selectedTooltipLayout = ttLayout
                } else if (progress > 0.85f && !isEmptyOrFuture) {
                    val isMax = !maxBadgeDrawn && maxDataValue > 0f && dataPoint.value == maxDataValue
                    val isMin = !isDenseChart && !minBadgeDrawn && minActiveValue > 0f &&
                        dataPoint.value == minActiveValue && dataPoint.value != maxDataValue
                    if (isMax || isMin) {
                        maxBadgeDrawn = maxBadgeDrawn || isMax
                        minBadgeDrawn = minBadgeDrawn || isMin
                        val label = if (isMax) "MAX" else "MIN"
                        val bg = if (isMax) maxBadgeBg else minBadgeBg
                        val style = if (isMax) maxBadgeStyle else minBadgeStyle
                        val textLayout = textMeasurer.measure(label, style)
                        val badgeW = maxOf(barWidth, textLayout.size.width + 8.dp.toPx())
                        val badgeH = textLayout.size.height + 3.dp.toPx()
                        val badgeX = (slotCenterX - badgeW / 2f)
                            .coerceIn(chartStartX, (size.width - badgeW).coerceAtLeast(chartStartX))
                        val badgeY = (y - badgeH - 4.dp.toPx())
                            .coerceIn(2.dp.toPx(), (baseY - badgeH).coerceAtLeast(2.dp.toPx()))
                        drawRoundRect(
                            color = bg,
                            topLeft = Offset(badgeX, badgeY),
                            size = Size(badgeW, badgeH),
                            cornerRadius = CornerRadius(4.dp.toPx())
                        )
                        drawText(
                            textLayoutResult = textLayout,
                            topLeft = Offset(
                                badgeX + (badgeW - textLayout.size.width) / 2f,
                                badgeY + (badgeH - textLayout.size.height) / 2f
                            )
                        )
                    }
                }

                // X-axis label aligned directly under slot center
                if (shouldShowTickLabel(index, data.size, isDenseChart)) {
                    val xLayout = textMeasurer.measure(
                        text = dataPoint.label,
                        style = if (isSelected || dataPoint.isToday) xSelectedLabelStyle else xLabelStyle
                    )
                    val xPos = (slotCenterX - xLayout.size.width / 2f)
                        .coerceIn(chartStartX, (size.width - xLayout.size.width).coerceAtLeast(chartStartX))
                    val yPos = baseY + 6.dp.toPx()
                    drawText(textLayoutResult = xLayout, topLeft = Offset(xPos, yPos))
                    if (dataPoint.isToday) {
                        drawCircle(
                            color = themePrimaryColor,
                            radius = 2.dp.toPx(),
                            center = Offset(slotCenterX, yPos + xLayout.size.height + 2.5.dp.toPx())
                        )
                    }
                }
            }

            // Draw active tooltip on top of all bars and badges
            val ttRect = selectedTooltipRect
            val ttLayout = selectedTooltipLayout
            if (ttRect != null && ttLayout != null) {
                val (topLeft, boxSize) = ttRect
                drawRoundRect(
                    color = tooltipBg,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                drawText(
                    textLayoutResult = ttLayout,
                    topLeft = Offset(topLeft.x + 8.dp.toPx(), topLeft.y + 4.dp.toPx())
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)
        ) {
            LegendItem(color = metGoalColor, label = "Met Goal")
            LegendItem(color = missedGoalColor, label = "Below Goal")
            LegendItem(color = neutralBarColor, label = "No Data")
            if (studyGoal > 0f) {
                LegendItem(
                    color = goalLineColor,
                    label = "$goalLabel (${studyGoal.formatClean()}h)",
                    isDashed = true
                )
            }
        }
    }
}

@Composable
fun LegendItem(color: Color, label: String, isDashed: Boolean = false) {
    val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (isDashed) {
            Canvas(modifier = Modifier.size(16.dp, 2.dp)) {
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2),
                    end = Offset(size.width, size.height / 2),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 3f))
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(color, RoundedCornerShape(3.dp))
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariantColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun Float.format(decimals: Int): String {
    return String.format(Locale.US, "%.${decimals}f", this)
}

fun calculateGraphData(
    records: List<AttendanceRecord>,
    viewType: GraphViewType,
    displayDate: LocalDate,
    today: LocalDate = LocalDate.now()
): List<GraphDataPoint> {
    val locale = Locale.getDefault()
    val zone = ZoneId.systemDefault()

    // O(N) single pass to map records to local dates and sum durations
    val dailyDurations = mutableMapOf<LocalDate, Long>()
    records.forEach { record ->
        if (record.timeIn != null && record.timeOut != null && record.timeOut > record.timeIn) {
            val date = Instant.ofEpochMilli(record.date).atZone(zone).toLocalDate()
            val duration = record.timeOut - record.timeIn
            dailyDurations[date] = (dailyDurations[date] ?: 0L) + duration
        }
    }

    return when (viewType) {
        GraphViewType.WEEKLY -> {
            val weekFields = WeekFields.of(locale)
            val startOfWeek = displayDate.with(weekFields.dayOfWeek(), 1L)
            (0..6).map { dayIndex ->
                val currentDay = startOfWeek.plusDays(dayIndex.toLong())
                val totalMillis = dailyDurations[currentDay] ?: 0L
                GraphDataPoint(
                    label = currentDay.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale),
                    value = formatMillisToHours(totalMillis),
                    rawMillis = totalMillis,
                    isToday = currentDay.isEqual(today),
                    isFuture = currentDay.isAfter(today)
                )
            }
        }
        GraphViewType.MONTHLY -> {
            val startOfMonth = displayDate.withDayOfMonth(1)
            val daysInMonth = startOfMonth.lengthOfMonth()
            (1..daysInMonth).map { dayOfMonth ->
                val currentDay = startOfMonth.withDayOfMonth(dayOfMonth)
                val totalMillis = dailyDurations[currentDay] ?: 0L
                GraphDataPoint(
                    label = dayOfMonth.toString(),
                    value = formatMillisToHours(totalMillis),
                    rawMillis = totalMillis,
                    isToday = currentDay.isEqual(today),
                    isFuture = currentDay.isAfter(today)
                )
            }
        }
        GraphViewType.YEARLY -> {
            val monthlyDurations = mutableMapOf<Int, Long>()
            dailyDurations.forEach { (date, millis) ->
                if (date.year == displayDate.year) {
                    monthlyDurations[date.monthValue] = (monthlyDurations[date.monthValue] ?: 0L) + millis
                }
            }
            val currentYearMonth = YearMonth.from(today)
            (1..12).map { monthIndex ->
                val currentMonth = YearMonth.of(displayDate.year, monthIndex)
                val totalMillis = monthlyDurations[monthIndex] ?: 0L
                GraphDataPoint(
                    label = currentMonth.month.getDisplayName(java.time.format.TextStyle.SHORT, locale),
                    value = formatMillisToHours(totalMillis),
                    rawMillis = totalMillis,
                    isToday = currentMonth == currentYearMonth,
                    isFuture = currentMonth.isAfter(currentYearMonth)
                )
            }
        }
    }
}

@Composable
fun EnhancedLineChart(
    data: List<GraphDataPoint>,
    animationPlayed: Boolean,
    studyGoal: Float = 0f,
    modifier: Modifier = Modifier
) {
    if (data.isEmpty()) return

    val isDark = isDarkPalette()
    val maxVal = maxOf(data.maxOfOrNull { it.value } ?: 1f, studyGoal, 1f)
    val maxDataValue = remember(data) { data.filter { !it.isFuture }.maxOfOrNull { it.value } ?: 0f }
    val minActiveValue = remember(data) { data.filter { !it.isFuture && it.value > 0f }.minOfOrNull { it.value } ?: 0f }
    val isDenseChart = data.size > 14

    val progressAnim = remember { Animatable(0f) }
    var scrubbedIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(data, animationPlayed) {
        scrubbedIndex = -1
        if (animationPlayed) {
            progressAnim.snapTo(0f)
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        } else {
            progressAnim.snapTo(0f)
        }
    }

    val lineColor = MaterialTheme.colorScheme.primary
    val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.12f else 0.08f)
    val metGoalColor = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    val missedGoalColor = if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    val neutralColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.65f else 0.8f)
    val goalLineColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val tooltipBg = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val tooltipFg = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val maxBadgeBg = Color(0xFFFBBF24)
    val maxBadgeFg = Color(0xFF1F2937)
    val minBadgeBg = if (isDark) Color(0xFF475569) else Color(0xFFE2E8F0)
    val minBadgeFg = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1E293B)
    val dotInnerColor = if (isDark) Color(0xFF0F172A) else Color.White

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val linePath = remember { Path() }
    val fillPath = remember { Path() }

    val yAxisPx = with(density) { 34.dp.toPx() }
    val endPadPx = with(density) { 8.dp.toPx() }
    val gridDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(4.dp.toPx(), 4.dp.toPx()) })
    }
    val goalDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(7.dp.toPx(), 4.dp.toPx()) })
    }
    val scrubDashEffect = remember(density) {
        PathEffect.dashPathEffect(with(density) { floatArrayOf(5.dp.toPx(), 5.dp.toPx()) })
    }

    val yLabelStyle = TextStyle(color = onSurfaceVariantColor, fontSize = 9.sp, fontWeight = FontWeight.Medium)
    val xLabelFontSize = if (data.size >= 12) 9.sp else 10.sp
    val xLabelStyle = TextStyle(color = onSurfaceVariantColor, fontSize = xLabelFontSize, fontWeight = FontWeight.Normal)
    val xSelectedLabelStyle = TextStyle(color = lineColor, fontSize = xLabelFontSize, fontWeight = FontWeight.Bold)
    val maxBadgeStyle = TextStyle(color = maxBadgeFg, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    val minBadgeStyle = TextStyle(color = minBadgeFg, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    val tooltipStyle = MaterialTheme.typography.labelMedium.copy(color = tooltipFg, fontWeight = FontWeight.Bold)

    val totalForA11y = remember(data) { data.sumOf { it.value.toDouble() }.toFloat() }
    val a11yDescription = remember(data, totalForA11y, maxDataValue) {
        "Study trend line chart with ${data.size} entries, total ${totalForA11y.formatClean()} hours, peak ${maxDataValue.formatClean()} hours"
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .semantics { contentDescription = a11yDescription }
            .pointerInput(data, yAxisPx, endPadPx) {
                detectTapGestures(
                    onTap = { offset ->
                        val chartWidth = (size.width - yAxisPx - endPadPx).coerceAtLeast(1f)
                        if (offset.x < yAxisPx) {
                            scrubbedIndex = -1
                        } else {
                            val stepX = if (data.size > 1) chartWidth / (data.size - 1).toFloat() else chartWidth
                            val index = if (data.size > 1) {
                                ((offset.x - yAxisPx) / stepX).roundToInt().coerceIn(0, data.size - 1)
                            } else 0
                            scrubbedIndex = if (scrubbedIndex == index) -1 else index
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                )
            }
            .pointerInput(data, yAxisPx, endPadPx) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val chartWidth = (size.width - yAxisPx - endPadPx).coerceAtLeast(1f)
                        val stepX = if (data.size > 1) chartWidth / (data.size - 1).toFloat() else chartWidth
                        val index = if (data.size > 1) {
                            ((offset.x - yAxisPx) / stepX).roundToInt().coerceIn(0, data.size - 1)
                        } else 0
                        if (scrubbedIndex != index) {
                            scrubbedIndex = index
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        val chartWidth = (size.width - yAxisPx - endPadPx).coerceAtLeast(1f)
                        val stepX = if (data.size > 1) chartWidth / (data.size - 1).toFloat() else chartWidth
                        val index = if (data.size > 1) {
                            ((change.position.x - yAxisPx) / stepX).roundToInt().coerceIn(0, data.size - 1)
                        } else 0
                        if (scrubbedIndex != index) {
                            scrubbedIndex = index
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragCancel = { scrubbedIndex = -1 }
                )
            }
    ) {
        val chartStartX = yAxisPx
        val chartEndX = (size.width - endPadPx).coerceAtLeast(chartStartX + 1f)
        val chartWidth = (chartEndX - chartStartX).coerceAtLeast(1f)
        val topReserve = 42.dp.toPx()
        val bottomReserve = 24.dp.toPx()
        val chartHeight = (size.height - topReserve - bottomReserve).coerceAtLeast(1f)
        val baseY = topReserve + chartHeight
        val stepX = if (data.size > 1) chartWidth / (data.size - 1).toFloat() else 0f

        // Horizontal gridlines & Y-axis labels (0, mid, max)
        listOf(0f, 0.5f, 1f).forEach { fraction ->
            val yLine = baseY - chartHeight * fraction
            drawLine(
                color = gridColor,
                start = Offset(chartStartX, yLine),
                end = Offset(chartEndX, yLine),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (fraction == 0f) null else gridDashEffect
            )
            val labelVal = maxVal * fraction
            val yLayout = textMeasurer.measure("${labelVal.formatClean()}h", yLabelStyle)
            val labelX = (chartStartX - yLayout.size.width - 6.dp.toPx()).coerceAtLeast(0f)
            val labelY = (yLine - yLayout.size.height / 2f)
                .coerceIn(0f, (size.height - yLayout.size.height).coerceAtLeast(0f))
            drawText(textLayoutResult = yLayout, topLeft = Offset(labelX, labelY))
        }

        // Dashed goal reference line
        if (studyGoal > 0f) {
            val goalY = (baseY - (studyGoal / maxVal) * chartHeight).coerceIn(topReserve, baseY)
            drawLine(
                color = goalLineColor.copy(alpha = 0.85f),
                start = Offset(chartStartX, goalY),
                end = Offset(chartEndX, goalY),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = goalDashEffect
            )
        }

        val progress = progressAnim.value
        linePath.reset()
        fillPath.reset()
        val points = ArrayList<Offset>(data.size)

        data.forEachIndexed { i, dp ->
            val x = if (data.size > 1) chartStartX + i * stepX else chartStartX + chartWidth / 2f
            val y = baseY - ((dp.value / maxVal) * chartHeight * progress)
            points.add(Offset(x, y))

            if (i == 0) {
                linePath.moveTo(x, y)
            } else {
                val prevPt = points[i - 1]
                val midX = (prevPt.x + x) / 2f
                linePath.cubicTo(midX, prevPt.y, midX, y, x, y)
            }
        }

        if (data.size > 1) {
            fillPath.addPath(linePath)
            fillPath.lineTo(points.last().x, baseY)
            fillPath.lineTo(points.first().x, baseY)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = if (isDark) 0.30f else 0.22f), Color.Transparent),
                    startY = topReserve,
                    endY = baseY
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        var maxBadgeDrawn = false
        var minBadgeDrawn = false

        points.forEachIndexed { i, pt ->
            val dp = data[i]
            val isEmptyOrFuture = dp.isFuture || (dp.rawMillis <= 0L && dp.value <= 0f)
            val pointColor = when {
                isEmptyOrFuture -> neutralColor
                studyGoal > 0f && dp.value >= studyGoal -> metGoalColor
                studyGoal > 0f -> missedGoalColor
                else -> lineColor
            }

            val isMax = !isEmptyOrFuture && maxDataValue > 0f && dp.value == maxDataValue
            val isMin = !isEmptyOrFuture && minActiveValue > 0f &&
                dp.value == minActiveValue && dp.value != maxDataValue

            if (isMax || isMin || scrubbedIndex == i) {
                val radius = if (scrubbedIndex == i) 6.dp.toPx() else 4.5.dp.toPx()
                drawCircle(color = pointColor, radius = radius, center = pt)
                drawCircle(color = dotInnerColor, radius = radius * 0.45f, center = pt)
            } else {
                drawCircle(color = pointColor, radius = if (isEmptyOrFuture) 2.dp.toPx() else 3.dp.toPx(), center = pt)
            }

            if (progress > 0.85f && scrubbedIndex != i) {
                val drawMaxBadge = isMax && !maxBadgeDrawn
                val drawMinBadge = isMin && !isDenseChart && !minBadgeDrawn
                if (drawMaxBadge || drawMinBadge) {
                    maxBadgeDrawn = maxBadgeDrawn || drawMaxBadge
                    minBadgeDrawn = minBadgeDrawn || drawMinBadge
                    val badgeText = if (drawMaxBadge) "MAX" else "MIN"
                    val bg = if (drawMaxBadge) maxBadgeBg else minBadgeBg
                    val style = if (drawMaxBadge) maxBadgeStyle else minBadgeStyle
                    val badgeLayout = textMeasurer.measure(badgeText, style)
                    val badgeW = badgeLayout.size.width + 8.dp.toPx()
                    val badgeH = badgeLayout.size.height + 3.dp.toPx()
                    val badgeX = (pt.x - badgeW / 2f)
                        .coerceIn(chartStartX, (size.width - badgeW).coerceAtLeast(chartStartX))
                    val badgeY = (pt.y - badgeH - 7.dp.toPx())
                        .coerceIn(2.dp.toPx(), (baseY - badgeH).coerceAtLeast(2.dp.toPx()))
                    drawRoundRect(
                        color = bg,
                        topLeft = Offset(badgeX, badgeY),
                        size = Size(badgeW, badgeH),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    drawText(
                        textLayoutResult = badgeLayout,
                        topLeft = Offset(badgeX + 4.dp.toPx(), badgeY + 1.5.dp.toPx())
                    )
                }
            }

            // X-axis label aligned directly at exact point X coordinate
            if (shouldShowTickLabel(i, data.size, isDenseChart)) {
                val xLayout = textMeasurer.measure(
                    text = dp.label,
                    style = if (scrubbedIndex == i || dp.isToday) xSelectedLabelStyle else xLabelStyle
                )
                val xPos = (pt.x - xLayout.size.width / 2f)
                    .coerceIn(chartStartX, (size.width - xLayout.size.width).coerceAtLeast(chartStartX))
                val yPos = baseY + 6.dp.toPx()
                drawText(textLayoutResult = xLayout, topLeft = Offset(xPos, yPos))
                if (dp.isToday) {
                    drawCircle(
                        color = lineColor,
                        radius = 2.dp.toPx(),
                        center = Offset(pt.x, yPos + xLayout.size.height + 2.5.dp.toPx())
                    )
                }
            }
        }

        // Tooltip for scrubbing / tapping
        if (scrubbedIndex in data.indices) {
            val pt = points[scrubbedIndex]
            val dp = data[scrubbedIndex]

            drawLine(
                color = onSurfaceVariantColor.copy(alpha = 0.45f),
                start = Offset(pt.x, topReserve),
                end = Offset(pt.x, baseY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = scrubDashEffect
            )

            val tooltipText = if (dp.isFuture) {
                "${dp.label} · Upcoming"
            } else {
                "${dp.label}\n${dp.value.formatClean()}h"
            }
            val ttLayout = textMeasurer.measure(tooltipText, tooltipStyle)
            val hPad = 8.dp.toPx()
            val vPad = 4.dp.toPx()
            val boxW = ttLayout.size.width + hPad * 2
            val boxH = ttLayout.size.height + vPad * 2
            val boxX = (pt.x - boxW / 2f)
                .coerceIn(chartStartX, (size.width - boxW).coerceAtLeast(chartStartX))
            val boxY = (pt.y - boxH - 10.dp.toPx())
                .coerceIn(2.dp.toPx(), (baseY - boxH).coerceAtLeast(2.dp.toPx()))

            drawRoundRect(
                color = tooltipBg,
                topLeft = Offset(boxX, boxY),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(6.dp.toPx())
            )
            drawText(
                textLayoutResult = ttLayout,
                topLeft = Offset(boxX + hPad, boxY + vPad)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnhancedPieChart(
    values: List<Float>,
    colors: List<Color>,
    labels: List<String>,
    modifier: Modifier = Modifier
) {
    val total = remember(values) { values.sum().coerceAtLeast(0.01f) }
    val pieAnim = remember { Animatable(0f) }
    LaunchedEffect(values) {
        pieAnim.snapTo(0f)
        pieAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
        )
    }

    val a11yDescription = remember(values, labels, total) {
        val parts = labels.mapIndexedNotNull { i, label ->
            val v = values.getOrElse(i) { 0f }
            if (v > 0f) "$label ${v.formatClean()} hours" else null
        }
        "Time of day distribution chart, total ${total.formatClean()} hours: ${parts.joinToString(", ")}"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .semantics { contentDescription = a11yDescription },
            contentAlignment = Alignment.Center
        ) {
            val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
            Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                val strokeWidth = 24.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth)
                )

                val nonZeroIndices = values.indices.filter { values[it] > 0f }
                val gapDeg = if (nonZeroIndices.size > 1) 2.5f else 0f
                val availableSweep = (360f - gapDeg * nonZeroIndices.size).coerceAtLeast(1f)
                val progress = pieAnim.value
                var startAngle = -90f

                nonZeroIndices.forEach { i ->
                    val sweep = (values[i] / total) * availableSweep * progress
                    if (sweep > 0f) {
                        drawArc(
                            color = colors.getOrElse(i) { Color.Gray },
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep + gapDeg * progress
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${total.formatClean()}h",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            labels.forEachIndexed { i, label ->
                val value = values.getOrElse(i) { 0f }
                if (value > 0f) {
                    val pct = ((value / total) * 100f).roundToInt()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(colors.getOrElse(i) { Color.Gray })
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$label · ${value.formatClean()}h ($pct%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
