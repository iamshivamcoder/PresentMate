package com.example.presentmate.services

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.presentmate.R
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.db.StepActivityLog
import com.example.presentmate.worker.StepActivityNotificationUtils
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service that listens for the Android Step Detector sensor during
 * two daily windows and fires a contextual notification if stair-climbing is detected.
 *
 * Detection heuristic:
 *   • Count steps via TYPE_STEP_DETECTOR over a rolling 30-second window
 *   • If ≥ STAIR_STEP_THRESHOLD steps are counted → trigger the appropriate notification
 *   • After firing, pause detection for COOLDOWN_MS to avoid repeated notifications
 *
 * Windows:
 *   • 9:00 – 10:00 AM  → "Heading to library?" (start session)
 *   • 8:00 – 9:00 PM   → "Heading home?"       (end session)
 */
class StepActivityService : Service(), SensorEventListener {

    // ── Config ─────────────────────────────────────────────────────────────
    private val WINDOW_MS            = 30_000L  // rolling window duration (30 sec)
    private val COOLDOWN_MS          = 10 * 60_000L // 10-min cool-down after firing
    private val FOREGROUND_NOTIF_ID  = 8001
    private val FOREGROUND_CHANNEL   = "step_service_channel"

    // ── State ──────────────────────────────────────────────────────────────
    private var sensorManager: SensorManager? = null
    private var stepDetector: Sensor? = null
    private var isListenerRegistered = false

    /** Timestamps of each detected step within the rolling window */
    private val stepTimestamps = ArrayDeque<Long>()
    @Volatile
    private var lastFiredAt = 0L
    private val firingInProgress = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())

    private val pruneRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            while (stepTimestamps.isNotEmpty() && (now - stepTimestamps.first()) > WINDOW_MS) {
                stepTimestamps.removeFirst()
            }
            _liveWindowSteps.value = stepTimestamps.size
            if (stepTimestamps.isNotEmpty()) {
                val delayMs = (WINDOW_MS - (now - stepTimestamps.first()) + 50L).coerceAtLeast(100L)
                handler.postDelayed(this, delayMs)
            }
        }
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
        stepDetector  = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        ensureSessionDayCurrent()
        Log.d(TAG, "Service created. Step detector available: ${stepDetector != null}")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureSessionDayCurrent()

        if (!hasActivityRecognitionPermission(this)) {
            Log.w(TAG, "Missing ACTIVITY_RECOGNITION permission — stopping service")
            stopSelf()
            return START_NOT_STICKY
        }

        val detector = stepDetector
        if (detector == null) {
            Log.w(TAG, "No step detector sensor — stopping service")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FOREGROUND_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
                )
            } else {
                startForeground(FOREGROUND_NOTIF_ID, notification)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting foreground health service", e)
            stopSelf()
            return START_NOT_STICKY
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Foreground service start not allowed from background", e)
            } else {
                Log.e(TAG, "IllegalStateException starting foreground service", e)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isListenerRegistered) {
            try {
                isListenerRegistered = sensorManager?.registerListener(
                    this,
                    detector,
                    SensorManager.SENSOR_DELAY_NORMAL
                ) == true
                Log.d(TAG, "Step detector registered=$isListenerRegistered for action: ${intent?.action}")
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException registering step detector listener", e)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (!isListenerRegistered) {
            Log.w(TAG, "Failed to register step detector listener — stopping service")
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        sensorManager?.unregisterListener(this)
        isListenerRegistered = false
        stepTimestamps.clear()
        handler.removeCallbacksAndMessages(null)
        ioScope.cancel()  // prevent coroutine leaks after service is destroyed
        _isRunning.value = false
        _liveWindowSteps.value = 0
        Log.d(TAG, "Service destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ── Shared prefs key for last known detector step count (fallback in StepSyncWorker) ──
    private val syncPrefs by lazy {
        getSharedPreferences(STEP_PREFS, MODE_PRIVATE)
    }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_STEP_DETECTOR) return

        val now = System.currentTimeMillis()
        ensureSessionDayCurrent()

        // Persist detector step count separately from hardware TYPE_STEP_COUNTER total
        val currentTotal = syncPrefs.getLong(KEY_LAST_DETECTOR_STEPS, 0L) + 1L
        syncPrefs.edit().putLong(KEY_LAST_DETECTOR_STEPS, currentTotal).apply()

        _liveSessionSteps.value += 1

        // Add this step and prune anything older than the rolling window
        stepTimestamps.addLast(now)
        while (stepTimestamps.isNotEmpty() && (now - stepTimestamps.first()) > WINDOW_MS) {
            stepTimestamps.removeFirst()
        }

        val windowCount = stepTimestamps.size
        _liveWindowSteps.value = windowCount

        handler.removeCallbacks(pruneRunnable)
        if (stepTimestamps.isNotEmpty()) {
            val nextPruneMs = (WINDOW_MS - (now - stepTimestamps.first()) + 50L).coerceAtLeast(100L)
            handler.postDelayed(pruneRunnable, nextPruneMs)
        }

        Log.d(TAG, "Steps in ${WINDOW_MS / 1000}s window: $windowCount")

        if (windowCount >= STAIR_STEP_THRESHOLD && (now - lastFiredAt) > COOLDOWN_MS) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val windowLabel = when (hour) {
                9    -> "MORNING"
                20   -> "EVENING"
                else -> null
            }

            if (windowLabel == null) {
                Log.d(TAG, "Burst detected outside target window — ignoring")
                return
            }

            if (!firingInProgress.compareAndSet(false, true)) return

            ioScope.launch {
                try {
                    val db = PresentMateDatabase.getDatabase(applicationContext)
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                    val ongoing = db.attendanceDao().getOngoingSession(uid)

                    val shouldNotify = when (windowLabel) {
                        "MORNING" -> ongoing == null
                        "EVENING" -> ongoing != null
                        else      -> false
                    }

                    if (!shouldNotify) {
                        Log.d(TAG, "Suppressing $windowLabel notification (ongoing=${ongoing != null})")
                        return@launch
                    }

                    lastFiredAt = now
                    handler.post {
                        stepTimestamps.clear()
                        handler.removeCallbacks(pruneRunnable)
                        _liveWindowSteps.value = 0
                    }

                    val notified = when (windowLabel) {
                        "MORNING" -> {
                            Log.d(TAG, "Morning stair burst detected — showing 'going out' notification")
                            StepActivityNotificationUtils.showGoingOutNotification(applicationContext)
                        }
                        "EVENING" -> {
                            Log.d(TAG, "Evening stair burst detected — showing 'going home' notification")
                            StepActivityNotificationUtils.showGoingHomeNotification(applicationContext)
                        }
                        else -> false
                    }

                    // Persist burst to history DB
                    db.stepActivityLogDao().insert(
                        StepActivityLog(
                            userId        = uid,
                            detectedAt    = now,
                            stepCount     = windowCount,
                            windowMinutes = (WINDOW_MS / 60_000).toInt().coerceAtLeast(1),
                            type          = "STAIR_BURST",
                            window        = windowLabel,
                            triggered     = notified
                        )
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to handle/log burst event", e)
                } finally {
                    firingInProgress.set(false)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { /* unused */ }

    // ── Foreground notification ────────────────────────────────────────────

    private fun buildForegroundNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                FOREGROUND_CHANNEL,
                "Activity Monitor",
                NotificationManager.IMPORTANCE_MIN  // silent, no sound/vibrate
            ).apply { setShowBadge(false) }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, FOREGROUND_CHANNEL)
            .setSmallIcon(R.drawable.ic_session)
            .setContentTitle("PresentMate is watching your steps 👣")
            .setContentText("Stair activity detection active")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "StepActivityService"
        const val STEP_PREFS = "step_sync_prefs"
        const val KEY_LAST_DETECTOR_STEPS = "last_detector_steps"
        const val STAIR_STEP_THRESHOLD = 15

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _liveWindowSteps = MutableStateFlow(0)
        val liveWindowSteps: StateFlow<Int> = _liveWindowSteps.asStateFlow()

        private val _liveSessionSteps = MutableStateFlow(0)
        val liveSessionSteps: StateFlow<Int> = _liveSessionSteps.asStateFlow()

        @Volatile
        private var sessionDayKey: Int = currentDayKey()

        private fun currentDayKey(): Int {
            val cal = Calendar.getInstance()
            return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        }

        private fun ensureSessionDayCurrent() {
            val today = currentDayKey()
            if (sessionDayKey != today) {
                sessionDayKey = today
                _liveSessionSteps.value = 0
            }
        }

        fun hasActivityRecognitionPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun hasStepDetectorSensor(context: Context): Boolean {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            return sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null
        }

        fun hasStepCounterSensor(context: Context): Boolean {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            return sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        }

        fun start(context: Context, action: String? = null): Boolean {
            if (!hasActivityRecognitionPermission(context)) {
                Log.w(TAG, "Cannot start StepActivityService: ACTIVITY_RECOGNITION not granted")
                return false
            }
            if (!hasStepDetectorSensor(context)) {
                Log.w(TAG, "Cannot start StepActivityService: no TYPE_STEP_DETECTOR sensor")
                return false
            }

            val intent = Intent(context, StepActivityService::class.java).apply {
                if (action != null) this.action = action
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException starting StepActivityService", e)
                false
            } catch (e: IllegalStateException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    Log.w(TAG, "ForegroundServiceStartNotAllowedException starting StepActivityService", e)
                } else {
                    Log.e(TAG, "IllegalStateException starting StepActivityService", e)
                }
                false
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StepActivityService::class.java))
        }
    }
}
