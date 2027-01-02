package com.example.presentmate.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.db.StepActivityLog
import com.example.presentmate.services.StepActivityService
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.worker.StepActivityNotificationUtils
import com.example.presentmate.worker.StepSyncWorker
import com.example.presentmate.worker.StepWindowScheduler
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// Date and time formatters used throughout the screen
private val rowDateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
private val rowTimeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

private enum class WindowStatus { ACTIVE, UPCOMING, PASSED }

private fun startOfTodayMs(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun hasPostNotificationsRuntimePermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Could not open notification settings", Toast.LENGTH_SHORT).show()
    }
}

private fun fireContextualTestNotification(context: Context, currentHour: Int): Boolean {
    val isEvening = currentHour >= 17 || currentHour < 4
    val sent = if (isEvening) {
        StepActivityNotificationUtils.showGoingHomeNotification(context)
    } else {
        StepActivityNotificationUtils.showGoingOutNotification(context)
    }
    val label = if (isEvening) "\"Heading home?\"" else "\"Heading to the library?\""
    if (sent) {
        Toast.makeText(context, "Sent $label test alert", Toast.LENGTH_SHORT).show()
    } else {
        Toast.makeText(context, "Enable notifications to send test alerts", Toast.LENGTH_SHORT).show()
    }
    return sent
}

@Composable
fun ActivityVerificationScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isVibrant = LocalIsVibrantTheme.current
    val db = remember { PresentMateDatabase.getDatabase(context) }
    val scope = rememberCoroutineScope()
    val intFmt = remember { NumberFormat.getIntegerInstance() }

    // ── Reactive FirebaseAuth UID ─────────────────────────────────────────
    val auth = remember { FirebaseAuth.getInstance() }
    var currentUid by remember { mutableStateOf(auth.currentUser?.uid ?: "unassigned") }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUid = firebaseAuth.currentUser?.uid ?: "unassigned"
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    // ── Live DB history & service streams ─────────────────────────────────
    val historyFlow = remember(db, currentUid) { db.stepActivityLogDao().getAllFlow(currentUid) }
    val history by historyFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val latestLog = history.firstOrNull()

    val isServiceRunning by StepActivityService.isRunning.collectAsStateWithLifecycle()
    val liveWindowSteps by StepActivityService.liveWindowSteps.collectAsStateWithLifecycle()
    val liveSessionSteps by StepActivityService.liveSessionSteps.collectAsStateWithLifecycle()

    // ── Real WorkManager sync observation ─────────────────────────────────
    val workInfosFlow = remember(context) {
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(StepSyncWorker.WORK_NAME_ONETIME)
    }
    val manualWorkInfos by workInfosFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val latestWorkInfo = manualWorkInfos.firstOrNull()
    val isSyncing = latestWorkInfo?.state == WorkInfo.State.ENQUEUED ||
        latestWorkInfo?.state == WorkInfo.State.RUNNING

    // Track session steps synced so todaySteps never double-counts live delta after sync
    var sessionStepsAtLastSync by remember { mutableIntStateOf(0) }
    var lastObservedSyncId by remember { mutableStateOf<Int?>(null) }
    val latestSyncId = remember(history) { history.firstOrNull { it.type != "STAIR_BURST" }?.id }
    LaunchedEffect(latestSyncId) {
        if (lastObservedSyncId != null && latestSyncId != null && latestSyncId != lastObservedSyncId) {
            sessionStepsAtLastSync = liveSessionSteps
        }
        lastObservedSyncId = latestSyncId
    }
    LaunchedEffect(liveSessionSteps) {
        if (liveSessionSteps < sessionStepsAtLastSync) {
            sessionStepsAtLastSync = 0
        }
    }

    var pendingPreClickId by remember { mutableStateOf<UUID?>(null) }
    var awaitSyncFeedback by remember { mutableStateOf(false) }
    LaunchedEffect(latestWorkInfo?.id, latestWorkInfo?.state) {
        val info = latestWorkInfo ?: return@LaunchedEffect
        if (!awaitSyncFeedback) return@LaunchedEffect
        if (info.id == pendingPreClickId && info.state.isFinished) return@LaunchedEffect
        when (info.state) {
            WorkInfo.State.SUCCEEDED -> {
                val msg = info.outputData.getString(StepSyncWorker.KEY_STATUS_MESSAGE)
                    ?: "Step sync complete"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                sessionStepsAtLastSync = liveSessionSteps
                awaitSyncFeedback = false
            }
            WorkInfo.State.FAILED -> {
                val msg = info.outputData.getString(StepSyncWorker.KEY_STATUS_MESSAGE)
                    ?: "Step sync failed"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                awaitSyncFeedback = false
            }
            WorkInfo.State.CANCELLED -> {
                awaitSyncFeedback = false
            }
            else -> Unit
        }
    }

    // ── Permissions, sensor availability & clock state ────────────────────
    var hasActivityPermission by remember {
        mutableStateOf(StepActivityService.hasActivityRecognitionPermission(context))
    }
    var hasNotificationPermission by remember {
        mutableStateOf(hasPostNotificationsRuntimePermission(context))
    }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var hasStepDetector by remember {
        mutableStateOf(StepActivityService.hasStepDetectorSensor(context))
    }
    var hasStepCounter by remember {
        mutableStateOf(StepActivityService.hasStepCounterSensor(context))
    }
    var todayStartMs by remember { mutableLongStateOf(startOfTodayMs()) }
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }

    var pendingStartMonitorAfterPerm by remember { mutableStateOf(false) }
    var pendingTestNotifAfterPerm by remember { mutableStateOf(false) }

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasActivityPermission = granted
        if (granted) {
            Toast.makeText(context, "Physical activity permission granted", Toast.LENGTH_SHORT).show()
            if (pendingStartMonitorAfterPerm) {
                pendingStartMonitorAfterPerm = false
                if (hasStepDetector) {
                    val started = StepActivityService.start(context)
                    Toast.makeText(
                        context,
                        if (started) "Live monitor started" else "Could not start live monitor",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } else {
            pendingStartMonitorAfterPerm = false
            Toast.makeText(context, "Physical activity permission is needed for step tracking", Toast.LENGTH_SHORT).show()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (granted) {
            if (pendingTestNotifAfterPerm) {
                pendingTestNotifAfterPerm = false
                fireContextualTestNotification(context, currentHour)
            } else {
                Toast.makeText(context, "Notification permission granted", Toast.LENGTH_SHORT).show()
            }
        } else {
            pendingTestNotifAfterPerm = false
            Toast.makeText(context, "Notification permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasActivityPermission = StepActivityService.hasActivityRecognitionPermission(context)
                hasNotificationPermission = hasPostNotificationsRuntimePermission(context)
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                hasStepDetector = StepActivityService.hasStepDetectorSensor(context)
                hasStepCounter = StepActivityService.hasStepCounterSensor(context)
                todayStartMs = startOfTodayMs()
                currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(60_000L)
                todayStartMs = startOfTodayMs()
                currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            }
        }
    }

    // ── Monitor settings & goal state ─────────────────────────────────────
    var monitorEnabled by remember { mutableStateOf(StepSyncWorker.isMonitorEnabled(context)) }
    var dailyGoal by remember { mutableIntStateOf(StepSyncWorker.getDailyStepGoal(context)) }
    var showGoalPresets by remember { mutableStateOf(false) }

    // ── Today's & 30-day real step stats ──────────────────────────────────
    val todayLogs = remember(history, todayStartMs) {
        history.filter { it.detectedAt >= todayStartMs }
    }
    val todayLoggedSteps = remember(todayLogs) {
        todayLogs.sumOf { it.stepCount }.coerceAtLeast(0)
    }
    val liveSessionDelta = (liveSessionSteps - sessionStepsAtLastSync).coerceAtLeast(0)
    val todaySteps = (todayLoggedSteps + liveSessionDelta).coerceAtLeast(0)
    val todaySyncCount = remember(todayLogs) { todayLogs.count { it.type != "STAIR_BURST" } }
    val todayAlertCount = remember(todayLogs) { todayLogs.count { it.triggered } }

    val total30dSteps = remember(history) { history.sumOf { it.stepCount }.coerceAtLeast(0) }
    val total30dSyncs = remember(history) { history.count { it.type != "STAIR_BURST" } }
    val total30dAlerts = remember(history) { history.count { it.triggered } }

    // ── Verification card state ───────────────────────────────────────────
    var isWalkingDetected by remember(latestLog?.id) {
        mutableStateOf(latestLog?.triggered ?: false)
    }
    var useCustomTime by remember(latestLog?.id) { mutableStateOf(false) }
    var isVerificationCollapsed by remember(latestLog?.id) { mutableStateOf(false) }
    var verificationOutcomeLabel by remember(latestLog?.id) { mutableStateOf("") }

    var startTimeMs by remember(latestLog?.id) {
        mutableLongStateOf(latestLog?.detectedAt ?: System.currentTimeMillis())
    }
    var endTimeMs by remember(latestLog?.id) {
        val base = latestLog?.detectedAt ?: System.currentTimeMillis()
        val durationMs = (latestLog?.windowMinutes ?: 30).coerceAtLeast(1) * 60_000L
        mutableLongStateOf(minOf(base + durationMs, System.currentTimeMillis()).coerceAtLeast(base))
    }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    val startTimeStr by remember(startTimeMs) { mutableStateOf(rowTimeFmt.format(Date(startTimeMs))) }
    val endTimeStr by remember(endTimeMs) { mutableStateOf(rowTimeFmt.format(Date(endTimeMs))) }

    if (showStartTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = startTimeMs }
        ClockTimePickerDialog(
            title = "Start Time",
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = false,
            onDismiss = { showStartTimePicker = false },
            onConfirm = { h, m ->
                cal.set(Calendar.HOUR_OF_DAY, h)
                cal.set(Calendar.MINUTE, m)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                startTimeMs = cal.timeInMillis
                showStartTimePicker = false
            }
        )
    }

    if (showEndTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = endTimeMs }
        ClockTimePickerDialog(
            title = "End Time",
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = false,
            onDismiss = { showEndTimePicker = false },
            onConfirm = { h, m ->
                cal.set(Calendar.HOUR_OF_DAY, h)
                cal.set(Calendar.MINUTE, m)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                endTimeMs = cal.timeInMillis
                showEndTimePicker = false
            }
        )
    }

    val cardContainerColor = if (isVibrant) {
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val cardBorder = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    val morningStatus = when {
        currentHour == 9 -> WindowStatus.ACTIVE
        currentHour < 9  -> WindowStatus.UPCOMING
        else             -> WindowStatus.PASSED
    }
    val eveningStatus = when {
        currentHour == 20 -> WindowStatus.ACTIVE
        currentHour < 20  -> WindowStatus.UPCOMING
        else              -> WindowStatus.PASSED
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Header ────────────────────────────────────────────────────────
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Activity Verification",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live step tracking, smart alerts & daily checks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── 1. Permissions & Sensor Status Card ───────────────────────────
        item {
            PermissionsAndSensorCard(
                hasActivityPermission = hasActivityPermission,
                hasNotificationPermission = hasNotificationPermission,
                notificationsEnabled = notificationsEnabled,
                hasStepDetector = hasStepDetector,
                hasStepCounter = hasStepCounter,
                isVibrant = isVibrant,
                onRequestActivityPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                    }
                },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onOpenNotificationSettings = { openAppNotificationSettings(context) }
            )
        }

        // ── 2. Live Daily Steps Meter Card ────────────────────────────────
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = cardContainerColor),
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Today's Steps",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            onClick = { showGoalPresets = !showGoalPresets },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit daily step goal",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Goal ${intFmt.format(dailyGoal)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showGoalPresets,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val presets = listOf(3000 to "3k", 5000 to "5k", 8000 to "8k", 10000 to "10k")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            presets.forEach { (value, label) ->
                                FilterChip(
                                    selected = dailyGoal == value,
                                    onClick = {
                                        dailyGoal = value
                                        StepSyncWorker.setDailyStepGoal(context, value)
                                        showGoalPresets = false
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    // Circular Step Progress Ring
                    DailyStepsRing(
                        steps = todaySteps,
                        goal = dailyGoal,
                        liveDelta = liveSessionDelta,
                        intFmt = intFmt
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Stair Burst Window Meter
                    StairBurstMeter(
                        isRunning = isServiceRunning,
                        windowSteps = liveWindowSteps,
                        threshold = StepActivityService.STAIR_STEP_THRESHOLD
                    )

                    // Detection Window Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WindowStatusChip(
                            title = "Morning",
                            timeRange = "9:00–10:00 AM",
                            icon = Icons.Default.WbSunny,
                            status = morningStatus,
                            modifier = Modifier.weight(1f)
                        )
                        WindowStatusChip(
                            title = "Evening",
                            timeRange = "8:00–9:00 PM",
                            icon = Icons.Default.Bedtime,
                            status = eveningStatus,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ── 3. Activity Monitor & Notifications Control Card ──────────────
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardContainerColor),
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Enable Activity Monitor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Schedules morning/evening detection windows and periodic step syncs",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = monitorEnabled,
                            onCheckedChange = { enabled ->
                                monitorEnabled = enabled
                                StepSyncWorker.setMonitorEnabled(context, enabled)
                                if (enabled) {
                                    StepWindowScheduler.ensureScheduled(context)
                                    StepSyncWorker.schedulePeriodicSync(context)
                                    if ((currentHour == 9 || currentHour == 20) && hasActivityPermission && hasStepDetector) {
                                        StepActivityService.start(context)
                                    }
                                    Toast.makeText(context, "Activity monitor enabled", Toast.LENGTH_SHORT).show()
                                } else {
                                    StepWindowScheduler.cancel(context)
                                    StepSyncWorker.cancelPeriodicSync(context)
                                    StepActivityService.stop(context)
                                    Toast.makeText(context, "Activity monitor disabled", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isServiceRunning) {
                            FilledTonalButton(
                                onClick = {
                                    StepActivityService.stop(context)
                                    Toast.makeText(context, "Live monitor stopped", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Monitor", maxLines = 1)
                            }
                        } else {
                            Button(
                                onClick = {
                                    when {
                                        !hasStepDetector -> {
                                            Toast.makeText(
                                                context,
                                                "No step detector sensor on this device",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        !hasActivityPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                                            pendingStartMonitorAfterPerm = true
                                            activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                        }
                                        else -> {
                                            val started = StepActivityService.start(context)
                                            Toast.makeText(
                                                context,
                                                if (started) "Live monitor started" else "Could not start live monitor",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Start Live", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                when {
                                    !hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                                        pendingTestNotifAfterPerm = true
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    !notificationsEnabled -> {
                                        Toast.makeText(
                                            context,
                                            "Turn on notifications in system settings",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        openAppNotificationSettings(context)
                                    }
                                    else -> {
                                        fireContextualTestNotification(context, currentHour)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Alert", maxLines = 1)
                        }
                    }
                }
            }
        }

        // ── 4. Latest Detected Activity & Verification Card ───────────────
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardContainerColor),
                border = cardBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Latest Detected Activity",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val activitySummary = if (latestLog != null) {
                                "${intFmt.format(latestLog.stepCount)} steps · ${rowDateFmt.format(Date(latestLog.detectedAt))}, ${rowTimeFmt.format(Date(latestLog.detectedAt))}"
                            } else {
                                "No activity recorded yet — tap Sync Now below"
                            }
                            Text(
                                text = activitySummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        if (isVerificationCollapsed) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = verificationOutcomeLabel.ifEmpty { "Done" },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = isVerificationCollapsed,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Thanks for keeping your study log grounded.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { isVerificationCollapsed = false }) {
                                Text("Edit")
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !isVerificationCollapsed,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Were you out for a walk during this time?",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ActivityChoiceButton(
                                    text = "Yes, I was out",
                                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                                    isSelected = isWalkingDetected,
                                    modifier = Modifier.weight(1f),
                                    onClick = { isWalkingDetected = true }
                                )
                                ActivityChoiceButton(
                                    text = "No, I was studying",
                                    icon = Icons.Default.School,
                                    isSelected = !isWalkingDetected,
                                    modifier = Modifier.weight(1f),
                                    onClick = { isWalkingDetected = false }
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = "Adjust Timing",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Manually select the activity duration",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = useCustomTime,
                                    onCheckedChange = { useCustomTime = it }
                                )
                            }

                            AnimatedVisibility(
                                visible = useCustomTime,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TimeSelectionField("From", startTimeStr, Modifier.weight(1f)) {
                                        showStartTimePicker = true
                                    }
                                    TimeSelectionField("To", endTimeStr, Modifier.weight(1f)) {
                                        showEndTimePicker = true
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            Button(
                                onClick = {
                                    if (useCustomTime && endTimeMs < startTimeMs) {
                                        Toast.makeText(
                                            context,
                                            "End time cannot be before start time",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        return@Button
                                    }
                                    if (latestLog != null) {
                                        val updatedWindowMinutes = if (useCustomTime) {
                                            ((endTimeMs - startTimeMs) / 60_000L).toInt().coerceAtLeast(1)
                                        } else {
                                            latestLog.windowMinutes
                                        }
                                        scope.launch {
                                            db.stepActivityLogDao().insert(
                                                latestLog.copy(
                                                    detectedAt = if (useCustomTime) startTimeMs else latestLog.detectedAt,
                                                    windowMinutes = updatedWindowMinutes,
                                                    type = if (isWalkingDetected) "STAIR_BURST" else "PERIODIC_SYNC",
                                                    triggered = isWalkingDetected
                                                )
                                            )
                                        }
                                    }
                                    verificationOutcomeLabel = if (isWalkingDetected) "Confirmed" else "Studying"
                                    isVerificationCollapsed = true
                                    Toast.makeText(
                                        context,
                                        if (isWalkingDetected) "Activity confirmed ✓" else "Marked as study session ✓",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Confirm Activity", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }

                            TextButton(
                                onClick = {
                                    verificationOutcomeLabel = "Skipped"
                                    isVerificationCollapsed = true
                                    Toast.makeText(context, "Skipped for now", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = 4.dp)
                            ) {
                                Text("Skip for now", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // ── 5. Step Detection History + Real WorkManager Sync ─────────────
        item {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Step Detection History",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                FilledTonalButton(
                    onClick = {
                        if (!isSyncing) {
                            pendingPreClickId = latestWorkInfo?.id
                            awaitSyncFeedback = true
                            StepSyncWorker.runManualSync(context)
                        }
                    },
                    enabled = !isSyncing,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Syncing…", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync Now", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Today's real stats
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MiniStatCard(
                    modifier = Modifier.weight(1f),
                    value = intFmt.format(todaySteps),
                    label = "Steps Today",
                    icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                    isVibrant = isVibrant
                )
                MiniStatCard(
                    modifier = Modifier.weight(1f),
                    value = todaySyncCount.toString(),
                    label = "Syncs Today",
                    icon = Icons.Default.Loop,
                    isVibrant = isVibrant
                )
                MiniStatCard(
                    modifier = Modifier.weight(1f),
                    value = todayAlertCount.toString(),
                    label = "Alerts Sent",
                    icon = Icons.Default.Notifications,
                    isVibrant = isVibrant
                )
            }

            if (history.isNotEmpty()) {
                Text(
                    text = "30d total: ${intFmt.format(total30dSteps)} steps · $total30dSyncs syncs · $total30dAlerts alerts",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                )
            }
        }

        // ── History List ──────────────────────────────────────────────────
        if (history.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardContainerColor),
                    border = cardBorder
                ) {
                    Text(
                        text = "No history yet — tap Sync Now or start the live monitor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 16.dp)
                    )
                }
            }
        } else {
            items(history.take(20), key = { it.id }) { log ->
                StepLogRow(log = log, isVibrant = isVibrant)
            }
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ── Card 1: Permissions & Sensor Status ─────────────────────────────────────

@Composable
private fun PermissionsAndSensorCard(
    hasActivityPermission: Boolean,
    hasNotificationPermission: Boolean,
    notificationsEnabled: Boolean,
    hasStepDetector: Boolean,
    hasStepCounter: Boolean,
    isVibrant: Boolean,
    onRequestActivityPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val hasAnySensor = hasStepDetector || hasStepCounter
    val allReady = hasActivityPermission && hasNotificationPermission && notificationsEnabled &&
        hasStepDetector && hasStepCounter

    if (allReady) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B5E20).copy(alpha = if (isVibrant) 0.35f else 0.12f),
            border = BorderStroke(1.dp, Color(0xFF4CAF50).copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF4CAF50),
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Sensors & notifications ready",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isVibrant) Color(0xFFA5D6A7) else Color(0xFF1B5E20)
                )
            }
        }
        return
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (hasAnySensor) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (isVibrant) 0.45f else 0.55f)
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isVibrant) 0.5f else 0.65f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (hasAnySensor) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hasAnySensor) Icons.Default.Warning else Icons.Default.Sensors,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (hasAnySensor) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "Setup Needed",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (hasAnySensor) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer
                )
            }

            if (!hasActivityPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                PermissionRow(
                    label = "Physical Activity permission is needed to read step sensors",
                    actionLabel = "Grant",
                    onAction = onRequestActivityPermission
                )
            }
            if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionRow(
                    label = "Notification permission is needed for smart step alerts",
                    actionLabel = "Grant",
                    onAction = onRequestNotificationPermission
                )
            } else if (!notificationsEnabled) {
                PermissionRow(
                    label = "Notifications are turned off in system settings",
                    actionLabel = "Settings",
                    onAction = onOpenNotificationSettings
                )
            }
            if (!hasAnySensor) {
                Text(
                    text = "No step sensor detected on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            } else if (!hasStepDetector) {
                Text(
                    text = "No step detector sensor found — stair burst alerts unavailable, periodic sync still works.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            } else if (!hasStepCounter) {
                Text(
                    text = "No hardware step counter — sync falls back to live monitor detector steps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        FilledTonalButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(actionLabel, style = MaterialTheme.typography.labelMedium)
        }
    }
}

// ── Circular Steps Progress Ring ────────────────────────────────────────────

@Composable
private fun DailyStepsRing(
    steps: Int,
    goal: Int,
    liveDelta: Int,
    intFmt: NumberFormat
) {
    val safeGoal = goal.coerceAtLeast(1)
    val rawProgress = (steps.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 600),
        label = "steps_ring_progress"
    )
    val percent = ((steps.toFloat() / safeGoal.toFloat()) * 100f).toInt().coerceAtLeast(0)
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    Box(
        modifier = Modifier.size(176.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            if (animatedProgress > 0f) {
                rotate(degrees = -90f) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(primaryColor, tertiaryColor, primaryColor)
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = intFmt.format(steps),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "of ${intFmt.format(goal)} steps",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = if (percent >= 100) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                Text(
                    text = if (liveDelta > 0) "$percent% · +$liveDelta live" else "$percent%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (percent >= 100) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

// ── Stair Burst Window Meter ────────────────────────────────────────────────

@Composable
private fun StairBurstMeter(
    isRunning: Boolean,
    windowSteps: Int,
    threshold: Int
) {
    val burstProgress by animateFloatAsState(
        targetValue = (windowSteps.toFloat() / threshold.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 250),
        label = "burst_window_progress"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRunning) {
                    val pulseTransition = rememberInfiniteTransition(label = "monitor_pulse")
                    val pulseAlphaState = pulseTransition.animateFloat(
                        initialValue = 0.35f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 850, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "monitor_pulse_alpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .graphicsLayer { alpha = pulseAlphaState.value }
                            .clip(CircleShape)
                            .background(Color(0xFF4CAF50))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                }
                Text(
                    text = if (isRunning) "Monitoring Active" else "Monitor Stopped",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isRunning) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "$windowSteps / $threshold (30s)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (windowSteps >= threshold) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.primary
            )
        }

        LinearProgressIndicator(
            progress = { burstProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    }
}

// ── Detection Window Chip ───────────────────────────────────────────────────

@Composable
private fun WindowStatusChip(
    title: String,
    timeRange: String,
    icon: ImageVector,
    status: WindowStatus,
    modifier: Modifier = Modifier
) {
    val containerColor = when (status) {
        WindowStatus.ACTIVE   -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        WindowStatus.UPCOMING -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        WindowStatus.PASSED   -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val statusLabel = when (status) {
        WindowStatus.ACTIVE   -> "Active Now"
        WindowStatus.UPCOMING -> "Upcoming"
        WindowStatus.PASSED   -> "Passed"
    }
    val statusColor = when (status) {
        WindowStatus.ACTIVE   -> MaterialTheme.colorScheme.primary
        WindowStatus.UPCOMING -> MaterialTheme.colorScheme.secondary
        WindowStatus.PASSED   -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = if (status == WindowStatus.ACTIVE) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        } else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = statusColor
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = timeRange,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    maxLines = 1
                )
            }
        }
    }
}

// ── Stat mini-card ──────────────────────────────────────────────────────────

@Composable
private fun MiniStatCard(
    modifier: Modifier,
    value: String,
    label: String,
    icon: ImageVector,
    isVibrant: Boolean = false
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            }
        ),
        border = if (isVibrant) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        } else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(icon, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

// ── History row card ────────────────────────────────────────────────────────

@Composable
private fun StepLogRow(log: StepActivityLog, isVibrant: Boolean = false) {
    val badgeColor = when (log.window) {
        "MORNING"  -> MaterialTheme.colorScheme.tertiaryContainer
        "EVENING"  -> MaterialTheme.colorScheme.primaryContainer
        else       -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeIcon = when (log.window) {
        "MORNING"  -> Icons.Default.WbSunny
        "EVENING"  -> Icons.Default.Bedtime
        else       -> Icons.Default.Loop
    }
    val typeLabel = when (log.type) {
        "STAIR_BURST"  -> "Stair Burst 🏃"
        "MANUAL_SYNC"  -> "Manual Sync"
        else           -> "Auto Sync"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (isVibrant) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        } else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isVibrant) 0.dp else 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(badgeIcon, null, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(typeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (log.triggered) {
                        Text(
                            "Notified",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 3.dp)
                ) {
                    Text(
                        "${log.stepCount} steps",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text(rowTimeFmt.format(Date(log.detectedAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text(rowDateFmt.format(Date(log.detectedAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ── Legacy helpers kept for compatibility ───────────────────────────────────

@Composable
fun ActivityChoiceButton(
    text: String,
    icon: ImageVector,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val containerColor = if (isSelected) MaterialTheme.colorScheme.primary
                         else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val contentColor   = if (isSelected) MaterialTheme.colorScheme.onPrimary
                         else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = onClick,
        modifier = modifier.height(92.dp),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (!isSelected) BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        ) else null
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(30.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = contentColor, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun TimeSelectionField(
    label: String,
    time: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedCard(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.Start) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(time, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
