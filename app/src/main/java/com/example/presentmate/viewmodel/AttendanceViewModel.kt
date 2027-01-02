package com.example.presentmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.presentmate.data.StreakCalculator
import com.example.presentmate.data.StreakPreferences
import com.example.presentmate.data.StreakSnapshot
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.worker.ReminderSnoozeScheduler
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AttendanceViewModel private constructor(
    private val attendanceDao: AttendanceDao,
    private val appContext: Context?,
    @Suppress("UNUSED_PARAMETER") fromHilt: Boolean
) : ViewModel() {

    private data class StreakState(
        val snapshot: StreakSnapshot = StreakCalculator.calculate(emptyList()),
        val coinBalance: Int = 0,
        val streakFreezes: Int = 0
    )

    @Inject
    constructor(
        attendanceDao: AttendanceDao,
        @ApplicationContext context: Context
    ) : this(attendanceDao, context, true)

    constructor(attendanceDao: AttendanceDao) : this(attendanceDao, null, false)

    private fun resolveUserId(): String {
        return try {
            FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
        } catch (_: Exception) {
            "test_user"
        }
    }

    private val authUidFlow: Flow<String> = callbackFlow {
        val auth = try {
            FirebaseAuth.getInstance()
        } catch (_: Exception) {
            trySend("test_user")
            close()
            return@callbackFlow
        }
        trySend(auth.currentUser?.uid ?: "unassigned")
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.uid ?: "unassigned")
        }
        auth.addAuthStateListener(listener)
        awaitClose {
            auth.removeAuthStateListener(listener)
        }
    }.distinctUntilChanged()

    val ongoingSession: StateFlow<AttendanceRecord?> = authUidFlow
        .flatMapLatest { uid -> attendanceDao.getOngoingSessionFlow(uid) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val allRecords: StateFlow<List<AttendanceRecord>> = authUidFlow
        .flatMapLatest { uid -> attendanceDao.getAllRecords(uid) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val streakState: StateFlow<StreakState> = combine(
        authUidFlow,
        allRecords,
        StreakPreferences.revision
    ) { uid, records, _ ->
        val today = LocalDate.now()
        val baseSnapshot = StreakCalculator.calculate(records, today = today)
        val context = appContext
        if (context != null) {
            val qualifyingDates = baseSnapshot.dailyDurationsMinutes
                .filterValues { it >= 1L }
                .keys
            val frozenDates = StreakPreferences.applyAutoFreezesIfNeeded(
                context = context,
                userId = uid,
                qualifyingDates = qualifyingDates,
                today = today
            )
            val snapshot = if (frozenDates.isNotEmpty()) {
                StreakCalculator.calculate(records, today = today, frozenDates = frozenDates)
            } else {
                baseSnapshot
            }
            StreakState(
                snapshot = snapshot,
                coinBalance = StreakPreferences.computeCoinBalance(context, uid, snapshot),
                streakFreezes = StreakPreferences.getStreakFreezes(context, uid)
            )
        } else {
            StreakState(
                snapshot = baseSnapshot,
                coinBalance = baseSnapshot.dailyStudyCoins + baseSnapshot.milestoneCoins,
                streakFreezes = 0
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StreakState())

    val streakSnapshot: StateFlow<StreakSnapshot> = streakState
        .map { it.snapshot }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            StreakCalculator.calculate(emptyList())
        )

    val coinBalance: StateFlow<Int> = streakState
        .map { it.coinBalance }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val streakFreezes: StateFlow<Int> = streakState
        .map { it.streakFreezes }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun startSession(timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            attendanceDao.insertRecord(
                AttendanceRecord(
                    userId = resolveUserId(),
                    date = timestamp,
                    timeIn = timestamp,
                    timeOut = null
                )
            )
            appContext?.let { ReminderSnoozeScheduler.cancel(it) }
        }
    }

    fun endSession(timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            ongoingSession.value?.let {
                attendanceDao.updateRecord(it.copy(timeOut = timestamp))
            }
        }
    }

    /** Fix #4 — retroactively correct the start time of the current ongoing session. */
    fun updateSessionTimeIn(newTimeInMs: Long) {
        viewModelScope.launch {
            ongoingSession.value?.let {
                attendanceDao.updateRecord(it.copy(timeIn = newTimeInMs))
            }
        }
    }
}