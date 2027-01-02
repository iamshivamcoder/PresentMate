package com.example.presentmate.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.ui.viewmodel.AuthState
import com.example.presentmate.utils.DataTransferManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun getAppVersion(context: Context): String {
    return try {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        packageInfo.versionName ?: "N/A"
    } catch (_: Exception) {
        "N/A"
    }
}

@Composable
fun ImportConfirmDialog(
    records: List<AttendanceRecord>,
    isImporting: Boolean = false,
    duplicateCount: Int = 0,
    skippedRows: Int = 0,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!isImporting) onDismiss()
        },
        title = { Text("Confirm Import") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Found ${records.size} new record${if (records.size != 1) "s" else ""} to import."
                )
                if (duplicateCount > 0) {
                    Text(
                        "$duplicateCount duplicate${if (duplicateCount != 1) "s" else ""} already present (skipped).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (skippedRows > 0) {
                    Text(
                        "$skippedRows malformed row${if (skippedRows != 1) "s" else ""} skipped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "This will add these records to your existing data. Continue?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isImporting
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Import")
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isImporting
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SettingsScreen(
    navController: NavHostController,
    db: PresentMateDatabase? = null,
    authViewModel: com.example.presentmate.ui.viewmodel.AuthViewModel = androidx.hilt.navigation.compose.hiltViewModel()
) {
    val context = LocalContext.current
    val database = remember(db, context) { db ?: PresentMateDatabase.getDatabase(context) }
    val scope = rememberCoroutineScope()
    val isVibrant = LocalIsVibrantTheme.current

    val authState by authViewModel.authState.collectAsStateWithLifecycle()
    val auth = remember { FirebaseAuth.getInstance() }
    var firebaseUser by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { updatedAuth ->
            firebaseUser = updatedAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }
    val currentUser = firebaseUser
    val isSignedIn = currentUser != null || authState is AuthState.Authenticated

    val uid = currentUser?.uid ?: "unassigned"
    val deletedRecordsFlow = remember(database, uid) {
        database.attendanceDao().getAllDeletedRecords(uid).map { it.size }
    }
    val deletedRecordsCount by deletedRecordsFlow.collectAsStateWithLifecycle(initialValue = 0)

    val recordCountFlow = remember(database, uid) {
        database.attendanceDao().getRecordCount(uid)
    }
    val recordCount by recordCountFlow.collectAsStateWithLifecycle(initialValue = 0)
    val appVersion = remember { getAppVersion(context) }

    var isExporting by remember { mutableStateOf(false) }
    var isParsingImport by remember { mutableStateOf(false) }
    var isSavingImport by remember { mutableStateOf(false) }
    var showImportConfirmDialog by remember { mutableStateOf(false) }
    var pendingImportRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var pendingDuplicateCount by remember { mutableIntStateOf(0) }
    var pendingSkippedRows by remember { mutableIntStateOf(0) }

    var isBackingUpToDrive by remember { mutableStateOf(false) }
    var isRestoringFromDrive by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }

    var pendingDriveAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val intentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            Toast.makeText(context, "Google Drive authorized. Retrying...", Toast.LENGTH_SHORT).show()
            pendingDriveAction?.invoke()
            pendingDriveAction = null
        } else {
            pendingDriveAction = null
        }
    }

    // Helper functions for backup and restore so they can be retried
    fun performDriveBackup() {
        isBackingUpToDrive = true
        authViewModel.backupDatabaseToDrive { result ->
            isBackingUpToDrive = false
            if (result.isSuccess) {
                Toast.makeText(context, "Database backed up successfully!", Toast.LENGTH_SHORT).show()
            } else {
                val exception = result.exceptionOrNull()
                if (exception is com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException) {
                    intentLauncher.launch(exception.intent)
                } else {
                    Toast.makeText(context, "Failed to backup: ${exception?.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun performDriveRestore() {
        isRestoringFromDrive = true
        authViewModel.restoreDatabaseFromDrive { result ->
            isRestoringFromDrive = false
            if (result.isSuccess) {
                val restored = result.getOrDefault(false)
                if (restored) {
                    Toast.makeText(context, "Database restored successfully!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "No backup found in Google Drive.", Toast.LENGTH_SHORT).show()
                }
            } else {
                val exception = result.exceptionOrNull()
                if (exception is com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException) {
                    intentLauncher.launch(exception.intent)
                } else {
                    Toast.makeText(context, "Failed to restore: ${exception?.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // SAF launcher for creating export file
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            isExporting = true
            scope.launch {
                try {
                    val exportUserId = auth.currentUser?.uid ?: "unassigned"
                    val records = database.attendanceDao().getAllRecords(exportUserId).first()
                    when (val result = DataTransferManager.exportToCSV(context, it, records)) {
                        is DataTransferManager.ExportResult.Success -> {
                            Toast.makeText(
                                context,
                                "Exported ${result.recordCount} records successfully",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is DataTransferManager.ExportResult.Error -> {
                            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isExporting = false
                }
            }
        }
    }

    // SAF launcher for selecting import file
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            if (isParsingImport || isSavingImport) return@let
            isParsingImport = true
            scope.launch {
                try {
                    val currentUserId = auth.currentUser?.uid ?: "unassigned"
                    val parsedResult = DataTransferManager.importCsvWithDetails(context, it, currentUserId)
                    parsedResult.fold(
                        onSuccess = { parsed ->
                            val existingRecords = withContext(Dispatchers.IO) {
                                database.attendanceDao().getAllRecordsNonFlow(currentUserId)
                            }
                            val (uniqueRecords, duplicateCount) = DataTransferManager.deduplicateRecords(
                                incoming = parsed.records,
                                existing = existingRecords
                            )
                            if (uniqueRecords.isEmpty()) {
                                val message = buildString {
                                    if (parsed.records.isEmpty()) {
                                        append("No valid records found in file")
                                    } else {
                                        append("All $duplicateCount record${if (duplicateCount != 1) "s" else ""} already exist (skipped)")
                                    }
                                    if (parsed.skippedRows > 0) {
                                        append(" • ${parsed.skippedRows} malformed row${if (parsed.skippedRows != 1) "s" else ""} skipped")
                                    }
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            } else {
                                pendingImportRecords = uniqueRecords
                                pendingDuplicateCount = duplicateCount
                                pendingSkippedRows = parsed.skippedRows
                                showImportConfirmDialog = true
                            }
                        },
                        onFailure = { error ->
                            Toast.makeText(
                                context,
                                error.message ?: "Import failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isParsingImport = false
                }
            }
        }
    }

    // Import confirmation dialog
    if (showImportConfirmDialog && pendingImportRecords.isNotEmpty()) {
        ImportConfirmDialog(
            records = pendingImportRecords,
            isImporting = isSavingImport,
            duplicateCount = pendingDuplicateCount,
            skippedRows = pendingSkippedRows,
            onConfirm = {
                if (isSavingImport) return@ImportConfirmDialog
                isSavingImport = true
                val baseRecords = pendingImportRecords
                val duplicatesSkipped = pendingDuplicateCount
                val malformedSkipped = pendingSkippedRows
                scope.launch {
                    try {
                        val confirmUserId = auth.currentUser?.uid ?: "unassigned"
                        val recordsToInsert = baseRecords.map { record ->
                            if (record.userId != confirmUserId) record.copy(userId = confirmUserId) else record
                        }
                        database.attendanceDao().insertAll(recordsToInsert)
                        val summary = buildString {
                            append("Imported ${recordsToInsert.size} record${if (recordsToInsert.size != 1) "s" else ""}")
                            if (duplicatesSkipped > 0) append(" • $duplicatesSkipped duplicate${if (duplicatesSkipped != 1) "s" else ""} skipped")
                            if (malformedSkipped > 0) append(" • $malformedSkipped invalid skipped")
                        }
                        Toast.makeText(context, summary, Toast.LENGTH_SHORT).show()
                        pendingImportRecords = emptyList()
                        pendingDuplicateCount = 0
                        pendingSkippedRows = 0
                        showImportConfirmDialog = false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(
                            context,
                            "Import failed: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    } finally {
                        isSavingImport = false
                    }
                }
            },
            onDismiss = {
                if (!isSavingImport) {
                    pendingImportRecords = emptyList()
                    pendingDuplicateCount = 0
                    pendingSkippedRows = 0
                    showImportConfirmDialog = false
                }
            }
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore from Google Drive") },
            text = { Text("This will merge your cloud backup into your current device. Proceed?") },
            confirmButton = {
                Button(onClick = {
                    showRestoreConfirm = false
                    pendingDriveAction = { performDriveRestore() }
                    performDriveRestore()
                }) {
                    Text("Restore")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Header Card
        val profileBorder = if (isVibrant) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        } else {
            null
        }
        Card(
            onClick = { navController.navigate("manageProfile") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            border = profileBorder,
            colors = CardDefaults.cardColors(
                containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            val displayName = currentUser?.displayName ?: "User"
            val email = currentUser?.email ?: "Not signed in"

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                        else Modifier
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Avatar
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Avatar",
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSignedIn) Color(0xFF22C55E)
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isSignedIn) "Online" else "Signed out",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Manage Profile",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        SettingsGroup("Profile") {
            SettingsItem(
                title = "Manage Profile",
                description = "Update personal details",
                icon = Icons.Default.Person,
                onClick = { navController.navigate("manageProfile") }
            )
        }

        SettingsGroup("Preferences") {
            SettingsItem(
                title = "Preferences",
                description = "Notifications, AI settings & more",
                icon = Icons.Default.Tune,
                onClick = { navController.navigate("preferences") }
            )
        }

        SettingsGroup("Data Management") {
            SettingsItem(
                title = "Recycle Bin",
                description = "$deletedRecordsCount items",
                icon = Icons.Default.DeleteOutline,
                onClick = { navController.navigate("recycleBin") }
            )
            SettingsItem(
                title = "Export Data",
                description = if (isExporting) "Exporting..." else "Export attendance history as CSV",
                icon = Icons.Filled.FileUpload,
                onClick = {
                    if (!isExporting) {
                        exportLauncher.launch(DataTransferManager.generateExportFileName())
                    }
                },
                trailingContent = {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "$recordCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Navigate",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
            SettingsItem(
                title = "Import Data",
                description = if (isParsingImport) "Reading file..." else "Import attendance records from CSV (skips duplicates)",
                icon = Icons.Filled.FileDownload,
                onClick = {
                    if (!isParsingImport && !isSavingImport) {
                        importLauncher.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "application/csv",
                                "application/vnd.ms-excel",
                                "text/plain",
                                "*/*"
                            )
                        )
                    }
                },
                trailingContent = if (isParsingImport) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else null
            )
            SettingsItem(
                title = "Backup to Google Drive",
                description = if (isBackingUpToDrive) "Backing up..." else "Save data to Drive appData",
                icon = Icons.Filled.CloudUpload,
                onClick = {
                    if (!isBackingUpToDrive) {
                        pendingDriveAction = { performDriveBackup() }
                        performDriveBackup()
                    }
                },
                trailingContent = if (isBackingUpToDrive) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else null
            )
            SettingsItem(
                title = "Restore from Google Drive",
                description = if (isRestoringFromDrive) "Restoring..." else "Merge cloud data to device",
                icon = Icons.Filled.CloudDownload,
                onClick = {
                    if (!isRestoringFromDrive) {
                        showRestoreConfirm = true
                    }
                },
                trailingContent = if (isRestoringFromDrive) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else null
            )
        }

        SettingsGroup("Study Calendar Sync") {
            SettingsItem(
                title = "Calendar Sync",
                description = "Automated study checkpoints",
                icon = Icons.Default.CalendarMonth,
                onClick = { navController.navigate("calendarSyncSettings") }
            )
        }

        SettingsGroup("AI Assistant") {
            SettingsItem(
                title = "AI Chat",
                description = "Process attendance sheets with AI",
                icon = Icons.Filled.SmartToy,
                onClick = { navController.navigate("aiAssistant") }
            )
        }

        SettingsGroup("Account") {
            SettingsItem(
                title = if (isSignedIn) "Sign Out" else "Sign In",
                description = "Manage your Google account session",
                icon = Icons.Default.Verified,
                onClick = {
                    if (isSignedIn) {
                        authViewModel.signOut()
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
                    } else {
                        navController.navigate("login")
                    }
                }
            )
        }

        SettingsGroup("General") {
            SettingsItem(
                title = "App Version",
                description = "v$appVersion — Tap to see what's new",
                icon = Icons.Filled.History,
                onClick = { navController.navigate("changelog") }
            )
        }

        SettingsGroup("Information") {
            SettingsItem(
                title = "Help",
                description = "Find answers to your questions",
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                onClick = { navController.navigate("helpScreen") }
            )
            SettingsItem(
                title = "Troubleshoot",
                description = "System diagnostics and permission checks",
                icon = Icons.Filled.Build,
                onClick = { navController.navigate("troubleshootScreen") }
            )
            SettingsItem(
                title = "Why Present Mate?",
                description = "Learn about the app's mission",
                icon = Icons.Outlined.Info,
                onClick = { navController.navigate("whyPresentMateScreen") }
            )
            SettingsItem(
                title = "About Developer",
                description = "Learn more about the creator",
                icon = Icons.Filled.Code,
                onClick = { navController.navigate("aboutDeveloper") }
            )
        }
    }
}

@Composable
fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
        )
        content()
    }
}

@Composable
fun SettingsItem(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    showArrow: Boolean = true,
    trailingContent: @Composable (() -> Unit)? = null
) {
    val isVibrant = LocalIsVibrantTheme.current
    val itemBorder = if (isVibrant) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    } else {
        null
    }
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = itemBorder,
        colors = CardDefaults.cardColors(
            containerColor = if (isVibrant) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 12.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trailingContent != null) {
                trailingContent()
            } else if (showArrow) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Navigate",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
