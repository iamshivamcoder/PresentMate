package com.example.presentmate.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.presentmate.ai.AIPlatform
import com.example.presentmate.ai.AIPreferences
import com.example.presentmate.ai.AIResponse
import com.example.presentmate.ai.AIService
import com.example.presentmate.ai.AIServiceFactory
import com.example.presentmate.ai.ParsedAttendance
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.ChatMessageEntity
import com.example.presentmate.db.ChatSession
import com.example.presentmate.db.ChatSessionDao
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

/**
 * Chat message data class.
 *
 * Note: images are stored as URI (not Bitmap) to avoid holding large
 * bitmaps in the ViewModel StateFlow, which would cause OOM errors as the
 * chat history grows.
 */
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val isFromUser: Boolean,
    val imageUri: Uri? = null,       // URI reference only — decode to Bitmap at render time
    val extractedRecords: List<ParsedAttendance> = emptyList(),
    val isLoading: Boolean = false
)

/**
 * Confirmation state for database edits
 */
sealed class ConfirmationState {
    object None : ConfirmationState()
    data class FirstConfirmation(val records: List<ParsedAttendance>) : ConfirmationState()
    data class SecondConfirmation(val records: List<ParsedAttendance>) : ConfirmationState()
}

/**
 * UI State for AI Assistant
 */
@androidx.compose.runtime.Stable
data class AIAssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val confirmationState: ConfirmationState = ConfirmationState.None,
    val apiKeyMissing: Boolean = false,
    val currentSessionId: String? = null,
    val activePlatform: AIPlatform = AIPlatform.GEMINI
)

/**
 * ViewModel for the AI Assistant screen.
 *
 * Injected via Hilt (@HiltViewModel) so the full Hilt graph is used.
 * Supports persistent chat sessions — messages are saved to Room so they
 * survive app restarts, mirroring the ChatGPT-style UX.
 */
@HiltViewModel
class AIAssistantViewModel @Inject constructor(
    private val attendanceDao: AttendanceDao,
    private val chatSessionDao: ChatSessionDao,
    @param:ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AIAssistantUiState(activePlatform = AIPreferences.getPlatform(context))
    )
    val uiState: StateFlow<AIAssistantUiState> = _uiState.asStateFlow()

    private data class ServiceCacheKey(
        val platform: AIPlatform,
        val apiKey: String,
        val temperature: Float,
        val maxTokens: Int,
        val sessionId: String?
    )

    private var isSessionLoading = false
    private var loadSessionJob: Job? = null
    private var activeRequestJob: Job? = null
    private var cachedServiceKey: ServiceCacheKey? = null
    private var cachedService: AIService? = null

    private val uid: String
        get() = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned"

    private fun invalidateCachedService() {
        cachedServiceKey = null
        cachedService = null
    }

    private fun getAiService(): AIService? {
        val platform    = AIPreferences.getPlatform(context)
        val apiKey      = AIPreferences.getApiKey(context).trim()
        val temperature = AIPreferences.getTemperature(context)
        val maxTokens   = AIPreferences.getMaxTokens(context)
        val sessionId   = _uiState.value.currentSessionId

        if (apiKey.isBlank()) {
            invalidateCachedService()
            return null
        }

        val key = ServiceCacheKey(platform, apiKey, temperature, maxTokens, sessionId)
        val existing = cachedService
        if (existing != null && cachedServiceKey == key) {
            return existing
        }

        val created = AIServiceFactory.create(platform, apiKey, temperature, maxTokens)
        if (created != null) {
            cachedServiceKey = key
            cachedService = created
        } else {
            invalidateCachedService()
        }
        return created
    }

    init {
        val sessionId = savedStateHandle.get<String>("sessionId")
        if (sessionId != null) {
            loadSession(sessionId)
        } else {
            refreshAiServiceState()
        }
    }

    fun refreshAiServiceState() {
        val platform = AIPreferences.getPlatform(context)
        val service = getAiService()
        val isMissing = service == null
        _uiState.update {
            it.copy(
                activePlatform = platform,
                apiKeyMissing = isMissing
            )
        }

        val state = _uiState.value
        if (!isMissing && !isSessionLoading && state.currentSessionId == null && state.messages.isEmpty()) {
            addMessage(ChatMessage(
                content = "👋 Hi! I'm your AI assistant. I can help you with:\n\n" +
                        "• Understanding your attendance data\n" +
                        "• Processing photos of attendance sheets\n" +
                        "• Adding records to your database (with confirmation)\n\n" +
                        "Just send me a message or share an image!",
                isFromUser = false
            ))
        }
    }

    /** Switch the active AI provider and refresh service availability. */
    fun switchPlatform(platform: AIPlatform) {
        invalidateCachedService()
        AIPreferences.setPlatform(context, platform)
        refreshAiServiceState()
    }

    /** Dismiss the transient error banner. */
    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    /** Load an existing session and its messages from DB */
    fun loadSession(sessionId: String) {
        loadSessionJob?.cancel()
        invalidateCachedService()
        isSessionLoading = true
        val platform = AIPreferences.getPlatform(context)
        val isMissing = getAiService() == null
        _uiState.update {
            it.copy(
                currentSessionId = sessionId,
                apiKeyMissing = isMissing,
                activePlatform = platform,
                error = null
            )
        }
        loadSessionJob = viewModelScope.launch {
            try {
                val messages = chatSessionDao.getMessages(sessionId).map { entity ->
                    ChatMessage(
                        id = entity.id,
                        content = entity.content,
                        isFromUser = entity.isFromUser,
                        imageUri = entity.imageUriString?.let { Uri.parse(it) }
                    )
                }
                _uiState.update {
                    it.copy(
                        messages = messages,
                        currentSessionId = sessionId,
                        apiKeyMissing = getAiService() == null,
                        activePlatform = AIPreferences.getPlatform(context)
                    )
                }
            } finally {
                isSessionLoading = false
            }
        }
    }

    /** Start a completely new session, clearing the current messages */
    fun startNewSession() {
        loadSessionJob?.cancel()
        activeRequestJob?.cancel()
        invalidateCachedService()
        isSessionLoading = false
        _uiState.update {
            it.copy(
                messages = emptyList(),
                isLoading = false,
                error = null,
                currentSessionId = null,
                confirmationState = ConfirmationState.None
            )
        }
        refreshAiServiceState()
    }

    /** Delete a session and all its messages from the DB */
    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            chatSessionDao.deleteMessagesForSession(sessionId)
            chatSessionDao.deleteSession(sessionId)
            if (_uiState.value.currentSessionId == sessionId) {
                invalidateCachedService()
                _uiState.update { it.copy(currentSessionId = null) }
            }
        }
    }

    /** Delete all sessions and their messages for the given user. */
    fun clearAllSessions(userId: String) {
        viewModelScope.launch {
            val sessions = chatSessionDao.getAllSessions(userId).first()
            sessions.forEach { session ->
                chatSessionDao.deleteMessagesForSession(session.id)
            }
            chatSessionDao.clearAllSessions(userId)
            if (userId == uid) {
                invalidateCachedService()
                _uiState.update { it.copy(currentSessionId = null) }
            }
        }
    }

    private suspend fun ensureSession(firstUserMessage: String): String {
        val existing = _uiState.value.currentSessionId
        if (existing != null) {
            // Update lastMessageAt
            chatSessionDao.getSession(existing)?.let {
                chatSessionDao.updateSession(it.copy(lastMessageAt = System.currentTimeMillis()))
            }
            return existing
        }
        val newId = UUID.randomUUID().toString()
        val title = firstUserMessage.trim().take(40).let { if (it.length == 40) "$it…" else it }
        chatSessionDao.insertSession(ChatSession(
            id = newId,
            userId = uid,
            title = title,
            createdAt = System.currentTimeMillis(),
            lastMessageAt = System.currentTimeMillis()
        ))
        cachedServiceKey = cachedServiceKey?.let { key ->
            if (key.sessionId == null) key.copy(sessionId = newId) else key
        }
        _uiState.update { it.copy(currentSessionId = newId) }
        return newId
    }

    private suspend fun persistMessage(sessionId: String, message: ChatMessage) {
        if (message.isLoading) return  // don't persist transient loading bubbles
        chatSessionDao.insertMessage(ChatMessageEntity(
            id = message.id,
            sessionId = sessionId,
            userId = uid,
            content = message.content,
            isFromUser = message.isFromUser,
            imageUriString = message.imageUri?.toString(),
            createdAt = System.currentTimeMillis()
        ))
    }

    fun sendMessage(text: String) {
        if (_uiState.value.isLoading || text.isBlank()) return
        val service = getAiService()
        if (service == null) {
            val platform = AIPreferences.getPlatform(context)
            _uiState.update {
                it.copy(
                    activePlatform = platform,
                    apiKeyMissing = true,
                    error = "No API key configured for ${platform.displayName}. Please add your key in AI Settings."
                )
            }
            return
        }

        val userMsg = ChatMessage(content = text, isFromUser = true)
        val loadingMsg = ChatMessage(content = "Thinking...", isFromUser = false, isLoading = true)
        _uiState.update { it.copy(isLoading = true, error = null) }
        addMessage(userMsg)
        addMessage(loadingMsg)

        activeRequestJob = viewModelScope.launch {
            try {
                val sessionId = ensureSession(text)
                persistMessage(sessionId, userMsg)

                val contextualPrompt = buildContextualPrompt(text)
                val response = service.sendMessage(contextualPrompt)
                handleAiResponse(sessionId, response)
            } catch (e: CancellationException) {
                removeLoadingMessage()
                throw e
            } catch (e: Exception) {
                removeLoadingMessage()
                val errText = e.message ?: "Unexpected error occurred."
                _uiState.update { it.copy(error = errText) }
                addMessage(ChatMessage(content = "❌ $errText", isFromUser = false))
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    /**
     * Send a message with an image identified by its [imageUri].
     * The actual Bitmap decoding is done inside the coroutine, not stored in state.
     */
    fun sendMessageWithImage(text: String, imageUri: Uri, resolveBitmap: suspend (Uri) -> android.graphics.Bitmap?) {
        if (_uiState.value.isLoading) return
        val service = getAiService()
        if (service == null) {
            val platform = AIPreferences.getPlatform(context)
            _uiState.update {
                it.copy(
                    activePlatform = platform,
                    apiKeyMissing = true,
                    error = "No API key configured for ${platform.displayName}. Please add your key in AI Settings."
                )
            }
            return
        }
        val messageText = text.ifBlank { "Please analyze this attendance sheet" }
        val userMsg = ChatMessage(content = messageText, isFromUser = true, imageUri = imageUri)
        val loadingMsg = ChatMessage(content = "Analyzing image...", isFromUser = false, isLoading = true)
        _uiState.update { it.copy(isLoading = true, error = null) }
        addMessage(userMsg)
        addMessage(loadingMsg)

        activeRequestJob = viewModelScope.launch {
            try {
                val sessionId = ensureSession(messageText)
                persistMessage(sessionId, userMsg)

                val bitmap = withContext(Dispatchers.IO) {
                    resolveBitmap(imageUri)
                }
                val response = if (bitmap != null) {
                    val contextualPrompt = buildContextualPrompt(messageText)
                    service.sendMessageWithImage(contextualPrompt, bitmap)
                } else {
                    AIResponse.Error("Could not decode the selected image.")
                }
                handleAiResponse(sessionId, response)
            } catch (e: CancellationException) {
                removeLoadingMessage()
                throw e
            } catch (e: Exception) {
                removeLoadingMessage()
                val errText = e.message ?: "Unexpected error occurred."
                _uiState.update { it.copy(error = errText) }
                addMessage(ChatMessage(content = "❌ $errText", isFromUser = false))
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    private suspend fun handleAiResponse(sessionId: String, response: AIResponse) {
        when (response) {
            is AIResponse.Success -> {
                removeLoadingMessage()
                val aiMsg = ChatMessage(
                    content = response.message,
                    isFromUser = false,
                    extractedRecords = response.extractedRecords
                )
                addMessage(aiMsg)
                persistMessage(sessionId, aiMsg)
                if (response.extractedRecords.isNotEmpty()) {
                    promptFirstConfirmation(response.extractedRecords)
                }
            }
            is AIResponse.Error -> {
                removeLoadingMessage()
                _uiState.update { it.copy(error = response.message) }
                val errMsg = ChatMessage(content = "❌ ${response.message}", isFromUser = false)
                addMessage(errMsg)
                persistMessage(sessionId, errMsg)
            }
        }
    }

    private fun promptFirstConfirmation(records: List<ParsedAttendance>) {
        _uiState.update { it.copy(confirmationState = ConfirmationState.FirstConfirmation(records)) }
        addMessage(ChatMessage(
            content = "📋 I found ${records.size} attendance record(s). Would you like to add them to your database?",
            isFromUser = false
        ))
    }

    fun onFirstConfirmation() {
        val state = _uiState.value.confirmationState
        if (state is ConfirmationState.FirstConfirmation) {
            _uiState.update { it.copy(confirmationState = ConfirmationState.SecondConfirmation(state.records)) }
            addMessage(ChatMessage(
                content = "⚠️ **Final Confirmation**\n\nYou're about to add ${state.records.size} record(s):\n\n" +
                        state.records.take(5).joinToString("\n") { "• ${it.dateStr}: ${it.timeInStr} - ${it.timeOutStr}" } +
                        (if (state.records.size > 5) "\n...and ${state.records.size - 5} more" else "") +
                        "\n\nThis action cannot be undone. Are you sure?",
                isFromUser = false
            ))
        }
    }

    fun onSecondConfirmation() {
        val state = _uiState.value.confirmationState
        if (state is ConfirmationState.SecondConfirmation) {
            viewModelScope.launch {
                val records = state.records.map { parsed ->
                    com.example.presentmate.db.AttendanceRecord(userId = uid,
                        date = parsed.date,
                        timeIn = parsed.timeIn,
                        timeOut = parsed.timeOut
                    )
                }
                attendanceDao.insertAll(records)
                _uiState.update { it.copy(confirmationState = ConfirmationState.None) }
                addMessage(ChatMessage(
                    content = "✅ Successfully added ${records.size} record(s) to your database!",
                    isFromUser = false
                ))
            }
        }
    }

    fun onCancelConfirmation() {
        _uiState.update { it.copy(confirmationState = ConfirmationState.None) }
        addMessage(ChatMessage(content = "❌ Operation cancelled. No records were added.", isFromUser = false))
    }

    /**
     * Persist imported CSV attendance records and post a confirmation summary in chat.
     */
    fun importCsvRecords(
        newRecords: List<AttendanceRecord>,
        duplicateCount: Int,
        skippedCount: Int
    ) {
        if (newRecords.isEmpty()) {
            reportCsvImportMessage(
                text = buildString {
                    append("📄 No new records were imported.")
                    if (duplicateCount > 0) {
                        append(" $duplicateCount duplicate${if (duplicateCount != 1) "s" else ""} skipped.")
                    }
                    if (skippedCount > 0) {
                        append(" $skippedCount malformed row${if (skippedCount != 1) "s" else ""} skipped.")
                    }
                }
            )
            return
        }

        viewModelScope.launch {
            try {
                val currentUid = uid
                val recordsToSave = newRecords.map { it.copy(userId = currentUid) }
                withContext(Dispatchers.IO) {
                    attendanceDao.insertAll(recordsToSave)
                }
                val sessionId = ensureSession("CSV Import")
                val summary = buildString {
                    append("✅ Imported **${recordsToSave.size}** attendance record${if (recordsToSave.size != 1) "s" else ""} from CSV.")
                    if (duplicateCount > 0) {
                        append("\n• Skipped $duplicateCount duplicate${if (duplicateCount != 1) "s" else ""}")
                    }
                    if (skippedCount > 0) {
                        append("\n• Skipped $skippedCount malformed row${if (skippedCount != 1) "s" else ""}")
                    }
                }
                val msg = ChatMessage(content = summary, isFromUser = false)
                addMessage(msg)
                persistMessage(sessionId, msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportCsvImportMessage(
                    text = "Failed to save imported CSV records: ${e.message ?: "Unknown error"}",
                    isError = true
                )
            }
        }
    }

    /**
     * Post a CSV import status or error message directly into chat, optionally showing the error banner.
     */
    fun reportCsvImportMessage(text: String, isError: Boolean = false) {
        val formatted = if (isError && !text.startsWith("❌")) "❌ $text" else text
        if (isError) {
            _uiState.update { it.copy(error = text) }
        }
        val msg = ChatMessage(content = formatted, isFromUser = false)
        addMessage(msg)
        viewModelScope.launch {
            try {
                val sessionId = ensureSession("CSV Import")
                persistMessage(sessionId, msg)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Message is already visible in UI state
            }
        }
    }

    private fun addMessage(message: ChatMessage) {
        _uiState.update { state -> state.copy(messages = state.messages + message) }
    }

    private fun removeLoadingMessage() {
        _uiState.update { state -> state.copy(messages = state.messages.filterNot { it.isLoading }) }
    }

    private suspend fun buildContextualPrompt(userText: String): String {
        return withContext(Dispatchers.IO) {
            val allRecords = attendanceDao.getAllRecordsNonFlow(uid).take(50)
            if (allRecords.isNotEmpty()) {
                val zoneId = ZoneId.systemDefault()
                val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
                val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
                val dataStr = allRecords.joinToString(separator = "\n") {
                    val dateStr = Instant.ofEpochMilli(it.date).atZone(zoneId).toLocalDate().format(dateFmt)
                    val timeInStr = Instant.ofEpochMilli(it.timeIn ?: it.date).atZone(zoneId).toLocalTime().format(timeFmt)
                    val timeOutStr = it.timeOut?.let { t ->
                        Instant.ofEpochMilli(t).atZone(zoneId).toLocalTime().format(timeFmt)
                    } ?: "Ongoing"
                    "${dateStr}: ${timeInStr} - ${timeOutStr}"
                }
                "[System Context: Here is the user's latest attendance data for reference (up to 50 records). Do not invent or hallucinate records outside this list:\n$dataStr]\n\nUser Message: $userText"
            } else {
                userText
            }
        }
    }
}
