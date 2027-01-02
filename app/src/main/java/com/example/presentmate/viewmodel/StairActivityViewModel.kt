package com.example.presentmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.presentmate.ai.AIPreferences
import com.example.presentmate.ai.AIResponse
import com.example.presentmate.ai.AIServiceFactory
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class StairActivityUiState(
    val isLoading: Boolean = false,
    val isClockIn: Boolean = true,
    val suggestedTime: String = "",
    val reason: String = "",
    val confidence: Int = 100,
    val weekdaySchedule: String = "",
    val error: String? = null
)

@HiltViewModel
class StairActivityViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val attendanceDao: AttendanceDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(StairActivityUiState())
    val uiState: StateFlow<StairActivityUiState> = _uiState.asStateFlow()

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val parseTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

    fun analyzeActivity() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            val platform = AIPreferences.getPlatform(context)
            val apiKey = AIPreferences.getApiKey(context)
            val temperature = AIPreferences.getTemperature(context)
            val maxTokens = AIPreferences.getMaxTokens(context)
            val service = AIServiceFactory.create(platform, apiKey, temperature, maxTokens)
            val todayTypical = getTypicalScheduleForToday()

            if (service == null) {
                // Fallback if no AI is configured: infer action from ongoing session
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val activeSession = withContext(Dispatchers.IO) {
                    attendanceDao.getOngoingSession(uid)
                }
                val isClockInFallback = activeSession == null
                val now = LocalTime.now().format(timeFormatter)
                _uiState.update { it.copy(
                    isLoading = false,
                    isClockIn = isClockInFallback,
                    suggestedTime = now,
                    confidence = 50,
                    weekdaySchedule = todayTypical,
                    reason = if (isClockInFallback) {
                        "AI not configured. No active session found — defaulting to clock-in."
                    } else {
                        "AI not configured. Active session found — defaulting to clock-out."
                    }
                )}
                return@launch
            }

            try {
                val scheduleData = readScheduleCsv()
                val zoneId = ZoneId.systemDefault()
                val currentTime = LocalTime.now(zoneId).format(timeFormatter)

                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val activeSession = withContext(Dispatchers.IO) {
                    attendanceDao.getOngoingSession(uid)
                }

                val activeSessionStr = if (activeSession != null) {
                    val timeInFormatted = Instant.ofEpochMilli(activeSession.timeIn ?: 0L)
                        .atZone(zoneId)
                        .toLocalTime()
                        .format(timeFormatter)
                    "The user is CURRENTLY CLOCKED IN (Session started at $timeInFormatted). Therefore, they are almost certainly clocking OUT now."
                } else {
                    "The user is CURRENTLY NOT CLOCKED IN. Therefore, they are almost certainly clocking IN now."
                }

                val prompt = """
                    You are an intelligent assistant for a time-tracking app. 
                    The user just triggered a "stair activity" sensor (indicating they might be arriving at or leaving their study/work location).
                    
                    Here is the user's historical schedule data:
                    $scheduleData
                    
                    Live App State:
                    - Current Time: $currentTime
                    - Active Session Status: $activeSessionStr
                    
                    Based on the schedule and live app state, are they clocking IN (arriving) or clocking OUT (leaving)? 
                    What time should they log? Usually they log the exact time they arrive or leave.
                    Estimate a confidence score (0 to 100) based on how well this aligns with their history and active session.
                    
                    Respond strictly in this format without any markdown blocks or extra text:
                    IS_CLOCK_IN: true/false
                    SUGGESTED_TIME: HH:mm
                    CONFIDENCE: [0-100]
                    REASON: A short 1-sentence reason.
                """.trimIndent()

                val response = service.sendMessage(prompt)
                if (response is AIResponse.Success) {
                    parseResponse(response.message, todayTypical)
                } else if (response is AIResponse.Error) {
                    _uiState.update { it.copy(isLoading = false, error = response.message, weekdaySchedule = todayTypical) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage, weekdaySchedule = todayTypical) }
            }
        }
    }

    private fun parseResponse(message: String, typicalSchedule: String) {
        var isClockIn = true
        val defaultTime = LocalTime.now().format(timeFormatter)
        var suggestedTime = defaultTime
        var reason = "Couldn't determine based on AI response."
        var confidence = 100

        val lines = message.split("\n")
        for (line in lines) {
            val trimmedLine = line.trim()
            val upperLine = trimmedLine.uppercase(Locale.ROOT)
            if (upperLine.startsWith("IS_CLOCK_IN:")) {
                isClockIn = upperLine.substringAfter(":").trim().contains("TRUE")
            } else if (upperLine.startsWith("SUGGESTED_TIME:")) {
                val rawTime = trimmedLine.substringAfter(":").trim()
                if (rawTime.isNotBlank()) {
                    suggestedTime = try {
                        LocalTime.parse(rawTime, parseTimeFormatter).format(timeFormatter)
                    } catch (_: Exception) {
                        defaultTime
                    }
                }
            } else if (upperLine.startsWith("CONFIDENCE:")) {
                confidence = trimmedLine.substringAfter(":").trim().toIntOrNull()?.coerceIn(0, 100) ?: 100
            } else if (upperLine.startsWith("REASON:")) {
                val parsedReason = trimmedLine.substringAfter(":").trim()
                if (parsedReason.isNotBlank()) {
                    reason = parsedReason
                }
            }
        }

        _uiState.update {
            it.copy(
                isLoading = false,
                isClockIn = isClockIn,
                suggestedTime = suggestedTime,
                confidence = confidence,
                weekdaySchedule = typicalSchedule,
                reason = reason
            )
        }
    }

    private fun getTypicalScheduleForToday(): String {
        try {
            val dayOfWeek = LocalDate.now().dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH) // e.g. "Wednesday"
            val lines = context.assets.open("schedule.csv").bufferedReader().use { it.readLines() }
            if (lines.size <= 1) return "No typical schedule found."

            val matches = lines.drop(1).map { it.split(",") }
                .filter { it.size >= 4 && it[1].equals(dayOfWeek, ignoreCase = true) }

            if (matches.isEmpty()) return "No typical schedule for $dayOfWeek."

            val entryTimes = matches.map { it[2] }.distinct()
            val exitTimes = matches.map { it[3] }.distinct()

            val entryStr = entryTimes.first()
            val exitStr = exitTimes.first()

            return "$dayOfWeek typical: $entryStr - $exitStr"
        } catch (e: Exception) {
            return "No typical schedule available."
        }
    }

    private suspend fun readScheduleCsv(): String = withContext(Dispatchers.IO) {
        try {
            context.assets.open("schedule.csv").use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
            }
        } catch (e: Exception) {
            "No schedule data available."
        }
    }

    fun confirmAction(isClockIn: Boolean, timeStr: String, onSuccess: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
            val zoneId = ZoneId.systemDefault()
            val parsedLocalTime = timeStr.trim().takeIf { it.isNotBlank() }?.let {
                try {
                    LocalTime.parse(it, parseTimeFormatter)
                } catch (_: Exception) {
                    null
                }
            }

            val timeMillis = parsedLocalTime?.let {
                LocalDate.now(zoneId).atTime(it).atZone(zoneId).toInstant().toEpochMilli()
            } ?: System.currentTimeMillis()

            if (isClockIn) {
                // Start a new session anchored to local midnight
                val localMidnight = LocalDate.now(zoneId).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val record = AttendanceRecord(
                    userId = uid,
                    date = localMidnight,
                    timeIn = timeMillis,
                    timeOut = null
                )
                attendanceDao.insertRecord(record)
            } else {
                // End latest active session
                val activeSession = attendanceDao.getOngoingSession(uid)
                if (activeSession != null) {
                    val safeEndTime = maxOf(timeMillis, activeSession.timeIn ?: timeMillis)
                    val updated = activeSession.copy(timeOut = safeEndTime)
                    attendanceDao.updateRecord(updated)
                }
            }
            withContext(Dispatchers.Main) {
                onSuccess()
            }
        }
    }
}
