package com.example.presentmate.worker

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.presentmate.R
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionReminderReceiverAndSchedulerTest {

    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private lateinit var database: PresentMateDatabase
    private lateinit var attendanceDao: AttendanceDao
    private lateinit var receiver: SessionReminderReceiver

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        receiver = SessionReminderReceiver()

        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(LEAVE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()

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
        // Clean up any real alarms created by scheduler tests
        SessionReminderScheduler.cancel(context)
        ReminderSnoozeScheduler.cancel(context)
        unmockkAll()
    }

    private fun mockSchedulersAndNotifications() {
        mockkObject(SessionReminderScheduler)
        every { SessionReminderScheduler.scheduleNext(any()) } just runs

        mockkObject(ReminderSnoozeScheduler)
        every { ReminderSnoozeScheduler.cancel(any()) } just runs

        mockkObject(SessionReminderNotificationUtils)
        every { SessionReminderNotificationUtils.showSessionReminderNotification(any()) } just runs
    }

    @Test
    fun actionAlarm_whenDisabled_suppressesNotificationAndCancelsSnooze() {
        mockSchedulersAndNotifications()
        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REMINDER_ENABLED, false).commit()

        val latch = CountDownLatch(1)
        every { ReminderSnoozeScheduler.cancel(any()) } answers { latch.countDown() }

        receiver.onReceive(context, Intent(SessionReminderScheduler.ACTION_ALARM))
        assertTrue("Expected snooze cancel when reminder disabled", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        verify(exactly = 0) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
        verify(exactly = 0) { SessionReminderScheduler.scheduleNext(any()) }
    }

    @Test
    fun actionAlarm_onLeaveDay_suppressesNotificationCancelsSnoozeAndReschedulesNext() {
        mockSchedulersAndNotifications()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        context.getSharedPreferences(LEAVE_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(today, true).commit()

        val latch = CountDownLatch(1)
        every { ReminderSnoozeScheduler.cancel(any()) } answers { latch.countDown() }

        receiver.onReceive(context, Intent(SessionReminderScheduler.ACTION_ALARM))
        assertTrue("Expected snooze cancel on leave day", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { SessionReminderScheduler.scheduleNext(any()) }
        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        verify(exactly = 0) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
    }

    @Test
    fun actionAlarm_whenSessionOngoing_suppressesNotificationCancelsSnoozeAndReschedulesNext() {
        mockSchedulersAndNotifications()
        val ongoing = AttendanceRecord(id = 11, userId = TEST_UID, date = 1_000L, timeIn = 2_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val latch = CountDownLatch(1)
        every { ReminderSnoozeScheduler.cancel(any()) } answers { latch.countDown() }

        receiver.onReceive(context, Intent(SessionReminderScheduler.ACTION_ALARM))
        assertTrue("Expected snooze cancel when session ongoing", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { SessionReminderScheduler.scheduleNext(any()) }
        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        verify(exactly = 0) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
    }

    @Test
    fun actionAlarm_whenEnabledNotOnLeaveAndIdle_showsNotificationAndReschedulesNext() {
        mockSchedulersAndNotifications()
        every { attendanceDao.getOngoingSession(TEST_UID) } returns null

        val latch = CountDownLatch(1)
        every { SessionReminderNotificationUtils.showSessionReminderNotification(any()) } answers {
            latch.countDown()
        }

        receiver.onReceive(context, Intent(SessionReminderScheduler.ACTION_ALARM))
        assertTrue("Expected reminder notification", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { SessionReminderScheduler.scheduleNext(any()) }
        verify(exactly = 1) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
        verify(exactly = 0) { ReminderSnoozeScheduler.cancel(any()) }
    }

    @Test
    fun actionSnooze_whenSessionOngoing_suppressesNotificationAndDoesNotRescheduleDaily() {
        mockSchedulersAndNotifications()
        val ongoing = AttendanceRecord(id = 12, userId = TEST_UID, date = 1_000L, timeIn = 2_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val latch = CountDownLatch(1)
        every { ReminderSnoozeScheduler.cancel(any()) } answers { latch.countDown() }

        receiver.onReceive(context, Intent(ReminderSnoozeScheduler.ACTION_SNOOZE))
        assertTrue("Expected snooze cancel when session ongoing", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        verify(exactly = 0) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
        verify(exactly = 0) { SessionReminderScheduler.scheduleNext(any()) }
    }

    @Test
    fun actionSnooze_whenIdle_showsNotificationAndDoesNotRescheduleDaily() {
        mockSchedulersAndNotifications()
        every { attendanceDao.getOngoingSession(TEST_UID) } returns null

        val latch = CountDownLatch(1)
        every { SessionReminderNotificationUtils.showSessionReminderNotification(any()) } answers {
            latch.countDown()
        }

        receiver.onReceive(context, Intent(ReminderSnoozeScheduler.ACTION_SNOOZE))
        assertTrue("Expected snooze notification", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { SessionReminderNotificationUtils.showSessionReminderNotification(any()) }
        verify(exactly = 0) { SessionReminderScheduler.scheduleNext(any()) }
    }

    @Test
    fun actionYess_whenIdle_startsSessionAtLocalMidnightCancelsSnoozeAndNotification() {
        mockSchedulersAndNotifications()
        every { attendanceDao.getOngoingSession(TEST_UID) } returns null

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        SessionReminderNotificationUtils.createNotificationChannel(context)
        nm.notify(
            SessionReminderNotificationUtils.NOTIFICATION_ID,
            NotificationCompat.Builder(context, SessionReminderNotificationUtils.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_session)
                .setContentTitle("Reminder")
                .build()
        )
        assertEquals(1, shadowOf(nm).allNotifications.size)

        val recordSlot = slot<AttendanceRecord>()
        val latch = CountDownLatch(1)
        coEvery { attendanceDao.insertRecord(capture(recordSlot)) } answers {
            latch.countDown()
        }

        receiver.onReceive(context, Intent(SessionReminderNotificationUtils.ACTION_YESS))
        assertTrue("Expected session insert", latch.await(5, TimeUnit.SECONDS))

        assertEquals(0, shadowOf(nm).allNotifications.size)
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
    fun actionYess_whenSessionOngoing_doesNotInsertDuplicateSession() {
        mockSchedulersAndNotifications()
        val ongoing = AttendanceRecord(id = 13, userId = TEST_UID, date = 1_000L, timeIn = 2_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val latch = CountDownLatch(1)
        every { Log.d("SessionReminder", "Session already in progress, skipping") } answers {
            latch.countDown()
            0
        }

        receiver.onReceive(context, Intent(SessionReminderNotificationUtils.ACTION_YESS))
        assertTrue("Expected duplicate skip branch to complete", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { ReminderSnoozeScheduler.cancel(any()) }
        coVerify(exactly = 0) { attendanceDao.insertRecord(any()) }
    }

    @Test
    fun isReminderEnabled_defaultsTrueAndRespectsFalse() {
        assertTrue(SessionReminderScheduler.isReminderEnabled(context))

        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REMINDER_ENABLED, false).commit()
        assertFalse(SessionReminderScheduler.isReminderEnabled(context))

        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REMINDER_ENABLED, true).commit()
        assertTrue(SessionReminderScheduler.isReminderEnabled(context))
    }

    @Test
    fun ensureScheduledAndSnoozeCancel_skipWhenDisabledAndClearPendingIntentOnCancel() {
        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REMINDER_ENABLED, false).commit()

        SessionReminderScheduler.ensureScheduled(context)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        assertNull(
            PendingIntent.getBroadcast(
                context,
                4001,
                Intent(context, SessionReminderReceiver::class.java).apply {
                    action = SessionReminderScheduler.ACTION_ALARM
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
        )

        context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REMINDER_ENABLED, true).commit()
        SessionReminderScheduler.ensureScheduled(context)
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)
        // Idempotent second call
        SessionReminderScheduler.ensureScheduled(context)
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)

        ReminderSnoozeScheduler.scheduleSnooze(context, 15)
        assertEquals(2, shadowOf(alarmManager).scheduledAlarms.size)
        assertNotNull(
            PendingIntent.getBroadcast(
                context,
                4010,
                Intent(context, SessionReminderReceiver::class.java).apply {
                    action = ReminderSnoozeScheduler.ACTION_SNOOZE
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
        )

        ReminderSnoozeScheduler.cancel(context)
        assertNull(
            PendingIntent.getBroadcast(
                context,
                4010,
                Intent(context, SessionReminderReceiver::class.java).apply {
                    action = ReminderSnoozeScheduler.ACTION_SNOOZE
                },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
        )
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)

        SessionReminderScheduler.cancel(context)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    companion object {
        private const val TEST_UID = "test_user"
        private const val REMINDER_PREFS = "session_reminder_prefs"
        private const val LEAVE_PREFS = "session_reminder_leave"
        private const val KEY_REMINDER_ENABLED = "reminder_enabled"
    }
}
