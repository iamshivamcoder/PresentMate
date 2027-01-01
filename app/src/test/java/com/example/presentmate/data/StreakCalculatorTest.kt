package com.example.presentmate.data

import com.example.presentmate.db.AttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StreakCalculatorTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 6, 15)

    private fun recordOn(
        date: LocalDate,
        durationMinutes: Long,
        id: Int = 0,
        startHour: Long = 9L
    ): AttendanceRecord {
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val timeIn = dayStart + startHour * 3_600_000L
        val timeOut = timeIn + durationMinutes * 60_000L
        return AttendanceRecord(
            id = id,
            userId = "test_user",
            date = dayStart,
            timeIn = timeIn,
            timeOut = timeOut
        )
    }

    @Test
    fun `empty list returns zero streak and all locked milestones`() {
        val snapshot = StreakCalculator.calculate(emptyList(), today = today, zoneId = zone)

        assertEquals(0, snapshot.currentStreak)
        assertEquals(0, snapshot.longestStreak)
        assertEquals(0, snapshot.totalStudyDays)
        assertEquals(0, snapshot.totalRewardPoints)
        assertEquals(2000, snapshot.maxRewardPoints)
        assertFalse(snapshot.studiedToday)
        assertEquals(5, snapshot.milestones.size)
        assertTrue(snapshot.milestones.none { it.isUnlocked })
        assertEquals(3, snapshot.nextMilestone?.targetDays)
        assertTrue(snapshot.activeStreakDates.isEmpty())
        assertTrue(snapshot.dailyDurationsMinutes.isEmpty())
    }

    @Test
    fun `single qualifying session today counts as streak of one`() {
        val snapshot = StreakCalculator.calculate(
            records = listOf(recordOn(today, durationMinutes = 45)),
            today = today,
            zoneId = zone
        )

        assertEquals(1, snapshot.currentStreak)
        assertEquals(1, snapshot.longestStreak)
        assertEquals(1, snapshot.totalStudyDays)
        assertTrue(snapshot.studiedToday)
        assertEquals(setOf(today), snapshot.activeStreakDates)
        assertEquals(mapOf(today to 45L), snapshot.dailyDurationsMinutes)
        assertEquals(3, snapshot.nextMilestone?.targetDays)
        assertEquals(2, snapshot.nextMilestone?.daysRemaining)
    }

    @Test
    fun `yesterday only keeps current streak alive before studying today`() {
        val yesterday = today.minusDays(1)
        val snapshot = StreakCalculator.calculate(
            records = listOf(recordOn(yesterday, durationMinutes = 60)),
            today = today,
            zoneId = zone
        )

        assertEquals(1, snapshot.currentStreak)
        assertEquals(1, snapshot.longestStreak)
        assertFalse(snapshot.studiedToday)
        assertEquals(setOf(yesterday), snapshot.activeStreakDates)
    }

    @Test
    fun `gap older than yesterday resets current streak while preserving longest`() {
        val records = (0..4).map { offset ->
            recordOn(today.minusDays((offset + 3).toLong()), durationMinutes = 30, id = offset)
        }
        val snapshot = StreakCalculator.calculate(records, today = today, zoneId = zone)

        assertEquals(0, snapshot.currentStreak)
        assertEquals(5, snapshot.longestStreak)
        assertEquals(5, snapshot.totalStudyDays)
        assertEquals(50, snapshot.totalRewardPoints)
        assertTrue(snapshot.activeStreakDates.isEmpty())
        assertTrue(snapshot.milestones.first { it.targetDays == 3 }.isUnlocked)
        assertEquals(7, snapshot.nextMilestone?.targetDays)
        assertEquals(7, snapshot.nextMilestone?.daysRemaining)
    }

    @Test
    fun `gap resets current streak while preserving longer historical run`() {
        val oldRun = (10..14).map { offset ->
            recordOn(today.minusDays(offset.toLong()), durationMinutes = 30, id = offset)
        }
        val currentRun = listOf(
            recordOn(today.minusDays(1), durationMinutes = 25, id = 100),
            recordOn(today, durationMinutes = 40, id = 101)
        )
        val snapshot = StreakCalculator.calculate(oldRun + currentRun, today = today, zoneId = zone)

        assertEquals(2, snapshot.currentStreak)
        assertEquals(5, snapshot.longestStreak)
        assertEquals(7, snapshot.totalStudyDays)
        assertEquals(setOf(today, today.minusDays(1)), snapshot.activeStreakDates)
    }

    @Test
    fun `multiple records on same day are summed and counted once`() {
        val records = listOf(
            recordOn(today, durationMinutes = 20, id = 1, startHour = 9),
            recordOn(today, durationMinutes = 15, id = 2, startHour = 14),
            recordOn(today, durationMinutes = 25, id = 3, startHour = 18)
        )
        val snapshot = StreakCalculator.calculate(
            records = records,
            today = today,
            zoneId = zone,
            minDailyMinutes = 30
        )

        assertEquals(1, snapshot.currentStreak)
        assertEquals(1, snapshot.totalStudyDays)
        assertEquals(60L, snapshot.dailyDurationsMinutes[today])
    }

    @Test
    fun `null and invalid timeOut records are ignored`() {
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val records = listOf(
            AttendanceRecord(id = 1, userId = "test_user", date = dayStart, timeIn = null, timeOut = dayStart + 3_600_000L),
            AttendanceRecord(id = 2, userId = "test_user", date = dayStart, timeIn = dayStart + 3_600_000L, timeOut = null),
            AttendanceRecord(id = 3, userId = "test_user", date = dayStart, timeIn = dayStart + 3_600_000L, timeOut = dayStart + 3_600_000L),
            AttendanceRecord(id = 4, userId = "test_user", date = dayStart, timeIn = dayStart + 7_200_000L, timeOut = dayStart + 3_600_000L),
            recordOn(today.minusDays(1), durationMinutes = 20, id = 5)
        )

        val snapshot = StreakCalculator.calculate(records, today = today, zoneId = zone)

        assertEquals(1, snapshot.currentStreak)
        assertEquals(1, snapshot.totalStudyDays)
        assertFalse(snapshot.studiedToday)
        assertEquals(setOf(today.minusDays(1)), snapshot.activeStreakDates)
        assertEquals(mapOf(today.minusDays(1) to 20L), snapshot.dailyDurationsMinutes)
    }

    @Test
    fun `minDailyMinutes threshold excludes shorter sessions from qualifying streak`() {
        val records = listOf(
            recordOn(today.minusDays(2), durationMinutes = 45, id = 1),
            recordOn(today.minusDays(1), durationMinutes = 10, id = 2),
            recordOn(today, durationMinutes = 35, id = 3)
        )
        val snapshot = StreakCalculator.calculate(
            records = records,
            today = today,
            zoneId = zone,
            minDailyMinutes = 30
        )

        assertEquals(1, snapshot.currentStreak)
        assertEquals(1, snapshot.longestStreak)
        assertEquals(2, snapshot.totalStudyDays)
        assertEquals(10L, snapshot.dailyDurationsMinutes[today.minusDays(1)])
        assertEquals(setOf(today), snapshot.activeStreakDates)
    }

    @Test
    fun `exact milestone unlocks and cumulative reward points match specification`() {
        val expectedPointsByDays = listOf(
            3 to 50,
            7 to 200,
            14 to 500,
            21 to 1000,
            30 to 2000
        )

        expectedPointsByDays.forEach { (days, expectedPoints) ->
            val records = (0 until days).map { offset ->
                recordOn(today.minusDays(offset.toLong()), durationMinutes = 30, id = offset)
            }
            val snapshot = StreakCalculator.calculate(records, today = today, zoneId = zone)

            assertEquals("currentStreak for $days days", days, snapshot.currentStreak)
            assertEquals("longestStreak for $days days", days, snapshot.longestStreak)
            assertEquals("points for $days days", expectedPoints, snapshot.totalRewardPoints)

            val unlockedTargets = snapshot.milestones.filter { it.isUnlocked }.map { it.targetDays }
            assertTrue("milestone $days unlocked", days in unlockedTargets)
            assertEquals(0, snapshot.milestones.first { it.targetDays == days }.daysRemaining)
            assertEquals(1f, snapshot.milestones.first { it.targetDays == days }.progress, 0.001f)

            if (days == 30) {
                assertNull(snapshot.nextMilestone)
            } else {
                assertNotNull(snapshot.nextMilestone)
                assertTrue(snapshot.nextMilestone!!.targetDays > days)
            }
        }
    }

    @Test
    fun `activeStreakDates contains only consecutive dates in current streak`() {
        val expectedDates = (0..2).map { today.minusDays(it.toLong()) }.toSet()
        val records = expectedDates.mapIndexed { idx, d -> recordOn(d, durationMinutes = 20, id = idx) } +
            recordOn(today.minusDays(5), durationMinutes = 60, id = 99)

        val snapshot = StreakCalculator.calculate(records, today = today, zoneId = zone)

        assertEquals(3, snapshot.currentStreak)
        assertEquals(expectedDates, snapshot.activeStreakDates)
        assertEquals(4, snapshot.dailyDurationsMinutes.size)
        assertFalse(today.minusDays(5) in snapshot.activeStreakDates)
    }
}
