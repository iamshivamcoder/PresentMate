package com.example.presentmate.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.presentmate.services.StepActivityService

/**
 * Receives the window-start / window-stop alarms from [StepWindowScheduler]
 * and starts or stops [StepActivityService] accordingly.
 * Also re-schedules the next day's alarm so the cycle repeats.
 */
class StepWindowAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.d("StepWindowAlarmReceiver", "Received: $action")

        val monitorEnabled = StepSyncWorker.isMonitorEnabled(context)

        when (action) {
            StepWindowScheduler.ACTION_START_MORNING,
            StepWindowScheduler.ACTION_START_EVENING -> {
                if (monitorEnabled) {
                    StepActivityService.start(context, action)
                } else {
                    Log.d("StepWindowAlarmReceiver", "Activity monitor disabled — skipping start")
                    StepActivityService.stop(context)
                    StepWindowScheduler.cancel(context)
                }
            }
            StepWindowScheduler.ACTION_STOP_MORNING,
            StepWindowScheduler.ACTION_STOP_EVENING -> {
                StepActivityService.stop(context)
                if (!monitorEnabled) {
                    StepWindowScheduler.cancel(context)
                }
            }
        }

        // Re-schedule the same alarm for tomorrow only if monitor is enabled
        if (monitorEnabled) {
            StepWindowScheduler.ensureScheduled(context)
        }
    }
}
