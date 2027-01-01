package com.example.presentmate.ui.screens

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.example.presentmate.ui.components.AttendanceLogList
import com.example.presentmate.ui.components.HomeStreakCard
import com.example.presentmate.ui.components.LeapingFrogTimer
import com.example.presentmate.ui.components.common.ClockTimePickerDialog
import com.example.presentmate.utils.DateTimeFormatters
import com.example.presentmate.viewmodel.AttendanceViewModel
import java.time.Instant
import java.time.ZoneId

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
    val context = LocalContext.current

    val ongoingSession by viewModel.ongoingSession.collectAsStateWithLifecycle()
    val attendanceRecords by viewModel.allRecords.collectAsStateWithLifecycle()
    val streakSnapshot by viewModel.streakSnapshot.collectAsStateWithLifecycle()
    val sessionInProgress = ongoingSession != null

    val listState = rememberLazyListState()
    val isExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 50 }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { Spacer(modifier = Modifier.height(8.dp)) }

            // Motivational card or Leaping Frog Timer when session is running
            if (sessionInProgress) {
                item {
                    LeapingFrogTimer(
                        startTimeMillis = ongoingSession?.timeIn ?: System.currentTimeMillis()
                    )
                }
            }

            item {
                HomeStreakCard(
                    snapshot = streakSnapshot,
                    onClick = { navController?.navigate("streakInsights") }
                )
            }

            // Session control buttons
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val btnModifier = Modifier.weight(1f).height(56.dp)

                    if (sessionInProgress) {
                        OutlinedButton(
                            onClick = { showEditTimeInDialog = true },
                            modifier = btnModifier,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit Time In", style = MaterialTheme.typography.titleSmall)
                        }
                        Button(
                            onClick = {
                                val actionTimestamp = System.currentTimeMillis()
                                val t = DateTimeFormatters.formatTime(actionTimestamp)
                                dialogMessage = "End session at $t?"
                                recordedTimeAction = { viewModel.endSession(actionTimestamp) }
                                showDialog = true
                            },
                            modifier = btnModifier,
                            shape = RoundedCornerShape(16.dp)
                        ) { Text("Time Out", style = MaterialTheme.typography.titleMedium) }
                    } else {
                        Button(
                            onClick = {
                                val actionTimestamp = System.currentTimeMillis()
                                val t = DateTimeFormatters.formatTime(actionTimestamp)
                                dialogMessage = "Start session at $t?"
                                recordedTimeAction = { viewModel.startSession(actionTimestamp) }
                                showDialog = true
                            },
                            modifier = btnModifier,
                            shape = RoundedCornerShape(16.dp)
                        ) { Text("Start Session", style = MaterialTheme.typography.titleMedium) }
                        OutlinedButton(
                            onClick = { },
                            enabled = false,
                            modifier = btnModifier,
                            shape = RoundedCornerShape(16.dp)
                        ) { Text("End Session", style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }

            if (sessionInProgress) {
                item {
                    val startedAt = ongoingSession?.timeIn?.let { DateTimeFormatters.formatTime(it) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (startedAt != null) {
                                "Session in progress since $startedAt"
                            } else {
                                "Session in progress..."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Attendance log
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 8.dp)
                ) {
                    Text(
                        "Attendance History",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Your recent study sessions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AttendanceLogList(records = attendanceRecords)
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }

        // Floating AI Chat Button
        ExtendedFloatingActionButton(
            onClick = { navController?.navigate("aiAssistant") },
            icon = { Icon(Icons.Default.SmartToy, contentDescription = "AI Chat") },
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

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Confirm Action") },
            text = { Text(dialogMessage) },
            confirmButton = {
                TextButton(onClick = {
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
        val zone = ZoneId.systemDefault()
        val baseZdt = Instant.ofEpochMilli(baseMillis).atZone(zone)
        ClockTimePickerDialog(
            title = "Edit Time In",
            initialHour = baseZdt.hour,
            initialMinute = baseZdt.minute,
            is24Hour = DateFormat.is24HourFormat(context),
            onDismiss = { showEditTimeInDialog = false },
            onConfirm = { hour, minute ->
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
