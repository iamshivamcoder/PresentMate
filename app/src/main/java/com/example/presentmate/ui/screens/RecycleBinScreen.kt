package com.example.presentmate.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.DeletedRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.utils.DateTimeFormatters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.util.Date

@Composable
fun RecycleBinScreen(/*navController: NavHostController*/) { // Removed unused navController
    val context = LocalContext.current
    val db = remember { PresentMateDatabase.getDatabase(context) }
    val scope = rememberCoroutineScope()

    val auth = remember {
        try {
            FirebaseAuth.getInstance()
        } catch (_: Exception) {
            null
        }
    }
    var currentUid by remember(auth) { mutableStateOf(auth?.currentUser?.uid ?: "unassigned") }
    DisposableEffect(auth) {
        if (auth == null) return@DisposableEffect onDispose { }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUid = firebaseAuth.currentUser?.uid ?: "unassigned"
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val deletedRecordsFlow = remember(db, currentUid) {
        db.attendanceDao().getAllDeletedRecords(currentUid)
    }
    val deletedRecords by deletedRecordsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // Removed Scaffold and TopAppBar as this is handled by MainActivity's Scaffold
    if (deletedRecords.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Recycle Bin is empty",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Deleted attendance sessions will appear here so you can restore them anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "recycle_bin_count") {
                Text(
                    text = "${deletedRecords.size} item(s)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
            }
            items(deletedRecords, key = { it.id }) { deletedRecord ->
                DeletedRecordItem(
                    record = deletedRecord,
                    onRestore = {
                        scope.launch {
                            // Fix #13: use id=0 so Room auto-assigns a fresh PK
                            db.attendanceDao().insertRecord(
                                AttendanceRecord(
                                    userId = currentUid,
                                    id = 0,
                                    date = it.date,
                                    timeIn = it.timeIn,
                                    timeOut = it.timeOut
                                )
                            )
                            db.attendanceDao().permanentlyDeleteRecord(it.id, currentUid)
                        }
                    },
                    onPermanentDelete = {
                        scope.launch {
                            db.attendanceDao().permanentlyDeleteRecord(it.id, currentUid)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun DeletedRecordItem(
    modifier: Modifier = Modifier,
    record: DeletedRecord,
    onRestore: (DeletedRecord) -> Unit,
    onPermanentDelete: (DeletedRecord) -> Unit
) {
    val isVibrant = LocalIsVibrantTheme.current
    val dateFormat = remember { DateTimeFormatters.dateFormat }
    val timeFormat = remember { DateTimeFormatters.timeFormat }
    val borderStroke = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                    else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = dateFormat.format(Date(record.date)),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${record.timeIn?.let { timeFormat.format(Date(it)) } ?: "N/A"} → ${record.timeOut?.let { timeFormat.format(Date(it)) } ?: "N/A"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row {
                IconButton(onClick = { onRestore(record) }) {
                    Icon(
                        Icons.Default.Restore,
                        contentDescription = "Restore record",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { onPermanentDelete(record) }) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Permanently delete record",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
