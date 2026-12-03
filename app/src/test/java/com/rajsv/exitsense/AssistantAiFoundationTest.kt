package com.rajsv.exitsense

import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.ai.AssistantAIProvider
import com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder
import com.rajsv.exitsense.data.assistant.ai.AssistantIntent
import com.rajsv.exitsense.data.assistant.ai.AssistantLanguage
import com.rajsv.exitsense.data.assistant.ai.AssistantRequest
import com.rajsv.exitsense.data.assistant.ai.AssistantResponse
import com.rajsv.exitsense.data.assistant.ai.LocalFallbackAIProvider
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.AssistantRepository
import com.rajsv.exitsense.data.repository.HistoryStats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantAiFoundationTest {

    private val mockLocations = listOf(
        Location(id = "loc_college", name = "College", icon = LocationIcon.COLLEGE, address = "Campus Block 34"),
        Location(id = "loc_hostel", name = "Hostel", icon = LocationIcon.HOSTEL, address = "Block A"),
        Location(id = "loc_home", name = "Home", icon = LocationIcon.HOME, address = "123 Main St")
    )

    private val mockItems = listOf(
        ReminderItem(id = "item_id_card", name = "College ID", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.CRITICAL),
        ReminderItem(id = "item_laptop", name = "Laptop", locationId = "loc_college", locationName = "College", importance = ImportanceLevel.HIGH),
        ReminderItem(id = "item_charger", name = "Charger", locationId = "loc_hostel", locationName = "Hostel", importance = ImportanceLevel.MEDIUM),
        ReminderItem(id = "item_keys", name = "Keys", locationId = "loc_home", locationName = "Home", importance = ImportanceLevel.HIGH)
    )

    private val mockHistory = listOf(
        HistoryEntry(id = "h1", itemId = "item_id_card", itemName = "College ID", itemIcon = ItemIcon.ID_CARD, locationName = "College", status = HistoryStatus.ACKNOWLEDGED, date = "25 Sep 2026", time = "09:00 AM"),
        HistoryEntry(id = "h2", itemId = "item_keys", itemName = "Keys", itemIcon = ItemIcon.KEYS, locationName = "Home", status = HistoryStatus.FORGOT, date = "24 Sep 2026", time = "08:30 AM")
    )

    private val mockDataProvider = object : AssistantDataProvider {
        override suspend fun getItems(): List<ReminderItem> = mockItems
        override suspend fun getLocations(): List<Location> = mockLocations
        override suspend fun getHistoryEntries(): List<HistoryEntry> = mockHistory
        override suspend fun getHistoryStats(): HistoryStats = HistoryStats(totalReminders = 2, acknowledged = 1, forgotten = 1, dismissed = 0, streak = 1)
    }

    @Test
    fun testLanguageDetection() {
        assertEquals(AssistantLanguage.ENGLISH, AssistantContextBuilder.detectLanguage("what should I take to college?"))
        assertEquals(AssistantLanguage.HINDI, AssistantContextBuilder.detectLanguage("कॉलेज के लिए क्या ले जाना है?"))
        assertEquals(AssistantLanguage.PUNJABI, AssistantContextBuilder.detectLanguage("ਮੇਰੇ ਕਾਲਜ ਲਈ ਕੀ ਲੈ ਕੇ ਜਾਣਾ ਹੈ?"))
        assertEquals(AssistantLanguage.HINGLISH, AssistantContextBuilder.detectLanguage("college ke liye kya leke jana hai"))
        assertEquals(AssistantLanguage.HINGLISH, AssistantContextBuilder.detectLanguage("hostel se nikalte waqt kya chahiye"))
    }

    @Test
    fun testContextBuilderFiltersOnlyRelevantPlaceAndItems() = runBlocking {
        // Query asks about College
        val request = AssistantContextBuilder.buildRequest(
            userMessage = "College se nikalte waqt kya leke jana hai?",
            dataProvider = mockDataProvider
        )

        assertEquals("College", request.context.relevantPlace?.name)
        assertEquals(AssistantLanguage.HINGLISH, request.inputLanguage)

        // Verify Privacy Filter: ONLY College items (College ID, Laptop) should be present, NOT Hostel or Home items
        val itemNames = request.context.relevantItems.map { it.name }
        assertTrue(itemNames.contains("College ID"))
        assertTrue(itemNames.contains("Laptop"))
        assertFalse(itemNames.contains("Charger"))
        assertFalse(itemNames.contains("Keys"))

        // Verify history filtered strictly to College
        assertEquals(1, request.context.recentHistorySummary.size)
        assertEquals("College ID", request.context.recentHistorySummary.first().itemName)
    }

    @Test
    fun testAssistantIntentAttributes() {
        assertTrue(AssistantIntent.ADD_ITEM.isWriteAction)
        assertTrue(AssistantIntent.REMOVE_ITEM.isWriteAction)
        assertTrue(AssistantIntent.CREATE_REMINDER.isWriteAction)
        assertFalse(AssistantIntent.GET_ITEMS.isWriteAction)
        assertFalse(AssistantIntent.GET_PLACE_ITEMS.isWriteAction)
        assertFalse(AssistantIntent.GENERAL_ASSISTANT_QUERY.isWriteAction)
    }

    @Test
    fun testLocalFallbackAIProviderIntegration() = runBlocking {
        var fallbackCalled = false
        val provider = LocalFallbackAIProvider { request ->
            fallbackCalled = true
            AssistantResponse(
                text = "You need your College ID and Laptop for College.",
                language = request.inputLanguage,
                intent = AssistantIntent.GET_PLACE_ITEMS,
                targetPlace = "College",
                isAiGenerated = false
            )
        }

        val request = AssistantContextBuilder.buildRequest(
            userMessage = "What to take for college?",
            dataProvider = mockDataProvider
        )

        val response = provider.generateResponse(request)
        assertTrue(fallbackCalled)
        assertEquals("You need your College ID and Laptop for College.", response.text)
        assertEquals(AssistantIntent.GET_PLACE_ITEMS, response.intent)
        assertEquals("College", response.targetPlace)
    }

    @Test
    fun testAssistantRepositoryWithCustomProvider() = runBlocking {
        val customProvider = object : AssistantAIProvider {
            override val providerId: String = "TestAiProvider"
            override fun isAvailable(): Boolean = true
            override suspend fun generateResponse(request: AssistantRequest): AssistantResponse {
                return AssistantResponse(
                    text = "AI Answer for: ${request.userMessage}",
                    language = request.inputLanguage,
                    intent = AssistantIntent.GET_ITEMS,
                    isAiGenerated = true
                )
            }
        }

        val repoResponse = AssistantRepository.processQueryWithProvider(
            dataProvider = mockDataProvider,
            userQuery = "Show my checklist",
            provider = customProvider
        )

        assertTrue(repoResponse.isAiGenerated)
        assertEquals("AI Answer for: Show my checklist", repoResponse.answer)
    }

    @Test
    fun testAssistantResponseToLegacyResponseMapping() {
        val testItem = ReminderItem(name = "Notebook")
        val addAction = PendingAction.AddItem(testItem)

        val aiResponse = AssistantResponse(
            text = "Shall I add Notebook?",
            language = AssistantLanguage.ENGLISH,
            intent = AssistantIntent.ADD_ITEM,
            pendingAction = addAction,
            isAiGenerated = true
        )

        val legacy = aiResponse.toLegacyResponse(SessionState.Idle)
        assertEquals("Shall I add Notebook?", legacy.answer)
        assertEquals(com.rajsv.exitsense.data.assistant.AssistantActionType.ACTION_ADD_ITEM, legacy.actionType)
        assertEquals(addAction, legacy.pendingAction)
        assertTrue(legacy.isAiGenerated)
        assertTrue(legacy.autoExecute)
    }
}
