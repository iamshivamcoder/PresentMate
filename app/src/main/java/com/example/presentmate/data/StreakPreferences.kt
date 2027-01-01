package com.example.presentmate.data

import android.content.Context

/**
 * Persists acknowledged streak milestones per user so celebratory banners
 * are shown once per newly unlocked milestone.
 */
object StreakPreferences {

    private const val PREFS_NAME = "streak_prefs"
    private const val KEY_ACKNOWLEDGED_PREFIX = "acknowledged_milestones_"

    private fun keyForUser(userId: String): String {
        val safeUserId = userId.ifBlank { "unassigned" }
        return "$KEY_ACKNOWLEDGED_PREFIX$safeUserId"
    }

    fun getAcknowledgedMilestones(context: Context, userId: String): Set<Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(keyForUser(userId), emptySet()) ?: emptySet()
        return stored.mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun markMilestonesAcknowledged(
        context: Context,
        userId: String,
        targetDays: Collection<Int>
    ) {
        if (targetDays.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = (getAcknowledgedMilestones(context, userId) + targetDays)
            .map { it.toString() }
            .toSet()
        prefs.edit().putStringSet(keyForUser(userId), updated).apply()
    }
}
