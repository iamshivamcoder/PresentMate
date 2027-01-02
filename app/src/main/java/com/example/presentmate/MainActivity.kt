package com.example.presentmate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.presentmate.geofence.GeofenceNotificationUtils
import com.example.presentmate.ui.components.AppLaunchAnimation
import com.example.presentmate.ui.theme.PresentMateTheme
import com.example.presentmate.worker.CalendarSyncWorker
import com.example.presentmate.worker.SessionReminderNotificationUtils
import com.example.presentmate.worker.SessionReminderScheduler
import com.example.presentmate.worker.StepSyncWorker
import com.example.presentmate.worker.StepWindowScheduler
import com.example.presentmate.worker.StudyCheckpointNotificationUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class GeofenceExitPrompt(
    val recordId: Int,
    val exitTimeMs: Long,
    val placeName: String
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var showLaunchAnimation by mutableStateOf(true)

    companion object {
        private const val PREFS_NAME = "presentmate_permissions"
        private const val KEY_PERMISSIONS_REQUESTED = "permissions_requested_v1"

        // Shared UI state: set here, read by AppNavigation composable
        val recapLogId = mutableStateOf<Int?>(null)   // null = no dialog
        val isRecapPartial = mutableStateOf(false)
        val showReminderDialog = mutableStateOf(false)
        val showStairActivityDialog = mutableStateOf(false)
        val geofenceExitPrompt = mutableStateOf<GeofenceExitPrompt?>(null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showLaunchAnimation = savedInstanceState == null

        // Initialize ThemePreferences synchronously so frame 1 renders in the right theme
        com.example.presentmate.data.ThemePreferences.init(this)

        // Handle deep-link intents from notifications
        handleNotificationIntent(intent)

        // Request permissions only once
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_PERMISSIONS_REQUESTED, false)) {
            requestNotificationPermission()
            requestLocationPermissions()
            requestActivityRecognitionPermission()
            prefs.edit().putBoolean(KEY_PERMISSIONS_REQUESTED, true).apply()
        }

        setContent {
            PresentMateTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigation()
                    if (showLaunchAnimation) {
                        AppLaunchAnimation(
                            onFinished = { showLaunchAnimation = false }
                        )
                    }
                }
            }
        }

        // Defer non-UI background scheduling until after frame 1 for faster cold start
        val appContext = applicationContext
        window.decorView.post {
            lifecycleScope.launch(Dispatchers.IO) {
                if (SessionReminderScheduler.isReminderEnabled(appContext)) {
                    SessionReminderScheduler.ensureScheduled(appContext)
                }
                if (StepSyncWorker.isMonitorEnabled(appContext)) {
                    StepWindowScheduler.ensureScheduled(appContext)
                    StepSyncWorker.schedulePeriodicSync(appContext)
                }
                // Fix #7 — seed today's calendar events immediately so check-workers have data
                CalendarSyncWorker.runImmediateSync(appContext)
            }
        }
    }

    /** Called when the activity is re-used by FLAG_ACTIVITY_SINGLE_TOP (notification tap). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        when (intent?.action) {
            StudyCheckpointNotificationUtils.ACTION_OPEN_RECAP -> {
                val logId = intent.getIntExtra(StudyCheckpointNotificationUtils.EXTRA_LOG_ID, -1)
                val isPartial = intent.getBooleanExtra("is_partial", false)
                if (logId != -1) {
                    Log.d("MainActivity", "Opening recap dialog for logId=$logId partial=$isPartial")
                    recapLogId.value = logId
                    isRecapPartial.value = isPartial
                }
            }
            SessionReminderNotificationUtils.ACTION_OPEN_REMINDER_DIALOG -> {
                Log.d("MainActivity", "Opening session reminder dialog")
                showReminderDialog.value = true
            }
            com.example.presentmate.worker.StepActivityNotificationUtils.ACTION_OPEN_STAIR_ACTIVITY_DIALOG -> {
                Log.d("MainActivity", "Opening stair activity dialog")
                showStairActivityDialog.value = true
            }
            GeofenceNotificationUtils.ACTION_OPEN_GEOFENCE_EXIT_DIALOG -> {
                val recordId = intent.getIntExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, -1)
                val exitTimeMs = intent.getLongExtra(
                    GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS,
                    System.currentTimeMillis()
                )
                val placeName = intent.getStringExtra(GeofenceNotificationUtils.EXTRA_PLACE_NAME)
                    ?.takeIf { it.isNotBlank() }
                    ?: "your location"
                if (recordId != -1) {
                    Log.d("MainActivity", "Opening geofence exit dialog for recordId=$recordId place=$placeName")
                    geofenceExitPrompt.value = GeofenceExitPrompt(
                        recordId = recordId,
                        exitTimeMs = exitTimeMs,
                        placeName = placeName
                    )
                }
            }
            else -> {
                // Legacy: handle old partial_log_id extras but explicitly check if this intent was meant for it
                if (intent?.action == "com.example.presentmate.ACTION_OPEN_LEGACY_RECAP") {
                    val legacyLogId = intent.getIntExtra("partial_log_id", -1)
                    if (legacyLogId != -1) {
                        recapLogId.value = legacyLogId
                        isRecapPartial.value = true
                    }
                }
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001
                )
            }
        }
    }

    private fun requestLocationPermissions() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted) {
            val permissionsToRequest = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            // If on Android 14+, foreground service location is needed
            if (Build.VERSION.SDK_INT >= 34) {
                permissionsToRequest.add(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
            }
            ActivityCompat.requestPermissions(
                this,
                permissionsToRequest.toTypedArray(),
                1002
            )
        } else {
            // Fine location already granted — now request background location separately if needed
            requestBackgroundLocationIfNeeded()
        }
    }

    private fun requestBackgroundLocationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bgGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!bgGranted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                    1004
                )
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // After fine location is granted, immediately ask for background location separately
        if (requestCode == 1002) {
            val fineGranted = grantResults.getOrNull(0) == PackageManager.PERMISSION_GRANTED
            if (fineGranted) {
                requestBackgroundLocationIfNeeded()
            }
        }
    }


    private fun requestActivityRecognitionPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACTIVITY_RECOGNITION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), 1003
                )
            }
        }
    }
}
