package com.example.presentmate.worker

import com.google.firebase.auth.FirebaseAuth

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.db.StepActivityLog
import com.example.presentmate.services.StepActivityService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Periodic WorkManager worker that reads a 5-second burst of the Android Step Counter sensor
 * and logs the result to [StepActivityLog].
 *
 * Default interval: 30 minutes (configurable via SharedPreferences key "step_sync_interval_minutes").
 */
@HiltWorker
class StepSyncWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private sealed class SensorReadResult {
        data class Value(val steps: Long) : SensorReadResult()
        data object NoPermission : SensorReadResult()
        data object NoSensor : SensorReadResult()
        data object Timeout : SensorReadResult()
    }

    private data class SyncOutcome(
        val delta: Int,
        val message: String,
        val shouldLog: Boolean
    )

    override suspend fun doWork(): Result {
        val isManual = inputData.getBoolean(KEY_MANUAL, false)
        Log.d(TAG, "StepSyncWorker started — manual=$isManual")

        return try {
            val outcome = readStepDelta()
            if (outcome.shouldLog) {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val window = when (hour) {
                    in 6..11  -> "MORNING"
                    in 17..21 -> "EVENING"
                    else      -> "BACKGROUND"
                }

                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val log = StepActivityLog(
                    userId        = uid,
                    detectedAt    = System.currentTimeMillis(),
                    stepCount     = outcome.delta,
                    windowMinutes = getSyncInterval(appContext),
                    type          = if (isManual) "MANUAL_SYNC" else "PERIODIC_SYNC",
                    window        = window,
                    triggered     = false
                )

                val db = PresentMateDatabase.getDatabase(appContext)
                db.stepActivityLogDao().insert(log)

                // Prune entries older than 30 days
                val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
                db.stepActivityLogDao().deleteOlderThan(cutoff, uid)

                Log.d(TAG, "Logged ${outcome.delta} steps (delta) in window=$window")
            } else {
                Log.d(TAG, "Skipping log insert: ${outcome.message}")
            }

            Result.success(workDataOf(KEY_STATUS_MESSAGE to outcome.message))
        } catch (e: Exception) {
            Log.e(TAG, "StepSyncWorker failed", e)
            Result.failure(
                workDataOf(KEY_STATUS_MESSAGE to "Step sync failed: ${e.message ?: "unknown error"}")
            )
        }
    }

    private suspend fun readStepCounterSensor(): Long = suspendCancellableCoroutine { continuation ->
        if (!StepActivityService.hasActivityRecognitionPermission(appContext)) {
            continuation.resume(RESULT_NO_PERMISSION)
            return@suspendCancellableCoroutine
        }

        val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val stepCounter = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepCounter == null) {
            continuation.resume(RESULT_NO_SENSOR)
            return@suspendCancellableCoroutine
        }

        val handler = Handler(Looper.getMainLooper())
        var listener: SensorEventListener? = null
        val timeoutRunnable = Runnable {
            listener?.let { sensorManager.unregisterListener(it) }
            if (continuation.isActive) {
                continuation.resume(RESULT_TIMEOUT)
            }
        }

        listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event?.sensor?.type == Sensor.TYPE_STEP_COUNTER && event.values.isNotEmpty()) {
                    val count = event.values[0].toLong()
                    handler.removeCallbacks(timeoutRunnable)
                    sensorManager.unregisterListener(this)
                    if (continuation.isActive) {
                        continuation.resume(count)
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        continuation.invokeOnCancellation {
            handler.removeCallbacks(timeoutRunnable)
            sensorManager.unregisterListener(listener)
        }

        val registered = try {
            sensorManager.registerListener(listener, stepCounter, SensorManager.SENSOR_DELAY_NORMAL, handler)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException registering TYPE_STEP_COUNTER", e)
            if (continuation.isActive) continuation.resume(RESULT_NO_PERMISSION)
            return@suspendCancellableCoroutine
        }

        if (!registered) {
            if (continuation.isActive) continuation.resume(RESULT_TIMEOUT)
            return@suspendCancellableCoroutine
        }

        handler.postDelayed(timeoutRunnable, 10_000L) // 10 seconds timeout
    }

    private suspend fun readStepDelta(): SyncOutcome {
        val prefs = appContext.getSharedPreferences(STEP_PREFS, Context.MODE_PRIVATE)
        val rawHwResult = readStepCounterSensor()
        val hwResult = when {
            rawHwResult == RESULT_NO_PERMISSION -> SensorReadResult.NoPermission
            rawHwResult == RESULT_NO_SENSOR -> SensorReadResult.NoSensor
            rawHwResult == RESULT_TIMEOUT -> SensorReadResult.Timeout
            rawHwResult >= 0L -> SensorReadResult.Value(rawHwResult)
            else -> SensorReadResult.Timeout
        }

        return when (hwResult) {
            is SensorReadResult.Value -> {
                val currentTotal = hwResult.steps
                prefs.edit().putLong(KEY_LAST_HW_TOTAL, currentTotal).apply()
                computeDeltaOutcome(
                    prefs = prefs,
                    currentTotal = currentTotal,
                    baselineKey = KEY_SYNC_HW_BASE,
                    afterReboot = true
                )
            }
            SensorReadResult.NoPermission -> {
                SyncOutcome(
                    delta = 0,
                    message = "Grant Physical Activity permission to sync steps",
                    shouldLog = false
                )
            }
            SensorReadResult.Timeout -> {
                SyncOutcome(
                    delta = 0,
                    message = "Step sensor timed out — take a few steps and sync again",
                    shouldLog = false
                )
            }
            SensorReadResult.NoSensor -> {
                // Only fall back to StepActivityService detector steps when no hardware counter exists
                val detectorTotal = prefs.getLong(StepActivityService.KEY_LAST_DETECTOR_STEPS, -1L)
                if (detectorTotal < 0L) {
                    SyncOutcome(
                        delta = 0,
                        message = "No step sensor detected on this device",
                        shouldLog = false
                    )
                } else {
                    computeDeltaOutcome(
                        prefs = prefs,
                        currentTotal = detectorTotal,
                        baselineKey = KEY_SYNC_DETECTOR_BASE,
                        afterReboot = false
                    )
                }
            }
        }
    }

    private fun computeDeltaOutcome(
        prefs: android.content.SharedPreferences,
        currentTotal: Long,
        baselineKey: String,
        afterReboot: Boolean
    ): SyncOutcome {
        val prevBase = prefs.getLong(baselineKey, -1L)
        if (prevBase < 0L) {
            prefs.edit().putLong(baselineKey, currentTotal).apply()
            return SyncOutcome(
                delta = 0,
                message = "Baseline saved — walk a bit and sync again",
                shouldLog = true
            )
        }

        if (currentTotal < prevBase) {
            prefs.edit().putLong(baselineKey, currentTotal).apply()
            val delta = currentTotal.coerceAtLeast(0L).toInt()
            val msg = if (afterReboot) {
                "Synced +$delta steps (sensor reset)"
            } else {
                "Synced +$delta steps"
            }
            return SyncOutcome(delta = delta, message = msg, shouldLog = true)
        }

        val delta = (currentTotal - prevBase).coerceAtLeast(0L).toInt()
        prefs.edit().putLong(baselineKey, currentTotal).apply()
        val msg = if (delta > 0) "Synced +$delta steps" else "No new steps since last sync"
        return SyncOutcome(delta = delta, message = msg, shouldLog = true)
    }

    companion object {
        private const val TAG                     = "StepSyncWorker"
        private const val STEP_PREFS              = "step_sync_prefs"
        private const val KEY_LAST_HW_TOTAL       = "last_hw_step_total"
        private const val KEY_SYNC_HW_BASE        = "sync_base_hw_total"
        private const val KEY_SYNC_DETECTOR_BASE  = "sync_base_detector_total"

        private const val RESULT_TIMEOUT          = -1L
        private const val RESULT_NO_SENSOR        = -3L
        private const val RESULT_NO_PERMISSION    = -2L

        const val KEY_MANUAL                      = "is_manual"
        const val KEY_STATUS_MESSAGE              = "status_message"
        const val WORK_NAME_PERIODIC              = "step_sync_periodic"
        const val WORK_NAME_ONETIME               = "step_sync_manual"

        /** Default sync interval in minutes. */
        const val DEFAULT_INTERVAL_MINUTES        = 30
        const val DEFAULT_DAILY_STEP_GOAL         = 5000

        private const val PREFS_NAME              = "step_sync_settings"
        const val PREF_INTERVAL_KEY               = "step_sync_interval_minutes"
        const val PREF_MONITOR_ENABLED_KEY        = "step_monitor_enabled"
        const val PREF_DAILY_STEP_GOAL_KEY        = "daily_step_goal"

        fun isMonitorEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_MONITOR_ENABLED_KEY, true)
        }

        fun setMonitorEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_MONITOR_ENABLED_KEY, enabled).apply()
        }

        fun getDailyStepGoal(context: Context): Int {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(PREF_DAILY_STEP_GOAL_KEY, DEFAULT_DAILY_STEP_GOAL)
                .coerceIn(500, 100_000)
        }

        fun setDailyStepGoal(context: Context, steps: Int) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(PREF_DAILY_STEP_GOAL_KEY, steps.coerceIn(500, 100_000)).apply()
        }

        fun getSyncInterval(context: Context): Int {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(PREF_INTERVAL_KEY, DEFAULT_INTERVAL_MINUTES)
                .coerceAtLeast(15)
        }

        fun setSyncInterval(context: Context, minutes: Int) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(PREF_INTERVAL_KEY, minutes.coerceAtLeast(15)).apply()
        }

        /** Enqueue/re-enqueue the periodic worker with the currently saved interval. */
        fun schedulePeriodicSync(context: Context) {
            val intervalMinutes = getSyncInterval(context).toLong()
            val request = PeriodicWorkRequestBuilder<StepSyncWorker>(intervalMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().build())
                .addTag("step_sync")
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME_PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,   // re-enqueue with new interval when settings change
                request
            )
            Log.d(TAG, "Periodic step sync scheduled every $intervalMinutes min")
        }

        /** Cancel the periodic sync worker. */
        fun cancelPeriodicSync(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME_PERIODIC)
        }

        /** Run a one-shot manual sync immediately. */
        fun runManualSync(context: Context) {
            val request = OneTimeWorkRequestBuilder<StepSyncWorker>()
                .setInputData(workDataOf(KEY_MANUAL to true))
                .addTag("step_sync_manual")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME_ONETIME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            Log.d(TAG, "Manual step sync triggered")
        }
    }
}
