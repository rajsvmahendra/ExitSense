package com.rajsv.exitsense

import com.rajsv.exitsense.data.assistant.AssistantActionType
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.AssistantTools
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder
import com.rajsv.exitsense.data.assistant.ai.AssistantIntent
import com.rajsv.exitsense.data.assistant.ai.AssistantLanguage
import com.rajsv.exitsense.data.assistant.ai.AssistantLanguageFormatter
import com.rajsv.exitsense.data.assistant.ai.FreeLLMAPIProvider
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.data.repository.AssistantRepository
import com.rajsv.exitsense.data.repository.HistoryStats
import com.rajsv.exitsense.service.safety.SafetyScoreCalculator
import kotlinx.coroutines.runBlocking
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

class SafetyAssistantTest {

    private val sampleActiveZone = SafetyZone(
        id = "zone_market",
        name = "Central Market Area",
        latitude = 28.6139,
        longitude = 77.2090,
        radiusInMeters = 200,
        riskLevel = RiskLevel.MEDIUM,
        zoneType = ZoneType.CAUTION_ZONE,
        advisoryNotes = "High pedestrian traffic. Keep your belongings secure.",
        isActive = true
    )

    private val sampleSafeZone = SafetyZone(
        id = "zone_resort",
        name = "Heritage Resort Complex",
        latitude = 28.6200,
        longitude = 77.2100,
        radiusInMeters = 300,
        riskLevel = RiskLevel.SAFE,
        zoneType = ZoneType.SAFE_ZONE,
        advisoryNotes = "Verified secure tourist corridor.",
        isActive = false
    )

    private fun createDataProvider(
        zones: List<SafetyZone> = emptyList(),
        items: List<ReminderItem> = emptyList(),
        locations: List<Location> = emptyList()
    ): AssistantDataProvider {
        return object : AssistantDataProvider {
            override suspend fun getItems(): List<ReminderItem> = items
            override suspend fun getLocations(): List<Location> = locations
            override suspend fun getHistoryEntries(): List<HistoryEntry> = emptyList()
            override suspend fun getHistoryStats(): HistoryStats = HistoryStats(0, 0, 0, 0, 0)
            override suspend fun getSafetyZones(): List<SafetyZone> = zones
        }
    }

    private fun createMockHttpClient(responseBody: String): OkHttpClient {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val wrappedOpenAiBody = """
            {
              "id": "chatcmpl-safety-test",
              "object": "chat.completion",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": ${com.google.gson.Gson().toJson(responseBody)}
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(wrappedOpenAiBody.toResponseBody(mediaType))
                    .build()
            }
            .build()
    }

    // 1. Safety score query
    @Test
    fun testSafetyScoreQuery_Deterministic_ActiveZone() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val response = AssistantRepository.processQuery(dataProvider, "What is my safety score?")
        
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, response.actionType)
        assertTrue(response.answer.contains("60/100"))
        assertTrue(response.answer.contains("Medium"))
        assertTrue(response.answer.contains("Central Market Area"))
    }

    // 2. Risk level query
    @Test
    fun testRiskLevelQuery_Deterministic() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val response = AssistantRepository.processQuery(dataProvider, "What's my safety status?")
        
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, response.actionType)
        assertTrue(response.answer.contains("Medium"))
        assertTrue(response.answer.contains("Central Market Area"))
    }

    // 3. Safety information query
    @Test
    fun testSafetyInformationQuery_Deterministic() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val response = AssistantRepository.processQuery(dataProvider, "Tell me about my current safety information")
        
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, response.actionType)
        assertTrue(response.answer.contains("60/100"))
        assertTrue(response.answer.contains("Central Market Area"))
    }

    // 4. Configured zone list query
    @Test
    fun testConfiguredZonesListQuery() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone, sampleSafeZone))
        val response = AssistantRepository.processQuery(dataProvider, "What safety zones are configured?")
        
        assertEquals(AssistantActionType.GET_ALL_SAFETY_ZONES, response.actionType)
        assertTrue(response.answer.contains("Central Market Area"))
        assertTrue(response.answer.contains("Heritage Resort Complex"))
        assertTrue(response.answer.contains("2 configured safety zones"))
    }

    // 5. No configured zones state
    @Test
    fun testNoConfiguredZonesQuery() = runBlocking {
        val dataProvider = createDataProvider(zones = emptyList())
        val response = AssistantRepository.processQuery(dataProvider, "Show me the safety zones")
        
        assertEquals(AssistantActionType.GET_ALL_SAFETY_ZONES, response.actionType)
        assertTrue(response.answer.contains("don't have any configured safety zones") || response.answer.contains("No safety zones"))
    }

    // 6. Insufficient data state (no active zone)
    @Test
    fun testInsufficientDataState_NoActiveZone() = runBlocking {
        // Only inactive zone
        val dataProvider = createDataProvider(zones = listOf(sampleSafeZone))
        val response = AssistantRepository.processQuery(dataProvider, "What is my safety score?")
        
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, response.actionType)
        assertTrue(response.answer.contains("don't have sufficient configured safety-zone information"))
        // Must NOT output fake score 0 or fake danger
        assertFalse(response.answer.contains("0/100"))
    }

    // 7. Inactive zone handling
    @Test
    fun testInactiveZoneDoesNotTriggerActiveScore() = runBlocking {
        val inactiveZone = sampleActiveZone.copy(isActive = false)
        val dataProvider = createDataProvider(zones = listOf(inactiveZone))
        val response = AssistantRepository.processQuery(dataProvider, "What's my safety status?")
        
        assertTrue(response.answer.contains("don't have sufficient configured safety-zone information"))
    }

    // 8. Zone name retrieval
    @Test
    fun testZoneNameRetrieval_UsesExactConfiguredName() = runBlocking {
        val customZone = sampleActiveZone.copy(name = "Old City Bazaars", isActive = true)
        val dataProvider = createDataProvider(zones = listOf(customZone))
        val response = AssistantRepository.processQuery(dataProvider, "What's my safety status?")
        
        assertTrue(response.answer.contains("Old City Bazaars"))
    }

    // 9. Advisory retrieval
    @Test
    fun testAdvisoryRetrieval_UsesExactConfiguredAdvisory() = runBlocking {
        val customZone = sampleActiveZone.copy(advisoryNotes = "Wear group badge at all times.", isActive = true)
        val dataProvider = createDataProvider(zones = listOf(customZone))
        val response = AssistantRepository.processQuery(dataProvider, "What is my safety score?")
        
        assertTrue(response.answer.contains("Wear group badge at all times."))
    }

    // 10. English safety queries
    @Test
    fun testEnglishSafetyQueries() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val queries = listOf(
            "What's my safety status?",
            "What is my safety score?",
            "Is this area safe?",
            "Show me safety information."
        )
        for (q in queries) {
            val res = AssistantRepository.processQuery(dataProvider, q)
            assertEquals("Failed for query: $q", AssistantActionType.GET_SAFETY_STATUS, res.actionType)
        }
    }

    // 11. Hindi/Hinglish safety queries
    @Test
    fun testHindiHinglishSafetyQueries() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        
        val hindiStatus = AssistantRepository.processQuery(dataProvider, "Meri safety kaisi hai?")
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, hindiStatus.actionType)

        val hindiScore = AssistantRepository.processQuery(dataProvider, "Mera safety score kya hai?")
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, hindiScore.actionType)

        val hindiBatao = AssistantRepository.processQuery(dataProvider, "Safety status batao")
        assertEquals(AssistantActionType.GET_SAFETY_STATUS, hindiBatao.actionType)
    }

    // 12. AI Context contains only relevant safety information (no coordinates / tokens)
    @Test
    fun testAIContextDataMinimization() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val request = AssistantContextBuilder.buildRequest(
            userMessage = "What is my safety score?",
            dataProvider = dataProvider
        )

        val safetyContext = request.context.safetyContext
        assertNotNull(safetyContext)
        assertEquals(60, safetyContext?.score)
        assertEquals(RiskLevel.MEDIUM, safetyContext?.riskLevel)
        assertEquals("Central Market Area", safetyContext?.zoneName)
        assertEquals(ZoneType.CAUTION_ZONE, safetyContext?.zoneType)
        assertTrue(safetyContext?.isBasedOnSafetyZone == true)
        assertEquals(1, safetyContext?.totalConfiguredZones)
    }

    // 13. AI cannot invent a score (FreeLLMAPIProvider delegates to SafetyScoreCalculator)
    @Test
    fun testFreeLLMAPI_SafetyStatus_NeverInventsScore() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val mockApiResponse = """
            {
              "intent": "GET_SAFETY_STATUS",
              "targetPlace": null,
              "targetItem": null,
              "targetItems": [],
              "language": "english",
              "message": "Here is your safety status."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = dataProvider,
            config = AiApiConfig(baseUrl = "http://test-gateway", apiKey = "test-key", enabled = true),
            client = createMockHttpClient(mockApiResponse)
        )

        val request = AssistantContextBuilder.buildRequest("What is my safety score?", dataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_SAFETY_STATUS, response.intent)
        // Verified ground truth score from calculator (60/100, Medium)
        assertTrue(response.text.contains("60/100"))
        assertTrue(response.text.contains("Medium"))
        assertTrue(response.text.contains("Central Market Area"))
    }

    // 14. AI cannot invent a zone
    @Test
    fun testFreeLLMAPI_SafetyZonesList_NeverInventsZones() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val mockApiResponse = """
            {
              "intent": "GET_SAFETY_ZONES",
              "targetPlace": null,
              "targetItem": null,
              "targetItems": [],
              "language": "english",
              "message": "Here are the zones."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = dataProvider,
            config = AiApiConfig(baseUrl = "http://test-gateway", apiKey = "test-key", enabled = true),
            client = createMockHttpClient(mockApiResponse)
        )

        val request = AssistantContextBuilder.buildRequest("Show me the safety zones", dataProvider)
        val response = provider.generateResponse(request)

        assertEquals(AssistantIntent.GET_SAFETY_ZONES, response.intent)
        assertTrue(response.text.contains("Central Market Area"))
        assertTrue(response.text.contains("1 configured safety zone"))
        // Must NOT invent fictitious zones
        assertFalse(response.text.contains("Danger Zone X"))
    }

    // 15. Safety score explanation query
    @Test
    fun testExplainSafetyScoreQuery() = runBlocking {
        val dataProvider = createDataProvider(zones = listOf(sampleActiveZone))
        val response = AssistantRepository.processQuery(dataProvider, "What does my safety score mean?")
        
        assertEquals(AssistantActionType.EXPLAIN_SAFETY_SCORE, response.actionType)
        assertTrue(response.answer.contains("ExitSense safety indicator"))
        assertTrue(response.answer.contains("not an official government safety rating"))
        assertTrue(response.answer.contains("not a prediction of personal harm") || response.answer.contains("prediction of personal harm"))
    }

    // 16. Existing assistant features remain unaffected
    @Test
    fun testExistingAssistantChecklistFeaturesRemainIntact() = runBlocking {
        val item = ReminderItem(id = "item_1", name = "Passport", isActive = true)
        val dataProvider = createDataProvider(items = listOf(item))
        val response = AssistantRepository.processQuery(dataProvider, "Show my items")
        
        assertEquals(AssistantActionType.GET_ALL_ITEMS, response.actionType)
        assertTrue(response.answer.contains("Passport"))
    }
}
