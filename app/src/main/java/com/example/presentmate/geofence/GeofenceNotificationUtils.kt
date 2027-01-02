package com.example.presentmate.geofence

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.presentmate.MainActivity
import com.example.presentmate.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object GeofenceNotificationUtils {
    private const val CHANNEL_ID = "geofence_channel"
    private const val NOTIFICATION_ID_ENTER = 1001
    private const val NOTIFICATION_ID_EXIT = 1002
    private const val NOTIFICATION_ID_ERROR = 1003
    const val NOTIFICATION_ID_EXIT_CONFIRM = 1004

    // Shared contracts for exit dialog and action receiver
    const val ACTION_OPEN_GEOFENCE_EXIT_DIALOG = "com.example.presentmate.ACTION_OPEN_GEOFENCE_EXIT_DIALOG"
    const val ACTION_GEOFENCE_EXIT_END = "com.example.presentmate.ACTION_GEOFENCE_EXIT_END"
    const val ACTION_GEOFENCE_EXIT_STILL_HERE = "com.example.presentmate.ACTION_GEOFENCE_EXIT_STILL_HERE"
    const val EXTRA_RECORD_ID = "extra_geofence_record_id"
    const val EXTRA_EXIT_TIME_MS = "extra_geofence_exit_time_ms"
    const val EXTRA_PLACE_NAME = "extra_geofence_place_name"

    private const val REQ_CODE_ENTER = 1005
    private const val REQ_CODE_ERROR = 1006
    private const val REQ_CODE_EXIT = 1011
    private const val REQ_CODE_EXIT_END = 1012
    private const val REQ_CODE_EXIT_ADJUST = 1013
    private const val REQ_CODE_EXIT_STILL_HERE = 1014

    private val exitTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())

    private fun canPostNotifications(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return true
    }

    private fun mainActivityIntent(context: Context): Intent {
        return Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    private fun safeNotify(context: Context, id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission may have been revoked between check and notify
        }
    }

    fun createNotificationChannel(context: Context) {
        // Create the NotificationChannel, but only on API 26+ because
        // the NotificationChannel class is new and not in the support library
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Geofence Notifications"
            val descriptionText = "Notifications for geofence enter/exit events"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            // Register the channel with the system
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showGeofenceEnterNotification(context: Context, locationName: String) {
        if (!canPostNotifications(context)) return

        createNotificationChannel(context)

        val pendingIntent = PendingIntent.getActivity(
            context,
            REQ_CODE_ENTER,
            mainActivityIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_session)
            .setContentTitle("Entered Geofenced Area")
            .setContentText("Tracking session started at $locationName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        safeNotify(context, NOTIFICATION_ID_ENTER, notification)
    }

    fun showGeofenceExitNotification(context: Context, locationName: String) {
        if (!canPostNotifications(context)) return

        createNotificationChannel(context)

        val pendingIntent = PendingIntent.getActivity(
            context,
            REQ_CODE_EXIT,
            mainActivityIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_session)
            .setContentTitle("Exited Geofenced Area")
            .setContentText("Tracking session ended at $locationName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        safeNotify(context, NOTIFICATION_ID_EXIT, notification)
    }

    fun showGeofenceExitConfirmationNotification(
        context: Context,
        locationName: String,
        recordId: Int,
        exitTimeMillis: Long
    ) {
        if (!canPostNotifications(context)) return

        createNotificationChannel(context)

        val formattedTime = Instant.ofEpochMilli(exitTimeMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(exitTimeFormatter)

        val adjustIntent = mainActivityIntent(context).apply {
            action = ACTION_OPEN_GEOFENCE_EXIT_DIALOG
            putExtra(EXTRA_RECORD_ID, recordId)
            putExtra(EXTRA_EXIT_TIME_MS, exitTimeMillis)
            putExtra(EXTRA_PLACE_NAME, locationName)
        }
        val adjustPendingIntent = PendingIntent.getActivity(
            context,
            REQ_CODE_EXIT_ADJUST,
            adjustIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val yesEndIntent = Intent(context, GeofenceExitActionReceiver::class.java).apply {
            action = ACTION_GEOFENCE_EXIT_END
            putExtra(EXTRA_RECORD_ID, recordId)
            putExtra(EXTRA_EXIT_TIME_MS, exitTimeMillis)
            putExtra(EXTRA_PLACE_NAME, locationName)
        }
        val yesEndPendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_CODE_EXIT_END,
            yesEndIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stillStudyingIntent = Intent(context, GeofenceExitActionReceiver::class.java).apply {
            action = ACTION_GEOFENCE_EXIT_STILL_HERE
            putExtra(EXTRA_RECORD_ID, recordId)
            putExtra(EXTRA_EXIT_TIME_MS, exitTimeMillis)
            putExtra(EXTRA_PLACE_NAME, locationName)
        }
        val stillStudyingPendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_CODE_EXIT_STILL_HERE,
            stillStudyingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_session)
            .setContentTitle("Left $locationName — are you out?")
            .setContentText("Tap to adjust end time or confirm your session ended.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Detected exit at $formattedTime. Tap to adjust end time or confirm your session ended."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(adjustPendingIntent)
            .setAutoCancel(true)
            .addAction(0, "Yes, End", yesEndPendingIntent)
            .addAction(0, "Adjust Time", adjustPendingIntent)
            .addAction(0, "Still Studying", stillStudyingPendingIntent)
            .build()

        safeNotify(context, NOTIFICATION_ID_EXIT_CONFIRM, notification)
    }

    fun dismissExitConfirmation(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_EXIT_CONFIRM)
    }

    fun showGeofenceErrorNotification(context: Context, errorMessage: String) {
        if (!canPostNotifications(context)) return

        createNotificationChannel(context)

        val pendingIntent = PendingIntent.getActivity(
            context,
            REQ_CODE_ERROR,
            mainActivityIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_session)
            .setContentTitle("Geofence Error")
            .setContentText(errorMessage)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        safeNotify(context, NOTIFICATION_ID_ERROR, notification)
    }
}