package com.example.presentmate.worker

import com.google.firebase.auth.FirebaseAuth

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Handles user responses to the step-activity detection notifications.
 */
class StepActivityReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        Log.d("StepActivityReceiver", "Received action: $action")

        when (action) {
            StepActivityNotificationUtils.ACTION_STEP_YES_START -> {
                StepActivityNotificationUtils.dismissGoingOut(appContext)
                ReminderSnoozeScheduler.cancel(appContext)
                startSession(appContext)
            }
            StepActivityNotificationUtils.ACTION_STEP_YES_END -> {
                StepActivityNotificationUtils.dismissGoingHome(appContext)
                endSession(appContext)
            }
            StepActivityNotificationUtils.ACTION_STEP_NOT_NOW -> {
                StepActivityNotificationUtils.dismissAll(appContext)
            }
        }
    }

    private fun startSession(context: Context) {
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val db = PresentMateDatabase.getDatabase(context)
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val ongoing = db.attendanceDao().getOngoingSession(uid)
                if (ongoing == null) {
                    val now = System.currentTimeMillis()
                    val todayMidnight = Calendar.getInstance().apply {
                        timeInMillis = now
                        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    db.attendanceDao().insertRecord(
                        AttendanceRecord(userId = uid, date = todayMidnight, timeIn = now, timeOut = null)
                    )
                    Log.d("StepActivityReceiver", "Session started via step detection")
                } else {
                    Log.d("StepActivityReceiver", "Session already in progress")
                }
            } catch (e: Exception) {
                Log.e("StepActivityReceiver", "Failed to start session", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private fun endSession(context: Context) {
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val db = PresentMateDatabase.getDatabase(context)
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val ongoing = db.attendanceDao().getOngoingSession(uid)
                if (ongoing != null) {
                    val now = System.currentTimeMillis()
                    val safeEndTime = maxOf(now, ongoing.timeIn ?: now)
                    db.attendanceDao().updateRecord(ongoing.copy(timeOut = safeEndTime))
                    Log.d("StepActivityReceiver", "Session ended via step detection")
                }
            } catch (e: Exception) {
                Log.e("StepActivityReceiver", "Failed to end session", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
