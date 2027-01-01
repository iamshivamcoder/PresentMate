package com.example.presentmate.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.DeletedRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.utils.DateTimeFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

@Composable
fun AttendanceLogList(records: List<AttendanceRecord>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val database = remember { PresentMateDatabase.getDatabase(context) }
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var showEditDialog by remember { mutableStateOf(false) }
    var recordToEdit by remember { mutableStateOf<AttendanceRecord?>(null) }
    var editedTimeInMillis by remember { mutableStateOf<Long?>(null) }
    var editedTimeOutMillis by remember { mutableStateOf<Long?>(null) }
    var activePickerField by remember { mutableStateOf<String?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var recordToDelete by remember { mutableStateOf<AttendanceRecord?>(null) }

    val recordsByDate = remember(records, zone) {
        records.groupBy {
            Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate()
        }.toSortedMap(compareByDescending { it })
    }

    if (recordsByDate.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "No attendance records yet",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    fun anchorToDate(date: LocalDate, hour: Int, minute: Int): Long {
        return date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    }

    val currentRecordToEdit = recordToEdit
    if (showEditDialog && currentRecordToEdit != null) {
        val recordDate = Instant.ofEpochMilli(currentRecordToEdit.date).atZone(zone).toLocalDate()
        val timeInVal = editedTimeInMillis
        val timeOutVal = editedTimeOutMillis
        val isTimeOrderInvalid = timeInVal != null && timeOutVal != null && timeOutVal < timeInVal

        AlertDialog(
            onDismissRequest = {
                activePickerField = null
                editError = null
                showEditDialog = false
            },
            title = { Text("Edit Session") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = recordDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )

                    TimePickerFieldRow(
                        label = "Time In",
                        valueText = timeInVal?.let { DateTimeFormatters.formatTime(it) } ?: "Not set",
                        onClick = { activePickerField = "timeIn" }
                    )

                    TimePickerFieldRow(
                        label = "Time Out",
                        valueText = timeOutVal?.let { DateTimeFormatters.formatTime(it) } ?: "Ongoing",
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
                        scope.launch {
                            database.attendanceDao().updateRecord(
                                currentRecordToEdit.copy(
                                    timeIn = editedTimeInMillis,
                                    timeOut = editedTimeOutMillis
                                )
                            )
                            activePickerField = null
                            editError = null
                            showEditDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        activePickerField = null
                        editError = null
                        showEditDialog = false
                    }
                ) { Text("Cancel") }
            }
        )

        val pickerField = activePickerField
        if (pickerField != null) {
            val baseMillis = when (pickerField) {
                "timeIn" -> editedTimeInMillis ?: currentRecordToEdit.timeIn ?: System.currentTimeMillis()
                else -> editedTimeOutMillis ?: currentRecordToEdit.timeOut ?: editedTimeInMillis ?: System.currentTimeMillis()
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

    val currentRecordToDelete = recordToDelete
    if (showDeleteDialog && currentRecordToDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Record") },
            text = { Text("Are you sure you want to delete this attendance record?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        database.attendanceDao().insertDeletedRecord(
                            DeletedRecord(
                                originalId = currentRecordToDelete.id,
                                userId = currentRecordToDelete.userId,
                                date = currentRecordToDelete.date,
                                timeIn = currentRecordToDelete.timeIn,
                                timeOut = currentRecordToDelete.timeOut,
                                deletedAt = System.currentTimeMillis()
                            )
                        )
                        database.attendanceDao().deleteRecord(currentRecordToDelete)
                        showDeleteDialog = false
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = modifier) {
        recordsByDate.forEach { (date, recordsForDate) ->
            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(
                    text = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            recordsForDate.forEach { record ->
                key(record.id) {
                    AttendanceRecordItem(
                        record = record,
                        onEdit = { r ->
                            recordToEdit = r
                            editedTimeInMillis = r.timeIn
                            editedTimeOutMillis = r.timeOut
                            editError = null
                            activePickerField = null
                            showEditDialog = true
                        },
                        onDelete = { r ->
                            recordToDelete = r
                            showDeleteDialog = true
                        }
                    )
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
fun AttendanceRecordItem(
    record: AttendanceRecord,
    onEdit: (AttendanceRecord) -> Unit = {},
    onDelete: (AttendanceRecord) -> Unit = {}
) {
    val timeFormat = remember { DateTimeFormatters.timeFormat }
    val timelineColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor = MaterialTheme.colorScheme.primary
    val dotRadius = 5.dp
    val lineWidth = 2.dp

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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.Top
    ) {
        // Timeline column
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2
                drawLine(
                    color = timelineColor,
                    start = Offset(centerX, 0f),
                    end = Offset(centerX, size.height),
                    strokeWidth = lineWidth.toPx()
                )
                drawCircle(
                    color = dotColor,
                    radius = dotRadius.toPx(),
                    center = Offset(centerX, 28.dp.toPx())
                )
            }
        }

        // Content card
        Card(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = record.timeIn?.let { timeFormat.format(Date(it)) } ?: "--:--",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = " → ",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = record.timeOut?.let { timeFormat.format(Date(it)) } ?: "Ongoing",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (record.timeOut == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        
                        if (durationString.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = durationString,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row {
                        IconButton(onClick = { onEdit(record) }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDelete(record) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        }
    }
}

