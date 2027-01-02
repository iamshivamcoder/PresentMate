package com.example.presentmate.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.presentmate.ai.AIPlatform
import com.example.presentmate.ai.AIPreferences
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.ui.components.MarkdownText
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.utils.DataTransferManager
import com.example.presentmate.viewmodel.AIAssistantViewModel
import com.example.presentmate.viewmodel.ChatMessage
import com.example.presentmate.viewmodel.ConfirmationState
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AIAssistantScreen(viewModel: AIAssistantViewModel = hiltViewModel(), navController: NavController? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { PresentMateDatabase.getDatabase(context) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activePlatform = uiState.activePlatform
    var inputText by remember { mutableStateOf("") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var pendingPlatformSwitch by remember { mutableStateOf<AIPlatform?>(null) }
    var pendingCsvImport by remember { mutableStateOf<PendingCsvImport?>(null) }
    var isParsingCsv by remember { mutableStateOf(false) }
    var hasKeyMap by remember {
        mutableStateOf(AIPlatform.entries.associateWith { AIPreferences.hasKeyFor(context, it) })
    }
    val listState = rememberLazyListState()
    val isVibrant = LocalIsVibrantTheme.current
    val containerBg = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.background

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAiServiceState()
                hasKeyMap = AIPlatform.entries.associateWith { AIPreferences.hasKeyFor(context, it) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Not all photo picker providers grant persistable permissions
            }
        }
        selectedImageUri = uri
    }

    val csvMimeTypes = remember {
        arrayOf(
            "text/csv",
            "text/comma-separated-values",
            "application/csv",
            "application/vnd.ms-excel",
            "text/plain",
            "*/*"
        )
    }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null || isParsingCsv) return@rememberLauncherForActivityResult
        isParsingCsv = true
        scope.launch {
            try {
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"
                val parsedResult = withContext(Dispatchers.IO) {
                    DataTransferManager.importCsvWithDetails(context, uri, uid)
                }
                parsedResult.fold(
                    onSuccess = { parsed ->
                        val existingRecords = withContext(Dispatchers.IO) {
                            db.attendanceDao().getAllRecordsNonFlow(uid)
                        }
                        val (uniqueRecords, duplicateCount) = DataTransferManager.deduplicateRecords(
                            incoming = parsed.records,
                            existing = existingRecords
                        )
                        if (uniqueRecords.isEmpty()) {
                            val infoMessage = buildString {
                                if (parsed.records.isEmpty()) {
                                    append("📄 No valid attendance records were found in that CSV file.")
                                } else {
                                    append("📄 All $duplicateCount record${if (duplicateCount != 1) "s" else ""} in that CSV already exist (skipped).")
                                }
                                if (parsed.skippedRows > 0) {
                                    append(" ${parsed.skippedRows} malformed row${if (parsed.skippedRows != 1) "s" else ""} skipped.")
                                }
                            }
                            viewModel.reportCsvImportMessage(infoMessage, isError = false)
                        } else {
                            pendingCsvImport = PendingCsvImport(
                                records = uniqueRecords,
                                duplicateCount = duplicateCount,
                                skippedCount = parsed.skippedRows
                            )
                        }
                    },
                    onFailure = { error ->
                        viewModel.reportCsvImportMessage(
                            text = error.message ?: "Failed to import CSV file.",
                            isError = true
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                viewModel.reportCsvImportMessage(
                    text = "Failed to import CSV file: ${e.message ?: "Unknown error"}",
                    isError = true
                )
            } finally {
                isParsingCsv = false
            }
        }
    }

    val launchCsvImport = {
        if (!isParsingCsv && !uiState.isLoading) {
            csvPickerLauncher.launch(csvMimeTypes)
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    // Platform switch confirmation dialog
    pendingPlatformSwitch?.let { targetPlatform ->
        val targetHasKey = hasKeyMap[targetPlatform] == true
        val message = buildString {
            append("Switch from ${activePlatform.displayName} to ${targetPlatform.displayName}?")
            if (!targetHasKey) {
                append("\n\nNo API key is configured for ${targetPlatform.displayName}. You'll need to add one in AI Settings before sending messages.")
            }
            if (selectedImageUri != null && !targetPlatform.supportsImages) {
                append("\n\nYou currently have an image attached, and ${targetPlatform.displayName} is Text only. Switching will remove the attached image.")
            } else if (activePlatform.supportsImages && !targetPlatform.supportsImages) {
                append("\n\nNote: ${targetPlatform.displayName} is Text only and does not support image analysis.")
            }
            if (uiState.messages.any { it.isFromUser }) {
                append("\n\nYour current chat history will remain, and future messages will use ${targetPlatform.displayName}.")
            }
        }
        ConfirmationDialog(
            title = "Switch AI Model?",
            message = message,
            confirmText = "Switch",
            onConfirm = {
                if (!targetPlatform.supportsImages) {
                    selectedImageUri = null
                }
                viewModel.switchPlatform(targetPlatform)
                hasKeyMap = AIPlatform.entries.associateWith { AIPreferences.hasKeyFor(context, it) }
                pendingPlatformSwitch = null
            },
            onDismiss = { pendingPlatformSwitch = null }
        )
    }

    // CSV import confirmation dialog
    pendingCsvImport?.let { pending ->
        val message = buildString {
            append("Ready to import ${pending.records.size} new attendance record${if (pending.records.size != 1) "s" else ""}.")
            if (pending.duplicateCount > 0) {
                append("\n• ${pending.duplicateCount} duplicate${if (pending.duplicateCount != 1) "s" else ""} will be skipped.")
            }
            if (pending.skippedCount > 0) {
                append("\n• ${pending.skippedCount} malformed row${if (pending.skippedCount != 1) "s" else ""} will be skipped.")
            }
        }
        ConfirmationDialog(
            title = "Import CSV Records?",
            message = message,
            confirmText = "Import ${pending.records.size}",
            onConfirm = {
                val payload = pending
                pendingCsvImport = null
                viewModel.importCsvRecords(
                    newRecords = payload.records,
                    duplicateCount = payload.duplicateCount,
                    skippedCount = payload.skippedCount
                )
            },
            onDismiss = {
                pendingCsvImport = null
                viewModel.reportCsvImportMessage("CSV import cancelled. No records were added.")
            }
        )
    }

    // Confirmation dialogs for extracted attendance records
    when (val state = uiState.confirmationState) {
        is ConfirmationState.FirstConfirmation -> {
            ConfirmationDialog(
                title = "Add Records?",
                message = "Found ${state.records.size} attendance record(s). Add them to your database?",
                confirmText = "Yes, Continue",
                onConfirm = { viewModel.onFirstConfirmation() },
                onDismiss = { viewModel.onCancelConfirmation() }
            )
        }
        is ConfirmationState.SecondConfirmation -> {
            ConfirmationDialog(
                title = "Final Confirmation",
                message = "This will add ${state.records.size} record(s) to your attendance database. This action cannot be undone.",
                confirmText = "Add Records",
                onConfirm = { viewModel.onSecondConfirmation() },
                onDismiss = { viewModel.onCancelConfirmation() }
            )
        }
        ConfirmationState.None -> { /* no dialog */ }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = containerBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "AI Assistant",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box {
                            ModelSwitcherChip(
                                platform = activePlatform,
                                hasKey = hasKeyMap[activePlatform] == true,
                                onClick = {
                                    hasKeyMap = AIPlatform.entries.associateWith {
                                        AIPreferences.hasKeyFor(context, it)
                                    }
                                    modelMenuExpanded = true
                                }
                            )
                            DropdownMenu(
                                expanded = modelMenuExpanded,
                                onDismissRequest = { modelMenuExpanded = false }
                            ) {
                                AIPlatform.entries.forEach { platform ->
                                    val isActive = platform == activePlatform
                                    val platformHasKey = hasKeyMap[platform] == true
                                    DropdownMenuItem(
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (platformHasKey) Color(0xFF4CAF50)
                                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                                            )
                                                    )
                                                    Text(
                                                        text = platform.displayName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = if (platform.supportsImages) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                    } else {
                                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (platform.supportsImages) "Text + Images" else "Text only",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (platform.supportsImages) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        },
                                        trailingIcon = {
                                            if (isActive) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = "Active",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            modelMenuExpanded = false
                                            if (!isActive) {
                                                pendingPlatformSwitch = platform
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController?.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // New Chat
                    IconButton(onClick = { viewModel.startNewSession() }) {
                        Icon(Icons.Default.Add, contentDescription = "New Chat")
                    }
                    // History
                    IconButton(onClick = { navController?.navigate("chatHistory") }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Chat History")
                    }
                    // Settings
                    IconButton(onClick = { navController?.navigate("aiPreferences") }) {
                        Icon(Icons.Default.Settings, contentDescription = "AI Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = containerBg
                )
            )
        }
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // ── API key missing banner (compact) ──────────────────────────────────
            if (uiState.apiKeyMissing) {
                ApiKeyBanner(platformName = activePlatform.displayName) {
                    navController?.navigate("aiPreferences")
                }
            }

            // ── Error banner (dismissible) ────────────────────────────────────────
            uiState.error?.let { errMessage ->
                ErrorBanner(
                    message = errMessage,
                    onDismiss = { viewModel.clearError() }
                )
            }

            // ── Message list ──────────────────────────────────────────────────────
            Box(modifier = Modifier.weight(1f)) {
                if (uiState.messages.isEmpty() && !uiState.apiKeyMissing) {
                    EmptyState(platformName = activePlatform.displayName)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(uiState.messages, key = { _, message -> message.id }) { index, message ->
                        if (index == 0 && !message.isFromUser && message.content.startsWith("👋")) {
                            WelcomeHeroCard(
                                platformName = activePlatform.displayName,
                                supportsImages = activePlatform.supportsImages,
                                isImportingCsv = isParsingCsv,
                                onImportCsv = launchCsvImport,
                                onSuggestionClick = { suggestion ->
                                    if (suggestion.requiresImages && !activePlatform.supportsImages) {
                                        Toast.makeText(
                                            context,
                                            "${activePlatform.displayName} is Text only. Switch to Gemini to analyze images.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        inputText = suggestion.prompt
                                    }
                                }
                            )
                        } else {
                            ChatMessageBubble(message = message)
                        }
                    }
                }
            }

            // ── Image preview strip ───────────────────────────────────────────────
            selectedImageUri?.let { uri ->
                val previewState by produceState<Pair<Boolean, Bitmap?>>(initialValue = true to null, uri) {
                    value = false to withContext(Dispatchers.IO) {
                        decodeSampledBitmap(context, uri, maxDimPx = 512)
                    }
                }
                ImagePreviewStrip(
                    isLoading = previewState.first,
                    bitmap = previewState.second,
                    onRemove = { selectedImageUri = null }
                )
            }

            // ── Input bar ─────────────────────────────────────────────────────────
            ChatInputBar(
                text = inputText,
                onTextChange = { inputText = it },
                enabled = !uiState.apiKeyMissing,
                isLoading = uiState.isLoading,
                supportsImage = activePlatform.supportsImages,
                hasImage = selectedImageUri != null,
                isImportingCsv = isParsingCsv,
                onImportCsv = launchCsvImport,
                onAttachImage = {
                    imagePickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSend = {
                    if (!uiState.apiKeyMissing && !uiState.isLoading && (inputText.isNotBlank() || selectedImageUri != null)) {
                        val uri = selectedImageUri
                        if (uri != null) {
                            viewModel.sendMessageWithImage(
                                text = inputText,
                                imageUri = uri,
                                resolveBitmap = { u ->
                                    decodeSampledBitmap(context, u, maxDimPx = 1024)
                                }
                            )
                            selectedImageUri = null
                        } else {
                            viewModel.sendMessage(inputText)
                        }
                        inputText = ""
                    }
                }
            )
        }
    }
}

@Composable
private fun ModelSwitcherChip(
    platform: AIPlatform,
    hasKey: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasKey) Color(0xFF4CAF50)
                        else MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
            )
            Text(
                text = platform.displayName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = "Switch AI model",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun decodeSampledBitmap(context: Context, uri: Uri, maxDimPx: Int): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val maxSide = maxOf(width, height)
                if (maxSide > maxDimPx) {
                    val scale = maxDimPx.toFloat() / maxSide
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxSide / (sampleSize * 2) >= maxDimPx && sampleSize < 64) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

// ── Welcome Hero Card with suggestions ───────────────────────────────────────

data class SuggestionItem(
    val title: String,
    val desc: String,
    val prompt: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val requiresImages: Boolean = false
)

@Composable
private fun WelcomeHeroCard(
    platformName: String,
    supportsImages: Boolean,
    isImportingCsv: Boolean,
    onImportCsv: () -> Unit,
    onSuggestionClick: (SuggestionItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.surface
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            Color.Transparent
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "PresentMate AI",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = "Powered by $platformName",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Your intelligent assistant for managing schedules, analyzing study patterns, and auto-logging attendance sheets.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Quick suggestions:",
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(8.dp))

        val suggestions = listOf(
            SuggestionItem(
                title = "Analyze Class Log",
                desc = if (supportsImages) "Extract data from a sheet" else "Requires image model",
                prompt = "Please analyze this attendance sheet",
                icon = Icons.Default.Image,
                requiresImages = true
            ),
            SuggestionItem(
                title = "Sync Google Calendar",
                desc = "Integrate your classes",
                prompt = "How do I sync my classes with Google Calendar?",
                icon = Icons.Default.CalendarMonth
            ),
            SuggestionItem(
                title = "Attendance Status",
                desc = "Check overall summary",
                prompt = "What is my attendance status?",
                icon = Icons.Default.Analytics
            ),
            SuggestionItem(
                title = "Study Schedule Tips",
                desc = "Optimize study routine",
                prompt = "Can you give me some tips on creating a productive study schedule?",
                icon = Icons.Default.AutoStories
            )
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            suggestions.chunked(2).forEach { pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    pair.forEach { suggestion ->
                        SuggestionCard(
                            item = suggestion,
                            onClick = { onSuggestionClick(suggestion) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        AssistChip(
            onClick = onImportCsv,
            enabled = !isImportingCsv,
            label = {
                Text(
                    text = if (isImportingCsv) "Reading CSV..." else "Import CSV",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            leadingIcon = {
                if (isImportingCsv) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
    }
}

@Composable
private fun SuggestionCard(
    item: SuggestionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(72.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.desc,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ── Input bar ─────────────────────────────────────────────────────────────────

@Composable
private fun ChatInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    enabled: Boolean,
    isLoading: Boolean,
    supportsImage: Boolean,
    hasImage: Boolean,
    isImportingCsv: Boolean,
    onImportCsv: () -> Unit,
    onAttachImage: () -> Unit,
    onSend: () -> Unit
) {
    val canSend = (text.isNotBlank() || hasImage) && enabled && !isLoading
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 8.dp,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = if (canSend) {
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)
                            )
                        } else {
                            listOf(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
                            )
                        }
                    ),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Attach image button
            if (supportsImage) {
                IconButton(
                    onClick = onAttachImage,
                    enabled = enabled && !isLoading,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasImage) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent
                        )
                ) {
                    Icon(
                        Icons.Default.Image,
                        contentDescription = "Attach image",
                        tint = if (hasImage) MaterialTheme.colorScheme.onPrimaryContainer
                               else if (enabled && !isLoading) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Import CSV button (works even without an AI API key)
            IconButton(
                onClick = onImportCsv,
                enabled = !isImportingCsv && !isLoading,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
            ) {
                if (isImportingCsv) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Default.UploadFile,
                        contentDescription = "Import CSV",
                        tint = if (!isLoading) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))

            // Input field directly placed
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            ) {
                if (text.isEmpty()) {
                    Text(
                        "Ask AI Assistant...",
                        style = TextStyle(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            fontSize = 15.sp
                        )
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() })
                )
            }

            Spacer(Modifier.width(6.dp))

            // Send button
            IconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSend) {
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        } else {
                            SolidColor(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            )
                        }
                    )
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                           else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ── Chat bubble ───────────────────────────────────────────────────────────────

@Composable
private fun ChatMessageBubble(message: ChatMessage) {
    val isUser = message.isFromUser
    val clipboardManager = LocalClipboardManager.current
    var copiedMessage by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copiedMessage) {
        if (copiedMessage) {
            delay(2000L)
            copiedMessage = false
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        // AI avatar
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.SmartToy,
                    contentDescription = "AI",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }

        // Bubble
        Column(
            modifier = if (isUser) {
                Modifier.widthIn(max = 290.dp)
            } else {
                Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 360.dp)
            },
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            if (message.imageUri != null || message.content.isNotBlank()) {
                val bubbleShape = if (isUser) {
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 4.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 18.dp
                    )
                } else {
                    RoundedCornerShape(
                        topStart = 4.dp,
                        topEnd = 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 18.dp
                    )
                }

                if (isUser) {
                    Box(
                        modifier = Modifier
                            .shadow(elevation = 2.dp, shape = bubbleShape)
                            .clip(bubbleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.tertiary
                                    )
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column {
                            message.imageUri?.let { uri ->
                                val ctx = LocalContext.current
                                val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
                                    value = withContext(Dispatchers.IO) {
                                        decodeSampledBitmap(ctx, uri, maxDimPx = 512)
                                    }
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap!!.asImageBitmap(),
                                        contentDescription = "Attached image",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(Modifier.height(6.dp))
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(80.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Image,
                                                contentDescription = "Image unavailable",
                                                tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Attached image",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                            if (message.content.isNotBlank()) {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                } else {
                    // AI bubble — left accent bar drawn via drawBehind to avoid IntrinsicSize.Min
                    // crashes when Markdown code blocks or tables use horizontalScroll.
                    val primaryAccent = MaterialTheme.colorScheme.primary
                    val secondaryAccent = MaterialTheme.colorScheme.secondary
                    Surface(
                        shape = bubbleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        ),
                        tonalElevation = 0.dp,
                        modifier = Modifier.shadow(elevation = 1.dp, shape = bubbleShape)
                    ) {
                        Column(
                            modifier = Modifier
                                .drawBehind {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(primaryAccent, secondaryAccent)
                                        ),
                                        size = Size(4.dp.toPx(), size.height)
                                    )
                                }
                                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)
                        ) {
                            if (message.isLoading) {
                                TypingIndicator()
                            } else if (message.content.isNotBlank()) {
                                MarkdownText(
                                    content = message.content,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    linkColor = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.align(Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                clipboardManager.setText(AnnotatedString(message.content))
                                                copiedMessage = true
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (copiedMessage) Icons.Default.Check else Icons.Default.ContentCopy,
                                            contentDescription = if (copiedMessage) "Copied" else "Copy message",
                                            tint = if (copiedMessage) Color(0xFF4CAF50)
                                                   else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (copiedMessage) "Copied" else "Copy",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (copiedMessage) Color(0xFF4CAF50)
                                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isUser) Spacer(Modifier.width(36.dp))
    }
}

// ── Animated 3-dot typing indicator ──────────────────────────────────────────

@Composable
private fun TypingIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "typing")
    val dotCount = 3
    val delays = listOf(0, 160, 320)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        repeat(dotCount) { i ->
            val offsetYState = infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 900
                        0f at delays[i] using LinearEasing
                        -6f at delays[i] + 150 using LinearEasing
                        0f at delays[i] + 300 using LinearEasing
                        0f at 900
                    },
                    repeatMode = RepeatMode.Restart
                ),
                label = "dot_$i"
            )
            Box(
                modifier = Modifier
                    .graphicsLayer { translationY = offsetYState.value.dp.toPx() }
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
            )
        }
    }
}

// ── Image preview strip ───────────────────────────────────────────────────────

@Composable
private fun ImagePreviewStrip(
    isLoading: Boolean,
    bitmap: Bitmap?,
    onRemove: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Selected image",
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.Image,
                            contentDescription = "Preview unavailable",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (bitmap == null && !isLoading) "Image unavailable" else "Image attached",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    if (bitmap == null && !isLoading) "Could not load preview for this image"
                    else "Will be sent with your message",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun EmptyState(platformName: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
            Text(
                "AI Assistant",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Powered by $platformName",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Ask me about your attendance, share an attendance sheet image, or let me help you add records.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ── API key missing compact banner ────────────────────────────────────────────

@Composable
private fun ApiKeyBanner(platformName: String, onAddKeyClick: () -> Unit = {}) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable { onAddKeyClick() },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "No $platformName key set — tap to add in Settings",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ── Error banner ──────────────────────────────────────────────────────────────

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss error",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

// ── Confirmation dialog ───────────────────────────────────────────────────────

@Composable
private fun ConfirmationDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message) },
        confirmButton = {
            Button(onClick = onConfirm) { Text(confirmText) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private data class PendingCsvImport(
    val records: List<AttendanceRecord>,
    val duplicateCount: Int,
    val skippedCount: Int
)
