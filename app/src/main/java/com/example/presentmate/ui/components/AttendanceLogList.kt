package com.example.presentmate.ui.components

import android.text.format.DateFormat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.DeletedRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val DateHeaderFormatter: DateTimeFormatter by lazy {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
}
private val FullDateFormatter: DateTimeFormatter by lazy {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
}
private val MonthHeaderFormatter: DateTimeFormatter by lazy {
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
}

private fun buildTimeFormatter(is24Hour: Boolean): DateTimeFormatter {
    val pattern = if (is24Hour) "HH:mm" else "hh:mm a"
    return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
}

private fun formatMonthDuration(totalMillis: Long): String {
    if (totalMillis <= 0L) return "0h"
    val totalMinutes = totalMillis / 60_000L
    return if (totalMinutes < 60L) {
        "${totalMinutes}m"
    } else {
        String.format(Locale.getDefault(), "%.1fh", totalMillis / 3_600_000.0)
    }
}

private fun totalDurationMillisFor(records: List<AttendanceRecord>): Long {
    var total = 0L
    records.forEach { record ->
        val timeIn = record.timeIn
        val timeOut = record.timeOut
        if (timeIn != null && timeOut != null && timeOut > timeIn) {
            total += timeOut - timeIn
        }
    }
    return total
}

/**
 * Emits virtualized, month-wise collapsible headers and keyed date/session timeline rows
 * into a [LazyListScope]. Only months present in [expandedMonths] emit their nested date
 * headers and [AttendanceRecordItem] rows.
 */
fun LazyListScope.attendanceLogItems(
    records: List<AttendanceRecord>,
    expandedMonths: Set<String> = emptySet(),
    onToggleMonth: (String) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
    is24Hour: Boolean = false,
    onEdit: (AttendanceRecord) -> Unit = {},
    onDelete: (AttendanceRecord) -> Unit = {}
) {
    if (records.isEmpty()) {
        item(key = "attendance_empty_state", contentType = "attendance_empty") {
            EmptyAttendanceStateCard()
        }
        return
    }

    val recordsByMonth = records.groupBy {
        YearMonth.from(Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate())
    }.toSortedMap(compareByDescending { it })

    recordsByMonth.forEach { (yearMonth, monthRecords) ->
        val monthKey = yearMonth.toString()
        val isExpanded = monthKey in expandedMonths
        val totalMillis = totalDurationMillisFor(monthRecords)
        val hasOngoing = monthRecords.any { it.timeOut == null }
        val monthLabel = yearMonth.format(MonthHeaderFormatter)

        item(key = "month_header_$monthKey", contentType = "month_header") {
            MonthAttendanceHeaderCard(
                label = monthLabel,
                sessionCount = monthRecords.size,
                totalMillis = totalMillis,
                hasOngoing = hasOngoing,
                isExpanded = isExpanded,
                onToggle = { onToggleMonth(monthKey) }
            )
        }

        if (isExpanded) {
            val recordsByDate = monthRecords.groupBy {
                Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate()
            }.toSortedMap(compareByDescending { it })

            recordsByDate.forEach { (date, recordsForDate) ->
                item(key = "date_header_$date", contentType = "date_header") {
                    Text(
                        text = date.format(DateHeaderFormatter),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                itemsIndexed(
                    items = recordsForDate,
                    key = { _, record -> record.id },
                    contentType = { _, _ -> "attendance_record" }
                ) { index, record ->
                    AttendanceRecordItem(
                        record = record,
                        isFirstInGroup = index == 0,
                        isLastInGroup = index == recordsForDate.lastIndex,
                        zone = zone,
                        is24Hour = is24Hour,
                        onEdit = onEdit,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthAttendanceHeaderCard(
    label: String,
    sessionCount: Int,
    totalMillis: Long,
    hasOngoing: Boolean,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVibrant = LocalIsVibrantTheme.current
    val haptic = LocalHapticFeedback.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "month_chevron_rotation"
    )

    val borderStroke = when {
        hasOngoing -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        isVibrant -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    Card(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = if (isExpanded) 4.dp else 2.dp),
        shape = RoundedCornerShape(16.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasOngoing) {
                        LiveSessionPill()
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$sessionCount session${if (sessionCount != 1) "s" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(
                        alpha = if (isVibrant) 0.45f else 0.7f
                    )
                ) {
                    Text(
                        text = formatMonthDuration(totalMillis),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }

                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse month" else "Expand month",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }
    }
}

@Composable
private fun LiveSessionPill() {
    val dotColor = MaterialTheme.colorScheme.primary
    val infiniteTransition = rememberInfiniteTransition(label = "live_month_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_month_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_month_alpha"
    )

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = dotColor.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier.size(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                            alpha = pulseAlpha
                        }
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = "Live",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = dotColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyAttendanceStateCard(modifier: Modifier = Modifier) {
    val isVibrant = LocalIsVibrantTheme.current
    val borderStroke = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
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
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.EventNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "No attendance records yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Tap Start Session above to begin tracking your focus hours.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun AttendanceLogDialogs(
    recordToEdit: AttendanceRecord?,
    recordToDelete: AttendanceRecord?,
    zone: ZoneId = remember { ZoneId.systemDefault() },
    is24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
    onDismissEdit: () -> Unit,
    onDismissDelete: () -> Unit
) {
    val context = LocalContext.current
    val database = remember { PresentMateDatabase.getDatabase(context) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val timeFormatter = remember(is24Hour) { buildTimeFormatter(is24Hour) }

    if (recordToEdit != null) {
        var editedTimeInMillis by remember(recordToEdit.id) { mutableStateOf(recordToEdit.timeIn) }
        var editedTimeOutMillis by remember(recordToEdit.id) { mutableStateOf(recordToEdit.timeOut) }
        var activePickerField by remember(recordToEdit.id) { mutableStateOf<String?>(null) }
        var editError by remember(recordToEdit.id) { mutableStateOf<String?>(null) }

        val recordDate = remember(recordToEdit.date, zone) {
            Instant.ofEpochMilli(recordToEdit.date).atZone(zone).toLocalDate()
        }
        val timeInVal = editedTimeInMillis
        val timeOutVal = editedTimeOutMillis
        val isTimeOrderInvalid = timeInVal != null && timeOutVal != null && timeOutVal < timeInVal

        fun anchorToDate(date: LocalDate, hour: Int, minute: Int): Long {
            return date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        }

        fun formatMillis(millis: Long): String {
            return Instant.ofEpochMilli(millis).atZone(zone).format(timeFormatter)
        }

        AlertDialog(
            onDismissRequest = {
                activePickerField = null
                editError = null
                onDismissEdit()
            },
            title = { Text("Edit Session") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = recordDate.format(FullDateFormatter),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )

                    TimePickerFieldRow(
                        label = "Time In",
                        valueText = timeInVal?.let(::formatMillis) ?: "Not set",
                        onClick = { activePickerField = "timeIn" }
                    )

                    TimePickerFieldRow(
                        label = "Time Out",
                        valueText = timeOutVal?.let(::formatMillis) ?: "Ongoing",
                        onClick = { activePickerField = "timeOut" },
                        onClear = if (timeOutVal != null) {
                            {
                                editedTimeOutMillis = null
                                editError = null
                            }
                        } else null
                    )

                    val displayedError = editError ?: if (isTimeOrderInvalid) {
                        "Time Out must be after or equal to Time In."
                    } else null

                    if (displayedError != null) {
                        Text(
                            text = displayedError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isTimeOrderInvalid,
                    onClick = {
                        if (editedTimeInMillis != null && editedTimeOutMillis != null && editedTimeOutMillis!! < editedTimeInMillis!!) {
                            editError = "Time Out must be after or equal to Time In."
                            return@TextButton
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            database.attendanceDao().updateRecord(
                                recordToEdit.copy(
                                    timeIn = editedTimeInMillis,
                                    timeOut = editedTimeOutMillis
                                )
                            )
                            activePickerField = null
                            editError = null
                            onDismissEdit()
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        activePickerField = null
                        editError = null
                        onDismissEdit()
                    }
                ) { Text("Cancel") }
            }
        )

        val pickerField = activePickerField
        if (pickerField != null) {
            val baseMillis = when (pickerField) {
                "timeIn" -> editedTimeInMillis ?: recordToEdit.timeIn ?: System.currentTimeMillis()
                else -> editedTimeOutMillis ?: recordToEdit.timeOut ?: editedTimeInMillis ?: System.currentTimeMillis()
            }
            val baseZdt = Instant.ofEpochMilli(baseMillis).atZone(zone)
            ClockTimePickerDialog(
                title = if (pickerField == "timeIn") "Select Time In" else "Select Time Out",
                initialHour = baseZdt.hour,
                initialMinute = baseZdt.minute,
                is24Hour = is24Hour,
                onDismiss = { activePickerField = null },
                onConfirm = { hour, minute ->
                    val anchoredMillis = anchorToDate(recordDate, hour, minute)
                    if (pickerField == "timeIn") {
                        editedTimeInMillis = anchoredMillis
                    } else {
                        editedTimeOutMillis = anchoredMillis
                    }
                    editError = null
                    activePickerField = null
                }
            )
        }
    }

    if (recordToDelete != null) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text("Delete Record") },
            text = { Text("Are you sure you want to delete this attendance record?") },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        database.attendanceDao().insertDeletedRecord(
                            DeletedRecord(
                                originalId = recordToDelete.id,
                                userId = recordToDelete.userId,
                                date = recordToDelete.date,
                                timeIn = recordToDelete.timeIn,
                                timeOut = recordToDelete.timeOut,
                                deletedAt = System.currentTimeMillis()
                            )
                        )
                        database.attendanceDao().deleteRecord(recordToDelete)
                        onDismissDelete()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun AttendanceLogList(records: List<AttendanceRecord>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var recordToEdit by remember { mutableStateOf<AttendanceRecord?>(null) }
    var recordToDelete by remember { mutableStateOf<AttendanceRecord?>(null) }
    var expandedMonthsRaw by rememberSaveable { mutableStateOf("") }
    val expandedMonths = remember(expandedMonthsRaw) {
        if (expandedMonthsRaw.isEmpty()) emptySet()
        else expandedMonthsRaw.split(',').toSet()
    }

    val recordsByMonth = remember(records, zone) {
        records.groupBy {
            YearMonth.from(Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate())
        }.toSortedMap(compareByDescending { it })
    }

    if (recordsByMonth.isEmpty()) {
        EmptyAttendanceStateCard(modifier = modifier)
        return
    }

    AttendanceLogDialogs(
        recordToEdit = recordToEdit,
        recordToDelete = recordToDelete,
        zone = zone,
        is24Hour = is24Hour,
        onDismissEdit = { recordToEdit = null },
        onDismissDelete = { recordToDelete = null }
    )

    Column(modifier = modifier) {
        recordsByMonth.forEach { (yearMonth, monthRecords) ->
            val monthKey = yearMonth.toString()
            key(monthKey) {
                val isExpanded = monthKey in expandedMonths
                val totalMillis = remember(monthRecords) { totalDurationMillisFor(monthRecords) }
                val hasOngoing = remember(monthRecords) { monthRecords.any { it.timeOut == null } }
                val monthLabel = remember(yearMonth) { yearMonth.format(MonthHeaderFormatter) }

                MonthAttendanceHeaderCard(
                    label = monthLabel,
                    sessionCount = monthRecords.size,
                    totalMillis = totalMillis,
                    hasOngoing = hasOngoing,
                    isExpanded = isExpanded,
                    onToggle = {
                        val next = if (isExpanded) {
                            expandedMonths - monthKey
                        } else {
                            expandedMonths + monthKey
                        }
                        expandedMonthsRaw = next.joinToString(",")
                    }
                )

                if (isExpanded) {
                    val recordsByDate = remember(monthRecords, zone) {
                        monthRecords.groupBy {
                            Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate()
                        }.toSortedMap(compareByDescending { it })
                    }
                    recordsByDate.forEach { (date, recordsForDate) ->
                        key("date_header_$date") {
                            Text(
                                text = date.format(DateHeaderFormatter),
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        recordsForDate.forEachIndexed { index, record ->
                            key(record.id) {
                                AttendanceRecordItem(
                                    record = record,
                                    isFirstInGroup = index == 0,
                                    isLastInGroup = index == recordsForDate.lastIndex,
                                    zone = zone,
                                    is24Hour = is24Hour,
                                    onEdit = { recordToEdit = it },
                                    onDelete = { recordToDelete = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimePickerFieldRow(
    label: String,
    valueText: String,
    onClick: () -> Unit,
    onClear: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (onClear != null) {
                    TextButton(
                        onClick = onClear,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun OngoingTimelinePulseDot(color: Color, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "ongoing_dot_pulse")
    val pulseScaleState = infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ongoing_dot_scale"
    )
    val pulseAlphaState = infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ongoing_dot_alpha"
    )
    Box(
        modifier = modifier
            .size(12.dp)
            .graphicsLayer {
                scaleX = pulseScaleState.value
                scaleY = pulseScaleState.value
                alpha = pulseAlphaState.value
            }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun AttendanceRecordItem(
    record: AttendanceRecord,
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    zone: ZoneId = remember { ZoneId.systemDefault() },
    is24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
    onEdit: (AttendanceRecord) -> Unit = {},
    onDelete: (AttendanceRecord) -> Unit = {}
) {
    val isVibrant = LocalIsVibrantTheme.current
    val haptic = LocalHapticFeedback.current
    val timeFormatter = remember(is24Hour) { buildTimeFormatter(is24Hour) }
    val timelineColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor = MaterialTheme.colorScheme.primary
    val isOngoing = record.timeOut == null
    var menuExpanded by remember(record.id) { mutableStateOf(false) }

    val timeInText = remember(record.timeIn, timeFormatter, zone) {
        record.timeIn?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFormatter) } ?: "--:--"
    }
    val timeOutText = remember(record.timeOut, timeFormatter, zone) {
        record.timeOut?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFormatter) } ?: "Ongoing"
    }

    val durationString = remember(record.timeIn, record.timeOut) {
        val timeIn = record.timeIn
        val timeOut = record.timeOut
        if (timeIn != null && timeOut != null && timeOut > timeIn) {
            val diff = timeOut - timeIn
            val minutes = (diff / (1000 * 60)) % 60
            val hours = (diff / (1000 * 60 * 60))
            when {
                hours > 0 -> "${hours}h ${minutes}m"
                minutes > 0 -> "${minutes}m"
                else -> "<1m"
            }
        } else ""
    }

    val cardBorder = if (isVibrant) {
        BorderStroke(
            width = 1.dp,
            color = if (isOngoing) dotColor.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    } else if (isOngoing) {
        BorderStroke(1.dp, dotColor.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val centerX = 14.dp.toPx()
                val dotCenterY = 28.dp.toPx()
                val strokeWidthPx = 2.dp.toPx()
                if (!isFirstInGroup) {
                    drawLine(
                        color = timelineColor,
                        start = Offset(centerX, 0f),
                        end = Offset(centerX, dotCenterY),
                        strokeWidth = strokeWidthPx
                    )
                }
                if (!isLastInGroup) {
                    drawLine(
                        color = timelineColor,
                        start = Offset(centerX, dotCenterY),
                        end = Offset(centerX, size.height),
                        strokeWidth = strokeWidthPx
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = 5.dp.toPx(),
                    center = Offset(centerX, dotCenterY)
                )
            }
    ) {
        if (isOngoing) {
            OngoingTimelinePulseDot(
                color = dotColor,
                modifier = Modifier.padding(start = 8.dp, top = 22.dp)
            )
        }

        // Content card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, bottom = 12.dp),
            shape = RoundedCornerShape(16.dp),
            border = cardBorder,
            colors = CardDefaults.cardColors(
                containerColor = if (isVibrant) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                        else Modifier
                    )
                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = timeInText,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = " → ",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = timeOutText,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = if (isOngoing) dotColor else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (durationString.isNotEmpty() || isOngoing) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = if (isOngoing) {
                                dotColor.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isOngoing) "Active" else durationString,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isOngoing) dotColor else MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Box {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            menuExpanded = true
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Session actions",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onEdit(record)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete(record)
                            }
                        )
                    }
                }
            }
        }
    }
}
