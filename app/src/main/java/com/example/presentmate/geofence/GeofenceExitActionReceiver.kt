package com.example.presentmate.geofence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.presentmate.di.getEntryPoint
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Handles inline notification actions from the geofence exit confirmation notification.
 */
class GeofenceExitActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END &&
            action != GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_STILL_HERE
        ) {
            return
        }

        // Always cancel the prompt notification immediately
        GeofenceNotificationUtils.dismissExitConfirmation(context)

        val recordId = intent.getIntExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, -1)
        val exitTimeMs = intent.getLongExtra(
            GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS,
            System.currentTimeMillis()
        )
        val placeName = intent.getStringExtra(GeofenceNotificationUtils.EXTRA_PLACE_NAME)
            ?: "geofence area"

        val entryPoint = getEntryPoint(context)
        val applicationScope = entryPoint.applicationScope()
        val attendanceDao = entryPoint.attendanceDao()
        val pendingResult = goAsync()

        applicationScope.launch(Dispatchers.IO) {
            try {
                when (action) {
                    GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END -> {
                        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                        val ongoing = attendanceDao.getOngoingSession(uid)
                        if (ongoing != null && (recordId == -1 || ongoing.id == recordId)) {
                            val safeEndTime = maxOf(exitTimeMs, ongoing.timeIn ?: exitTimeMs)
                            attendanceDao.updateRecord(ongoing.copy(timeOut = safeEndTime))
                            val formattedTime = Instant.ofEpochMilli(safeEndTime)
                                .atZone(ZoneId.systemDefault())
                                .toLocalTime()
                                .format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()))
                            Log.d(TAG, "Ended session id=${ongoing.id} at $formattedTime ($placeName)")
                            showToast(context, "Session ended at $formattedTime")
                        } else {
                            Log.d(TAG, "No matching ongoing session for recordId=$recordId")
                            showToast(context, "Session already ended")
                        }
                    }

                    GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_STILL_HERE -> {
                        Log.d(TAG, "User marked still studying at $placeName; keeping session active")
                        showToast(context, "Session kept active")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling geofence exit action=$action", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private fun showToast(context: Context, message: String) {
        val appContext = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "GeofenceExitAction"
    }
}
