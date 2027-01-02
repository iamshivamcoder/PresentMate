package com.example.presentmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.presentmate.data.RedeemResult
import com.example.presentmate.data.StreakCalculator
import com.example.presentmate.data.StreakPreferences
import com.example.presentmate.data.StreakSnapshot
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.components.GraphDataPoint
import com.example.presentmate.ui.components.GraphStats
import com.example.presentmate.ui.components.GraphViewType
import com.example.presentmate.ui.components.calculateGraphData
import com.example.presentmate.ui.screens.DailySummary
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

@androidx.compose.runtime.Stable
data class OverviewUiState(
    val dailySummaries: List<DailySummary> = emptyList(),
    val summariesByMonth: Map<YearMonth, List<DailySummary>> = emptyMap(),
    val graphData: List<GraphDataPoint> = emptyList(),
    val timeOfDayHours: List<Float> = listOf(0f, 0f, 0f, 0f),
    val stats: GraphStats = GraphStats(0f, 0f, "-", 0f),
    val selectedGraphViewType: GraphViewType = GraphViewType.WEEKLY,
    val currentDisplayDate: LocalDate = LocalDate.now(),
    val streakSnapshot: StreakSnapshot = StreakCalculator.calculate(emptyList()),
    val coinBalance: Int = 0,
    val streakFreezes: Int = 0,
    val redeemedCoins: Int = 0,
    val spentCoins: Int = 0,
    val redeemedCodes: Set<String> = emptySet()
)

private data class BaseRecordsState(
    val records: List<AttendanceRecord>,
    val dailySummaries: List<DailySummary>,
    val summariesByMonth: Map<YearMonth, List<DailySummary>>,
    val streakSnapshot: StreakSnapshot,
    val coinBalance: Int,
    val streakFreezes: Int,
    val redeemedCoins: Int,
    val spentCoins: Int,
    val redeemedCodes: Set<String>
)

internal fun computeGraphStats(graphData: List<GraphDataPoint>): GraphStats {
    val totalHours = graphData.sumOf { it.value.toDouble() }.toFloat()
    val elapsedPoints = graphData.filter { !it.isFuture }
    val divisor = elapsedPoints.size
    val averageHours = if (divisor > 0 && totalHours > 0f) totalHours / divisor else 0f
    val bestDay = graphData.filter { it.value > 0f }.maxByOrNull { it.value }?.label ?: "-"
    return GraphStats(
        totalHours = totalHours,
        averageHours = averageHours,
        bestDay = bestDay,
        goalProgress = totalHours
    )
}

internal fun calculateTimeOfDayDistribution(
    dailySummaries: List<DailySummary>,
    summariesByMonth: Map<YearMonth, List<DailySummary>>,
    viewType: GraphViewType,
    displayDate: LocalDate,
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault()
): List<Float> {
    val scopedSummaries = when (viewType) {
        GraphViewType.WEEKLY -> {
            val weekFields = WeekFields.of(locale)
            val startOfWeek = displayDate.with(weekFields.dayOfWeek(), 1L)
            val endOfWeek = startOfWeek.plusDays(6)
            dailySummaries.filter { !it.date.isBefore(startOfWeek) && !it.date.isAfter(endOfWeek) }
        }
        GraphViewType.MONTHLY -> {
            summariesByMonth[YearMonth.from(displayDate)].orEmpty()
        }
        GraphViewType.YEARLY -> {
            dailySummaries.filter { it.date.year == displayDate.year }
        }
    }

    var morning = 0f
    var afternoon = 0f
    var evening = 0f
    var night = 0f

    scopedSummaries.forEach { summary ->
        summary.records.forEach { record ->
            val timeIn = record.timeIn ?: return@forEach
            val timeOut = record.timeOut ?: return@forEach
            if (timeOut <= timeIn) return@forEach

            var cursor = Instant.ofEpochMilli(timeIn).atZone(zoneId)
            val end = Instant.ofEpochMilli(timeOut).atZone(zoneId)
            while (cursor.isBefore(end)) {
                val nextHour = cursor.truncatedTo(ChronoUnit.HOURS).plusHours(1)
                val segmentEnd = if (nextHour.isBefore(end)) nextHour else end
                if (!segmentEnd.isAfter(cursor)) break
                val hours = Duration.between(cursor, segmentEnd).toMillis() / 3_600_000f
                when (cursor.hour) {
                    in 5..11 -> morning += hours
                    in 12..16 -> afternoon += hours
                    in 17..20 -> evening += hours
                    else -> night += hours
                }
                cursor = segmentEnd
            }
        }
    }

    return listOf(morning, afternoon, evening, night)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class OverviewViewModel private constructor(
    private val attendanceDao: AttendanceDao,
    private val appContext: Context?,
    private val backgroundDispatcher: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") fromHilt: Boolean
) : ViewModel() {

    @Inject
    constructor(
        attendanceDao: AttendanceDao,
        @ApplicationContext context: Context,
        backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default
    ) : this(attendanceDao, context, backgroundDispatcher, true)

    constructor(
        attendanceDao: AttendanceDao,
        backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default
    ) : this(attendanceDao, null, backgroundDispatcher, false)

    private val _selectedGraphViewType = MutableStateFlow(GraphViewType.WEEKLY)
    private val _currentDisplayDate = MutableStateFlow(LocalDate.now())

    private val _uiState = MutableStateFlow(OverviewUiState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    init {
        val recordsWithUidFlow = authUidFlow().flatMapLatest { uid ->
            attendanceDao.getAllRecords(uid).map { records -> uid to records }
        }

        // Compute summaries, month groups, and streak/coin state only when DB records or prefs revision change.
        val baseRecordsFlow = combine(
            recordsWithUidFlow,
            StreakPreferences.revision
        ) { (uid, records), _ ->
            val zone = ZoneId.systemDefault()
            val dailySummaries = records
                .filter { it.timeIn != null && it.timeOut != null && it.timeOut > it.timeIn }
                .groupBy { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() }
                .map { (date, recordsOnDate) ->
                    val totalDuration = recordsOnDate.sumOf { record ->
                        val timeIn = record.timeIn
                        val timeOut = record.timeOut
                        if (timeIn != null && timeOut != null && timeOut > timeIn) {
                            timeOut - timeIn
                        } else 0L
                    }
                    DailySummary(date, totalDuration, recordsOnDate)
                }
                .sortedByDescending { it.date }

            val summariesByMonth = dailySummaries
                .groupBy { YearMonth.from(it.date) }
                .toSortedMap(compareByDescending { it })

            val today = LocalDate.now()
            val baseSnapshot = StreakCalculator.calculate(records, today = today)
            val context = appContext
            val streakSnapshot: StreakSnapshot
            val coinBalance: Int
            val streakFreezes: Int
            val redeemedCoins: Int
            val spentCoins: Int
            val redeemedCodes: Set<String>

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
                streakSnapshot = if (frozenDates.isNotEmpty()) {
                    StreakCalculator.calculate(records, today = today, frozenDates = frozenDates)
                } else {
                    baseSnapshot
                }
                coinBalance = StreakPreferences.computeCoinBalance(context, uid, streakSnapshot)
                streakFreezes = StreakPreferences.getStreakFreezes(context, uid)
                redeemedCoins = StreakPreferences.getRedeemedCoins(context, uid)
                spentCoins = StreakPreferences.getSpentCoins(context, uid)
                redeemedCodes = StreakPreferences.getRedeemedCodes(context, uid)
            } else {
                streakSnapshot = baseSnapshot
                coinBalance = baseSnapshot.dailyStudyCoins + baseSnapshot.milestoneCoins
                streakFreezes = 0
                redeemedCoins = 0
                spentCoins = 0
                redeemedCodes = emptySet()
            }

            BaseRecordsState(
                records = records,
                dailySummaries = dailySummaries,
                summariesByMonth = summariesByMonth,
                streakSnapshot = streakSnapshot,
                coinBalance = coinBalance,
                streakFreezes = streakFreezes,
                redeemedCoins = redeemedCoins,
                spentCoins = spentCoins,
                redeemedCodes = redeemedCodes
            )
        }.flowOn(backgroundDispatcher)

        viewModelScope.launch {
            combine(
                baseRecordsFlow,
                _selectedGraphViewType,
                _currentDisplayDate
            ) { base, viewType, displayDate ->
                val graphData = calculateGraphData(base.records, viewType, displayDate)
                val stats = computeGraphStats(graphData)
                val timeOfDayHours = calculateTimeOfDayDistribution(
                    dailySummaries = base.dailySummaries,
                    summariesByMonth = base.summariesByMonth,
                    viewType = viewType,
                    displayDate = displayDate
                )

                OverviewUiState(
                    dailySummaries = base.dailySummaries,
                    summariesByMonth = base.summariesByMonth,
                    graphData = graphData,
                    timeOfDayHours = timeOfDayHours,
                    stats = stats,
                    selectedGraphViewType = viewType,
                    currentDisplayDate = displayDate,
                    streakSnapshot = base.streakSnapshot,
                    coinBalance = base.coinBalance,
                    streakFreezes = base.streakFreezes,
                    redeemedCoins = base.redeemedCoins,
                    spentCoins = base.spentCoins,
                    redeemedCodes = base.redeemedCodes
                )
            }
                .flowOn(backgroundDispatcher)
                .collect { newState ->
                    _uiState.value = newState
                }
        }
    }

    private fun resolveUserId(): String {
        return try {
            FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
        } catch (_: Exception) {
            "test_user"
        }
    }

    private fun authUidFlow(): Flow<String> = callbackFlow {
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

    fun onDateChange(newDate: LocalDate) {
        _currentDisplayDate.value = newDate
    }

    fun onViewTypeChange(newViewType: GraphViewType) {
        _selectedGraphViewType.value = newViewType
    }

    fun buyStreakFreeze(): Boolean {
        val context = appContext ?: return false
        return StreakPreferences.buyStreakFreeze(
            context = context,
            userId = resolveUserId(),
            currentBalance = _uiState.value.coinBalance
        )
    }

    fun redeemCode(code: String): RedeemResult {
        val context = appContext ?: return RedeemResult.InvalidCode
        return StreakPreferences.redeemCode(
            context = context,
            userId = resolveUserId(),
            rawCode = code
        )
    }
}
