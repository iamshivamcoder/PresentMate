package com.example.presentmate.ai

import android.graphics.Bitmap
import android.util.Base64
import com.example.presentmate.db.AttendanceRecord
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.zip.GZIPInputStream

/**
 * Service for interacting with Google's Gemini AI via the REST generateContent endpoint.
 * Handles multi-turn text chat and image processing for attendance data extraction.
 */
@Suppress("UNUSED_PARAMETER")
class GeminiService internal constructor(
    apiKey: String,
    temperature: Float,
    private val maxTokens: Int,
    private val baseUrl: String
) : AIService {

    constructor(
        apiKey: String,
        temperature: Float = 0.7f,
        maxTokens: Int = 2048
    ) : this(
        apiKey = apiKey,
        temperature = temperature,
        maxTokens = maxTokens,
        baseUrl = BASE_URL
    )

    private val apiKey: String = apiKey.trim()
    private val chatHistory: MutableList<JSONObject> = mutableListOf()

    @Volatile
    var lastModelUsed: String? = null
        private set

    private sealed class GeminiHttpResult {
        data class Success(val text: String, val modelName: String) : GeminiHttpResult()
        data class Error(
            val statusCode: Int?,
            val message: String,
            val rawErrorBody: String = ""
        ) : GeminiHttpResult()
    }

    companion object {
        const val PRIMARY_MODEL = "gemini-helium"
        val MODEL_FALLBACKS = listOf(
            "gemini-helium",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite"
        )

        private val THINKING_MODELS = setOf("gemini-helium", "gemini-4-hydrogen")
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MIN_OUTPUT_TOKENS = 4096
        private const val MAX_HISTORY_TURNS = 20
        private const val MAX_IMAGE_DIMENSION_PX = 1280
        private const val JPEG_QUALITY = 82
        private const val MAX_RETRIES_PER_MODEL = 2

        private const val SYSTEM_PROMPT = """
You are an AI assistant for PresentMate, an attendance tracking app. You help users with:
1. Understanding their attendance data
2. Processing images of attendance sheets to extract records
3. Answering questions about their work schedule

When processing attendance images:
- Extract date, time in, and time out for each row
- Format dates as YYYY-MM-DD
- Format times as HH:MM (24-hour)
- If you find attendance data in an image, output it in this exact format:
  [ATTENDANCE_DATA]
  DATE: YYYY-MM-DD, IN: HH:MM, OUT: HH:MM
  DATE: YYYY-MM-DD, IN: HH:MM, OUT: HH:MM
  [/ATTENDANCE_DATA]
- Never invent or hallucinate attendance records; if no attendance records are provided in context, clearly say so
- Always ask for confirmation before suggesting database edits
- Be helpful, concise, and friendly
"""

        /**
         * Builds the REST generateContent JSON request body.
         * Omits deprecated sampling parameters (temperature, topP, topK) that Gemini 3.x/4.x
         * ignore or reject with HTTP 400, and enforces a minimum output token budget so
         * thinking tokens do not starve the visible response.
         */
        internal fun buildRequestBodyJson(
            contents: JSONArray,
            systemPrompt: String,
            maxOutputTokens: Int,
            modelName: String,
            includeThinkingConfig: Boolean = true
        ): JSONObject {
            val generationConfig = JSONObject().apply {
                put("maxOutputTokens", maxOf(maxOutputTokens, MIN_OUTPUT_TOKENS))
                if (includeThinkingConfig && modelName in THINKING_MODELS) {
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingLevel", "LOW")
                    })
                }
            }

            return JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().apply {
                        put("text", systemPrompt.trim())
                    }))
                })
                put("contents", contents)
                put("generationConfig", generationConfig)
            }
        }

        /**
         * Returns true when an HTTP error represents an authentication or API key problem
         * that should fail fast without retrying or switching models.
         */
        internal fun isApiKeyError(statusCode: Int?, errorBody: String): Boolean {
            if (statusCode == 401 || statusCode == 403) return true
            if (statusCode == 400) {
                return errorBody.contains("API_KEY_INVALID", ignoreCase = true) ||
                    errorBody.contains("API key not valid", ignoreCase = true) ||
                    errorBody.contains("expired", ignoreCase = true) ||
                    errorBody.contains("PERMISSION_DENIED", ignoreCase = true)
            }
            return false
        }

        /**
         * Concatenates all non-thought text parts from candidates[0].content.parts.
         * Returns null when the response is empty, blocked, thinking-only, or malformed.
         */
        internal fun extractResponseText(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            return try {
                val json = JSONObject(responseJson)
                val candidates = json.optJSONArray("candidates") ?: return null
                if (candidates.length() == 0) return null
                val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return null
                val parts = content.optJSONArray("parts") ?: return null
                val text = buildString {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        if (!part.has("text") || part.isNull("text")) continue
                        append(part.optString("text", ""))
                    }
                }
                text.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Extracts a human-readable error message from a Gemini REST API error response.
         */
        internal fun extractApiErrorMessage(statusCode: Int, errorBody: String): String {
            val detail = parseRawErrorDetail(errorBody)
            val detailSuffix = if (detail.isNotBlank()) " Details: $detail" else ""
            val detailOrFallback = detail.ifBlank { "Unknown error" }

            return when (statusCode) {
                400 -> {
                    val isInvalidKey = isApiKeyError(400, errorBody) ||
                        detail.contains("API key", ignoreCase = true)
                    if (isInvalidKey) {
                        "Invalid Gemini API key (400). Please check your key in AI Settings.$detailSuffix"
                    } else {
                        "Bad request (400): $detailOrFallback"
                    }
                }
                401, 403 -> "Invalid or unauthorized Gemini API key ($statusCode). Please check your key in AI Settings.$detailSuffix"
                404 -> "Gemini model unavailable ($statusCode).$detailSuffix"
                429 -> "Gemini rate limit or quota exceeded (429). Please wait and try again.$detailSuffix"
                503 -> "Gemini service is temporarily overloaded (503). Please try again shortly.$detailSuffix"
                else -> "Gemini API error ($statusCode): $detailOrFallback"
            }
        }

        private fun parseRawErrorDetail(errorBody: String): String {
            if (errorBody.isBlank()) return ""
            return try {
                val json = JSONObject(errorBody)
                val errorObj = json.optJSONObject("error")
                val msg = errorObj?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: json.optString("message").takeIf { it.isNotBlank() }
                msg ?: errorBody.trim().take(240)
            } catch (_: Exception) {
                errorBody.trim().take(240)
            }
        }

        private fun extractEmptyResponseMessage(responseJson: String): String {
            if (responseJson.isBlank()) return "Gemini returned an empty response."
            return try {
                val json = JSONObject(responseJson)
                val blockReason = json.optJSONObject("promptFeedback")
                    ?.optString("blockReason")
                    ?.takeIf { it.isNotBlank() }
                if (blockReason != null) {
                    return "Request was blocked by Gemini safety filters (blockReason: $blockReason)."
                }
                val finishReason = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optString("finishReason")
                    ?.takeIf { it.isNotBlank() }
                if (finishReason != null) {
                    "Gemini returned an empty response (finishReason: $finishReason)."
                } else {
                    "Gemini returned an empty response."
                }
            } catch (_: Exception) {
                "Gemini returned an unreadable response."
            }
        }
    }

    /**
     * Performs a lightweight connectivity and API key check against Gemini.
     * Retries a model without thinkingConfig on HTTP 400 and falls back on non-key 400/404,
     * while failing fast on auth/key errors so invalid keys surface immediately.
     */
    suspend fun testConnection(): AIResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext AIResponse.Error("Gemini API key is missing. Please add it in AI Settings.")
        }
        val contents = JSONArray().put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", "hi")))
            }
        )
        var lastError = "Failed to connect to Gemini."
        for (modelName in MODEL_FALLBACKS) {
            var includeThinking = modelName in THINKING_MODELS
            while (true) {
                val result = executeGenerateContent(
                    modelName = modelName,
                    contents = contents,
                    systemPrompt = "Respond briefly with OK.",
                    maxOutputTokens = MIN_OUTPUT_TOKENS,
                    includeThinkingConfig = includeThinking
                )
                when (result) {
                    is GeminiHttpResult.Success -> {
                        lastModelUsed = result.modelName
                        return@withContext AIResponse.Success("Connected via ${result.modelName}")
                    }
                    is GeminiHttpResult.Error -> {
                        lastError = result.message
                        val code = result.statusCode
                        if (code == -1 || isApiKeyError(code, result.rawErrorBody)) {
                            return@withContext AIResponse.Error(result.message)
                        }
                        if (code == 400 && includeThinking) {
                            includeThinking = false
                            continue
                        }
                        if (code == 400 || code == 404) {
                            break
                        }
                        return@withContext AIResponse.Error(result.message)
                    }
                }
            }
        }
        AIResponse.Error(lastError)
    }

    /**
     * Send a text message to the AI, preserving multi-turn chat history within this service instance.
     */
    override suspend fun sendMessage(message: String): AIResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext AIResponse.Error("Gemini API key is missing. Please add it in AI Settings.")
        }
        val userParts = JSONArray().put(JSONObject().put("text", message))
        val contents = buildContentsSnapshot(userParts)

        val result = sendWithFallbacks(contents, maxTokens)
        when (result) {
            is GeminiHttpResult.Success -> {
                appendHistoryTurn(userText = message, modelText = result.text)
                AIResponse.Success(
                    message = result.text,
                    extractedRecords = parseAttendanceData(result.text)
                )
            }
            is GeminiHttpResult.Error -> AIResponse.Error(result.message)
        }
    }

    /**
     * Send a message with an image for processing.
     * Resizes large bitmaps to keep payloads bounded and stores only a text placeholder in history.
     */
    override suspend fun sendMessageWithImage(message: String, image: Bitmap): AIResponse =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                return@withContext AIResponse.Error("Gemini API key is missing. Please add it in AI Settings.")
            }

            val prompt = """
$message

If this image contains an attendance sheet or work schedule:
1. Extract all attendance records (date, time in, time out)
2. Format them using the [ATTENDANCE_DATA] tags
3. Summarize what you found

If it's not an attendance sheet, describe what you see.
""".trimIndent()

            val encodedImage = try {
                encodeBitmapToJpegBase64(image)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext AIResponse.Error("Failed to prepare image: ${e.message ?: "Unknown error"}")
            }

            val userParts = JSONArray().apply {
                put(JSONObject().apply {
                    put("inline_data", JSONObject().apply {
                        put("mime_type", "image/jpeg")
                        put("data", encodedImage)
                    })
                })
                put(JSONObject().put("text", prompt))
            }
            val contents = buildContentsSnapshot(userParts)

            val result = sendWithFallbacks(contents, maxTokens)
            when (result) {
                is GeminiHttpResult.Success -> {
                    appendHistoryTurn(
                        userText = "[User attached an image]\n$message",
                        modelText = result.text
                    )
                    AIResponse.Success(
                        message = result.text,
                        extractedRecords = parseAttendanceData(result.text)
                    )
                }
                is GeminiHttpResult.Error -> AIResponse.Error(result.message)
            }
        }

    /**
     * Convert parsed attendance to database records
     */
    fun toAttendanceRecords(parsed: List<ParsedAttendance>): List<AttendanceRecord> {
        return parsed.map {
            AttendanceRecord(
                userId = FirebaseAuth.getInstance().currentUser?.uid ?: "unassigned",
                date = it.date,
                timeIn = it.timeIn,
                timeOut = it.timeOut
            )
        }
    }

    private suspend fun sendWithFallbacks(
        contents: JSONArray,
        requestedMaxTokens: Int
    ): GeminiHttpResult {
        var lastError = GeminiHttpResult.Error(null, "Failed to get response from Gemini.")

        for (modelName in MODEL_FALLBACKS) {
            var retryDelayMs = 1000L
            var includeThinking = modelName in THINKING_MODELS
            var attempt = 1
            while (attempt <= MAX_RETRIES_PER_MODEL) {
                val result = executeGenerateContent(
                    modelName = modelName,
                    contents = contents,
                    systemPrompt = SYSTEM_PROMPT,
                    maxOutputTokens = requestedMaxTokens,
                    includeThinkingConfig = includeThinking
                )
                when (result) {
                    is GeminiHttpResult.Success -> {
                        lastModelUsed = result.modelName
                        return result
                    }
                    is GeminiHttpResult.Error -> {
                        lastError = result
                        val code = result.statusCode
                        // Fail fast only on true key/auth errors or DNS offline host
                        if (code == -1 || isApiKeyError(code, result.rawErrorBody)) {
                            return result
                        }
                        // Retry immediately without thinkingConfig if a thinking model rejects it with 400
                        if (code == 400 && includeThinking) {
                            includeThinking = false
                            continue
                        }
                        // Non-key 400 or model not found: jump immediately to the next fallback model
                        if (code == 400 || code == 404) {
                            break
                        }
                        val isRetryable = code == 429 || code == 503 || (code != null && code in 500..599)
                        if (isRetryable && attempt < MAX_RETRIES_PER_MODEL) {
                            delay(retryDelayMs)
                            retryDelayMs *= 2
                            attempt++
                            continue
                        }
                        // Move on to the next fallback model for transient errors
                        if (isRetryable) {
                            break
                        }
                        return result
                    }
                }
            }
        }
        return lastError
    }

    private fun executeGenerateContent(
        modelName: String,
        contents: JSONArray,
        systemPrompt: String,
        maxOutputTokens: Int,
        includeThinkingConfig: Boolean = true
    ): GeminiHttpResult {
        var conn: HttpURLConnection? = null
        return try {
            val endpoint = "${baseUrl.trimEnd('/')}/$modelName:generateContent"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
                doOutput = true
            }

            val body = buildRequestBodyJson(
                contents = contents,
                systemPrompt = systemPrompt,
                maxOutputTokens = maxOutputTokens,
                modelName = modelName,
                includeThinkingConfig = includeThinkingConfig
            )
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
            }

            val statusCode = conn.responseCode
            if (statusCode in 200..299) {
                val rawResponse = readResponseStream(conn)
                val text = extractResponseText(rawResponse)
                if (text != null) {
                    GeminiHttpResult.Success(text, modelName)
                } else {
                    GeminiHttpResult.Error(statusCode, extractEmptyResponseMessage(rawResponse))
                }
            } else {
                val errorBody = readErrorStream(conn)
                GeminiHttpResult.Error(
                    statusCode = statusCode,
                    message = extractApiErrorMessage(statusCode, errorBody),
                    rawErrorBody = errorBody
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            GeminiHttpResult.Error(
                statusCode = -1,
                message = "No internet connection or Gemini host unreachable."
            )
        } catch (e: IOException) {
            GeminiHttpResult.Error(
                statusCode = null,
                message = "Network error communicating with Gemini: ${e.message ?: "Connection failed"}"
            )
        } catch (e: Exception) {
            GeminiHttpResult.Error(
                statusCode = null,
                message = "Unexpected error communicating with Gemini: ${e.message ?: "Unknown error"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun readResponseStream(conn: HttpURLConnection): String {
        val rawStream = conn.inputStream ?: return ""
        val decodedStream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
            GZIPInputStream(rawStream)
        } else {
            rawStream
        }
        return decodedStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun readErrorStream(conn: HttpURLConnection): String {
        val errorStream = conn.errorStream ?: return ""
        return try {
            val decodedStream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(errorStream)
            } else {
                errorStream
            }
            decodedStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }

    private fun buildContentsSnapshot(userParts: JSONArray): JSONArray {
        return synchronized(chatHistory) {
            val contents = JSONArray()
            val startIdx = chatHistory.indexOfFirst { it.optString("role") == "user" }
            val validHistory = if (startIdx >= 0) {
                chatHistory.subList(startIdx, chatHistory.size).toList()
            } else {
                emptyList()
            }
            // Ensure prior history ends with a "model" turn so appending the new "user" turn alternates roles
            val alternatingHistory = validHistory.dropLastWhile { it.optString("role") != "model" }
            alternatingHistory.forEach { contents.put(it) }
            contents.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", userParts)
                }
            )
            contents
        }
    }

    private fun appendHistoryTurn(userText: String, modelText: String) {
        synchronized(chatHistory) {
            chatHistory.add(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userText)))
                }
            )
            chatHistory.add(
                JSONObject().apply {
                    put("role", "model")
                    put("parts", JSONArray().put(JSONObject().put("text", modelText)))
                }
            )
            while (chatHistory.size > MAX_HISTORY_TURNS) {
                chatHistory.removeAt(0)
            }
            while (chatHistory.isNotEmpty() && chatHistory.first().optString("role") != "user") {
                chatHistory.removeAt(0)
            }
        }
    }

    private fun encodeBitmapToJpegBase64(bitmap: Bitmap): String {
        val scaled = scaleDownIfNeeded(bitmap, MAX_IMAGE_DIMENSION_PX)
        return try {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return bitmap
        val maxSide = maxOf(width, height)
        if (maxSide <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }
}

/**
 * Represents a parsed attendance entry from AI
 */
data class ParsedAttendance(
    val dateStr: String,
    val timeInStr: String,
    val timeOutStr: String,
    val date: Long,
    val timeIn: Long,
    val timeOut: Long
)

/**
 * AI response sealed class
 */
sealed class AIResponse {
    data class Success(
        val message: String,
        val extractedRecords: List<ParsedAttendance> = emptyList()
    ) : AIResponse()

    data class Error(val message: String) : AIResponse()
}
