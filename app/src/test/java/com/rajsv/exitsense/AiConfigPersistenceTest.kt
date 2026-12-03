package com.rajsv.exitsense

import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AiConfigManager
import com.rajsv.exitsense.data.assistant.ai.AiConnectionResult
import com.rajsv.exitsense.data.assistant.ai.AiConnectionTester
import com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder
import com.rajsv.exitsense.data.assistant.ai.AssistantIntent
import com.rajsv.exitsense.data.assistant.ai.FreeLLMAPIProvider
import com.rajsv.exitsense.data.assistant.ai.LocalFallbackAIProvider
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.HistoryStats
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class AiConfigPersistenceTest {

    private val mockDataProvider = object : AssistantDataProvider {
        override suspend fun getItems(): List<ReminderItem> = emptyList()
        override suspend fun getLocations(): List<Location> = emptyList()
        override suspend fun getHistoryEntries(): List<HistoryEntry> = emptyList()
        override suspend fun getHistoryStats(): HistoryStats = HistoryStats(0, 0, 0, 0, 0)
    }

    @Before
    fun setUp() {
        AiConfigManager.resetToDefaults()
    }

    @After
    fun tearDown() {
        AiConfigManager.resetToDefaults()
    }

    @Test
    fun testDefaultConfigurationValues() {
        val config = AiApiConfig()
        assertEquals("http://10.0.2.2:3001", config.baseUrl)
        assertEquals("", config.apiKey)
        assertEquals("auto", config.model)
        assertEquals(20L, config.timeoutSeconds)
        assertFalse(config.enabled)
    }

    @Test
    fun testAiConfigManagerUpdatesAndSynchronization() {
        val initial = AiConfigManager.getConfig()
        assertFalse(initial.enabled)

        AiConfigManager.updateBaseUrl("http://192.168.1.50:3001")
        AiConfigManager.updateApiKey("master-unified-key-999")
        AiConfigManager.updateModel("gemini-1.5-flash")
        AiConfigManager.setEnabled(true)

        val updated = AiConfigManager.getConfig()
        assertEquals("http://192.168.1.50:3001", updated.baseUrl)
        assertEquals("master-unified-key-999", updated.apiKey)
        assertEquals("gemini-1.5-flash", updated.model)
        assertTrue(updated.enabled)

        AiConfigManager.resetToDefaults()
        val resetConfig = AiConfigManager.getConfig()
        assertEquals("http://10.0.2.2:3001", resetConfig.baseUrl)
        assertFalse(resetConfig.enabled)
    }

    @Test
    fun testBlankApiKeyOmitsAuthorizationHeader() = runBlocking {
        var capturedRequest: Request? = null
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val mockResponseBody = """
            {
              "id": "test",
              "choices": [{
                "message": {
                  "role": "assistant",
                  "content": ${Gson().toJson("{\"intent\": \"GET_ITEMS\", \"targetPlace\": null, \"targetItem\": null, \"language\": \"english\", \"message\": \"OK\"}")}
                }
              }]
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(mockResponseBody.toResponseBody(mediaType))
                    .build()
            }
            .build()

        val unauthenticatedConfig = AiApiConfig(
            baseUrl = "http://192.168.1.200:3001",
            apiKey = "", // Blank key
            enabled = true
        )

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = unauthenticatedConfig,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("Items", mockDataProvider)
        provider.generateResponse(request)

        assertNotNull(capturedRequest)
        assertEquals("http://192.168.1.200:3001/v1/chat/completions", capturedRequest?.url.toString())
        assertNull(capturedRequest?.header("Authorization"))
    }

    @Test
    fun testCustomLanUrlAndCustomModel() = runBlocking {
        var capturedRequest: Request? = null
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val mockResponseBody = """
            {
              "id": "test",
              "choices": [{
                "message": {
                  "role": "assistant",
                  "content": ${Gson().toJson("{\"intent\": \"GET_ITEMS\", \"targetPlace\": null, \"targetItem\": null, \"language\": \"english\", \"message\": \"OK\"}")}
                }
              }]
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(mockResponseBody.toResponseBody(mediaType))
                    .build()
            }
            .build()

        val customConfig = AiApiConfig(
            baseUrl = "http://192.168.29.204:3001",
            apiKey = "unified-secret-key-12345",
            model = "llama-3.3-70b-versatile",
            timeoutSeconds = 25L,
            enabled = true
        )

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = customConfig,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("Check items", mockDataProvider)
        provider.generateResponse(request)

        assertNotNull(capturedRequest)
        assertEquals("http://192.168.29.204:3001/v1/chat/completions", capturedRequest?.url.toString())
        assertEquals("Bearer unified-secret-key-12345", capturedRequest?.header("Authorization"))
    }

    @Test
    fun testAiConnectionTesterSuccess() = runBlocking {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val mockSuccessBody = """{"id": "ping", "choices": [{"message": {"role": "assistant", "content": "pong"}}]}"""

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(mockSuccessBody.toResponseBody(mediaType))
                    .build()
            }
            .build()

        val testConfig = AiApiConfig(
            baseUrl = "http://192.168.1.10:3001",
            apiKey = "key-abc",
            enabled = true
        )

        val result = AiConnectionTester.testConnection(testConfig, client)
        assertTrue(result is AiConnectionResult.Success)
        val success = result as AiConnectionResult.Success
        assertTrue(success.message.contains("Connected to FreeLLMAPI"))
    }

    @Test
    fun testAiConnectionTesterInvalidUrl() = runBlocking {
        val badConfig = AiApiConfig(baseUrl = "ftp://invalid-url.com")
        val result = AiConnectionTester.testConnection(badConfig)
        assertTrue(result is AiConnectionResult.Error)
        val error = result as AiConnectionResult.Error
        assertTrue(error.message.contains("Invalid URL format"))
    }

    @Test
    fun testAiConnectionTesterAuthFailure() = runBlocking {
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("{}".toResponseBody(mediaType))
                    .build()
            }
            .build()

        val testConfig = AiApiConfig(baseUrl = "http://192.168.1.10:3001", apiKey = "bad-key")
        val result = AiConnectionTester.testConnection(testConfig, client)
        assertTrue(result is AiConnectionResult.Error)
        val error = result as AiConnectionResult.Error
        assertEquals(401, error.httpCode)
        assertTrue(error.message.contains("Authentication failed"))
    }

    @Test
    fun testProviderFallbackWhenDisabled() = runBlocking {
        var fallbackInvoked = false
        val fallback = LocalFallbackAIProvider { req ->
            fallbackInvoked = true
            com.rajsv.exitsense.data.assistant.ai.AssistantResponse(
                text = "Local fallback executed",
                intent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
                isAiGenerated = false
            )
        }

        val disabledConfig = AiApiConfig(
            baseUrl = "http://10.0.2.2:3001",
            enabled = false // Disabled
        )

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = disabledConfig,
            fallbackProvider = fallback
        )

        val request = AssistantContextBuilder.buildRequest("Random query", mockDataProvider)
        val response = provider.generateResponse(request)

        assertTrue(fallbackInvoked)
        assertFalse(response.isAiGenerated)
        assertEquals("Local fallback executed", response.text)
    }
}
