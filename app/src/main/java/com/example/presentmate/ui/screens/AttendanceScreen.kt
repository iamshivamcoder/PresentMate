package com.example.presentmate.ui.screens

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.ui.components.AttendanceLogDialogs
import com.example.presentmate.ui.components.LeapingFrogTimer
import com.example.presentmate.ui.components.MotivationalAnimation
import com.example.presentmate.ui.components.attendanceLogItems
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.viewmodel.AttendanceViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AttendanceScreen(
    modifier: Modifier = Modifier,
    navController: NavHostController? = null,
    viewModel: AttendanceViewModel = hiltViewModel()
) {
    var showDialog by remember { mutableStateOf(false) }
    var dialogMessage by remember { mutableStateOf("") }
    var recordedTimeAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showEditTimeInDialog by remember { mutableStateOf(false) }  // Fix #4
    var recordToEdit by remember { mutableStateOf<AttendanceRecord?>(null) }
    var recordToDelete by remember { mutableStateOf<AttendanceRecord?>(null) }
    // All months start collapsed by default for a fast, scannable Home screen
    var expandedMonthsRaw by rememberSaveable { mutableStateOf("") }
    val expandedMonths = remember(expandedMonthsRaw) {
        if (expandedMonthsRaw.isEmpty()) emptySet()
        else expandedMonthsRaw.split(',').toSet()
    }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val zone = remember { ZoneId.systemDefault() }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val timeFormatter = remember(is24Hour) {
        DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "hh:mm a", Locale.getDefault())
    }
    fun formatTime(millis: Long): String {
        return Instant.ofEpochMilli(millis).atZone(zone).format(timeFormatter)
    }

    val ongoingSession by viewModel.ongoingSession.collectAsStateWithLifecycle()
    val attendanceRecords by viewModel.allRecords.collectAsStateWithLifecycle()
    val sessionInProgress = ongoingSession != null

    val lastStartedAt = remember(ongoingSession?.timeIn, is24Hour, zone) {
        ongoingSession?.timeIn?.let(::formatTime)
    }
    var cachedBannerText by remember { mutableStateOf("Session in progress...") }
    if (lastStartedAt != null) {
        cachedBannerText = "Session in progress since $lastStartedAt"
    }

    val listState = rememberLazyListState()
    val isExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 50 }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp)
        ) {
            // Hero slot transitioning smoothly between idle Motivation card and Leaping Frog Timer
            item(key = "hero_slot", contentType = "hero") {
                AnimatedContent(
                    targetState = ongoingSession,
                    contentKey = { it != null },
                    transitionSpec = {
                        (fadeIn(tween(300, easing = FastOutSlowInEasing)) +
                            scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                            (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    label = "hero_transition"
                ) { activeSession ->
                    if (activeSession != null) {
                        LeapingFrogTimer(
                            startTimeMillis = activeSession.timeIn ?: System.currentTimeMillis()
                        )
                    } else {
                        MotivationalAnimation(
                            tagline = "Ready to start a focus session?",
                            subtitle = "Track your study hours and keep your streak alive."
                        )
                    }
                }
            }

            // Session control buttons
            item(key = "session_controls", contentType = "controls") {
                AnimatedContent(
                    targetState = sessionInProgress,
                    transitionSpec = {
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(180))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    label = "session_controls_transition"
                ) { active ->
                    if (active) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showEditTimeInDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Time In", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val actionTimestamp = System.currentTimeMillis()
                                    val t = formatTime(actionTimestamp)
                                    dialogMessage = "End session at $t?"
                                    recordedTimeAction = { viewModel.endSession(actionTimestamp) }
                                    showDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("End Session", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val actionTimestamp = System.currentTimeMillis()
                                val t = formatTime(actionTimestamp)
                                dialogMessage = "Start session at $t?"
                                recordedTimeAction = { viewModel.startSession(actionTimestamp) }
                                showDialog = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Start Session",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Animated session-in-progress banner
            item(key = "session_banner", contentType = "banner") {
                AnimatedVisibility(
                    visible = sessionInProgress,
                    enter = expandVertically(tween(240, easing = FastOutSlowInEasing)) + fadeIn(tween(240)),
                    exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(180))
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = cachedBannerText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Attendance history header
            item(key = "attendance_history_header", contentType = "section_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp)
                ) {
                    Text(
                        "Attendance History",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Tap a month to view sessions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // True virtualized, month-wise collapsible attendance timeline rows
            attendanceLogItems(
                records = attendanceRecords,
                expandedMonths = expandedMonths,
                onToggleMonth = { monthKey ->
                    val next = if (monthKey in expandedMonths) {
                        expandedMonths - monthKey
                    } else {
                        expandedMonths + monthKey
                    }
                    expandedMonthsRaw = next.joinToString(",")
                },
                zone = zone,
                is24Hour = is24Hour,
                onEdit = { recordToEdit = it },
                onDelete = { recordToDelete = it }
            )
        }

        // Floating AI Chat Button
        ExtendedFloatingActionButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                navController?.navigate("aiAssistant")
            },
            icon = {
                Icon(
                    imageVector = Icons.Default.SmartToy,
                    contentDescription = if (isExpanded) null else "AI Chat"
                )
            },
            text = { Text("AI Chat") },
            expanded = isExpanded,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .navigationBarsPadding(),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    }

    AttendanceLogDialogs(
        recordToEdit = recordToEdit,
        recordToDelete = recordToDelete,
        zone = zone,
        is24Hour = is24Hour,
        onDismissEdit = { recordToEdit = null },
        onDismissDelete = { recordToDelete = null }
    )

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Confirm Action") },
            text = { Text(dialogMessage) },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    recordedTimeAction?.invoke()
                    showDialog = false
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Fix #4 — retroactive Time In edit via Material 3 ClockTimePickerDialog
    if (showEditTimeInDialog) {
        val baseMillis = ongoingSession?.timeIn ?: System.currentTimeMillis()
        val baseZdt = Instant.ofEpochMilli(baseMillis).atZone(zone)
        ClockTimePickerDialog(
            title = "Edit Time In",
            initialHour = baseZdt.hour,
            initialMinute = baseZdt.minute,
            is24Hour = is24Hour,
            onDismiss = { showEditTimeInDialog = false },
            onConfirm = { hour, minute ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val updatedMillis = baseZdt.toLocalDate()
                    .atTime(hour, minute)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                viewModel.updateSessionTimeIn(updatedMillis)
                showEditTimeInDialog = false
                Toast.makeText(
                    context,
                    "Session start time updated",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}
