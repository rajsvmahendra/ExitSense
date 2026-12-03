package com.rajsv.exitsense

import com.rajsv.exitsense.data.assistant.ActionResult
import com.rajsv.exitsense.data.assistant.ActionType
import com.rajsv.exitsense.data.assistant.AssistantActionExecutor
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.SlotToCollect
import com.rajsv.exitsense.data.model.DayOfWeek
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
import com.rajsv.exitsense.ui.screens.assistant.AssistantStatus
import com.rajsv.exitsense.ui.screens.assistant.AssistantViewModel
import com.rajsv.exitsense.ui.screens.assistant.MessageSender
import com.rajsv.exitsense.ui.screens.assistant.QuickAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeAssistantDataProvider(
    var items: MutableList<ReminderItem> = mutableListOf(),
    var locations: MutableList<Location> = mutableListOf(),
    var history: MutableList<HistoryEntry> = mutableListOf(),
    var stats: HistoryStats = HistoryStats(totalReminders = 0, acknowledged = 0, forgotten = 0, dismissed = 0, streak = 0)
) : AssistantDataProvider {
    override suspend fun getItems(): List<ReminderItem> = items
    override suspend fun getLocations(): List<Location> = locations
    override suspend fun getHistoryEntries(): List<HistoryEntry> = history
    override suspend fun getHistoryStats(): HistoryStats = stats
}

class FakeActionExecutor(
    private val dataProvider: FakeAssistantDataProvider,
    var simulatePersistenceFailure: Boolean = false
) : AssistantActionExecutor {
    var lastExecutedAction: PendingAction? = null

    override suspend fun execute(action: PendingAction): ActionResult {
        lastExecutedAction = action

        if (simulatePersistenceFailure) {
            return ActionResult(
                success = false,
                message = "Failed to verify item persistence in storage.",
                error = "PERSISTENCE_VERIFICATION_FAILED"
            )
        }

        return when (action) {
            is PendingAction.AddItem -> {
                if (action.item.name.isBlank()) {
                    ActionResult(success = false, message = "Item name cannot be blank", error = "BLANK_NAME")
                } else {
                    dataProvider.items.add(action.item)
                    if (dataProvider.items.none { it.id == action.item.id }) {
                        ActionResult(success = false, message = "Failed to verify item persistence in storage.", error = "PERSISTENCE_VERIFICATION_FAILED")
                    } else {
                        val locInfo = if (!action.item.locationName.isNullOrBlank()) " for ${action.item.locationName}" else ""
                        ActionResult(success = true, message = "Done. Your ${action.item.name} is saved$locInfo.")
                    }
                }
            }
            is PendingAction.EditItem -> {
                val idx = dataProvider.items.indexOfFirst { it.id == action.item.id }
                if (idx != -1) {
                    dataProvider.items[idx] = action.item
                    ActionResult(success = true, message = "Done. Updated ${action.item.name}.")
                } else {
                    ActionResult(success = false, message = "Item not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.DeleteItem -> {
                dataProvider.items.removeAll { it.id == action.item.id }
                ActionResult(success = true, message = "Done. Your ${action.item.name} has been deleted.")
            }
            is PendingAction.DeleteMultipleItems -> {
                val ids = action.items.map { it.id }.toSet()
                dataProvider.items.removeAll { it.id in ids }
                ActionResult(success = true, message = "Done. Removed ${action.items.size} items.")
            }
            is PendingAction.PinItem -> {
                val idx = dataProvider.items.indexOfFirst { it.id == action.item.id }
                if (idx != -1) {
                    dataProvider.items[idx] = action.item.copy(isPinned = action.pin)
                    val statusText = if (action.pin) "pinned" else "unpinned"
                    ActionResult(success = true, message = "${action.item.name} has been $statusText.")
                } else {
                    ActionResult(success = false, message = "Item not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.ToggleItemActive -> {
                val idx = dataProvider.items.indexOfFirst { it.id == action.item.id }
                if (idx != -1) {
                    dataProvider.items[idx] = action.item.copy(isActive = action.active)
                    val statusText = if (action.active) "activated" else "deactivated"
                    ActionResult(success = true, message = "${action.item.name} has been $statusText.")
                } else {
                    ActionResult(success = false, message = "Item not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.AddLocation -> {
                if (action.location.name.isBlank()) {
                    ActionResult(success = false, message = "Location name cannot be blank", error = "BLANK_NAME")
                } else if (action.location.latitude !in -90.0..90.0 || action.location.longitude !in -180.0..180.0) {
                    ActionResult(success = false, message = "Invalid location coordinates", error = "INVALID_COORDINATES")
                } else {
                    dataProvider.locations.add(action.location)
                    ActionResult(success = true, message = "Done. ${action.location.name} has been added to your places.")
                }
            }
            is PendingAction.EditLocation -> {
                val idx = dataProvider.locations.indexOfFirst { it.id == action.location.id }
                if (idx != -1) {
                    dataProvider.locations[idx] = action.location
                    ActionResult(success = true, message = "Done. Updated place ${action.location.name}.")
                } else {
                    ActionResult(success = false, message = "Location not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.DeleteLocation -> {
                dataProvider.locations.removeAll { it.id == action.location.id }
                ActionResult(success = true, message = "Done. Place ${action.location.name} has been removed.")
            }
            is PendingAction.PinLocation -> {
                val idx = dataProvider.locations.indexOfFirst { it.id == action.location.id }
                if (idx != -1) {
                    dataProvider.locations[idx] = action.location.copy(isPinned = action.pin)
                    val statusText = if (action.pin) "pinned" else "unpinned"
                    ActionResult(success = true, message = "${action.location.name} has been $statusText.")
                } else {
                    ActionResult(success = false, message = "Location not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.ToggleLocationActive -> {
                val idx = dataProvider.locations.indexOfFirst { it.id == action.location.id }
                if (idx != -1) {
                    dataProvider.locations[idx] = action.location.copy(isActive = action.active)
                    val statusText = if (action.active) "activated (geofence active)" else "deactivated (geofence disabled)"
                    ActionResult(success = true, message = "${action.location.name} has been $statusText.")
                } else {
                    ActionResult(success = false, message = "Location not found", error = "NOT_FOUND")
                }
            }
            is PendingAction.AddMultipleItems -> {
                val blank = action.items.any { it.name.isBlank() }
                if (blank) {
                    ActionResult(success = false, message = "Item name cannot be blank", error = "BLANK_NAME")
                } else {
                    dataProvider.items.addAll(action.items)
                    val savedNames = action.items.joinToString(", ") { it.name }
                    val locInfo = if (!action.items.firstOrNull()?.locationName.isNullOrBlank()) " for ${action.items.first().locationName}" else ""
                    ActionResult(success = true, message = "Done. Saved $savedNames$locInfo.")
                }
            }
            is PendingAction.ClearHistory -> {
                dataProvider.history.clear()
                ActionResult(success = true, message = "Done. Reminder history has been cleared.")
            }
        }
    }
}

class AssistantViewModelTest {

    private lateinit var viewModel: AssistantViewModel
    private lateinit var fakeDataProvider: FakeAssistantDataProvider
    private lateinit var fakeActionExecutor: FakeActionExecutor
    private val testScope = CoroutineScope(Dispatchers.Unconfined)

    private val locBlock34 = Location(
        id = "loc_b34",
        name = "Block 34",
        address = "Academic Block 34",
        icon = LocationIcon.COLLEGE,
        radiusInMeters = 100
    )

    private val locBlock29 = Location(
        id = "loc_b29",
        name = "Block 29",
        address = "Academic Block 29",
        icon = LocationIcon.COLLEGE,
        radiusInMeters = 100
    )

    private val locHome = Location(
        id = "loc_home",
        name = "Home",
        address = "456 Main St",
        icon = LocationIcon.HOME,
        radiusInMeters = 100
    )

    private val itemLaptop = ReminderItem(
        id = "item_laptop",
        name = "Laptop",
        icon = ItemIcon.LAPTOP,
        locationId = "loc_b34",
        locationName = "Block 34",
        condition = ReminderCondition.LEAVING_LOCATION,
        importance = ImportanceLevel.HIGH
    )

    private val itemKeys = ReminderItem(
        id = "item_2",
        name = "House Keys",
        icon = ItemIcon.KEYS,
        locationId = "loc_home",
        locationName = "Home",
        condition = ReminderCondition.LEAVING_LOCATION,
        importance = ImportanceLevel.HIGH,
        isPinned = true
    )

    private val historyEntry1 = HistoryEntry(
        id = "hist_1",
        itemId = "item_laptop",
        itemName = "Laptop",
        itemIcon = ItemIcon.LAPTOP,
        locationName = "Block 34",
        status = HistoryStatus.ACKNOWLEDGED,
        timestamp = 1700000000000L,
        date = "15 Sep 2026",
        time = "08:30 AM"
    )

    @Before
    fun setUp() {
        AssistantRepository.ioDispatcher = Dispatchers.Unconfined

        fakeDataProvider = FakeAssistantDataProvider(
            items = mutableListOf(itemLaptop, itemKeys),
            locations = mutableListOf(locBlock34, locBlock29, locHome),
            history = mutableListOf(historyEntry1),
            stats = HistoryStats(totalReminders = 5, acknowledged = 4, forgotten = 1, dismissed = 0, streak = 3)
        )

        fakeActionExecutor = FakeActionExecutor(fakeDataProvider)

        viewModel = AssistantViewModel(
            dataProvider = fakeDataProvider,
            actionExecutor = fakeActionExecutor,
            customScope = testScope,
            simulatedDelayMs = 0L
        )
    }

    @After
    fun tearDown() {
        AssistantRepository.ioDispatcher = Dispatchers.IO
    }

    // =============================================================
    // 1. CONVERSATION TESTS (Section 24)
    // =============================================================

    @Test
    fun addItemStartsConversation() {
        viewModel.sendMessage("Add laptop")

        val state = viewModel.uiState.value
        assertEquals(2, state.messages.size)
        // Natural question asking for location
        assertTrue(state.messages[1].text.contains("Where do you usually need", ignoreCase = true))
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals("Laptop", draft.name)
        assertEquals(SlotToCollect.ITEM_LOCATION, draft.targetSlot)
    }

    @Test
    fun addItemCollectsLocation() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")

        val state = viewModel.uiState.value
        assertEquals(4, state.messages.size)
        // Natural question asking for condition
        assertTrue(state.messages[3].text.contains("When should I remind you", ignoreCase = true))
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals("loc_b34", draft.locationId)
        assertEquals("Block 34", draft.locationName)
        assertEquals(SlotToCollect.ITEM_CONDITION, draft.targetSlot)
    }

    @Test
    fun addItemCollectsCondition() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")
        viewModel.sendMessage("When I leave")

        val state = viewModel.uiState.value
        assertEquals(6, state.messages.size)
        // Natural question asking for importance
        assertTrue(state.messages[5].text.contains("How important should the reminder be", ignoreCase = true))
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals(ReminderCondition.LEAVING_LOCATION, draft.condition)
        assertEquals(SlotToCollect.ITEM_IMPORTANCE, draft.targetSlot)
    }

    @Test
    fun addItemCollectsImportance() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")
        viewModel.sendMessage("When I leave")
        viewModel.sendMessage("High")

        val state = viewModel.uiState.value
        assertEquals(8, state.messages.size)
        // Confirmation proposal with natural phrasing
        assertTrue(state.messages[7].text.contains("I'll save your laptop for Block 34 as a high-priority reminder when you leave", ignoreCase = true))
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)
        assertNotNull(state.pendingAction)

        // Confirm
        viewModel.sendMessage("Yes")

        val finalState = viewModel.uiState.value
        assertEquals(SessionState.Idle, finalState.sessionState)
        assertTrue(finalState.messages.last().text.contains("Done. Your laptop is saved for Block 34", ignoreCase = true))
    }

    @Test
    fun completeAddItemInOneMessage() {
        viewModel.sendMessage("Add my college ID for Block 34 and remind me when I leave")

        val state = viewModel.uiState.value
        assertEquals(2, state.messages.size)
        // Directly proposes confirmation without redundant slot questions
        assertTrue(state.messages[1].text.contains("I'll add your college ID for Block 34 and remind you when you leave", ignoreCase = true))
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)

        viewModel.sendMessage("Yes")

        val finalState = viewModel.uiState.value
        assertEquals(SessionState.Idle, finalState.sessionState)
        assertTrue(finalState.messages.last().text.contains("Done. Your college ID is saved for Block 34", ignoreCase = true))
        assertTrue(fakeDataProvider.items.any { it.name.equals("college ID", ignoreCase = true) })
    }

    @Test
    fun followUpUsesPreviousContext() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")
        viewModel.sendMessage("When I leave")

        var state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.CollectingItem)

        // Follow up answer "Critical" answering the importance question
        viewModel.sendMessage("Critical")

        state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)
        val pending = state.pendingAction as PendingAction.AddItem
        assertEquals(ImportanceLevel.CRITICAL, pending.item.importance)
    }

    @Test
    fun pronounResolvesToCurrentItem() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")
        viewModel.sendMessage("When I leave")

        // User uses pronoun "it" to adjust priority
        viewModel.sendMessage("Make it high priority")

        val state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)
        val pending = state.pendingAction as PendingAction.AddItem
        assertEquals(ImportanceLevel.HIGH, pending.item.importance)
        assertEquals("Laptop", pending.item.name)
    }

    @Test
    fun correctionUpdatesCurrentDraft() {
        viewModel.sendMessage("Add laptop to Block 34")

        var state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.CollectingItem)

        // User corrects location: "Actually Block 29"
        viewModel.sendMessage("Actually Block 29")

        state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals("loc_b29", draft.locationId)
        assertEquals("Block 29", draft.locationName)
        assertTrue(state.messages.last().text.contains("I'll use Block 29 instead", ignoreCase = true))
    }

    @Test
    fun cancelClearsConversation() {
        viewModel.sendMessage("Add laptop")
        viewModel.sendMessage("Block 34")

        // User cancels
        viewModel.sendMessage("Never mind")

        val state = viewModel.uiState.value
        assertEquals(SessionState.Idle, state.sessionState)
        assertNull(state.pendingAction)
        assertTrue(state.messages.last().text.contains("No problem. I won't save that", ignoreCase = true))
    }

    // =============================================================
    // 2. PERSISTENCE TESTS (Section 24)
    // =============================================================

    @Test
    fun assistantAddedItemAppearsInRepository() {
        viewModel.sendMessage("Add my Charger for Block 34 and remind me when I leave")
        viewModel.confirmPendingAction()

        val item = fakeDataProvider.items.firstOrNull { it.name == "Charger" }
        assertNotNull(item)
        assertEquals("loc_b34", item?.locationId)
        assertEquals("Block 34", item?.locationName)
    }

    @Test
    fun assistantAddedLocationAppearsInRepository() {
        // Multi-turn location creation
        viewModel.sendMessage("Add my college")

        var state = viewModel.uiState.value
        assertTrue(state.messages.last().text.contains("What should I call this place", ignoreCase = true))

        viewModel.sendMessage("Lovely Professional University")

        state = viewModel.uiState.value
        assertTrue(state.messages.last().text.contains("What radius should I use", ignoreCase = true))

        viewModel.sendMessage("100 is fine")

        state = viewModel.uiState.value
        assertTrue(state.messages.last().text.contains("I'll save Lovely Professional University", ignoreCase = true))

        viewModel.sendMessage("Yes")

        val loc = fakeDataProvider.locations.firstOrNull { it.name == "Lovely Professional University" }
        assertNotNull(loc)
        assertEquals(100, loc?.radiusInMeters)
    }

    @Test
    fun assistantEditedItemPersists() {
        viewModel.sendMessage("Change my Laptop reminder to when I leave Block 29")
        viewModel.confirmPendingAction()

        val updated = fakeDataProvider.items.first { it.id == "item_laptop" }
        assertEquals("loc_b29", updated.locationId)
        assertEquals("Block 29", updated.locationName)
    }

    @Test
    fun failedPersistenceDoesNotReportSuccess() {
        fakeActionExecutor.simulatePersistenceFailure = true

        viewModel.sendMessage("Add my Charger for Block 34 and remind me when I leave")
        viewModel.confirmPendingAction()

        val state = viewModel.uiState.value
        assertTrue(state.messages.last().text.contains("Failed to execute", ignoreCase = true) ||
                   state.messages.last().text.contains("Failed to complete action", ignoreCase = true))
    }

    // =============================================================
    // 3. ENTITY RESOLUTION TESTS (Section 24)
    // =============================================================

    @Test
    fun unknownItemRejected() {
        viewModel.sendMessage("Delete my motorcycle")

        val state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertTrue(state.messages.last().text.contains("I couldn't find a saved item called \"motorcycle\"", ignoreCase = true))
    }

    @Test
    fun unknownLocationRejected() {
        viewModel.sendMessage("Delete place Airport")

        val state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertTrue(state.messages.last().text.contains("I couldn't find a saved place called \"Airport\"", ignoreCase = true))
    }

    @Test
    fun duplicateItemRequestsClarification() {
        // Add a second laptop
        fakeDataProvider.items.add(ReminderItem(id = "item_laptop_2", name = "Laptop (Work)"))

        viewModel.sendMessage("Delete my laptop")

        val state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertTrue(state.messages.last().text.contains("I found multiple items called 'laptop'", ignoreCase = true))
    }

    // =============================================================
    // 4. SAFETY TESTS (Section 24)
    // =============================================================

    @Test
    fun deleteRequiresConfirmation() {
        viewModel.sendMessage("Delete my Laptop")

        var state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.DeleteItem)
        assertTrue(state.messages.last().text.contains("I found your Laptop. Are you sure you want to delete it?", ignoreCase = true))
        assertEquals(2, fakeDataProvider.items.size)

        // Confirm
        viewModel.sendMessage("Yes")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertEquals(1, fakeDataProvider.items.size)
        assertFalse(fakeDataProvider.items.any { it.name == "Laptop" })
    }

    @Test
    fun clearHistoryRequiresConfirmation() {
        viewModel.sendMessage("Clear my history")

        var state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.ClearHistory)

        viewModel.confirmPendingAction()

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertTrue(fakeDataProvider.history.isEmpty())
    }

    @Test
    fun cancelDeleteDoesNotMutateData() {
        viewModel.sendMessage("Delete my Laptop")

        var state = viewModel.uiState.value
        assertNotNull(state.pendingAction)

        // Cancel
        viewModel.sendMessage("don't save it")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertEquals(2, fakeDataProvider.items.size)
        assertTrue(fakeDataProvider.items.any { it.name == "Laptop" })
    }

    // =============================================================
    // 5. VOICE MODE & STATE TRANSITIONS (Section 24)
    // =============================================================

    @Test
    fun voiceStateTransitionsAndSpeechCallback() {
        var spokenText: String? = null

        assertEquals(AssistantStatus.READY, viewModel.uiState.value.status)

        // 1. Recognition started
        viewModel.startListening()
        assertEquals(AssistantStatus.LISTENING, viewModel.uiState.value.status)

        // 2. Partial speech result
        viewModel.onSpeechPartialResult("Add lap")
        assertEquals("Add lap", viewModel.uiState.value.inputText)

        // 3. Speech result received
        var shouldContinueResult = false
        viewModel.onSpeechRecognized("Add laptop") { text, shouldContinue ->
            spokenText = text
            shouldContinueResult = shouldContinue
        }

        val state = viewModel.uiState.value
        assertEquals(AssistantStatus.RESPONDING, state.status)
        assertEquals(2, state.messages.size)
        assertNotNull(spokenText)
        assertTrue(spokenText!!.contains("Where do you usually need", ignoreCase = true))
        assertTrue(shouldContinueResult)

        // 4. Transient error recovery
        viewModel.onSpeechRecovering()
        assertEquals(AssistantStatus.RECOVERING, viewModel.uiState.value.status)

        // 5. Fatal error
        viewModel.onSpeechError("Microphone error", isFatal = true)
        assertEquals(AssistantStatus.ERROR, viewModel.uiState.value.status)
        assertEquals("Microphone error", viewModel.uiState.value.errorMessage)

        // 6. Dismiss error
        viewModel.dismissError()
        assertEquals(AssistantStatus.READY, viewModel.uiState.value.status)
    }

    @Test
    fun testVoicePermissionDeniedError() {
        viewModel.setError("Microphone permission is required for voice input.")
        assertEquals(AssistantStatus.ERROR, viewModel.uiState.value.status)
        assertEquals("Microphone permission is required for voice input.", viewModel.uiState.value.errorMessage)
    }

    // =============================================================
    // 6. MULTI-ITEM CONVERSATIONAL WORKFLOWS & CANONICAL NORMALIZATION
    // =============================================================

    @Test
    fun canonicalItemNormalizationMobileToPhone() {
        // "Add my mobile for Block 34 and remind me when I leave" -> should resolve to "Phone" and ItemIcon.PHONE
        viewModel.sendMessage("Add my mobile for Block 34 and remind me when I leave")

        val state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.AddItem)
        val action = state.pendingAction as PendingAction.AddItem
        assertEquals("Phone", action.item.name)
        assertEquals(ItemIcon.PHONE, action.item.icon)
        assertEquals("Block 34", action.item.locationName)

        viewModel.sendMessage("yes")
        assertEquals(3, fakeDataProvider.items.size)
        assertTrue(fakeDataProvider.items.any { it.name == "Phone" && it.icon == ItemIcon.PHONE })
    }

    @Test
    fun canonicalItemNormalizationStudentIdToCollegeId() {
        // "Add student id for Block 34 and remind me when I leave" -> should resolve to "College ID" and ItemIcon.ID_CARD
        viewModel.sendMessage("Add student id for Block 34 and remind me when I leave")

        val state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.AddItem)
        val action = state.pendingAction as PendingAction.AddItem
        assertEquals("College ID", action.item.name)
        assertEquals(ItemIcon.ID_CARD, action.item.icon)
    }

    @Test
    fun multiItemAddCompleteRequestAndConfirm() {
        // Complete single turn with multiple items: "Add laptop and charger for Block 34 and remind me when I leave"
        viewModel.sendMessage("Add laptop and charger for Block 34 and remind me when I leave")

        var state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.AddMultipleItems)
        val action = state.pendingAction as PendingAction.AddMultipleItems
        assertEquals(2, action.items.size)
        assertTrue(action.items.any { it.name.equals("laptop", ignoreCase = true) })
        assertTrue(action.items.any { it.name.equals("charger", ignoreCase = true) })
        assertEquals("Block 34", action.items[0].locationName)
        assertEquals("Block 34", action.items[1].locationName)

        // Confirm
        viewModel.sendMessage("yes")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertEquals(4, fakeDataProvider.items.size) // 2 pre-existing + 2 new
        assertTrue(fakeDataProvider.items.any { it.name.equals("laptop", ignoreCase = true) })
        assertTrue(fakeDataProvider.items.any { it.name.equals("charger", ignoreCase = true) })
    }

    @Test
    fun multiItemAddMultiTurnSlotCollection() {
        // Turn 1: "I need to take my phone and keys" (Missing location)
        viewModel.sendMessage("I need to take my phone and keys")

        var state = viewModel.uiState.value
        assertNull(state.pendingAction)
        val assistantMsg1 = state.messages.last().text
        assertTrue(assistantMsg1.contains("Where", ignoreCase = true) || assistantMsg1.contains("location", ignoreCase = true))

        // Turn 2: Provide location "Block 34" -> asks condition
        viewModel.sendMessage("Block 34")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        val assistantMsg2 = state.messages.last().text
        assertTrue(assistantMsg2.contains("When should I remind you", ignoreCase = true))

        // Turn 3: Provide condition -> asks importance
        viewModel.sendMessage("When I leave")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        val assistantMsg3 = state.messages.last().text
        assertTrue(assistantMsg3.contains("How important", ignoreCase = true))

        // Turn 4: Provide importance -> shows confirmation
        viewModel.sendMessage("Medium")

        state = viewModel.uiState.value
        assertNotNull(state.pendingAction)
        assertTrue(state.pendingAction is PendingAction.AddMultipleItems)
        val action = state.pendingAction as PendingAction.AddMultipleItems
        assertEquals(2, action.items.size)
        assertEquals("Block 34", action.items[0].locationName)

        // Turn 5: Confirm
        viewModel.sendMessage("yes")

        state = viewModel.uiState.value
        assertNull(state.pendingAction)
        assertEquals(4, fakeDataProvider.items.size)
    }

    @Test
    fun voiceTerminationCommandStopsVoiceMode() {
        viewModel.startVoiceMode()
        assertTrue(viewModel.uiState.value.isVoiceMode)

        var spokenResult: String? = null
        var shouldContinue: Boolean? = null
        viewModel.sendMessage(customText = "stop listening", isVoiceInput = true) { spoken, cont ->
            spokenResult = spoken
            shouldContinue = cont
        }

        val state = viewModel.uiState.value
        assertFalse(state.isVoiceMode)
        assertEquals(AssistantStatus.READY, state.status)
        assertEquals(false, shouldContinue)
        assertEquals("Voice mode stopped.", spokenResult)
    }

    @Test
    fun continuousVoiceModeMultiTurnFlow() {
        viewModel.startVoiceMode()
        assertTrue(viewModel.uiState.value.isVoiceMode)

        // Turn 1: "Add my laptop"
        var cont1: Boolean? = null
        viewModel.onSpeechRecognized("Add my laptop") { _, cont -> cont1 = cont }
        assertTrue(cont1 == true)
        assertTrue(viewModel.uiState.value.sessionState is SessionState.CollectingItem)

        // Turn 2: "Block 34"
        var cont2: Boolean? = null
        viewModel.onSpeechRecognized("Block 34") { _, cont -> cont2 = cont }
        assertTrue(cont2 == true)

        // Turn 3: "When I leave"
        var cont3: Boolean? = null
        viewModel.onSpeechRecognized("When I leave") { _, cont -> cont3 = cont }
        assertTrue(cont3 == true)

        // Turn 4: "Critical"
        var cont4: Boolean? = null
        viewModel.onSpeechRecognized("Critical") { _, cont -> cont4 = cont }
        assertTrue(cont4 == true)
        assertTrue(viewModel.uiState.value.sessionState is SessionState.ConfirmingPendingAction)

        // Turn 5: "Yes"
        var cont5: Boolean? = null
        viewModel.onSpeechRecognized("Yes") { _, cont -> cont5 = cont }
        assertEquals(false, cont5)
        assertEquals(SessionState.Idle, viewModel.uiState.value.sessionState)
        assertTrue(fakeDataProvider.items.any { it.name == "Laptop" && it.importance == ImportanceLevel.CRITICAL })
    }

    @Test
    fun speechCandidateResolutionAcousticGarbledPrefix() {
        // User speech produced candidate "AJ laptop"
        viewModel.onSpeechRecognized(
            recognizedText = "AJ laptop",
            candidates = listOf("AJ laptop", "a j laptop", "laptop")
        )

        val state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals("Laptop", draft.name)
    }

    @Test
    fun spokenNumberWordNormalizationLocationMatch() {
        viewModel.sendMessage("Add laptop")

        // User speaks "block thirty four"
        viewModel.onSpeechRecognized(
            recognizedText = "block thirty four",
            candidates = listOf("block thirty four", "black thirty four")
        )

        val state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.CollectingItem)
        val draft = (state.sessionState as SessionState.CollectingItem).draft
        assertEquals("loc_b34", draft.locationId)
        assertEquals("Block 34", draft.locationName)
    }

    @Test
    fun conversationalAffirmationVariationsConfirmAction() {
        viewModel.sendMessage("Add my laptop for Block 34 and remind me when I leave")

        val state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)

        // User says "yeah" instead of formal "yes"
        viewModel.onSpeechRecognized(
            recognizedText = "yeah",
            candidates = listOf("yeah", "ya")
        )

        val finalState = viewModel.uiState.value
        assertEquals(SessionState.Idle, finalState.sessionState)
        assertTrue(finalState.messages.last().text.contains("Done. Your Laptop is saved for Block 34", ignoreCase = true))
    }

    @Test
    fun conversationalNegationVariationsCancelAction() {
        viewModel.sendMessage("Add my laptop for Block 34 and remind me when I leave")

        val state = viewModel.uiState.value
        assertTrue(state.sessionState is SessionState.ConfirmingPendingAction)

        // User says "nah"
        viewModel.onSpeechRecognized(
            recognizedText = "nah",
            candidates = listOf("nah", "no")
        )

        val finalState = viewModel.uiState.value
        assertEquals(SessionState.Idle, finalState.sessionState)
        assertTrue(finalState.messages.last().text.contains("No problem. I won't save that", ignoreCase = true))
    }

    @Test
    fun speechRecoverableError11KeepsVoiceModeActiveAndSetsRecovering() {
        viewModel.startVoiceMode()
        assertTrue(viewModel.uiState.value.isVoiceMode)

        // Recoverable error (e.g. error 11) transitions to RECOVERING without clearing voice mode
        viewModel.onSpeechRecovering()

        val state = viewModel.uiState.value
        assertTrue(state.isVoiceMode)
        assertEquals(AssistantStatus.RECOVERING, state.status)
        assertNull(state.errorMessage)
    }

    @Test
    fun speechFatalErrorStopsVoiceModeAndExposesError() {
        viewModel.startVoiceMode()
        assertTrue(viewModel.uiState.value.isVoiceMode)

        // Fatal error stops voice mode and shows error
        viewModel.onSpeechError("Speech recognition is not available on this device.", isFatal = true)

        val state = viewModel.uiState.value
        assertFalse(state.isVoiceMode)
        assertEquals(AssistantStatus.ERROR, state.status)
        assertEquals("Speech recognition is not available on this device.", state.errorMessage)
    }
}



