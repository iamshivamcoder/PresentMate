package com.example.presentmate.data

import androidx.compose.runtime.Immutable
import com.example.presentmate.db.AttendanceRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Immutable
data class StreakMilestone(
    val targetDays: Int,
    val title: String,
    val description: String,
    val rewardPoints: Int,
    val isUnlocked: Boolean,
    val progress: Float,
    val daysRemaining: Int
)

@Immutable
data class StreakSnapshot(
    val currentStreak: Int,
    val longestStreak: Int,
    val totalStudyDays: Int,
    val totalRewardPoints: Int,
    val maxRewardPoints: Int,
    val studiedToday: Boolean,
    val milestones: List<StreakMilestone>,
    val nextMilestone: StreakMilestone?,
    val activeStreakDates: Set<LocalDate>,
    val dailyDurationsMinutes: Map<LocalDate, Long>
)

/**
 * Pure domain calculator that derives study streaks, milestones, reward points,
 * and daily duration heatmaps deterministically from [AttendanceRecord] entries.
 */
object StreakCalculator {

    private data class MilestoneSpec(
        val targetDays: Int,
        val title: String,
        val description: String,
        val rewardPoints: Int
    )

    private val milestoneSpecs = listOf(
        MilestoneSpec(
            targetDays = 3,
            title = "Getting Started",
            description = "3 consecutive study days",
            rewardPoints = 50
        ),
        MilestoneSpec(
            targetDays = 7,
            title = "Week Warrior",
            description = "7 consecutive study days",
            rewardPoints = 150
        ),
        MilestoneSpec(
            targetDays = 14,
            title = "Two-Week Titan",
            description = "14 consecutive study days",
            rewardPoints = 300
        ),
        MilestoneSpec(
            targetDays = 21,
            title = "Habit Builder",
            description = "21 consecutive study days",
            rewardPoints = 500
        ),
        MilestoneSpec(
            targetDays = 30,
            title = "Month Master",
            description = "30 consecutive study days",
            rewardPoints = 1000
        )
    )

    val MAX_REWARD_POINTS: Int = milestoneSpecs.sumOf { it.rewardPoints }

    fun calculate(
        records: List<AttendanceRecord>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        minDailyMinutes: Int = 1
    ): StreakSnapshot {
        val dailyDurationsMillis = mutableMapOf<LocalDate, Long>()

        records.forEach { record ->
            val timeIn = record.timeIn
            val timeOut = record.timeOut
            if (timeIn != null && timeOut != null && timeOut > timeIn) {
                val date = Instant.ofEpochMilli(record.date).atZone(zoneId).toLocalDate()
                val duration = timeOut - timeIn
                dailyDurationsMillis[date] = (dailyDurationsMillis[date] ?: 0L) + duration
            }
        }

        val dailyDurationsMinutes = dailyDurationsMillis.mapValues { (_, millis) ->
            millis / 60_000L
        }

        val qualifyingDates = dailyDurationsMinutes
            .filterValues { minutes -> minutes >= minDailyMinutes.toLong() }
            .keys

        val studiedToday = today in qualifyingDates
        val anchorDate = when {
            studiedToday -> today
            today.minusDays(1) in qualifyingDates -> today.minusDays(1)
            else -> null
        }

        val activeStreakDates = linkedSetOf<LocalDate>()
        if (anchorDate != null) {
            var cursor: LocalDate = anchorDate
            while (cursor in qualifyingDates) {
                activeStreakDates.add(cursor)
                cursor = cursor.minusDays(1)
            }
        }
        val currentStreak = activeStreakDates.size

        val sortedQualifying = qualifyingDates.sorted()
        var longestStreak = 0
        var runLength = 0
        var previousDate: LocalDate? = null
        sortedQualifying.forEach { date ->
            val prev = previousDate
            runLength = if (prev != null && date == prev.plusDays(1)) {
                runLength + 1
            } else {
                1
            }
            if (runLength > longestStreak) {
                longestStreak = runLength
            }
            previousDate = date
        }

        val milestones = milestoneSpecs.map { spec ->
            val isUnlocked = longestStreak >= spec.targetDays
            val progress = (longestStreak.toFloat() / spec.targetDays.toFloat()).coerceIn(0f, 1f)
            val daysRemaining = if (isUnlocked) {
                0
            } else {
                (spec.targetDays - currentStreak).coerceAtLeast(0)
            }
            StreakMilestone(
                targetDays = spec.targetDays,
                title = spec.title,
                description = spec.description,
                rewardPoints = spec.rewardPoints,
                isUnlocked = isUnlocked,
                progress = progress,
                daysRemaining = daysRemaining
            )
        }

        val totalRewardPoints = milestones.filter { it.isUnlocked }.sumOf { it.rewardPoints }
        val nextMilestone = milestones.firstOrNull { !it.isUnlocked }

        return StreakSnapshot(
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            totalStudyDays = qualifyingDates.size,
            totalRewardPoints = totalRewardPoints,
            maxRewardPoints = MAX_REWARD_POINTS,
            studiedToday = studiedToday,
            milestones = milestones,
            nextMilestone = nextMilestone,
            activeStreakDates = activeStreakDates,
            dailyDurationsMinutes = dailyDurationsMinutes
        )
    }
}
