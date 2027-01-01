package com.example.presentmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.presentmate.data.StreakCalculator
import com.example.presentmate.data.StreakSnapshot
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.ui.components.GraphDataPoint
import com.example.presentmate.ui.components.GraphStats
import com.example.presentmate.ui.components.GraphViewType
import com.example.presentmate.ui.components.calculateGraphData
import com.example.presentmate.ui.screens.DailySummary
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@androidx.compose.runtime.Stable
data class OverviewUiState(
    val dailySummaries: List<DailySummary> = emptyList(),
    val graphData: List<GraphDataPoint> = emptyList(),
    val stats: GraphStats = GraphStats(0f, 0f, "-", 0f),
    val selectedGraphViewType: GraphViewType = GraphViewType.WEEKLY,
    val currentDisplayDate: LocalDate = LocalDate.now(),
    val streakSnapshot: StreakSnapshot = StreakCalculator.calculate(emptyList())
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class OverviewViewModel @Inject constructor(
    private val attendanceDao: AttendanceDao,
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val _selectedGraphViewType = MutableStateFlow(GraphViewType.WEEKLY)
    private val _currentDisplayDate = MutableStateFlow(LocalDate.now())

    private val _uiState = MutableStateFlow(OverviewUiState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    init {
        val recordsFlow = authUidFlow().flatMapLatest { uid ->
            attendanceDao.getAllRecords(uid)
        }

        viewModelScope.launch {
            combine(
                recordsFlow,
                _selectedGraphViewType,
                _currentDisplayDate
            ) { records, viewType, displayDate ->
                val dailySummaries = records
                    .filter { it.timeIn != null && it.timeOut != null && it.timeOut > it.timeIn }
                    .groupBy { Instant.ofEpochMilli(it.date).atZone(ZoneId.systemDefault()).toLocalDate() }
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

                val graphData = calculateGraphData(records, viewType, displayDate)
                val totalHours = graphData.sumOf { it.value.toDouble() }.toFloat()
                val averageHours = if (graphData.isNotEmpty()) totalHours / graphData.size else 0f
                val bestDay = graphData.filter { it.value > 0f }.maxByOrNull { it.value }?.label ?: "-"
                val goalProgress = totalHours
                val stats = GraphStats(totalHours, averageHours, bestDay, goalProgress)
                val streakSnapshot = StreakCalculator.calculate(records)

                OverviewUiState(
                    dailySummaries = dailySummaries,
                    graphData = graphData,
                    stats = stats,
                    selectedGraphViewType = viewType,
                    currentDisplayDate = displayDate,
                    streakSnapshot = streakSnapshot
                )
            }
                .flowOn(backgroundDispatcher)
                .collect { newState ->
                    _uiState.value = newState
                }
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
        _uiState.update { it.copy(currentDisplayDate = newDate) }
    }

    fun onViewTypeChange(newViewType: GraphViewType) {
        _selectedGraphViewType.value = newViewType
        _uiState.update { it.copy(selectedGraphViewType = newViewType) }
    }
}
