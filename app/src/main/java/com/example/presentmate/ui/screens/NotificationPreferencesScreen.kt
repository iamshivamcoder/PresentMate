package com.example.presentmate.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.worker.CustomReminderWorker
import com.example.presentmate.worker.ReminderSnoozeScheduler
import com.example.presentmate.worker.SessionReminderScheduler
import com.example.presentmate.worker.StepSyncWorker
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Calendar
import java.util.concurrent.TimeUnit

@Composable
fun NotificationPreferencesScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("session_reminder_prefs", Context.MODE_PRIVATE) }

    var savedHour by remember { mutableIntStateOf(prefs.getInt("reminder_hour", 9)) }
    var savedMinute by remember { mutableIntStateOf(prefs.getInt("reminder_minute", 30)) }

    val reminderPrefs = remember { context.getSharedPreferences("custom_reminders", Context.MODE_PRIVATE) }
    var scheduledReminders by remember { mutableStateOf(loadReminders(reminderPrefs)) }
    var reminderEnabled by remember { mutableStateOf(prefs.getBoolean("reminder_enabled", true)) }
    var progressReportEnabled by remember { mutableStateOf(prefs.getBoolean("progress_report_enabled", true)) }

    fun checkNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true

    fun checkCanScheduleExact(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else true

    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission()) }
    var canScheduleExact by remember { mutableStateOf(checkCanScheduleExact()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission()
                canScheduleExact = checkCanScheduleExact()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val timeDisplayString = remember(savedHour, savedMinute) {
        formatTime12Hour(savedHour, savedMinute)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Permission Status Card ──────────────────────────────────────────
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (hasNotificationPermission)
                    Color(0xFF4CAF50).copy(alpha = 0.15f)
                else
                    MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (hasNotificationPermission)
                        Icons.Default.CheckCircle else Icons.Default.NotificationsOff,
                    contentDescription = null,
                    tint = if (hasNotificationPermission) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasNotificationPermission) "Notifications Allowed ✅" else "Notifications Not Allowed ❌",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasNotificationPermission) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = if (hasNotificationPermission) "You'll receive daily session reminders"
                               else "Grant permission to receive reminders",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── Session Reminder ────────────────────────────────────────────────
        SettingsGroup("Session Reminder") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Reminder", style = MaterialTheme.typography.titleMedium)
                        Text("Mon–Sat at $timeDisplayString", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { enabled ->
                            reminderEnabled = enabled
                            prefs.edit().putBoolean("reminder_enabled", enabled).apply()
                            if (enabled) {
                                SessionReminderScheduler.scheduleNext(context)
                                Toast.makeText(context, "Reminder enabled", Toast.LENGTH_SHORT).show()
                            } else {
                                SessionReminderScheduler.cancel(context)
                                ReminderSnoozeScheduler.cancel(context)
                                Toast.makeText(context, "Reminder disabled", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(end = 12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Progress Reports", style = MaterialTheme.typography.titleMedium)
                        Text("Notify on event completions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = progressReportEnabled,
                        onCheckedChange = { enabled ->
                            progressReportEnabled = enabled
                            prefs.edit().putBoolean("progress_report_enabled", enabled).apply()
                            Toast.makeText(context, if (enabled) "Progress reports enabled" else "Progress reports disabled", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        // ── Reminder Time ───────────────────────────────────────────────────
        SettingsGroup("Reminder Time") {
            var showDailyTimePicker by remember { mutableStateOf(false) }

            if (showDailyTimePicker) {
                ClockTimePickerDialog(
                    title = "Daily Reminder Time",
                    initialHour = savedHour,
                    initialMinute = savedMinute,
                    is24Hour = false,
                    onDismiss = { showDailyTimePicker = false },
                    onConfirm = { hour, minute ->
                        savedHour = hour
                        savedMinute = minute
                        prefs.edit().putInt("reminder_hour", hour).putInt("reminder_minute", minute).apply()
                        if (reminderEnabled) SessionReminderScheduler.scheduleNext(context)
                        val updatedTimeStr = formatTime12Hour(hour, minute)
                        Toast.makeText(context, "Reminder time updated to $updatedTimeStr", Toast.LENGTH_SHORT).show()
                        showDailyTimePicker = false
                    }
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notification Time", style = MaterialTheme.typography.titleMedium)
                            Text(timeDisplayString, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { showDailyTimePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Change Time")
                    }
                }
            }
        }

        // ── Custom Reminder ─────────────────────────────────────────────────
        SettingsGroup("Custom Reminder") {
            var showCustomReminderDialog by remember { mutableStateOf(false) }

            if (showCustomReminderDialog) {
                var message by remember { mutableStateOf("") }
                var selectedDate by remember { mutableStateOf(Calendar.getInstance()) }
                var dateText by remember { mutableStateOf("") }
                var timeText by remember { mutableStateOf("") }
                var showCustomTimePicker by remember { mutableStateOf(false) }

                if (showCustomTimePicker) {
                    ClockTimePickerDialog(
                        title = "Custom Reminder Time",
                        initialHour = selectedDate.get(Calendar.HOUR_OF_DAY),
                        initialMinute = selectedDate.get(Calendar.MINUTE),
                        is24Hour = false,
                        onDismiss = { showCustomTimePicker = false },
                        onConfirm = { h, min ->
                            selectedDate = (selectedDate.clone() as Calendar).apply {
                                set(Calendar.HOUR_OF_DAY, h)
                                set(Calendar.MINUTE, min)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            timeText = formatTime12Hour(h, min)
                            showCustomTimePicker = false
                        }
                    )
                }

                AlertDialog(
                    onDismissRequest = { showCustomReminderDialog = false },
                    title = { Text("Add Custom Reminder") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Reminder Message") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        DatePickerDialog(
                                            context,
                                            { _, y, m, d ->
                                                selectedDate = (selectedDate.clone() as Calendar).apply {
                                                    set(Calendar.YEAR, y)
                                                    set(Calendar.MONTH, m)
                                                    set(Calendar.DAY_OF_MONTH, d)
                                                }
                                                dateText = "$d/${m + 1}/$y"
                                            },
                                            selectedDate.get(Calendar.YEAR),
                                            selectedDate.get(Calendar.MONTH),
                                            selectedDate.get(Calendar.DAY_OF_MONTH)
                                        ).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.CalendarMonth, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text(if (dateText.isEmpty()) "Date" else dateText, maxLines = 1)
                                }
                                Button(
                                    onClick = { showCustomTimePicker = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AccessTime, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text(if (timeText.isEmpty()) "Time" else timeText, maxLines = 1)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                if (message.isNotBlank() && dateText.isNotEmpty() && timeText.isNotEmpty()) {
                                    val delay = selectedDate.timeInMillis - System.currentTimeMillis()
                                    if (delay > 0) {
                                        val workId = java.util.UUID.randomUUID()
                                        val workRequest = OneTimeWorkRequestBuilder<CustomReminderWorker>()
                                            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                                            .setInputData(workDataOf("reminder_message" to message))
                                            .setId(workId).build()
                                        WorkManager.getInstance(context).enqueue(workRequest)
                                        val newReminder = ScheduledReminder(workId.toString(), message, dateText, timeText)
                                        scheduledReminders = scheduledReminders + newReminder
                                        saveReminders(reminderPrefs, scheduledReminders)
                                        Toast.makeText(context, "Reminder scheduled", Toast.LENGTH_SHORT).show()
                                        showCustomReminderDialog = false
                                    } else {
                                        Toast.makeText(context, "Please select a future time", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Please fill all fields", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) { Text("Save") }
                    },
                    dismissButton = { TextButton(onClick = { showCustomReminderDialog = false }) { Text("Cancel") } }
                )
            }

            scheduledReminders.forEach { reminder ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(reminder.message, fontWeight = FontWeight.Bold)
                            Text("${reminder.date} at ${reminder.time}", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            WorkManager.getInstance(context).cancelWorkById(java.util.UUID.fromString(reminder.id))
                            scheduledReminders = scheduledReminders.filter { it.id != reminder.id }
                            saveReminders(reminderPrefs, scheduledReminders)
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Set Custom Reminder", style = MaterialTheme.typography.titleMedium)
                            Text("Schedule a one-time notification", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { showCustomReminderDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Add Reminder")
                    }
                }
            }
        }

        // ── Activity Detection Sync ─────────────────────────────────────────
        SettingsGroup("Activity Detection") {
            var syncEnabled by remember { mutableStateOf(prefs.getBoolean("step_sync_enabled", true)) }

            val intervalOptions = listOf(15, 30, 60, 120)
            var intervalIndex by remember {
                val saved = StepSyncWorker.getSyncInterval(context)
                mutableIntStateOf(intervalOptions.indexOfFirst { it == saved }.coerceAtLeast(1))
            }
            val selectedInterval = intervalOptions[intervalIndex]
            val intervalLabel = when (selectedInterval) {
                15   -> "15 minutes"
                30   -> "30 minutes"
                60   -> "1 hour"
                120  -> "2 hours"
                else -> "$selectedInterval min"
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Enable / disable toggle
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Step-Activity Sync", style = MaterialTheme.typography.titleMedium)
                            Text("Periodic step-count snapshots", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = syncEnabled,
                            onCheckedChange = { enabled ->
                                syncEnabled = enabled
                                prefs.edit().putBoolean("step_sync_enabled", enabled).apply()
                                if (enabled) {
                                    StepSyncWorker.schedulePeriodicSync(context)
                                    Toast.makeText(context, "Step sync enabled", Toast.LENGTH_SHORT).show()
                                } else {
                                    StepSyncWorker.cancelPeriodicSync(context)
                                    Toast.makeText(context, "Step sync disabled", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Interval slider
                    Text("Sync Frequency: $intervalLabel", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = intervalIndex.toFloat(),
                        onValueChange = { intervalIndex = it.toInt() },
                        onValueChangeFinished = {
                            val newInterval = intervalOptions[intervalIndex]
                            StepSyncWorker.setSyncInterval(context, newInterval)
                            if (syncEnabled) StepSyncWorker.schedulePeriodicSync(context)
                            Toast.makeText(context, "Sync interval set to $intervalLabel", Toast.LENGTH_SHORT).show()
                        },
                        valueRange = 0f..(intervalOptions.lastIndex.toFloat()),
                        steps = intervalOptions.lastIndex - 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        intervalOptions.forEach { opt ->
                            Text(
                                text = when (opt) { 60 -> "1 hr"; 120 -> "2 hr"; else -> "${opt}m" },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (opt == selectedInterval) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // ── Troubleshoot ────────────────────────────────────────────────────
        SettingsGroup("Troubleshoot") {
            FilledTonalButton(
                onClick = {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = android.net.Uri.fromParts("package", context.packageName, null) }
                    }
                    context.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.BugReport, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("Open Notification Settings")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExact) {
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant Exact Alarm Permission")
                }
            }
        }
    }
}

data class ScheduledReminder(val id: String, val message: String, val date: String, val time: String)

private fun saveReminders(prefs: android.content.SharedPreferences, reminders: List<ScheduledReminder>) {
    prefs.edit().putString("reminders", Gson().toJson(reminders)).apply()
}

private fun loadReminders(prefs: android.content.SharedPreferences): List<ScheduledReminder> {
    val json = prefs.getString("reminders", null) ?: return emptyList()
    val type = object : TypeToken<List<ScheduledReminder>>() {}.type
    return Gson().fromJson(json, type)
}

private fun formatTime12Hour(hour: Int, minute: Int): String {
    val suffix = if (hour < 12) "AM" else "PM"
    val displayHour = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return "$displayHour:${minute.toString().padStart(2, '0')} $suffix"
}
