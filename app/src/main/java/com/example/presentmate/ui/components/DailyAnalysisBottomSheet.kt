package com.example.presentmate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AvTimer
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.screens.DailySummary
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.utils.DateTimeFormatters
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyAnalysisBottomSheet(
    summary: DailySummary,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val records = remember(summary.records) { summary.records.sortedBy { it.timeIn ?: 0L } }
    val fullDateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    val isVibrant = LocalIsVibrantTheme.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = if (isVibrant) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "header") {
                HeaderSection(summary = summary, dateFormatter = fullDateFormatter)
                Spacer(modifier = Modifier.height(24.dp))
            }

            item(key = "quick_stats") {
                QuickStatsSection(records = records)
                Spacer(modifier = Modifier.height(24.dp))
            }

            item(key = "timeline_header") {
                Text(
                    text = "Session Timeline",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            if (records.isEmpty()) {
                item(key = "timeline_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No session records found.")
                    }
                }
            } else {
                itemsIndexed(
                    items = records,
                    key = { _, record -> record.id }
                ) { index, record ->
                    TimelineSessionItem(
                        record = record,
                        isFirst = index == 0,
                        isLast = index == records.lastIndex
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderSection(
    summary: DailySummary,
    dateFormatter: DateTimeFormatter
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = summary.date.format(dateFormatter),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = summary.durationString,
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Total Logged Time",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QuickStatsSection(records: List<AttendanceRecord>) {
    val completedRecords = records.filter { record ->
        val timeIn = record.timeIn
        val timeOut = record.timeOut
        timeIn != null && timeOut != null && timeOut > timeIn
    }
    val totalCompletedDuration = completedRecords.sumOf { (it.timeOut!! - it.timeIn!!) }
    val totalSessions = records.size
    val averageDuration = if (completedRecords.isNotEmpty()) {
        totalCompletedDuration / completedRecords.size
    } else 0L

    val firstIn = records.mapNotNull { it.timeIn }.minOrNull()
    val lastOut = records
        .filter { record ->
            val timeOut = record.timeOut
            timeOut != null && timeOut > (record.timeIn ?: 0L)
        }
        .maxByOrNull { it.timeOut!! }
        ?.timeOut

    val timeFormatter = remember { DateTimeFormatters.timeFormat }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                icon = Icons.Default.ListAlt,
                label = "Sessions",
                value = "$totalSessions"
            )
            StatCard(
                icon = Icons.Default.FirstPage,
                label = "First In",
                value = firstIn?.let { timeFormatter.format(Date(it)) } ?: "--:--"
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                icon = Icons.Default.AvTimer,
                label = "Avg Length",
                value = DateTimeFormatters.formatDuration(averageDuration)
            )
            StatCard(
                icon = Icons.Default.LastPage,
                label = "Last Out",
                value = lastOut?.let { timeFormatter.format(Date(it)) } ?: "Ongoing"
            )
        }
    }
}

@Composable
private fun StatCard(icon: ImageVector, label: String, value: String) {
    val isVibrant = LocalIsVibrantTheme.current
    val border = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    } else {
        null
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TimelineSessionItem(
    record: AttendanceRecord,
    isFirst: Boolean,
    isLast: Boolean
) {
    val isVibrant = LocalIsVibrantTheme.current
    val timeFormatter = remember { DateTimeFormatters.timeFormat }
    val timeIn = record.timeIn
    val timeOut = record.timeOut
    val durationStr = when {
        timeIn != null && timeOut != null && timeOut > timeIn ->
            DateTimeFormatters.formatDuration(timeOut - timeIn)
        timeOut == null -> "Ongoing"
        else -> "Invalid"
    }
    val lineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val dotColor = MaterialTheme.colorScheme.primary
    val border = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railCenterX = 8.dp.toPx()
                val dotCenterY = size.height / 2f
                val dotRadius = 5.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = lineColor,
                        start = Offset(railCenterX, 0f),
                        end = Offset(railCenterX, (dotCenterY - dotRadius).coerceAtLeast(0f)),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                if (!isLast) {
                    drawLine(
                        color = lineColor,
                        start = Offset(railCenterX, (dotCenterY + dotRadius).coerceAtMost(size.height)),
                        end = Offset(railCenterX, size.height),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = dotRadius,
                    center = Offset(railCenterX, dotCenterY)
                )
            }
            .padding(start = 26.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Session Details
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            border = border,
            colors = CardDefaults.cardColors(
                containerColor = if (isVibrant) {
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surface
                }
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isVibrant) 0.dp else 1.dp)
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Start",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = timeIn?.let { timeFormatter.format(Date(it)) } ?: "N/A",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Stop,
                            contentDescription = "End",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = timeOut?.let { timeFormatter.format(Date(it)) } ?: "Ongoing",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = durationStr,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
