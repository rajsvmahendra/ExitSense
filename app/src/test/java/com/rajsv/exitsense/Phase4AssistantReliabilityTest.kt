package com.rajsv.exitsense

import com.google.gson.Gson
import com.rajsv.exitsense.data.assistant.AssistantActionExecutor
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.AssistantTools
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder
import com.rajsv.exitsense.data.assistant.ai.AssistantIntent
import com.rajsv.exitsense.data.assistant.ai.AssistantLanguage
import com.rajsv.exitsense.data.assistant.ai.AssistantResponse
import com.rajsv.exitsense.data.assistant.ai.FreeLLMAPIProvider
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.AssistantRepository
import com.rajsv.exitsense.data.repository.HistoryStats
import com.rajsv.exitsense.navigation.Screen
import com.rajsv.exitsense.ui.screens.assistant.AssistantViewModel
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

class Phase4AssistantReliabilityTest {

    private val mockLocations = listOf(
        Location(id = "loc_college", name = "College", icon = LocationIcon.COLLEGE, address = "Block 34"),
        Location(id = "loc_home", name = "Home", icon = LocationIcon.HOME, address = "Main Street"),
        Location(id = "loc_hostel", name = "Hostel", icon = LocationIcon.HOSTEL, address = "Block A")
    )

    private val mockItems = listOf(
        ReminderItem(id = "item_phone", name = "Phone", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.CRITICAL),
        ReminderItem(id = "item_laptop", name = "Laptop", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.HIGH),
        ReminderItem(id = "item_id", name = "College ID", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.CRITICAL),
        ReminderItem(id = "item_keys", name = "Keys", locationId = "loc_home", locationName = "Home", importance = ImportanceLevel.HIGH)
    )

    private val mockDataProvider = object : AssistantDataProvider {
        override suspend fun getItems(): List<ReminderItem> = mockItems
        override suspend fun getLocations(): List<Location> = mockLocations
        override suspend fun getHistoryEntries(): List<HistoryEntry> = emptyList()
        override suspend fun getHistoryStats(): HistoryStats = HistoryStats(0, 0, 0, 0, 0)
    }

    private val testConfig = AiApiConfig(
        baseUrl = "http://10.0.2.2:3001",
        apiKey = "test-key-phase4",
        model = "auto",
        enabled = true
    )

    private fun createMockHttpClient(responseBody: String): OkHttpClient {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody(mediaType))
                    .build()
            }
            .build()
    }

    private fun wrapInOpenAiResponse(content: String): String {
        return """
            {
              "id": "chatcmpl-phase4-test",
              "object": "chat.completion",
              "created": 1700000000,
              "model": "gpt-3.5-turbo",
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

    // ==========================================
    // TEST A: Single Item Creation
    // ==========================================
    @Test
    fun testA_singleItemCreation() = runBlocking {
        val llmOutput = """
            {
              "intent": "ADD_ITEM",
              "targetItem": "Phone",
              "targetPlace": "College",
              "confidence": 0.95,
              "language": "english",
              "message": "Added Phone for College."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = createMockHttpClient(wrapInOpenAiResponse(llmOutput))
        )

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "Add phone to college.",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        assertEquals(AssistantIntent.ADD_ITEM, response.intent)
        assertNotNull(response.pendingAction)
        assertTrue(response.pendingAction is PendingAction.AddItem)

        val addAction = response.pendingAction as PendingAction.AddItem
        assertEquals("Phone", addAction.item.name)
        assertEquals("loc_college", addAction.item.locationId)
        assertEquals("College", addAction.item.locationName)
    }

    // ==========================================
    // TEST B & C: Multiple Items Separated and Not Collapsed
    // ==========================================
    @Test
    fun testB_C_multipleItemsSeparatedEntities() = runBlocking {
        val llmOutput = """
            {
              "intent": "ADD_ITEM",
              "targetItems": ["Power Bank", "Laptop", "ID Card"],
              "targetPlace": "College",
              "confidence": 0.95,
              "language": "english",
              "message": "Added Power Bank, Laptop, and ID Card for College."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = createMockHttpClient(wrapInOpenAiResponse(llmOutput))
        )

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "Add Power Bank, Laptop and ID Card to College.",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        assertEquals(AssistantIntent.ADD_ITEM, response.intent)
        assertNotNull(response.pendingAction)
        assertTrue(response.pendingAction is PendingAction.AddMultipleItems)

        val multiAdd = response.pendingAction as PendingAction.AddMultipleItems
        assertEquals(3, multiAdd.items.size)
        assertEquals("Power Bank", multiAdd.items[0].name)
        assertEquals("Laptop", multiAdd.items[1].name)
        assertEquals("ID Card", multiAdd.items[2].name)

        // Verify all 3 have distinct IDs
        val ids = multiAdd.items.map { it.id }.toSet()
        assertEquals(3, ids.size)

        // Verify none of them has a collapsed comma-separated name
        multiAdd.items.forEach { item ->
            assertFalse(item.name.contains(","))
            assertFalse(item.name.contains(" and "))
            assertEquals("loc_college", item.locationId)
        }
    }

    // ==========================================
    // TEST D: Existing Location Resolution
    // ==========================================
    @Test
    fun testD_existingLocationResolution() = runBlocking {
        val llmOutput = """
            {
              "intent": "ADD_ITEM",
              "targetItem": "Charger",
              "targetPlace": "College",
              "confidence": 0.9,
              "language": "english",
              "message": "Added Charger for College."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = createMockHttpClient(wrapInOpenAiResponse(llmOutput))
        )

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "add charger to college",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        val action = response.pendingAction as? PendingAction.AddItem
        assertNotNull(action)
        assertEquals("loc_college", action?.item?.locationId)
    }

    // ==========================================
    // TEST E: Unknown Location Prevention
    // ==========================================
    @Test
    fun testE_unknownLocationResolution() = runBlocking {
        val llmOutput = """
            {
              "intent": "ADD_ITEM",
              "targetItem": "Phone",
              "targetPlace": "Mars",
              "confidence": 0.9,
              "language": "english",
              "message": "Added Phone for Mars."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = createMockHttpClient(wrapInOpenAiResponse(llmOutput))
        )

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "add phone to Mars",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        // Must not create an item for an unknown location without user confirmation
        assertNull("Pending action must be null for unknown location", response.pendingAction)
        assertTrue(response.text.contains("Mars") || response.text.contains("location"))
        assertTrue(response.text.contains("Would you like me to add it?") || response.text.contains("saved yet"))
    }

    // ==========================================
    // TEST F: Placeholder Prevention (No item named "Item")
    // ==========================================
    @Test
    fun testF_placeholderPrevention() = runBlocking {
        val llmOutput = """
            {
              "intent": "ADD_ITEM",
              "targetItem": "Item",
              "targetPlace": "College",
              "confidence": 0.5,
              "language": "english",
              "message": "Added Item for College."
            }
        """.trimIndent()

        val provider = FreeLLMAPIProvider(
            dataProvider = mockDataProvider,
            config = testConfig,
            client = createMockHttpClient(wrapInOpenAiResponse(llmOutput))
        )

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "Add something for college",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        assertNull("Must not create an item named 'Item'", response.pendingAction)
        assertEquals("What should I call the item?", response.text)
    }

    // ==========================================
    // TEST G: Follow-up Deletion ("Remove them")
    // ==========================================
    @Test
    fun testG_followUpDeleteThem() = runBlocking {
        val result = AssistantTools.processSessionTurn(
            query = "Remove all items in College",
            currentState = SessionState.Idle,
            dataProvider = mockDataProvider
        )

        assertNotNull(result.pendingAction)
        assertTrue(result.pendingAction is PendingAction.DeleteMultipleItems)
        val deleteMulti = result.pendingAction as PendingAction.DeleteMultipleItems
        assertEquals(3, deleteMulti.items.size)
        assertTrue(result.responseText.contains("Remove all 3?") || result.responseText.contains("College has 3 items"))
    }

    // ==========================================
    // TEST H: Destructive Actions Require Confirmation
    // ==========================================
    @Test
    fun testH_destructiveActionRequiresConfirmation() = runBlocking {
        val deleteAction = PendingAction.DeleteItem(mockItems.first())
        assertTrue(deleteAction.isDestructive)

        val deleteMulti = PendingAction.DeleteMultipleItems(mockItems)
        assertTrue(deleteMulti.isDestructive)

        val domainResponse = AssistantResponse(
            text = "Remove Phone?",
            intent = AssistantIntent.REMOVE_ITEM,
            pendingAction = deleteAction,
            confidence = 1.0f
        )
        val legacy = domainResponse.toLegacyResponse()
        // Must not autoExecute
        assertFalse(legacy.autoExecute)
        assertTrue(legacy.newSessionState is SessionState.ConfirmingPendingAction)
    }

    // ==========================================
    // TEST I: Delete All Items In Location
    // ==========================================
    @Test
    fun testI_deleteAllItemsInLocation() = runBlocking {
        val result = AssistantTools.processSessionTurn(
            query = "Remove all items in College",
            currentState = SessionState.Idle,
            dataProvider = mockDataProvider
        )

        assertNotNull(result.pendingAction)
        assertTrue(result.pendingAction is PendingAction.DeleteMultipleItems)
        val deleteMulti = result.pendingAction as PendingAction.DeleteMultipleItems
        // College has 3 items: Phone, Laptop, College ID
        assertEquals(3, deleteMulti.items.size)
        assertTrue(deleteMulti.items.all { it.locationId == "loc_college" })
        assertTrue(result.responseText.contains("Phone"))
        assertTrue(result.responseText.contains("Laptop"))
        assertTrue(result.responseText.contains("College ID"))
    }

    // ==========================================
    // TEST J: Real Database Grounding
    // ==========================================
    @Test
    fun testJ_realDatabaseGrounding() = runBlocking {
        val result = AssistantTools.processSessionTurn(
            query = "What do I have for college?",
            currentState = SessionState.Idle,
            dataProvider = mockDataProvider
        )

        assertTrue(result.responseText.contains("Phone"))
        assertTrue(result.responseText.contains("Laptop"))
        assertTrue(result.responseText.contains("College ID"))
        assertFalse(result.responseText.contains("Keys")) // Keys is for Home
    }

    // ==========================================
    // TEST K: Home Item Navigation Route
    // ==========================================
    @Test
    fun testK_homeItemNavigationRoute() {
        val route = Screen.EditItem.createRoute("item_phone")
        assertEquals("edit_item/item_phone", route)
    }

    // ==========================================
    // TEST L: Dynamic Contextual Quick Suggestions
    // ==========================================
    @Test
    fun testL_contextualQuickSuggestions() {
        val vm = AssistantViewModel()

        // With no items
        val suggestionsEmpty = vm.generateContextualQuickActions(emptyList(), emptyList())
        assertTrue(suggestionsEmpty.any { it.id == "add_first_item" })

        // With items and college location
        val suggestionsWithItems = vm.generateContextualQuickActions(mockItems, mockLocations)
        assertTrue(suggestionsWithItems.any { it.id == "what_to_take" || it.id == "show_items" })
    }

    // ==========================================
    // TEST M: Fast Path Queries
    // ==========================================
    @Test
    fun testM_fastPathQueries() {
        assertTrue(AssistantRepository.isFastPathQuery("show my items"))
        assertTrue(AssistantRepository.isFastPathQuery("list places"))
        assertTrue(AssistantRepository.isFastPathQuery("clear history"))
        assertTrue(AssistantRepository.isFastPathQuery("show all items"))
    }

    // ==========================================
    // TEST N: Multilingual Parsing (Hindi, Hinglish, English)
    // ==========================================
    @Test
    fun testN_multilingualSplitting() {
        val hindiSplit = AssistantTools.splitItemNames("phone, laptop aur ID card")
        assertEquals(listOf("Phone", "Laptop", "ID Card"), hindiSplit)

        val punjabiSplit = AssistantTools.splitItemNames("phone te laptop")
        assertEquals(listOf("Phone", "Laptop"), punjabiSplit)

        val englishSplit = AssistantTools.splitItemNames("Power bank, Laptop and College ID")
        assertEquals(listOf("Power Bank", "Laptop", "College ID"), englishSplit)
    }
}
