package com.example.presentmate.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.presentmate.db.AttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class StreakCalculatorTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 6, 15)
    private lateinit var context: Context
    private val userId = "test_user"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("streak_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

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
            userId = userId,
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
        assertEquals(0, snapshot.dailyStudyCoins)
        assertEquals(0, snapshot.milestoneCoins)
        assertFalse(snapshot.isYesterdayFrozen)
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
            AttendanceRecord(id = 1, userId = userId, date = dayStart, timeIn = null, timeOut = dayStart + 3_600_000L),
            AttendanceRecord(id = 2, userId = userId, date = dayStart, timeIn = dayStart + 3_600_000L, timeOut = null),
            AttendanceRecord(id = 3, userId = userId, date = dayStart, timeIn = dayStart + 3_600_000L, timeOut = dayStart + 3_600_000L),
            AttendanceRecord(id = 4, userId = userId, date = dayStart, timeIn = dayStart + 7_200_000L, timeOut = dayStart + 3_600_000L),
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
            assertEquals("milestoneCoins for $days days", expectedPoints, snapshot.milestoneCoins)
            assertEquals("dailyStudyCoins for $days days", days * StreakCalculator.COINS_PER_STUDY_DAY, snapshot.dailyStudyCoins)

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

    @Test
    fun `frozen date bridges current and longest streak without inflating totalStudyDays`() {
        val records = listOf(
            recordOn(today.minusDays(3), durationMinutes = 40, id = 1),
            recordOn(today.minusDays(2), durationMinutes = 35, id = 2),
            recordOn(today, durationMinutes = 50, id = 3)
        )
        val frozenDay = today.minusDays(1)
        val snapshot = StreakCalculator.calculate(
            records = records,
            today = today,
            zoneId = zone,
            frozenDates = setOf(frozenDay)
        )

        assertEquals(3, snapshot.currentStreak)
        assertEquals(3, snapshot.longestStreak)
        assertEquals(3, snapshot.totalStudyDays)
        assertEquals(30, snapshot.dailyStudyCoins)
        assertEquals(50, snapshot.milestoneCoins)
        assertEquals(setOf(frozenDay), snapshot.frozenDates)
        assertTrue(snapshot.isYesterdayFrozen)
        assertFalse(frozenDay in snapshot.dailyDurationsMinutes)
        assertFalse(frozenDay in snapshot.activeStreakDates)
    }

    @Test
    fun `yesterday frozen keeps current streak alive before studying today`() {
        val records = listOf(
            recordOn(today.minusDays(3), durationMinutes = 30, id = 1),
            recordOn(today.minusDays(2), durationMinutes = 30, id = 2)
        )
        val frozenDay = today.minusDays(1)
        val snapshot = StreakCalculator.calculate(
            records = records,
            today = today,
            zoneId = zone,
            frozenDates = setOf(frozenDay)
        )

        assertFalse(snapshot.studiedToday)
        assertTrue(snapshot.isYesterdayFrozen)
        assertEquals(2, snapshot.currentStreak)
        assertEquals(2, snapshot.longestStreak)
        assertEquals(2, snapshot.totalStudyDays)
        assertEquals(20, snapshot.dailyStudyCoins)
    }

    @Test
    fun `applyAutoFreezesIfNeeded consumes freezes only when gap can be saved`() {
        val redeem = StreakPreferences.redeemCode(context, userId, "PM-STREAK-500")
        assertTrue(redeem is RedeemResult.Success)
        assertTrue(StreakPreferences.buyStreakFreeze(context, userId, 500))
        assertEquals(1, StreakPreferences.getStreakFreezes(context, userId))

        // Gap of 2 days (yesterday & day before) cannot be covered by 1 freeze
        val twoDayGapDates = setOf(today.minusDays(3))
        val unchanged = StreakPreferences.applyAutoFreezesIfNeeded(
            context = context,
            userId = userId,
            qualifyingDates = twoDayGapDates,
            today = today
        )
        assertTrue(unchanged.isEmpty())
        assertEquals(1, StreakPreferences.getStreakFreezes(context, userId))

        // Gap of 1 day (yesterday) is auto-frozen and consumes the freeze
        val oneDayGapDates = setOf(today.minusDays(2))
        val applied = StreakPreferences.applyAutoFreezesIfNeeded(
            context = context,
            userId = userId,
            qualifyingDates = oneDayGapDates,
            today = today
        )
        assertEquals(setOf(today.minusDays(1)), applied)
        assertEquals(0, StreakPreferences.getStreakFreezes(context, userId))
    }

    @Test
    fun `buyStreakFreeze enforces balance and max equipped cap`() {
        assertFalse(StreakPreferences.buyStreakFreeze(context, userId, 199))
        assertEquals(0, StreakPreferences.getStreakFreezes(context, userId))
        assertEquals(0, StreakPreferences.getSpentCoins(context, userId))

        assertTrue(StreakPreferences.buyStreakFreeze(context, userId, 500))
        assertTrue(StreakPreferences.buyStreakFreeze(context, userId, 300))
        assertEquals(StreakCalculator.MAX_STREAK_FREEZES, StreakPreferences.getStreakFreezes(context, userId))
        assertEquals(400, StreakPreferences.getSpentCoins(context, userId))

        // Third purchase blocked at max cap (2/2)
        assertFalse(StreakPreferences.buyStreakFreeze(context, userId, 1000))
        assertEquals(StreakCalculator.MAX_STREAK_FREEZES, StreakPreferences.getStreakFreezes(context, userId))
        assertEquals(400, StreakPreferences.getSpentCoins(context, userId))
    }

    @Test
    fun `redeemCode validates normalization, reuse, invalid, and empty codes`() {
        assertEquals(RedeemResult.EmptyCode, StreakPreferences.redeemCode(context, userId, "   "))
        assertEquals(RedeemResult.InvalidCode, StreakPreferences.redeemCode(context, userId, "BAD-CODE"))

        val first = StreakPreferences.redeemCode(context, userId, "  pm-focus-500 ")
        assertEquals(RedeemResult.Success(coinsAdded = 500, code = "PM-FOCUS-500"), first)
        assertEquals(500, StreakPreferences.getRedeemedCoins(context, userId))
        assertEquals(setOf("PM-FOCUS-500"), StreakPreferences.getRedeemedCodes(context, userId))

        val duplicate = StreakPreferences.redeemCode(context, userId, "PM-FOCUS-500")
        assertEquals(RedeemResult.AlreadyRedeemed("PM-FOCUS-500"), duplicate)
        assertEquals(500, StreakPreferences.getRedeemedCoins(context, userId))

        val second = StreakPreferences.redeemCode(context, userId, "pm-boost-500")
        assertEquals(RedeemResult.Success(coinsAdded = 500, code = "PM-BOOST-500"), second)
        assertEquals(1000, StreakPreferences.getRedeemedCoins(context, userId))

        val snapshot = StreakCalculator.calculate(
            records = listOf(recordOn(today, durationMinutes = 30)),
            today = today,
            zoneId = zone
        )
        assertTrue(StreakPreferences.buyStreakFreeze(context, userId, 1010))
        assertEquals(
            810,
            StreakPreferences.computeCoinBalance(context, userId, snapshot)
        )
    }
}
