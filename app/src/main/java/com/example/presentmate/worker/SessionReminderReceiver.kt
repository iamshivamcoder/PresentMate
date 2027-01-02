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

class SessionReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            SessionReminderScheduler.ACTION_ALARM,
            ReminderSnoozeScheduler.ACTION_SNOOZE -> {
                val isDailyAlarm = intent.action == SessionReminderScheduler.ACTION_ALARM
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        // 1. Respect reminder enabled preference
                        if (!SessionReminderScheduler.isReminderEnabled(appContext)) {
                            Log.d("SessionReminderReceiver", "Reminders disabled — suppressing notification")
                            ReminderSnoozeScheduler.cancel(appContext)
                            return@launch
                        }

                        // 2. Reschedule next daily alarm only for ACTION_ALARM (not snooze)
                        if (isDailyAlarm) {
                            SessionReminderScheduler.scheduleNext(appContext)
                        }

                        // Fix #17 — check leave-day suppression before firing
                        val leavePrefs = appContext.getSharedPreferences("session_reminder_leave", Context.MODE_PRIVATE)
                        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                            .format(java.util.Date())
                        val isLeaveDay = leavePrefs.getBoolean(today, false)
                        if (isLeaveDay) {
                            Log.d("SessionReminderReceiver", "Leave day suppression active — skipping notification")
                            ReminderSnoozeScheduler.cancel(appContext)
                            return@launch
                        }

                        // 4. Suppress notification if an active session already exists
                        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                        val db = PresentMateDatabase.getDatabase(appContext)
                        val ongoing = db.attendanceDao().getOngoingSession(uid)
                        if (ongoing != null) {
                            Log.d("SessionReminderReceiver", "Active session exists — suppressing notification")
                            ReminderSnoozeScheduler.cancel(appContext)
                            return@launch
                        }

                        // 5. Show session reminder notification
                        SessionReminderNotificationUtils.showSessionReminderNotification(appContext)
                    } catch (e: Exception) {
                        Log.e("SessionReminderReceiver", "Failed to process reminder action=${intent.action}", e)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
            SessionReminderNotificationUtils.ACTION_YESS -> {
                // Dismiss notification and cancel any pending snooze
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE)
                    as android.app.NotificationManager
                nm.cancel(SessionReminderNotificationUtils.NOTIFICATION_ID)
                ReminderSnoozeScheduler.cancel(appContext)

                // Start a session in the database
                val pendingResult = goAsync()
                val db = PresentMateDatabase.getDatabase(appContext)
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                        // getOngoingSession is blocking – already running on IO dispatcher
                        val ongoing = db.attendanceDao().getOngoingSession(uid)
                        if (ongoing == null) {
                            val now = System.currentTimeMillis()
                            // Use today's midnight for 'date' field to match the ViewModel convention
                            val calendar = java.util.Calendar.getInstance().apply {
                                timeInMillis = now
                                set(java.util.Calendar.HOUR_OF_DAY, 0)
                                set(java.util.Calendar.MINUTE, 0)
                                set(java.util.Calendar.SECOND, 0)
                                set(java.util.Calendar.MILLISECOND, 0)
                            }
                            val todayMidnight = calendar.timeInMillis
                            db.attendanceDao().insertRecord(
                                AttendanceRecord(userId = uid, date = todayMidnight, timeIn = now, timeOut = null)
                            )
                            Log.d("SessionReminder", "Session started via 'Yess' notification")
                        } else {
                            Log.d("SessionReminder", "Session already in progress, skipping")
                        }
                    } catch (e: Exception) {
                        Log.e("SessionReminder", "Failed to start session", e)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
        }
    }
}
