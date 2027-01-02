package com.example.presentmate.ai

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream

private const val SYSTEM_PROMPT = """
You are an AI assistant for PresentMate, an attendance tracking app. Help users:
1. Understand their attendance data
2. Process attendance sheets (extract date, time in, time out)
3. Answer questions about their schedule

When you find attendance data, format it as:
[ATTENDANCE_DATA]
DATE: YYYY-MM-DD, IN: HH:MM, OUT: HH:MM
[/ATTENDANCE_DATA]

Never invent or hallucinate attendance records; if no attendance records are provided in context, clearly say so. Always ask confirmation before suggesting database edits. Be concise and friendly.
"""

private data class HttpCallResult(val response: AIResponse, val statusCode: Int? = null)

// ─── OpenRouter ────────────────────────────────────────────────────────────────
class OpenRouterService(private val apiKey: String, private val temperature: Float, private val maxTokens: Int) : AIService {
    private val models = listOf(
        "meta-llama/llama-3.2-3b-instruct:free",
        "google/gemma-2-9b-it:free",
        "mistralai/mistral-7b-instruct:free"
    )

    override suspend fun sendMessage(message: String): AIResponse = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            return@withContext AIResponse.Error("OpenRouter API key is missing. Please add it in Settings.")
        }
        var lastResponse: AIResponse = AIResponse.Error("No OpenRouter models succeeded.")
        for (modelName in models) {
            val result = withApiRetry {
                callChatApi(
                    url = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = trimmedKey,
                    model = modelName,
                    systemPrompt = SYSTEM_PROMPT,
                    userMessage = message,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    extraHeaders = mapOf("HTTP-Referer" to "https://presentmate.app")
                )
            }
            if (result.response is AIResponse.Success) {
                return@withContext result.response
            }
            if (result.statusCode == 401 || result.statusCode == 403) {
                return@withContext result.response
            }
            lastResponse = result.response
        }
        lastResponse
    }

    override suspend fun sendMessageWithImage(message: String, image: Bitmap): AIResponse =
        AIResponse.Error("Image analysis is not supported with OpenRouter in this version. Please switch to Gemini for image processing.")
}

// ─── Groq ──────────────────────────────────────────────────────────────────────
class GroqService(private val apiKey: String, private val temperature: Float, private val maxTokens: Int) : AIService {
    override suspend fun sendMessage(message: String): AIResponse = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            return@withContext AIResponse.Error("Groq API key is missing. Please add it in Settings.")
        }
        withApiRetry {
            callChatApi(
                url = "https://api.groq.com/openai/v1/chat/completions",
                apiKey = trimmedKey,
                model = "llama-3.3-70b-versatile",
                systemPrompt = SYSTEM_PROMPT,
                userMessage = message,
                temperature = temperature,
                maxTokens = maxTokens
            )
        }.response
    }

    override suspend fun sendMessageWithImage(message: String, image: Bitmap): AIResponse =
        AIResponse.Error("Image analysis is not supported with Groq. Please switch to Gemini for image processing.")
}

// ─── Cohere ────────────────────────────────────────────────────────────────────
class CohereService(private val apiKey: String, private val temperature: Float, private val maxTokens: Int) : AIService {
    override suspend fun sendMessage(message: String): AIResponse = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            return@withContext AIResponse.Error("Cohere API key is missing. Please add it in Settings.")
        }
        withApiRetry {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("https://api.cohere.com/v2/chat")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 60_000
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $trimmedKey")
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Connection", "Keep-Alive")
                    setRequestProperty("Accept-Encoding", "gzip")
                    doOutput = true
                }

                val body = JSONObject().apply {
                    put("model", "command-r-08-2024")
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", SYSTEM_PROMPT.trim())
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", message)
                        })
                    })
                    put("temperature", temperature.toDouble())
                    put("max_tokens", maxTokens)
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }

                val code = conn.responseCode
                if (code == 200) {
                    val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                        GZIPInputStream(conn.inputStream)
                    } else conn.inputStream
                    val response = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(response)
                    val content = json.optJSONObject("message")
                        ?.optJSONArray("content")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        ?.takeIf { it.isNotBlank() }
                        ?: return@withApiRetry HttpCallResult(
                            AIResponse.Error("Cohere returned an empty response."),
                            code
                        )
                    val records = parseAttendanceData(content)
                    HttpCallResult(AIResponse.Success(message = content, extractedRecords = records), code)
                } else {
                    val errorRaw = readErrorBody(conn)
                    val parsedError = extractErrorMessage(errorRaw)
                    val displayMessage = when (code) {
                        429 -> "Rate limit exceeded. Please wait a moment before trying again.\n\nDetails: $parsedError"
                        401, 403 -> "Invalid or unauthorized API key ($code). Please check your key in Settings."
                        else -> "Cohere API Error $code: $parsedError"
                    }
                    HttpCallResult(AIResponse.Error(displayMessage), code)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                HttpCallResult(AIResponse.Error("Failed to reach Cohere: ${e.message}"))
            } finally {
                conn?.disconnect()
            }
        }.response
    }

    override suspend fun sendMessageWithImage(message: String, image: Bitmap): AIResponse =
        AIResponse.Error("Image analysis is not supported with Cohere. Please switch to Gemini for image processing.")
}

// ─── Shared HTTP helper ────────────────────────────────────────────────────────
private suspend fun callChatApi(
    url: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    userMessage: String,
    temperature: Float,
    maxTokens: Int,
    extraHeaders: Map<String, String> = emptyMap()
): HttpCallResult {
    var conn: HttpURLConnection? = null
    return try {
        val trimmedKey = apiKey.trim()
        conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 60_000
            requestMethod = "POST"
            setRequestProperty("Authorization", "Bearer $trimmedKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Connection", "Keep-Alive")
            setRequestProperty("Accept-Encoding", "gzip")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            doOutput = true
        }

        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply { put("role", "system"); put("content", systemPrompt.trim()) })
                put(JSONObject().apply { put("role", "user"); put("content", userMessage) })
            })
            put("temperature", temperature.toDouble())
            put("max_tokens", maxTokens)
        }

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }

        val code = conn.responseCode
        if (code == 200) {
            val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(conn.inputStream)
            } else conn.inputStream

            val responseText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(responseText)
            val content = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: return HttpCallResult(AIResponse.Error("API returned an empty response."), code)
            val records = parseAttendanceData(content)
            HttpCallResult(AIResponse.Success(message = content, extractedRecords = records), code)
        } else {
            val errorRaw = readErrorBody(conn)
            val parsedError = extractErrorMessage(errorRaw)
            val displayMessage = when (code) {
                429 -> "Rate limit exceeded. Please wait a moment before trying again.\n\nDetails: $parsedError"
                401, 403 -> "Invalid or unauthorized API key ($code). Please check your key in Settings."
                else -> "API Error $code: $parsedError"
            }
            HttpCallResult(AIResponse.Error(displayMessage), code)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        HttpCallResult(AIResponse.Error("Network error: ${e.message}"))
    } finally {
        conn?.disconnect()
    }
}

private fun readErrorBody(conn: HttpURLConnection): String {
    val stream = conn.errorStream ?: return ""
    return try {
        val decoded = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
            GZIPInputStream(stream)
        } else stream
        decoded.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}

private suspend fun withApiRetry(block: suspend () -> HttpCallResult): HttpCallResult {
    var currentDelay = 1000L
    var lastResult = HttpCallResult(AIResponse.Error("Unknown fallback error"))

    for (attempt in 1..3) {
        val result = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HttpCallResult(AIResponse.Error("Network error: ${e.message}"))
        }
        lastResult = result

        if (result.response is AIResponse.Error) {
            val isRateLimit = result.statusCode == 429
            val isServerError = result.statusCode != null && result.statusCode in 500..599

            if ((isRateLimit || isServerError) && attempt < 3) {
                delay(currentDelay)
                currentDelay *= 2
                continue
            }
        }
        return result
    }
    return lastResult
}

private fun extractErrorMessage(errorRaw: String): String {
    if (errorRaw.isBlank()) return "Unknown error"
    return try {
        val json = JSONObject(errorRaw)
        val errorObj = json.optJSONObject("error")
        val metadata = errorObj?.optJSONObject("metadata")
        val rawMsg = metadata?.optString("raw")?.takeIf { it.isNotBlank() }
        val errMsg = errorObj?.optString("message")?.takeIf { it.isNotBlank() }
        val errorStr = if (errorObj == null) json.optString("error").takeIf { it.isNotBlank() } else null
        val topMsg = json.optString("message").takeIf { it.isNotBlank() }
        val detailMsg = json.optString("detail").takeIf { it.isNotBlank() }

        rawMsg ?: errMsg ?: errorStr ?: topMsg ?: detailMsg ?: errorRaw.trim().take(200)
    } catch (_: Exception) {
        errorRaw.trim().take(200)
    }
}

internal fun parseAttendanceData(response: String): List<ParsedAttendance> {
    val records = mutableListOf<ParsedAttendance>()
    val pattern = """\[ATTENDANCE_DATA\](.*?)\[/ATTENDANCE_DATA\]""".toRegex(RegexOption.DOT_MATCHES_ALL)
    val linePattern = """DATE:\s*(\d{4}-\d{2}-\d{2}),\s*IN:\s*(\d{2}:\d{2}),\s*OUT:\s*(\d{2}:\d{2})""".toRegex()
    val zoneId = ZoneId.systemDefault()
    pattern.findAll(response).forEach { match ->
        linePattern.findAll(match.groupValues[1]).forEach { m ->
            try {
                val dateStr = m.groupValues[1]
                val timeInStr = m.groupValues[2]
                val timeOutStr = m.groupValues[3]

                val localDate = LocalDate.parse(dateStr)
                val localTimeIn = LocalTime.parse(timeInStr)
                val localTimeOut = LocalTime.parse(timeOutStr)

                val date = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val timeIn = localDate.atTime(localTimeIn).atZone(zoneId).toInstant().toEpochMilli()
                val timeOut = localDate.atTime(localTimeOut).atZone(zoneId).toInstant().toEpochMilli()

                records.add(ParsedAttendance(dateStr, timeInStr, timeOutStr, date, timeIn, timeOut))
            } catch (_: Exception) {
                // Skip malformed entries
            }
        }
    }
    return records
}
