package com.example.presentmate.worker

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.presentmate.data.GeofencePreferencesRepository
import com.example.presentmate.geofence.GeofenceManager
import com.example.presentmate.geofence.GeofenceUtils
import com.example.presentmate.utils.LocationUtils

/**
 * Restores all scheduled alarms and active geofences after device reboot.
 * AlarmManager alarms and Play Services geofences are cleared on reboot — this receiver re-creates them.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Re-schedule 9:30 AM session reminder if enabled
            if (SessionReminderScheduler.isReminderEnabled(context)) {
                SessionReminderScheduler.scheduleNext(context)
            }

            // Re-schedule morning/evening step-detection windows and periodic sync if enabled
            if (StepSyncWorker.isMonitorEnabled(context)) {
                StepWindowScheduler.ensureScheduled(context)

                // Re-enqueue periodic step-count sync (WorkManager survives reboot, but being explicit)
                StepSyncWorker.schedulePeriodicSync(context)
            }

            // Re-register active geofence if enabled and required permissions/location services are active
            if (GeofencePreferencesRepository.isGeofenceEnabled(context)) {
                val placeId = GeofencePreferencesRepository.getGeofencePlaceId(context)
                val lat = GeofencePreferencesRepository.getGeofenceLatitudeDouble(context)
                val lon = GeofencePreferencesRepository.getGeofenceLongitudeDouble(context)
                val radius = GeofencePreferencesRepository.getGeofenceRadius(context)

                val hasFine = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasBackground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_BACKGROUND_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }

                if (placeId != -1 &&
                    !(lat == 0.0 && lon == 0.0) &&
                    hasFine &&
                    hasBackground &&
                    LocationUtils.isLocationEnabled(context)
                ) {
                    val pendingIntent = GeofenceUtils.createGeofencePendingIntent(context)
                    GeofenceManager(context).addGeofence(
                        id = placeId.toString(),
                        latitude = lat,
                        longitude = lon,
                        radius = radius,
                        pendingIntent = pendingIntent
                    )
                }
            }
        }
    }
}
