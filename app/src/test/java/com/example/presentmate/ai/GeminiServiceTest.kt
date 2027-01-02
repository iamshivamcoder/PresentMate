package com.example.presentmate.ai

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * JVM unit tests for [GeminiService] REST payload construction, response/error parsing,
 * and end-to-end HTTP fallback/retry behavior via [MockWebServer].
 * Uses Robolectric so org.json classes run against the Android implementation instead of stubs.
 */
@RunWith(RobolectricTestRunner::class)
class GeminiServiceTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createService(
        apiKey: String = "test-api-key",
        temperature: Float = 0.7f,
        maxTokens: Int = 512
    ): GeminiService {
        val baseUrl = server.url("/v1beta/models").toString().trimEnd('/')
        return GeminiService(
            apiKey = apiKey,
            temperature = temperature,
            maxTokens = maxTokens,
            baseUrl = baseUrl
        )
    }

    private fun successBody(text: String, includeThought: Boolean = false): String {
        val parts = JSONArray().apply {
            if (includeThought) {
                put(JSONObject().put("thought", true).put("text", "Internal chain of thought"))
            }
            put(JSONObject().put("text", text))
        }
        return JSONObject().put(
            "candidates",
            JSONArray().put(
                JSONObject()
                    .put("content", JSONObject().put("parts", parts))
                    .put("finishReason", "STOP")
            )
        ).toString()
    }

    @Test
    fun primaryModelAndFallbacks_matchExpectedOrder() {
        assertEquals("gemini-helium", GeminiService.PRIMARY_MODEL)
        assertEquals(
            listOf(
                "gemini-helium",
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite"
            ),
            GeminiService.MODEL_FALLBACKS
        )
    }

    @Test
    fun buildRequestBodyJson_omitsSamplingParamsAndFloorsMaxOutputTokens() {
        val contents = JSONArray().put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", "Hello")))
            }
        )

        val body = GeminiService.buildRequestBodyJson(
            contents = contents,
            systemPrompt = "  You are helpful.  ",
            maxOutputTokens = 512,
            modelName = GeminiService.PRIMARY_MODEL
        )

        assertFalse(body.has("system_instruction"))
        val systemText = body.getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        assertEquals("You are helpful.", systemText)

        assertEquals(1, body.getJSONArray("contents").length())

        val genConfig = body.getJSONObject("generationConfig")
        assertFalse(genConfig.has("temperature"))
        assertFalse(genConfig.has("topP"))
        assertFalse(genConfig.has("topK"))
        assertFalse(genConfig.has("top_p"))
        assertFalse(genConfig.has("top_k"))
        assertEquals(4096, genConfig.getInt("maxOutputTokens"))

        val thinkingConfig = genConfig.optJSONObject("thinkingConfig")
        assertNotNull(thinkingConfig)
        assertEquals("LOW", thinkingConfig?.getString("thinkingLevel"))

        val hydrogenBody = GeminiService.buildRequestBodyJson(
            contents = contents,
            systemPrompt = "System",
            maxOutputTokens = 1024,
            modelName = "gemini-4-hydrogen"
        )
        assertEquals(
            "LOW",
            hydrogenBody.getJSONObject("generationConfig")
                .optJSONObject("thinkingConfig")
                ?.getString("thinkingLevel")
        )
    }

    @Test
    fun buildRequestBodyJson_respectsHigherMaxOutputTokensAndOmitsThinkingForFallbackOrDisabledFlag() {
        val contents = JSONArray()

        val fallbackBody = GeminiService.buildRequestBodyJson(
            contents = contents,
            systemPrompt = "System",
            maxOutputTokens = 8192,
            modelName = "gemini-3.8-flash"
        )
        val fallbackGenConfig = fallbackBody.getJSONObject("generationConfig")
        assertEquals(8192, fallbackGenConfig.getInt("maxOutputTokens"))
        assertFalse(fallbackGenConfig.has("temperature"))
        assertFalse(fallbackGenConfig.has("thinkingConfig"))

        val disabledThinkingBody = GeminiService.buildRequestBodyJson(
            contents = contents,
            systemPrompt = "System",
            maxOutputTokens = 2048,
            modelName = GeminiService.PRIMARY_MODEL,
            includeThinkingConfig = false
        )
        assertFalse(disabledThinkingBody.getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun extractResponseText_skipsThoughtPartsAndConcatenatesRegularText() {
        val responseJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "thought": true, "text": "Internal reasoning..." },
                      { "text": "Hello " },
                      { "thought": true, "text": "More thinking" },
                      { "text": "world!" }
                    ]
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()

        assertEquals("Hello world!", GeminiService.extractResponseText(responseJson))
    }

    @Test
    fun extractResponseText_returnsNullForThoughtOnlyOrEmptyOrBlockedCandidates() {
        val thoughtOnly = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "thought": true, "text": "Only reasoning" }
                    ]
                  },
                  "finishReason": "MAX_TOKENS"
                }
              ]
            }
        """.trimIndent()
        val emptyCandidates = """{ "candidates": [] }"""
        val blockedPrompt = """{ "promptFeedback": { "blockReason": "SAFETY" } }"""
        val blankText = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "   " }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        assertNull(GeminiService.extractResponseText(thoughtOnly))
        assertNull(GeminiService.extractResponseText(emptyCandidates))
        assertNull(GeminiService.extractResponseText(blockedPrompt))
        assertNull(GeminiService.extractResponseText(blankText))
        assertNull(GeminiService.extractResponseText("not json"))
        assertNull(GeminiService.extractResponseText(""))
    }

    @Test
    fun extractApiErrorMessage_formatsHttpErrorsCleanly() {
        val e401 = GeminiService.extractApiErrorMessage(
            401,
            """{"error":{"code":401,"message":"Request had invalid authentication credentials."}}"""
        )
        assertTrue(e401.contains("401"))
        assertTrue(e401.contains("API key", ignoreCase = true))
        assertTrue(e401.contains("invalid authentication credentials"))

        val e403 = GeminiService.extractApiErrorMessage(
            403,
            """{"error":{"code":403,"message":"Permission denied"}}"""
        )
        assertTrue(e403.contains("403"))
        assertTrue(e403.contains("Permission denied"))

        val e404 = GeminiService.extractApiErrorMessage(
            404,
            """{"error":{"code":404,"message":"Model not found"}}"""
        )
        assertTrue(e404.contains("404"))
        assertTrue(e404.contains("Model not found"))

        val e429 = GeminiService.extractApiErrorMessage(
            429,
            """{"error":{"code":429,"message":"Quota exceeded"}}"""
        )
        assertTrue(e429.contains("429"))
        assertTrue(e429.contains("Quota exceeded"))

        val e503 = GeminiService.extractApiErrorMessage(
            503,
            """{"error":{"code":503,"message":"The model is overloaded"}}"""
        )
        assertTrue(e503.contains("503"))
        assertTrue(e503.contains("overloaded"))

        val e400InvalidKey = GeminiService.extractApiErrorMessage(
            400,
            """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}"""
        )
        assertTrue(e400InvalidKey.contains("Invalid Gemini API key"))
        assertTrue(e400InvalidKey.contains("400"))

        val e400Expired = GeminiService.extractApiErrorMessage(
            400,
            """{"error":{"code":400,"message":"API key expired. Please renew the API key."}}"""
        )
        assertTrue(e400Expired.contains("Invalid Gemini API key"))
        assertTrue(GeminiService.isApiKeyError(400, """{"error":{"status":"PERMISSION_DENIED"}}"""))

        val e503PlainText = GeminiService.extractApiErrorMessage(503, "Temporarily unavailable")
        assertTrue(e503PlainText.contains("503"))
        assertTrue(e503PlainText.contains("Temporarily unavailable"))
    }

    @Test
    fun sendMessage_sendsExpectedRequestHeadersAndBodyAndFiltersThoughts() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Hi Shivam!", includeThought = true)))

        val service = createService(apiKey = "fake-test-key-001", maxTokens = 512)
        val response = service.sendMessage("Hello Gemini")

        assertTrue(response is AIResponse.Success)
        assertEquals("Hi Shivam!", (response as AIResponse.Success).message)
        assertEquals("gemini-helium", service.lastModelUsed)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1beta/models/gemini-helium:generateContent", request.path)
        assertEquals("fake-test-key-001", request.getHeader("x-goog-api-key"))

        val json = JSONObject(request.body.readUtf8())
        assertTrue(json.has("systemInstruction"))
        assertFalse(json.has("system_instruction"))
        val genConfig = json.getJSONObject("generationConfig")
        assertEquals(4096, genConfig.getInt("maxOutputTokens"))
        assertFalse(genConfig.has("temperature"))
        assertFalse(genConfig.has("topP"))
        assertFalse(genConfig.has("topK"))
        assertEquals("LOW", genConfig.getJSONObject("thinkingConfig").getString("thinkingLevel"))
    }

    @Test
    fun sendMessage_http400ThinkingConfig_retriesSameModelWithoutThinkingAndSucceeds() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"code":400,"message":"Unknown name \"thinkingConfig\" at generation_config"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Recovered without thinkingConfig")))

        val service = createService()
        val response = service.sendMessage("Check schedule")

        assertTrue(response is AIResponse.Success)
        assertEquals("Recovered without thinkingConfig", (response as AIResponse.Success).message)
        assertEquals("gemini-helium", service.lastModelUsed)
        assertEquals(2, server.requestCount)

        val firstReq = server.takeRequest()
        assertEquals("/v1beta/models/gemini-helium:generateContent", firstReq.path)
        assertTrue(JSONObject(firstReq.body.readUtf8()).getJSONObject("generationConfig").has("thinkingConfig"))

        val secondReq = server.takeRequest()
        assertEquals("/v1beta/models/gemini-helium:generateContent", secondReq.path)
        assertFalse(JSONObject(secondReq.body.readUtf8()).getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun sendMessage_http400AfterRemovingThinking_fallsBackToNextModel() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"Invalid field"}}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"Still unsupported"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Answered by 4 Hydrogen")))

        val service = createService()
        val response = service.sendMessage("Ping")

        assertTrue(response is AIResponse.Success)
        assertEquals("Answered by 4 Hydrogen", (response as AIResponse.Success).message)
        assertEquals("gemini-4-hydrogen", service.lastModelUsed)
        assertEquals(3, server.requestCount)

        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", server.takeRequest().path)
    }

    @Test
    fun sendMessage_http404_fallsBackToGemini4Hydrogen() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(404).setBody("""{"error":{"code":404,"message":"models/gemini-helium not found"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Fallback OK")))

        val service = createService()
        val response = service.sendMessage("Hi")

        assertTrue(response is AIResponse.Success)
        assertEquals("Fallback OK", (response as AIResponse.Success).message)
        assertEquals("gemini-4-hydrogen", service.lastModelUsed)
        assertEquals(2, server.requestCount)
        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", server.takeRequest().path)
    }

    @Test
    fun sendMessage_http503_retriesSameModelThenFallsBackCleanly() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":503,"message":"Overloaded"}}"""))
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":503,"message":"Still overloaded"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Fallback after 503")))

        val service = createService()
        val response = service.sendMessage("Retry test")

        assertTrue(response is AIResponse.Success)
        assertEquals("Fallback after 503", (response as AIResponse.Success).message)
        assertEquals("gemini-4-hydrogen", service.lastModelUsed)
        assertEquals(3, server.requestCount)
        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", server.takeRequest().path)
    }

    @Test
    fun sendMessage_http400ApiKeyInvalidAnd403AndExpired_failFastSingleRequest() = runTest {
        val cases = listOf(
            400 to """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""",
            400 to """{"error":{"code":400,"message":"API key expired."}}""",
            400 to """{"error":{"code":400,"status":"PERMISSION_DENIED","message":"Denied"}}""",
            403 to """{"error":{"code":403,"message":"Forbidden"}}"""
        )

        for ((code, body) in cases) {
            val localServer = MockWebServer()
            localServer.start()
            try {
                localServer.enqueue(MockResponse().setResponseCode(code).setBody(body))
                val svc = GeminiService(
                    apiKey = "bad-key",
                    temperature = 0.7f,
                    maxTokens = 512,
                    baseUrl = localServer.url("/v1beta/models").toString().trimEnd('/')
                )
                val response = svc.sendMessage("Hello")
                assertTrue("Expected error for HTTP $code", response is AIResponse.Error)
                assertEquals("Expected fail-fast single request for HTTP $code", 1, localServer.requestCount)
                assertTrue((response as AIResponse.Error).message.contains(code.toString()))
            } finally {
                localServer.shutdown()
            }
        }
    }

    @Test
    fun sendMessage_multiTurnHistoryPersistsAcrossTurnsAndExcludesFailedTurns() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("First answer")))
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":403,"message":"Denied"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("Third answer")))

        val service = createService()
        assertTrue(service.sendMessage("First question") is AIResponse.Success)
        assertTrue(service.sendMessage("Failed question") is AIResponse.Error)
        assertTrue(service.sendMessage("Follow up") is AIResponse.Success)

        server.takeRequest()
        server.takeRequest()
        val thirdReqJson = JSONObject(server.takeRequest().body.readUtf8())
        val contents = thirdReqJson.getJSONArray("contents")

        assertEquals(3, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("First question", contents.getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals("First answer", contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("text"))
        assertEquals("user", contents.getJSONObject(2).getString("role"))
        assertEquals("Follow up", contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getString("text"))
    }

    @Test
    fun sendMessage_blockedAndEmptyResponses_reportBlockAndFinishReason() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"content":{"parts":[{"thought":true,"text":"thinking"}]},"finishReason":"MAX_TOKENS"}]}"""
            )
        )

        val service = createService()

        val blocked = service.sendMessage("blocked prompt")
        assertTrue(blocked is AIResponse.Error)
        assertTrue((blocked as AIResponse.Error).message.contains("SAFETY"))

        val emptyThoughtOnly = service.sendMessage("truncated prompt")
        assertTrue(emptyThoughtOnly is AIResponse.Error)
        assertTrue((emptyThoughtOnly as AIResponse.Error).message.contains("MAX_TOKENS"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun testConnection_returnsConnectedViaModelWithThinkingRetryAndFallback() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":404,"message":"Missing"}}"""))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"Bad thinkingConfig"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(successBody("OK")))

        val service = createService()
        val result = service.testConnection()

        assertTrue(result is AIResponse.Success)
        assertEquals("Connected via gemini-4-hydrogen", (result as AIResponse.Success).message)
        assertEquals("gemini-4-hydrogen", service.lastModelUsed)
        assertEquals(3, server.requestCount)
        assertEquals("/v1beta/models/gemini-helium:generateContent", server.takeRequest().path)
        val hydrogenFirst = server.takeRequest()
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", hydrogenFirst.path)
        assertTrue(JSONObject(hydrogenFirst.body.readUtf8()).getJSONObject("generationConfig").has("thinkingConfig"))
        val hydrogenSecond = server.takeRequest()
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", hydrogenSecond.path)
        assertFalse(JSONObject(hydrogenSecond.body.readUtf8()).getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun testConnection_failsFastOnBlankKeyAnd403() = runTest {
        val blankService = createService(apiKey = "   ")
        val blankResult = blankService.testConnection()
        assertTrue(blankResult is AIResponse.Error)
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":403,"message":"Forbidden"}}"""))
        val forbiddenService = createService(apiKey = "bad-key")
        val forbiddenResult = forbiddenService.testConnection()
        assertTrue(forbiddenResult is AIResponse.Error)
        assertTrue((forbiddenResult as AIResponse.Error).message.contains("403"))
        assertEquals(1, server.requestCount)
    }
}
