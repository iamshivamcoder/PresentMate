package com.example.presentmate.geofence

import com.google.firebase.auth.FirebaseAuth

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.util.Log
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.di.getEntryPoint
import com.example.presentmate.data.GeofencePreferencesRepository
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Maps geofence error codes to user-friendly messages
 */
object GeofenceErrorMessages {
    fun getErrorMessage(errorCode: Int): String {
        return when (errorCode) {
            GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE -> 
                "Geofence service not available. Please enable Location Services in Settings."
            GeofenceStatusCodes.GEOFENCE_TOO_MANY_GEOFENCES -> 
                "Too many geofences registered. Please remove some."
            GeofenceStatusCodes.GEOFENCE_TOO_MANY_PENDING_INTENTS -> 
                "Too many pending intents. Please restart the app."
            GeofenceStatusCodes.GEOFENCE_INSUFFICIENT_LOCATION_PERMISSION ->
                "Location permission required. Please grant background location access."
            else -> "Geofence error (code: $errorCode)"
        }
    }
}

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val entryPoint = getEntryPoint(context)
        val applicationScope = entryPoint.applicationScope()
        val attendanceDao = entryPoint.attendanceDao()

        val geofencingEvent = GeofencingEvent.fromIntent(intent)
        if (geofencingEvent?.hasError() == true) {
            val errorMessage = GeofenceErrorMessages.getErrorMessage(geofencingEvent.errorCode)
            Log.e("GeofenceReceiver", "Geofencing event error: $errorMessage")
            GeofenceNotificationUtils.showGeofenceErrorNotification(context, errorMessage)
            return
        }

        val geofenceTransition = geofencingEvent?.geofenceTransition

        if (geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            Log.d("GeofenceReceiver", "Geofence Entered")
            val pendingResult = goAsync()
            applicationScope.launch {
                try {
                    val now = System.currentTimeMillis()
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
                    val todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val placeName = runCatching {
                        GeofencePreferencesRepository.getGeofencePlaceName(context)
                    }.getOrDefault("Work Location")

                    runCatching {
                        GeofencePreferencesRepository.setInsideGeofence(context, true)
                        GeofencePreferencesRepository.setLastTransitionTimeMs(context, now)
                        GeofencePreferencesRepository.setLastTransitionPlaceName(context, placeName)
                    }

                    val ongoingSession = attendanceDao.getOngoingSessionFlow(uid).first()
                    if (ongoingSession == null) {
                        attendanceDao.insertRecord(
                            AttendanceRecord(
                                userId = uid,
                                date = todayStart,
                                timeIn = now,
                                timeOut = null
                            )
                        )
                        Log.d("GeofenceReceiver", "Session started via geofence")
                        GeofenceNotificationUtils.showGeofenceEnterNotification(context, placeName)

                        // Fix #5 — link the new session to the nearest upcoming calendar event
                        try {
                            val db = PresentMateDatabase.getDatabase(context)
                            val todayLogs = db.studySessionLogDao()
                                .getLogsForDay(todayStart, todayEnd, uid)
                                .first()
                            val upcoming = todayLogs
                                .filter { it.status == "PENDING" && it.scheduledStartTime >= now }
                                .minByOrNull { it.scheduledStartTime }
                            if (upcoming != null) {
                                db.studySessionLogDao().update(
                                    upcoming.copy(status = "IN_PROGRESS")
                                )
                                Log.d("GeofenceReceiver",
                                    "Linked session to event '${upcoming.eventTitle}'")
                            }
                        } catch (linkEx: Exception) {
                            Log.w("GeofenceReceiver", "Could not link session to calendar event", linkEx)
                        }
                    } else {
                        Log.d("GeofenceReceiver", "Session already active")
                    }
                } catch (e: Exception) {
                    Log.e("GeofenceReceiver", "Error starting session via geofence", e)
                    GeofenceNotificationUtils.showGeofenceErrorNotification(
                        context,
                        "Error starting session: ${e.message}"
                    )
                } finally {
                    pendingResult?.finish()
                }
            }
        } else if (geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT) {
            Log.d("GeofenceReceiver", "Geofence Exited")
            val pendingResult = goAsync()
            applicationScope.launch {
                try {
                    val exitTimeMillis = System.currentTimeMillis()
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                    val placeName = runCatching {
                        GeofencePreferencesRepository.getGeofencePlaceName(context)
                    }.getOrDefault("Work Location")

                    runCatching {
                        GeofencePreferencesRepository.setInsideGeofence(context, false)
                        GeofencePreferencesRepository.setLastTransitionTimeMs(context, exitTimeMillis)
                        GeofencePreferencesRepository.setLastTransitionPlaceName(context, placeName)
                    }

                    val ongoingSession = attendanceDao.getOngoingSessionFlow(uid).first()
                    if (ongoingSession != null) {
                        val autoEndEnabled = runCatching {
                            GeofencePreferencesRepository.isAutoEndOnExitEnabled(context)
                        }.getOrDefault(false)

                        if (autoEndEnabled) {
                            val safeEndTime = maxOf(exitTimeMillis, ongoingSession.timeIn ?: exitTimeMillis)
                            attendanceDao.updateRecord(
                                ongoingSession.copy(timeOut = safeEndTime)
                            )
                            Log.d("GeofenceReceiver", "Session auto-ended via geofence")
                            GeofenceNotificationUtils.showGeofenceExitNotification(context, placeName)
                        } else {
                            Log.d("GeofenceReceiver", "Prompting user to confirm geofence exit")
                            GeofenceNotificationUtils.showGeofenceExitConfirmationNotification(
                                context = context,
                                locationName = placeName,
                                recordId = ongoingSession.id,
                                exitTimeMillis = exitTimeMillis
                            )
                        }
                    } else {
                        Log.d("GeofenceReceiver", "No ongoing session to end")
                    }
                } catch (e: Exception) {
                    Log.e("GeofenceReceiver", "Error handling geofence exit", e)
                    GeofenceNotificationUtils.showGeofenceErrorNotification(
                        context,
                        "Error ending session: ${e.message}"
                    )
                } finally {
                    pendingResult?.finish()
                }
            }
        } else {
            Log.d("GeofenceReceiver", "Invalid transition type: $geofenceTransition")
        }
    }
}

class GeofenceManager(private val context: Context) {

    private val geofencingClient = LocationServices.getGeofencingClient(context)
    private val TAG = "GeofenceManager"

    /**
     * Checks if location services are enabled
     */
    private fun isLocationEnabled(): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
               locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    fun addGeofence(
        id: String,
        latitude: Double,
        longitude: Double,
        radius: Float,
        pendingIntent: PendingIntent
    ) {
        // Pre-check: Location services must be enabled
        if (!isLocationEnabled()) {
            Log.w(TAG, "Location services are disabled")
            GeofenceNotificationUtils.showGeofenceErrorNotification(
                context,
                "Please enable Location Services in Settings to use geofencing."
            )
            return
        }

        // Check fine location permission
        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Fine location permission not granted.")
            GeofenceNotificationUtils.showGeofenceErrorNotification(
                context,
                "Location permission not granted"
            )
            return
        }

        // For Android 10+ (API 29+), we also need background location permission for geofencing
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            if (ActivityCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w(TAG, "Background location permission not granted for Android 10+.")
                GeofenceNotificationUtils.showGeofenceErrorNotification(
                    context,
                    "Background location permission required. Go to Settings > Apps > PresentMate > Permissions > Location > Allow all the time"
                )
                return
            }
        }

        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0 || !radius.isFinite() || radius <= 0f) {
            Log.w(TAG, "Invalid geofence parameters: lat=$latitude, lon=$longitude, radius=$radius")
            GeofenceNotificationUtils.showGeofenceErrorNotification(
                context,
                "Saved location coordinates or radius are invalid. Please re-select your location."
            )
            return
        }

        val geofence = Geofence.Builder()
            .setRequestId(id)
            .setCircularRegion(latitude, longitude, radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setLoiteringDelay(60000) // 1 minute delay before triggering dwell events (if needed)
            .build()

        val geofencingRequest = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        // Fix #18 — remove ONLY this geofence by its ID (not the entire PendingIntent = all geofences)
        try {
            geofencingClient.removeGeofences(listOf(id))
                .addOnCompleteListener {
                    // Add regardless of removal result (it may not have existed yet)
                    try {
                        geofencingClient.addGeofences(geofencingRequest, pendingIntent)
                            .addOnSuccessListener {
                                Log.d(TAG, "Geofence added successfully for ID: $id")
                            }
                            .addOnFailureListener { exception ->
                                val errorCode = (exception as? com.google.android.gms.common.api.ApiException)?.statusCode ?: -1
                                val errorMessage = GeofenceErrorMessages.getErrorMessage(errorCode)
                                Log.e(TAG, "Failed to add geofence: $errorMessage", exception)
                                GeofenceNotificationUtils.showGeofenceErrorNotification(context, errorMessage)
                            }
                    } catch (e: SecurityException) {
                        Log.e(TAG, "SecurityException while adding geofence", e)
                        GeofenceNotificationUtils.showGeofenceErrorNotification(context, "Location permission missing or revoked.")
                    }
                }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException while removing geofence", e)
            GeofenceNotificationUtils.showGeofenceErrorNotification(context, "Location permission missing or revoked.")
        }
    }

    fun removeGeofence(pendingIntent: PendingIntent, callback: ((Boolean) -> Unit)? = null) {
        try {
            geofencingClient.removeGeofences(pendingIntent)
                .addOnSuccessListener {
                    Log.d(TAG, "Geofence removed successfully.")
                    callback?.invoke(true)
                }
                .addOnFailureListener { exception ->
                    Log.e(TAG, "Failed to remove geofence.", exception)
                    callback?.invoke(false)
                }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException while removing geofence", e)
            callback?.invoke(false)
        }
    }
}
