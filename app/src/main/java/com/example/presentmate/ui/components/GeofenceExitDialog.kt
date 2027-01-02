package com.example.presentmate.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.presentmate.GeofenceExitPrompt
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.geofence.GeofenceNotificationUtils
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun GeofenceExitDialog(
    prompt: GeofenceExitPrompt,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zoneId = remember { ZoneId.systemDefault() }
    val displayTimeFormatter = remember {
        DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())
    }
    val exitZoned = remember(prompt.exitTimeMs) {
        Instant.ofEpochMilli(prompt.exitTimeMs).atZone(zoneId)
    }
    val formattedExitTime = remember(prompt.exitTimeMs) {
        exitZoned.toLocalTime().format(displayTimeFormatter)
    }

    var showTimePicker by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    fun endSessionWithTime(overrideHour: Int?, overrideMinute: Int?) {
        if (isSaving) return
        isSaving = true
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val dao = PresentMateDatabase.getDatabase(context).attendanceDao()
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                    val targetRecord = dao.getAllRecordsNonFlow(uid)
                        .firstOrNull { it.id == prompt.recordId }
                        ?: dao.getOngoingSession(uid)

                    if (targetRecord == null) {
                        return@withContext "No matching session found"
                    }
                    if (targetRecord.timeOut != null) {
                        return@withContext "Session was already ended"
                    }

                    val candidateTimeMs = if (overrideHour != null && overrideMinute != null) {
                        // Anchor picked time to the record's local date
                        val recordDate = Instant.ofEpochMilli(targetRecord.date)
                            .atZone(zoneId)
                            .toLocalDate()
                        recordDate.atTime(overrideHour, overrideMinute)
                            .atZone(zoneId)
                            .toInstant()
                            .toEpochMilli()
                    } else {
                        prompt.exitTimeMs
                    }

                    val timeIn = targetRecord.timeIn
                    if (timeIn != null && candidateTimeMs < timeIn) {
                        return@withContext "End time cannot be earlier than start time"
                    }

                    dao.updateRecord(targetRecord.copy(timeOut = candidateTimeMs))
                    val formatted = Instant.ofEpochMilli(candidateTimeMs)
                        .atZone(zoneId)
                        .toLocalTime()
                        .format(displayTimeFormatter)
                    "Session ended at $formatted"
                } catch (e: Exception) {
                    "Could not end session: ${e.message ?: "unknown error"}"
                }
            }

            isSaving = false
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            if (message.startsWith("End time cannot")) {
                // Keep dialog open so the user can pick a valid time
                showTimePicker = true
            } else {
                GeofenceNotificationUtils.dismissExitConfirmation(context)
                onDismiss()
            }
        }
    }

    if (showTimePicker) {
        ClockTimePickerDialog(
            title = "Adjust End Time",
            initialHour = exitZoned.hour,
            initialMinute = exitZoned.minute,
            is24Hour = android.text.format.DateFormat.is24HourFormat(context),
            onDismiss = { showTimePicker = false },
            onConfirm = { hour, minute ->
                showTimePicker = false
                endSessionWithTime(overrideHour = hour, overrideMinute = minute)
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = {
                if (!isSaving) onDismiss()
            },
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Left ${prompt.placeName}?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Detected leaving ${prompt.placeName} at $formattedExitTime. Would you like to end your active session?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { endSessionWithTime(overrideHour = null, overrideMinute = null) },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Yes, End at $formattedExitTime")
                    }
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Adjust End Time")
                    }
                    TextButton(
                        onClick = {
                            GeofenceNotificationUtils.dismissExitConfirmation(context)
                            Toast.makeText(context, "Session kept active", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Still Studying")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}
