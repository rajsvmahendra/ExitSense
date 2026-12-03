package com.rajsv.exitsense

import com.google.gson.Gson
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder
import com.rajsv.exitsense.data.assistant.ai.AssistantIntent
import com.rajsv.exitsense.data.assistant.ai.AssistantLanguage
import com.rajsv.exitsense.data.assistant.ai.AssistantResponse
import com.rajsv.exitsense.data.assistant.ai.FreeLLMAPIProvider
import com.rajsv.exitsense.data.assistant.ai.LocalFallbackAIProvider
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.HistoryStats
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FreeLLMAPIProviderTest {

    private val mockLocations = listOf(
        Location(id = "loc_college", name = "College", icon = LocationIcon.COLLEGE, address = "Campus Block 34"),
        Location(id = "loc_hostel", name = "Hostel", icon = LocationIcon.HOSTEL, address = "Block A"),
        Location(id = "loc_home", name = "Home", icon = LocationIcon.HOME, address = "123 Main St")
    )

    private val mockItems = listOf(
        ReminderItem(id = "item_1", name = "College ID", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.CRITICAL),
        ReminderItem(id = "item_2", name = "Laptop", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.HIGH),
        ReminderItem(id = "item_3", name = "Charger", locationId = "loc_hostel", locationName = "Hostel", importance = ImportanceLevel.MEDIUM),
        ReminderItem(id = "item_4", name = "Keys", locationId = "loc_home", locationName = "Home", importance = ImportanceLevel.HIGH)
    )

    private val mockHistory = listOf(
        HistoryEntry(id = "h1", itemId = "item_1", itemName = "College ID", itemIcon = ItemIcon.ID_CARD, locationName = "College", status = HistoryStatus.ACKNOWLEDGED, date = "25 Sep 2026", time = "09:00 AM"),
        HistoryEntry(id = "h2", itemId = "item_4", itemName = "Keys", itemIcon = ItemIcon.KEYS, locationName = "Home", status = HistoryStatus.FORGOT, date = "24 Sep 2026", time = "08:30 AM")
    )

    private val mockDataProvider = object : AssistantDataProvider {
        override suspend fun getItems(): List<ReminderItem> = mockItems
        override suspend fun getLocations(): List<Location> = mockLocations
        override suspend fun getHistoryEntries(): List<HistoryEntry> = mockHistory
        override suspend fun getHistoryStats(): HistoryStats = HistoryStats(totalReminders = 2, acknowledged = 1, forgotten = 1, dismissed = 0, streak = 3)
    }

    private val testConfig = AiApiConfig(
        baseUrl = "http://10.0.2.2:3001",
        apiKey = "test-master-key-xyz",
        model = "auto",
        enabled = true
    )

    private fun createMockHttpClient(
        responseBody: String,
        responseCode: Int = 200,
        onRequestCaptured: ((Request) -> Unit)? = null
    ): OkHttpClient {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        return OkHttpClient.Builder()
            .connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(okhttp3.Interceptor { chain ->
                val request = chain.request()
                onRequestCaptured?.invoke(request)
                if (responseCode >= 400 && responseBody.isEmpty()) {
                    throw IOException("HTTP $responseCode Network Failure")
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(responseCode)
                    .message(if (responseCode == 200) "OK" else "Error")
                    .body(responseBody.toResponseBody(mediaType))
                    .build()
            })
            .build()
    }

    private fun wrapInOpenAiResponse(content: String): String {
        return """
            {
              "id": "chatcmpl-test-123",
              "object": "chat.completion",
              "created": 1727260000,
              "model": "llama-3.3-70b-versatile",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": ${Gson().toJson(content)}
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()
    }

    @Test
    fun testRequestConstructionAndAuthHeader() = runBlocking {
        var capturedRequest: Request? = null
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_ITEMS", "targetPlace": null, "targetItem": null, "language": "english", "message": "Here are your items."}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson) { request ->
            capturedRequest = request
        }

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("Show my items", mockDataProvider)
        val response = provider.generateResponse(request)

        assertNotNull(capturedRequest)
        assertEquals("http://10.0.2.2:3001/v1/chat/completions", capturedRequest?.url.toString())
        assertEquals("Bearer test-master-key-xyz", capturedRequest?.header("Authorization"))
        assertTrue(response.isAiGenerated)
        assertEquals(AssistantIntent.GET_ITEMS, response.intent)
    }

    @Test
    fun testScenario1_HinglishPlaceItems() = runBlocking {
        // User: "College se nikalte waqt kya leke jaana hai?"
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_PLACE_ITEMS", "targetPlace": "College", "targetItem": null, "language": "hinglish", "message": "College items"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("College se nikalte waqt kya leke jaana hai?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_PLACE_ITEMS, response.intent)
        assertEquals("College", response.targetPlace)
        // Verified: The response contains actual local College items (College ID and Laptop) and does NOT invent random items
        assertTrue(response.text.contains("College ID"))
        assertTrue(response.text.contains("Laptop"))
        assertFalse(response.text.contains("Keys"))
        assertTrue(response.text.contains("College ke liye aapko"))
    }

    @Test
    fun testScenario2_EnglishPlaceItems() = runBlocking {
        // User: "What should I take when leaving college?"
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_PLACE_ITEMS", "targetPlace": "College", "targetItem": null, "language": "english", "message": "Items for college"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("What should I take when leaving college?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_PLACE_ITEMS, response.intent)
        assertEquals("College", response.targetPlace)
        assertTrue(response.text.contains("For College, you should take:"))
        assertTrue(response.text.contains("College ID"))
        assertTrue(response.text.contains("Laptop"))
    }

    @Test
    fun testScenario3_HindiPlaceItems() = runBlocking {
        // User: "कॉलेज से निकलते समय क्या लेकर जाना है?"
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_PLACE_ITEMS", "targetPlace": "College", "targetItem": null, "language": "hindi", "message": "कॉलेज के लिए"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("कॉलेज से निकलते समय क्या लेकर जाना है?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_PLACE_ITEMS, response.intent)
        assertTrue(response.text.contains("College से निकलते समय आपको"))
        assertTrue(response.text.contains("College ID"))
        assertTrue(response.text.contains("Laptop"))
    }

    @Test
    fun testScenario4_PunjabiPlaceItems() = runBlocking {
        // User: "ਕਾਲਜ ਤੋਂ ਨਿਕਲਦੇ ਸਮੇਂ ਕੀ ਲੈ ਕੇ ਜਾਣਾ ਹੈ?"
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_PLACE_ITEMS", "targetPlace": "College", "targetItem": null, "language": "punjabi", "message": "ਕਾਲਜ ਲਈ"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("ਕਾਲਜ ਤੋਂ ਨਿਕਲਦੇ ਸਮੇਂ ਕੀ ਲੈ ਕੇ ਜਾਣਾ ਹੈ?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_PLACE_ITEMS, response.intent)
        assertTrue(response.text.contains("College ਤੋਂ ਨਿਕਲਦੇ ਸਮੇਂ ਤੁਹਾਨੂੰ"))
        assertTrue(response.text.contains("College ID"))
        assertTrue(response.text.contains("Laptop"))
    }

    @Test
    fun testScenario5_CreateReminderAction() = runBlocking {
        // User: "Kal hostel se nikalte waqt ID yaad dila dena."
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "CREATE_REMINDER", "targetPlace": "Hostel", "targetItem": "ID Card", "language": "hinglish", "message": "Reminder set"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("Kal hostel se nikalte waqt ID yaad dila dena.", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.CREATE_REMINDER, response.intent)
        assertNotNull(response.pendingAction)
        assertTrue(response.pendingAction is PendingAction.AddItem)
        val item = (response.pendingAction as PendingAction.AddItem).item
        assertEquals("ID Card", item.name)
        assertEquals("Hostel", item.locationName)
        assertTrue(response.text.contains("Hostel se nikalte waqt 'ID Card' ka reminder set kar diya gaya hai."))
    }

    @Test
    fun testScenario6_GetReminderHistory() = runBlocking {
        // User: "What did I forget recently?"
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "GET_REMINDER_HISTORY", "targetPlace": null, "targetItem": null, "language": "english", "message": "History stats"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("What did I forget recently?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_REMINDER_HISTORY, response.intent)
        assertTrue(response.text.contains("2 total reminders"))
        assertTrue(response.text.contains("3-day streak"))
        assertTrue(response.text.contains("College ID"))
    }

    @Test
    fun testScenario7_FreeLLMAPIUnavailable_FallsBackToDeterministic() = runBlocking {
        // Simulate network failure / 500 error
        val client = createMockHttpClient("", responseCode = 500)
        var fallbackInvoked = false

        val fallback = LocalFallbackAIProvider { req ->
            fallbackInvoked = true
            AssistantResponse(
                text = "Fallback response for: ${req.userMessage}",
                intent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
                isAiGenerated = false
            )
        }

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            fallbackProvider = fallback,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("Any query", mockDataProvider)
        val response = provider.generateResponse(request)

        assertTrue(fallbackInvoked)
        assertFalse(response.isAiGenerated)
        assertEquals("Fallback response for: Any query", response.text)
    }

    @Test
    fun testScenario8_UnknownOrAmbiguousIntentSafeClarification() = runBlocking {
        val mockAiJson = wrapInOpenAiResponse("""
            {"intent": "UNKNOWN", "targetPlace": null, "targetItem": null, "language": "english", "message": "I didn't quite catch that. Could you please specify if you want to check items or set a reminder?"}
        """.trimIndent())

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("random gibberish 123", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.UNKNOWN, response.intent)
        assertTrue(response.text.contains("Could you please specify"))
    }

    @Test
    fun testMarkdownCodeFenceJsonParsing() = runBlocking {
        val markdownWrappedContent = "```json\n{\"intent\": \"GET_ITEMS\", \"targetPlace\": null, \"targetItem\": null, \"language\": \"english\", \"message\": \"List\"}\n```"
        val mockAiJson = wrapInOpenAiResponse(markdownWrappedContent)

        val client = createMockHttpClient(mockAiJson)
        val provider = FreeLLMAPIProvider(dataProvider = mockDataProvider, config = testConfig, client = client)

        val request = AssistantContextBuilder.buildRequest("Show all items", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_ITEMS, response.intent)
        assertTrue(response.text.contains("College ID"))
        assertTrue(response.text.contains("Laptop"))
        assertTrue(response.text.contains("Charger"))
        assertTrue(response.text.contains("Keys"))
    }

    @Test
    fun testProductionFailureDoesNotMaskWithCannedReply() = runBlocking {
        val client = createMockHttpClient("", responseCode = 500)
        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            fallbackProvider = null,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("hi there", mockDataProvider)
        val response = provider.generateResponse(request)

        assertFalse(response.isAiGenerated)
        assertNotNull(response.errorMessage)
        assertFalse(response.text.contains("ExitSense Assistant is active"))
    }

    @Test
    fun testRetriesWithoutResponseFormatAndAcceptsNaturalTextReply() = runBlocking {
        var callCount = 0
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount++
                val req = chain.request()
                if (callCount == 1) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(400)
                        .message("Bad Request")
                        .body("{\"error\":\"response_format unsupported\"}".toResponseBody(mediaType))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(wrapInOpenAiResponse("Take your College ID and Laptop before leaving College.").toResponseBody(mediaType))
                        .build()
                }
            }
            .build()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            fallbackProvider = null,
            client = client
        )

        val request = AssistantContextBuilder.buildRequest("what do I need today?", mockDataProvider)
        val response = provider.generateResponse(request)

        assertEquals(2, callCount)
        assertTrue(response.isAiGenerated)
        assertTrue(response.text.contains("College ID"))
    }
}
