package com.example.presentmate.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.components.DailyAnalysisBottomSheet
import com.example.presentmate.ui.components.EnhancedLineChart
import com.example.presentmate.ui.components.EnhancedPieChart
import com.example.presentmate.ui.components.GraphSection
import com.example.presentmate.ui.components.GraphViewType
import com.example.presentmate.ui.components.LegendItem
import com.example.presentmate.ui.components.formatClean
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.utils.DateTimeFormatters
import com.example.presentmate.viewmodel.OverviewViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@androidx.compose.runtime.Stable
data class DailySummary(
    val date: LocalDate,
    val totalDurationMillis: Long,
    val records: List<AttendanceRecord>
) {
    val durationString: String
        get() = DateTimeFormatters.formatDuration(totalDurationMillis)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    viewModel: OverviewViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("overview_prefs", Context.MODE_PRIVATE) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val isVibrant = LocalIsVibrantTheme.current
    val isDark = isVibrant || MaterialTheme.colorScheme.background.luminance() < 0.5f

    var weeklyGoalHours by remember {
        mutableFloatStateOf(prefs.getFloat("weekly_goal_hours", 40f).coerceIn(40f, 80f))
    }

    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            weeklyGoalHours = prefs.getFloat("weekly_goal_hours", 40f).coerceIn(40f, 80f)
        }
    }

    // All daily breakdown month cards start collapsed by default; persist expanded keys cleanly.
    var expandedMonthsRaw by rememberSaveable { mutableStateOf("") }
    val expandedMonthKeys = remember(expandedMonthsRaw) {
        if (expandedMonthsRaw.isEmpty()) emptySet()
        else expandedMonthsRaw.split(',').toSet()
    }

    var selectedDailySummary by remember { mutableStateOf<DailySummary?>(null) }

    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val dailyDateFmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    val cardBorder = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isVibrant) 0.4f else 0.2f)
    )
    val periodLabel = when (uiState.selectedGraphViewType) {
        GraphViewType.WEEKLY -> "Selected week"
        GraphViewType.MONTHLY -> "Selected month"
        GraphViewType.YEARLY -> "Selected year"
    }
    val hasHistory = uiState.dailySummaries.isNotEmpty()
    val hasPeriodData = uiState.graphData.any { it.rawMillis > 0L }

    // Cohesive, high-contrast time-of-day palette legible across Light, Dark, and Vibrant.
    val timeOfDayColors = remember(isDark) {
        listOf(
            Color(0xFFF59E0B), // Morning — amber
            Color(0xFF06B6D4), // Afternoon — cyan
            Color(0xFF8B5CF6), // Evening — violet
            if (isDark) Color(0xFF6366F1) else Color(0xFF4F46E5) // Night — indigo
        )
    }
    val goalLineColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!hasHistory) {
            item(key = "empty_overview") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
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
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Analytics,
                                contentDescription = "No attendance data",
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                            )
                            Text(
                                text = "No attendance data yet",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Start tracking sessions on the Home tab or import a CSV in Settings to unlock charts and daily breakdowns.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "graph_section") {
                GraphSection(
                    viewType = uiState.selectedGraphViewType,
                    displayDate = uiState.currentDisplayDate,
                    data = uiState.graphData,
                    stats = uiState.stats,
                    onViewTypeChange = { viewModel.onViewTypeChange(it) },
                    onDateChange = { viewModel.onDateChange(it) },
                    weeklyGoalHours = weeklyGoalHours
                )
            }

            // ── Study Trends & Distribution (split into keyed LazyColumn items) ──
            if (hasPeriodData) {
                item(key = "trends_header") {
                    Text(
                        text = "Study Trends & Distribution",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                    )
                }

                item(key = "trend_line_card") {
                    val lineChartGoal = if (uiState.selectedGraphViewType == GraphViewType.YEARLY) {
                        (weeklyGoalHours * 52f) / 12f
                    } else {
                        weeklyGoalHours / 7f
                    }
                    val goalLabel = if (uiState.selectedGraphViewType == GraphViewType.YEARLY) {
                        "Monthly Goal"
                    } else {
                        "Daily Goal"
                    }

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
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Trend (Hours)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = periodLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(12.dp))
                                EnhancedLineChart(
                                    data = uiState.graphData,
                                    animationPlayed = true,
                                    studyGoal = lineChartGoal
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    LegendItem(
                                        color = MaterialTheme.colorScheme.primary,
                                        label = "Logged Hours"
                                    )
                                    if (lineChartGoal > 0f) {
                                        LegendItem(
                                            color = goalLineColor,
                                            label = "$goalLabel (${lineChartGoal.formatClean()}h)",
                                            isDashed = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "time_of_day_card") {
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
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Time of Day Distribution",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = periodLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(16.dp))

                                if (uiState.timeOfDayHours.any { it > 0f }) {
                                    EnhancedPieChart(
                                        values = uiState.timeOfDayHours,
                                        colors = timeOfDayColors,
                                        labels = listOf("Morning", "Afternoon", "Evening", "Night")
                                    )
                                } else {
                                    Text(
                                        text = "No time data available for this period.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Daily Breakdown (month-grouped, collapsed by default) ──────────
            item(key = "daily_breakdown_header") {
                Text(
                    text = "Daily Breakdown",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
            }

            uiState.summariesByMonth.forEach { (month, summaries) ->
                val monthKey = month.toString()
                val isExpanded = monthKey in expandedMonthKeys
                item(key = "month_$monthKey") {
                    MonthHeader(
                        label = month.format(monthFmt),
                        totalMillis = summaries.sumOf { it.totalDurationMillis },
                        count = summaries.size,
                        isExpanded = isExpanded,
                        onToggle = {
                            val next = if (isExpanded) expandedMonthKeys - monthKey else expandedMonthKeys + monthKey
                            expandedMonthsRaw = next.joinToString(",")
                        }
                    )
                }
                if (isExpanded) {
                    items(summaries, key = { it.date.toString() }) { summary ->
                        DailySummaryItem(
                            summary = summary,
                            dateFormatter = dailyDateFmt,
                            modifier = Modifier.padding(start = 8.dp),
                            onClick = { selectedDailySummary = summary }
                        )
                    }
                    item(key = "${monthKey}_expanded_spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    selectedDailySummary?.let { summary ->
        DailyAnalysisBottomSheet(
            summary = summary,
            onDismissRequest = { selectedDailySummary = null }
        )
    }
}

@Composable
private fun MonthHeader(
    label: String,
    totalMillis: Long,
    count: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val border = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isVibrant) 0.4f else 0.2f)
    )
    Card(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count day${if (count != 1) "s" else ""} · ${DateTimeFormatters.formatDuration(totalMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun DailySummaryItem(
    summary: DailySummary,
    modifier: Modifier = Modifier,
    dateFormatter: DateTimeFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) },
    onClick: () -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val border = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isVibrant) 0.35f else 0.18f)
    )
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
        ),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summary.date.format(dateFormatter),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = summary.durationString,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "View details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
