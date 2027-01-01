package com.example.presentmate.ui.components

import android.util.Log
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.ui.components.common.DrumRollerPicker
import com.example.presentmate.worker.ReminderSnoozeScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Options for Section 3 – leave/afternoon status */
enum class LeaveStatus { NONE, TAKING_LEAVE, GOING_AFTERNOON }

/**
 * The 9:30 AM reminder dialog with 3 horizontal sections and a bottom Confirm button.
 *
 * Section 1 – Remind me in       (drum-roller: 10 min / 20 min / 30 min / 1 hr)
 * Section 2 – Already started at (clock-style time picker)
 * Section 3 – Leave status       (chips: none / leave today / will go afternoon)
 */
@Composable
fun SessionReminderDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val coroutineScope = rememberCoroutineScope()

    // ── Section 1: Snooze ──────────────────────────────────────────────────
    val snoozeLabels = listOf("10 min", "20 min", "30 min", "1 hour")
    val snoozeMinutes = listOf(10, 20, 30, 60)
    var snoozeIndex by remember { mutableIntStateOf(0) }

    // ── Section 2: Already-started time ───────────────────────────────────
    var selectedStartHour by remember { mutableStateOf<Int?>(null) }
    var selectedStartMinute by remember { mutableStateOf<Int?>(null) }
    var showStartTimePicker by remember { mutableStateOf(false) }

    // ── Section 3: Leave status ────────────────────────────────────────────
    var leaveStatus by remember { mutableStateOf(LeaveStatus.NONE) }
    val isAfternoonAvailable = remember { minutesFromNowUntil(12, 30) != null }

    var isSaving by remember { mutableStateOf(false) }

    if (showStartTimePicker) {
        val now = Calendar.getInstance()
        ClockTimePickerDialog(
            title = "Already started at",
            initialHour = selectedStartHour ?: now.get(Calendar.HOUR_OF_DAY),
            initialMinute = selectedStartMinute ?: now.get(Calendar.MINUTE),
            is24Hour = false,
            onDismiss = { showStartTimePicker = false },
            onConfirm = { hour, minute ->
                selectedStartHour = hour
                selectedStartMinute = minute
                leaveStatus = LeaveStatus.NONE
                showStartTimePicker = false
            }
        )
    }

    val confirmLabel = when {
        leaveStatus == LeaveStatus.TAKING_LEAVE -> "Mark Leave Today"
        leaveStatus == LeaveStatus.GOING_AFTERNOON -> "Remind at 12:30 PM"
        selectedStartHour != null && selectedStartMinute != null ->
            "Start from ${formatTime(selectedStartHour!!, selectedStartMinute!!)}"
        else -> "Remind in ${snoozeLabels[snoozeIndex]}"
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()   // Fix #19 — stay above gesture nav bar
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Title
            Text(
                text = "What's the plan? 📚",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 20.dp)
            )

            // ── 3 Sections Row ─────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {

                // Section 1 – Snooze
                SectionContainer(
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                    label = "Remind me in"
                ) {
                    DrumRollerPicker(
                        items = snoozeLabels,
                        selectedIndex = snoozeIndex,
                        onItemSelected = { snoozeIndex = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                        .width(1.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // Section 2 – Already started at
                SectionContainer(
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Default.AccessTime, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp)) },
                    label = "Already started"
                ) {
                    val hasStartTime = selectedStartHour != null && selectedStartMinute != null
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        OutlinedCard(
                            onClick = { showStartTimePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = if (hasStartTime)
                                    MaterialTheme.colorScheme.secondaryContainer
                                else
                                    MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(
                                width = if (hasStartTime) 1.5.dp else 1.dp,
                                color = if (hasStartTime)
                                    MaterialTheme.colorScheme.secondary
                                else
                                    MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccessTime,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (hasStartTime)
                                        formatTime(selectedStartHour!!, selectedStartMinute!!)
                                    else
                                        "Select time",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    color = if (hasStartTime)
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (hasStartTime) {
                            TextButton(
                                onClick = {
                                    selectedStartHour = null
                                    selectedStartMinute = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                        .width(1.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // Section 3 – Leave status
                SectionContainer(
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Default.BeachAccess, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp)) },
                    label = "Today's status"
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isAfternoonAvailable) {
                            LeaveChip(
                                label = "Going afternoon",
                                selected = leaveStatus == LeaveStatus.GOING_AFTERNOON,
                                onClick = {
                                    if (leaveStatus == LeaveStatus.GOING_AFTERNOON) {
                                        leaveStatus = LeaveStatus.NONE
                                    } else {
                                        leaveStatus = LeaveStatus.GOING_AFTERNOON
                                        selectedStartHour = null
                                        selectedStartMinute = null
                                    }
                                }
                            )
                        } else {
                            Text(
                                text = "Afternoon window passed (12:30 PM)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        LeaveChip(
                            label = "Taking leave",
                            selected = leaveStatus == LeaveStatus.TAKING_LEAVE,
                            onClick = {
                                if (leaveStatus == LeaveStatus.TAKING_LEAVE) {
                                    leaveStatus = LeaveStatus.NONE
                                } else {
                                    leaveStatus = LeaveStatus.TAKING_LEAVE
                                    selectedStartHour = null
                                    selectedStartMinute = null
                                }
                            }
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // ── Confirm Button (full width) ───────────────────────────────
            Button(
                onClick = {
                    when {
                        leaveStatus == LeaveStatus.TAKING_LEAVE -> {
                            // Fix #6 — write to the SAME prefs/key that SessionReminderReceiver reads
                            val prefs = appContext.getSharedPreferences("session_reminder_leave", android.content.Context.MODE_PRIVATE)
                            val today = com.example.presentmate.utils.DateTimeFormatters.exportDateFormat
                                .format(java.util.Date())
                            prefs.edit().putBoolean(today, true).apply()
                            ReminderSnoozeScheduler.cancel(appContext)
                            onDismiss()
                        }
                        leaveStatus == LeaveStatus.GOING_AFTERNOON -> {
                            val delay = minutesFromNowUntil(12, 30)
                            if (delay != null) {
                                ReminderSnoozeScheduler.scheduleSnooze(appContext, delay)
                                onDismiss()
                            } else {
                                leaveStatus = LeaveStatus.NONE
                                Toast.makeText(
                                    context,
                                    "12:30 PM has already passed. Pick a snooze duration instead.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        selectedStartHour != null && selectedStartMinute != null -> {
                            val startHour = selectedStartHour!!
                            val startMinute = selectedStartMinute!!
                            val startedAtMillis = buildTodayTimestamp(startHour, startMinute)
                            isSaving = true
                            coroutineScope.launch {
                                val succeeded = withContext(Dispatchers.IO) {
                                    try {
                                        val db = PresentMateDatabase.getDatabase(appContext)
                                        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                                        val ongoing = db.attendanceDao().getOngoingSession(uid)
                                        if (ongoing == null) {
                                            val cal = Calendar.getInstance().apply {
                                                set(Calendar.HOUR_OF_DAY, 0)
                                                set(Calendar.MINUTE, 0)
                                                set(Calendar.SECOND, 0)
                                                set(Calendar.MILLISECOND, 0)
                                            }
                                            db.attendanceDao().insertRecord(
                                                AttendanceRecord(
                                                    userId = uid,
                                                    date = cal.timeInMillis,
                                                    timeIn = startedAtMillis,
                                                    timeOut = null
                                                )
                                            )
                                        }
                                        // Session is now active — cancel any pending snooze instead of re-scheduling
                                        ReminderSnoozeScheduler.cancel(appContext)
                                        true
                                    } catch (e: Exception) {
                                        Log.e("SessionReminderDialog", "Failed to start session at selected time", e)
                                        false
                                    }
                                }
                                isSaving = false
                                if (!succeeded) {
                                    Toast.makeText(
                                        context,
                                        "Failed to start session. Please try again.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                onDismiss()
                            }
                        }
                        else -> {
                            ReminderSnoozeScheduler.scheduleSnooze(appContext, snoozeMinutes[snoozeIndex])
                            onDismiss()
                        }
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    confirmLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// ── Helpers ────────────────────────────────────────────────────────────────

/** Build a timestamp for today at the given hour:minute (24-hour clock). */
private fun buildTodayTimestamp(hour: Int, minute: Int): Long {
    return Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** Minutes from now until a given hour:minute today, or null if already passed. */
private fun minutesFromNowUntil(hour: Int, minute: Int): Int? {
    val target = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val diffMs = target - System.currentTimeMillis()
    if (diffMs <= 0L) return null
    return ((diffMs + 59_999L) / 60_000L).toInt()
}

private fun formatTime(hour: Int, minute: Int): String {
    val ampm = if (hour < 12) "AM" else "PM"
    val h = if (hour % 12 == 0) 12 else hour % 12
    val m = minute.toString().padStart(2, '0')
    return "$h:$m $ampm"
}

// ── Sub-components ─────────────────────────────────────────────────────────

@Composable
private fun SectionContainer(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    label: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            icon()
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        content()
    }
}

@Composable
private fun LeaveChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = Modifier.fillMaxWidth()
    )
}
