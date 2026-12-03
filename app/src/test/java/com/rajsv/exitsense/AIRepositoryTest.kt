package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.DayOfWeek
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.AIPriority
import com.rajsv.exitsense.data.repository.AIRepository
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Date
import java.util.concurrent.TimeUnit

class AIRepositoryTest {

    private val testLocation = Location(
        id = "loc_library",
        name = "Central Library",
        address = "1st Avenue"
    )

    private val itemLaptop = ReminderItem(
        id = "item_laptop",
        name = "Laptop",
        importance = ImportanceLevel.HIGH,
        locationId = "loc_library",
        locationName = "Central Library"
    )

    private val itemCharger = ReminderItem(
        id = "item_charger",
        name = "Phone Charger",
        importance = ImportanceLevel.MEDIUM,
        locationId = "loc_library",
        locationName = "Central Library"
    )

    private val itemNotebook = ReminderItem(
        id = "item_notebook",
        name = "Notebook",
        importance = ImportanceLevel.LOW,
        locationId = "loc_library",
        locationName = "Central Library"
    )

    private fun createMockClient(
        statusCode: Int = 200,
        responseJson: String = "",
        throwException: IOException? = null
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                if (throwException != null) {
                    throw throwException
                }
                val mediaType = "application/json".toMediaType()
                val body = responseJson.toResponseBody(mediaType)
                Response.Builder()
                    .code(statusCode)
                    .message(if (statusCode == 200) "OK" else "Error")
                    .protocol(Protocol.HTTP_1_1)
                    .request(chain.request())
                    .body(body)
                    .build()
            })
            .build()
    }

    private fun createOpenAiResponse(aiContentJson: String): String {
        val escaped = aiContentJson.replace("\"", "\\\"").replace("\n", "\\n")
        return """
            {
              "id": "chatcmpl-test",
              "object": "chat.completion",
              "created": 1700000000,
              "model": "gpt-4o-mini",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": "$escaped"
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()
    }

    // 1. Evaluation: No history context
    @Test
    fun testNoHistory_buildsValidContextAndPrioritizes() = runBlocking {
        val items = listOf(itemLaptop, itemCharger)
        val history = emptyList<HistoryEntry>()

        val contextJson = AIRepository.buildContextJson(testLocation, items, history, Date())
        assertEquals("Central Library", contextJson.getAsJsonObject("location").get("name").asString)
        assertEquals(2, contextJson.getAsJsonArray("items").size())
        assertEquals(0, contextJson.getAsJsonArray("history").size())

        val aiResultJson = """
            {
              "priority": "HIGH",
              "selectedItemIds": ["item_laptop"],
              "reason": "Laptop is high importance for work at the library.",
              "message": "You're leaving Central Library. Don't forget your Laptop."
            }
        """.trimIndent()

        val mockClient = createMockClient(200, createOpenAiResponse(aiResultJson))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = history,
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertTrue(result.isAiGenerated)
        assertEquals(AIPriority.HIGH, result.priority)
        assertEquals(listOf("item_laptop"), result.selectedItemIds)
        assertEquals("You're leaving Central Library. Don't forget your Laptop.", result.message)
    }

    // 2. Evaluation: Repeated reminder history
    @Test
    fun testRepeatedReminderHistory_includesRelevantEvidence() = runBlocking {
        val items = listOf(itemLaptop, itemCharger)
        val history = listOf(
            HistoryEntry(
                id = "h1",
                itemId = "item_charger",
                itemName = "Phone Charger",
                itemIcon = ItemIcon.CHARGER,
                locationName = "Central Library",
                status = HistoryStatus.FORGOT,
                date = "21 Aug 2026",
                time = "05:00 PM"
            ),
            HistoryEntry(
                id = "h2",
                itemId = "item_charger",
                itemName = "Phone Charger",
                itemIcon = ItemIcon.CHARGER,
                locationName = "Central Library",
                status = HistoryStatus.REMINDED,
                date = "20 Aug 2026",
                time = "04:30 PM"
            )
        )

        val contextJson = AIRepository.buildContextJson(testLocation, items, history, Date())
        assertEquals(2, contextJson.getAsJsonArray("history").size())

        val aiResultJson = """
            {
              "priority": "HIGH",
              "selectedItemIds": ["item_charger"],
              "reason": "Phone Charger was previously forgotten at Central Library.",
              "message": "Leaving Central Library? Make sure you have your Phone Charger."
            }
        """.trimIndent()

        val mockClient = createMockClient(200, createOpenAiResponse(aiResultJson))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = history,
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertTrue(result.isAiGenerated)
        assertEquals(listOf("item_charger"), result.selectedItemIds)
    }

    // 3. Evaluation: Multiple items
    @Test
    fun testMultipleItems_handledCorrectly() = runBlocking {
        val items = listOf(itemLaptop, itemCharger, itemNotebook)
        val aiResultJson = """
            {
              "priority": "MEDIUM",
              "selectedItemIds": ["item_laptop", "item_charger"],
              "reason": "Essential electronic equipment for library study.",
              "message": "You're leaving Central Library. Remember your Laptop and Phone Charger."
            }
        """.trimIndent()

        val mockClient = createMockClient(200, createOpenAiResponse(aiResultJson))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertTrue(result.isAiGenerated)
        assertEquals(2, result.selectedItemIds.size)
        assertTrue(result.selectedItemIds.contains("item_laptop"))
        assertTrue(result.selectedItemIds.contains("item_charger"))
    }

    // 4. Evaluation: One item
    @Test
    fun testOneItem_prioritizesSingleItem() = runBlocking {
        val items = listOf(itemLaptop)
        val aiResultJson = """
            {
              "priority": "HIGH",
              "selectedItemIds": ["item_laptop"],
              "reason": "Only one essential item configured for this location.",
              "message": "Leaving Central Library. Don't forget your Laptop."
            }
        """.trimIndent()

        val mockClient = createMockClient(200, createOpenAiResponse(aiResultJson))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertTrue(result.isAiGenerated)
        assertEquals(listOf("item_laptop"), result.selectedItemIds)
    }

    // 5. Evaluation: No items (empty list)
    @Test
    fun testNoItems_returnsSafeFallbackImmediatelyWithoutCallingApi() = runBlocking {
        val items = emptyList<ReminderItem>()
        val mockClient = createMockClient(500, "") // Should not be called

        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
        assertTrue(result.selectedItemIds.isEmpty())
        assertTrue(result.message.contains("Central Library"))
    }

    // 6. Evaluation: Invalid AI item ID (hallucination rejected -> fallback)
    @Test
    fun testInvalidAIItemId_rejectedByValidatorAndFallsBack() = runBlocking {
        val items = listOf(itemLaptop, itemCharger)
        val hallucinatedAiJson = """
            {
              "priority": "HIGH",
              "selectedItemIds": ["fake_invented_passport_id"],
              "reason": "Passports are critical.",
              "message": "Don't forget your Passport."
            }
        """.trimIndent()

        // Direct validator test
        val validated = AIRepository.validateAndParseResponse(
            rawJsonResponse = hallucinatedAiJson,
            inputItems = items,
            locationName = testLocation.name
        )
        assertNull("Validator must reject hallucinated item IDs", validated)

        // End-to-end fallback test
        val mockClient = createMockClient(200, createOpenAiResponse(hallucinatedAiJson))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
        assertEquals("Deterministic reminder based on configured location essentials.", result.reason)
        assertEquals(listOf("item_laptop", "item_charger"), result.selectedItemIds)
    }

    // 7. Evaluation: Empty / Malformed AI response (rejected -> fallback)
    @Test
    fun testEmptyOrMalformedAIResponse_rejectedAndFallsBack() = runBlocking {
        val items = listOf(itemLaptop)

        // Blank response
        assertNull(AIRepository.validateAndParseResponse("", items, testLocation.name))

        // Non-JSON response
        assertNull(AIRepository.validateAndParseResponse("Hello this is not JSON", items, testLocation.name))

        // Missing fields
        val incompleteJson = """{"priority": "HIGH"}"""
        assertNull(AIRepository.validateAndParseResponse(incompleteJson, items, testLocation.name))

        val mockClient = createMockClient(200, createOpenAiResponse("{ malformed json"))
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
    }

    // 8. Evaluation: API HTTP Failure (500 Internal Server Error -> fallback)
    @Test
    fun testApiHttpFailure_fallsBackGracefully() = runBlocking {
        val items = listOf(itemLaptop, itemCharger)
        val mockClient = createMockClient(statusCode = 500, responseJson = """{"error": "server down"}""")

        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
        assertEquals(2, result.selectedItemIds.size)
        assertTrue(result.message.contains("Laptop"))
    }

    // 9. Evaluation: Timeout Handling (SocketTimeoutException -> fallback)
    @Test
    fun testTimeoutHandling_fallsBackGracefully() = runBlocking {
        val items = listOf(itemLaptop)
        val mockClient = createMockClient(
            throwException = SocketTimeoutException("Read timed out after 8000ms")
        )

        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
        assertTrue(result.message.contains("Laptop"))
    }

    // 10. Evaluation: Rate Limit (HTTP 429 Too Many Requests -> fallback)
    @Test
    fun testRateLimit_fallsBackGracefully() = runBlocking {
        val items = listOf(itemLaptop)
        val mockClient = createMockClient(
            statusCode = 429,
            responseJson = """{"error": {"message": "Rate limit reached", "type": "requests"}}"""
        )

        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = "sk-test-valid-key"
        )

        assertFalse(result.isAiGenerated)
    }

    // 11. Evaluation: AI Unavailable / Empty API key (fallback)
    @Test
    fun testAiUnavailable_missingApiKeyFallsBackGracefully() = runBlocking {
        val items = listOf(itemLaptop)
        val mockClient = createMockClient(200, "{}")

        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = items,
            history = emptyList(),
            client = mockClient,
            apiKey = ""
        )

        assertFalse(result.isAiGenerated)
        assertTrue(result.message.contains("Central Library"))
    }

    // 12. Evaluation: AI prioritizes an item based on unsupported/invalid information
    @Test
    fun testInvalidPriorityOrExcessiveLength_rejectedByValidator() = runBlocking {
        val items = listOf(itemLaptop)

        // Invalid priority value
        val invalidPriorityJson = """
            {
              "priority": "SUPER_URGENT",
              "selectedItemIds": ["item_laptop"],
              "reason": "Very urgent",
              "message": "Don't forget your laptop."
            }
        """.trimIndent()
        assertNull(AIRepository.validateAndParseResponse(invalidPriorityJson, items, testLocation.name))

        // Excessive message length (> 250 characters for TTS safety)
        val longMessage = "A".repeat(300)
        val excessiveLengthJson = """
            {
              "priority": "HIGH",
              "selectedItemIds": ["item_laptop"],
              "reason": "Test reason",
              "message": "$longMessage"
            }
        """.trimIndent()
        assertNull(AIRepository.validateAndParseResponse(excessiveLengthJson, items, testLocation.name))
    }
}
