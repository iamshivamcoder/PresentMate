package com.example.presentmate.worker

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.example.presentmate.ai.AIPlatform
import com.example.presentmate.ai.AIPreferences
import com.example.presentmate.ai.AIServiceFactory
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.util.MainDispatcherRule
import com.example.presentmate.viewmodel.StairActivityUiState
import com.example.presentmate.viewmodel.StairActivityViewModel
import com.google.firebase.auth.FirebaseAuth
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActivityAndStepTrackingTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private lateinit var database: PresentMateDatabase
    private lateinit var attendanceDao: AttendanceDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        context.getSharedPreferences(STEP_SYNC_SETTINGS, Context.MODE_PRIVATE).edit().clear().commit()

        database = mockk(relaxed = true)
        attendanceDao = mockk(relaxed = true)
        every { database.attendanceDao() } returns attendanceDao

        mockkObject(PresentMateDatabase.Companion)
        every { PresentMateDatabase.getDatabase(any()) } returns database

        mockkStatic(FirebaseAuth::class)
        val mockAuth = mockk<FirebaseAuth>(relaxed = true) {
            every { currentUser } returns mockk(relaxed = true) {
                every { uid } returns TEST_UID
            }
        }
        every { FirebaseAuth.getInstance() } returns mockAuth

        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        StepWindowScheduler.cancel(context)
        unmockkAll()
    }

    private fun mockStepReceiverCollaborators() {
        mockkObject(StepActivityNotificationUtils)
        every { StepActivityNotificationUtils.dismissGoingOut(any()) } just runs
        every { StepActivityNotificationUtils.dismissGoingHome(any()) } just runs
        every { StepActivityNotificationUtils.dismissAll(any()) } just runs

        mockkObject(ReminderSnoozeScheduler)
        every { ReminderSnoozeScheduler.cancel(any()) } just runs
    }

    private fun awaitStairStateLoaded(viewModel: StairActivityViewModel): StairActivityUiState {
        val deadline = System.currentTimeMillis() + 5_000L
        while (viewModel.uiState.value.isLoading && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        return viewModel.uiState.value
    }

    @Test
    fun stepSyncWorker_monitorEnabledAndDailyStepGoalPersistenceAndClamping() {
        assertTrue(StepSyncWorker.isMonitorEnabled(context))
        StepSyncWorker.setMonitorEnabled(context, false)
        assertFalse(StepSyncWorker.isMonitorEnabled(context))
        StepSyncWorker.setMonitorEnabled(context, true)
        assertTrue(StepSyncWorker.isMonitorEnabled(context))

        assertEquals(StepSyncWorker.DEFAULT_DAILY_STEP_GOAL, StepSyncWorker.getDailyStepGoal(context))

        StepSyncWorker.setDailyStepGoal(context, 100)
        assertEquals(500, StepSyncWorker.getDailyStepGoal(context))

        StepSyncWorker.setDailyStepGoal(context, 250_000)
        assertEquals(100_000, StepSyncWorker.getDailyStepGoal(context))

        StepSyncWorker.setDailyStepGoal(context, 8_500)
        assertEquals(8_500, StepSyncWorker.getDailyStepGoal(context))

        // Direct out-of-range preference values should also clamp on read
        context.getSharedPreferences(STEP_SYNC_SETTINGS, Context.MODE_PRIVATE)
            .edit().putInt(StepSyncWorker.PREF_DAILY_STEP_GOAL_KEY, 50).commit()
        assertEquals(500, StepSyncWorker.getDailyStepGoal(context))

        context.getSharedPreferences(STEP_SYNC_SETTINGS, Context.MODE_PRIVATE)
            .edit().putInt(StepSyncWorker.PREF_DAILY_STEP_GOAL_KEY, 500_000).commit()
        assertEquals(100_000, StepSyncWorker.getDailyStepGoal(context))
    }

    @Test
    fun stepSyncWorker_syncIntervalPersistenceAndMinimumClamping() {
        assertEquals(StepSyncWorker.DEFAULT_INTERVAL_MINUTES, StepSyncWorker.getSyncInterval(context))

        StepSyncWorker.setSyncInterval(context, 5)
        assertEquals(15, StepSyncWorker.getSyncInterval(context))

        StepSyncWorker.setSyncInterval(context, 45)
        assertEquals(45, StepSyncWorker.getSyncInterval(context))

        // Direct below-minimum preference values should also clamp on read
        context.getSharedPreferences(STEP_SYNC_SETTINGS, Context.MODE_PRIVATE)
            .edit().putInt(StepSyncWorker.PREF_INTERVAL_KEY, 3).commit()
        assertEquals(15, StepSyncWorker.getSyncInterval(context))
    }

    @Test
    fun stepWindowScheduler_ensureScheduled_skipsWhenMonitorDisabled() {
        StepSyncWorker.setMonitorEnabled(context, false)

        StepWindowScheduler.ensureScheduled(context)

        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        WINDOW_ALARMS.forEach { (rc, action) ->
            assertNull(
                PendingIntent.getBroadcast(
                    context,
                    rc,
                    Intent(context, StepWindowAlarmReceiver::class.java).apply { this.action = action },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
    }

    @Test
    fun stepWindowScheduler_cancel_cancelsAllFourWindowAlarmsSafely() {
        StepSyncWorker.setMonitorEnabled(context, true)
        StepWindowScheduler.ensureScheduled(context)
        assertEquals(4, shadowOf(alarmManager).scheduledAlarms.size)

        StepWindowScheduler.cancel(context)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        WINDOW_ALARMS.forEach { (rc, action) ->
            assertNull(
                PendingIntent.getBroadcast(
                    context,
                    rc,
                    Intent(context, StepWindowAlarmReceiver::class.java).apply { this.action = action },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        // Second cancel must be a safe no-op
        StepWindowScheduler.cancel(context)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun stepActivityReceiver_yesStart_createsRecordAtLocalMidnightCancelsSnoozeAndDismisses() {
        mockStepReceiverCollaborators()
        every { attendanceDao.getOngoingSession(TEST_UID) } returns null

        val recordSlot = slot<AttendanceRecord>()
        val latch = CountDownLatch(1)
        coEvery { attendanceDao.insertRecord(capture(recordSlot)) } answers { latch.countDown() }

        StepActivityReceiver().onReceive(
            context,
            Intent(StepActivityNotificationUtils.ACTION_STEP_YES_START)
        )
        assertTrue("Expected session insert", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { StepActivityNotificationUtils.dismissGoingOut(any()) }
        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }

        val inserted = recordSlot.captured
        assertEquals(TEST_UID, inserted.userId)
        assertNotNull(inserted.timeIn)
        assertNull(inserted.timeOut)
        val expectedMidnight = Calendar.getInstance().apply {
            timeInMillis = inserted.timeIn!!
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expectedMidnight, inserted.date)
    }

    @Test
    fun stepActivityReceiver_yesStart_skipsDuplicateWhenSessionOngoing() {
        mockStepReceiverCollaborators()
        val ongoing = AttendanceRecord(id = 7, userId = TEST_UID, date = 1_000L, timeIn = 2_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val latch = CountDownLatch(1)
        every { Log.d("StepActivityReceiver", "Session already in progress") } answers {
            latch.countDown()
            0
        }

        StepActivityReceiver().onReceive(
            context,
            Intent(StepActivityNotificationUtils.ACTION_STEP_YES_START)
        )
        assertTrue("Expected duplicate skip branch", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { StepActivityNotificationUtils.dismissGoingOut(any()) }
        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        coVerify(exactly = 0) { attendanceDao.insertRecord(any()) }
    }

    @Test
    fun stepActivityReceiver_yesEnd_updatesOngoingSessionTimeOutClampedAndDismisses() {
        mockStepReceiverCollaborators()
        val futureTimeIn = System.currentTimeMillis() + 60_000L
        val ongoing = AttendanceRecord(id = 9, userId = TEST_UID, date = 1_000L, timeIn = futureTimeIn, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val updatedSlot = slot<AttendanceRecord>()
        val latch = CountDownLatch(1)
        coEvery { attendanceDao.updateRecord(capture(updatedSlot)) } answers { latch.countDown() }

        StepActivityReceiver().onReceive(
            context,
            Intent(StepActivityNotificationUtils.ACTION_STEP_YES_END)
        )
        assertTrue("Expected session update", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { StepActivityNotificationUtils.dismissGoingHome(any()) }
        assertEquals(9, updatedSlot.captured.id)
        assertNotNull(updatedSlot.captured.timeOut)
        assertTrue("timeOut must be clamped >= timeIn", updatedSlot.captured.timeOut!! >= futureTimeIn)
    }

    @Test
    fun stepActivityReceiver_yesEnd_noOpsWhenIdle() {
        mockStepReceiverCollaborators()
        val latch = CountDownLatch(1)
        every { attendanceDao.getOngoingSession(TEST_UID) } answers {
            latch.countDown()
            null
        }

        StepActivityReceiver().onReceive(
            context,
            Intent(StepActivityNotificationUtils.ACTION_STEP_YES_END)
        )
        assertTrue("Expected getOngoingSession call", latch.await(5, TimeUnit.SECONDS))
        Thread.sleep(150L)

        verify(exactly = 1) { StepActivityNotificationUtils.dismissGoingHome(any()) }
        coVerify(exactly = 0) { attendanceDao.updateRecord(any()) }
    }

    @Test
    fun stepActivityReceiver_notNow_dismissesAllNotificationsWithoutDbWrites() {
        mockStepReceiverCollaborators()

        StepActivityReceiver().onReceive(
            context,
            Intent(StepActivityNotificationUtils.ACTION_STEP_NOT_NOW)
        )

        verify(exactly = 1) { StepActivityNotificationUtils.dismissAll(any()) }
        verify(exactly = 0) { PresentMateDatabase.getDatabase(any()) }
        coVerify(exactly = 0) { attendanceDao.insertRecord(any()) }
        coVerify(exactly = 0) { attendanceDao.updateRecord(any()) }
    }

    @Test
    fun stairActivityViewModel_analyzeWithoutAiKeyAndConfirmClockInWritesMidnightDate() {
        mockkObject(AIPreferences)
        every { AIPreferences.getPlatform(any()) } returns AIPlatform.GEMINI
        every { AIPreferences.getApiKey(any()) } returns ""
        every { AIPreferences.getTemperature(any()) } returns 0.7f
        every { AIPreferences.getMaxTokens(any()) } returns 1024

        mockkObject(AIServiceFactory)
        every { AIServiceFactory.create(any(), any(), any(), any()) } returns null

        val viewModel = StairActivityViewModel(context, attendanceDao)

        // Idle -> isClockIn = true
        every { attendanceDao.getOngoingSession(TEST_UID) } returns null
        viewModel.analyzeActivity()
        val idleState = awaitStairStateLoaded(viewModel)
        assertFalse(idleState.isLoading)
        assertTrue(idleState.isClockIn)
        assertEquals(50, idleState.confidence)

        // Ongoing session -> isClockIn = false
        val ongoing = AttendanceRecord(id = 21, userId = TEST_UID, date = 1_000L, timeIn = 2_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing
        viewModel.analyzeActivity()
        val activeState = awaitStairStateLoaded(viewModel)
        assertFalse(activeState.isLoading)
        assertFalse(activeState.isClockIn)
        assertEquals(50, activeState.confidence)

        // confirmAction(isClockIn = true) writes local midnight for date
        val recordSlot = slot<AttendanceRecord>()
        coEvery { attendanceDao.insertRecord(capture(recordSlot)) } just runs
        val confirmLatch = CountDownLatch(1)
        viewModel.confirmAction(isClockIn = true, timeStr = "09:30") {
            confirmLatch.countDown()
        }
        assertTrue("Expected confirmAction callback", confirmLatch.await(5, TimeUnit.SECONDS))

        val zoneId = ZoneId.systemDefault()
        val expectedMidnight = LocalDate.now(zoneId).atStartOfDay(zoneId).toInstant().toEpochMilli()
        assertEquals(TEST_UID, recordSlot.captured.userId)
        assertEquals(expectedMidnight, recordSlot.captured.date)
        assertNull(recordSlot.captured.timeOut)
        assertNotNull(recordSlot.captured.timeIn)
    }

    companion object {
        private const val TEST_UID = "test_user"
        private const val STEP_SYNC_SETTINGS = "step_sync_settings"
        private val WINDOW_ALARMS = listOf(
            7001 to StepWindowScheduler.ACTION_START_MORNING,
            7002 to StepWindowScheduler.ACTION_STOP_MORNING,
            7003 to StepWindowScheduler.ACTION_START_EVENING,
            7004 to StepWindowScheduler.ACTION_STOP_EVENING
        )
    }
}
