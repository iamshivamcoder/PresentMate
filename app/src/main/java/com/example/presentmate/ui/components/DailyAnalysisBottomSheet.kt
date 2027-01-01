package com.example.presentmate.ui.components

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.screens.DailySummary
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

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "header") {
                HeaderSection(summary = summary)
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
                        isLast = index == records.lastIndex
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderSection(summary: DailySummary) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = summary.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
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
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TimelineSessionItem(
    record: AttendanceRecord,
    isLast: Boolean
) {
    val timeFormatter = remember { DateTimeFormatters.timeFormat }
    val timeIn = record.timeIn
    val timeOut = record.timeOut
    val durationStr = when {
        timeIn != null && timeOut != null && timeOut > timeIn ->
            DateTimeFormatters.formatDuration(timeOut - timeIn)
        timeOut == null -> "Ongoing"
        else -> "Invalid"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Timeline line indicator
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(end = 16.dp, top = 6.dp)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                )
            }
        }

        // Session Details
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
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
                            style = MaterialTheme.typography.bodyMedium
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
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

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
