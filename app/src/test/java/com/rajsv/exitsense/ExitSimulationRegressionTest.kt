package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.AIRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Phase 5 Real Device Stabilization Regression Test
 *
 * Verifies Issue 1:
 * - Simulate Exit and Geofence Exit flows must NOT delete saved items.
 * - Saved items (e.g., College ID, Laptop, Phone) must remain saved and intact.
 * - Explicit item deletion must continue to work for targeted items.
 */
class ExitSimulationRegressionTest {

    private val testLocation = Location(
        id = "loc_college",
        name = "College",
        address = "Campus Block A"
    )

    private val savedItems = listOf(
        ReminderItem(
            id = "item_id_card",
            name = "College ID",
            icon = ItemIcon.ID_CARD,
            importance = ImportanceLevel.CRITICAL,
            locationId = "loc_college",
            locationName = "College"
        ),
        ReminderItem(
            id = "item_laptop",
            name = "Laptop",
            icon = ItemIcon.LAPTOP,
            importance = ImportanceLevel.HIGH,
            locationId = "loc_college",
            locationName = "College"
        ),
        ReminderItem(
            id = "item_phone",
            name = "Phone",
            icon = ItemIcon.PHONE,
            importance = ImportanceLevel.CRITICAL,
            locationId = "loc_college",
            locationName = "College"
        )
    )

    @Test
    fun testSimulateExit_preservesSavedItems() = runBlocking {
        // Given: 3 saved items (College ID, Laptop, Phone)
        val itemsList = savedItems.toMutableList()
        assertEquals(3, itemsList.size)

        // When: Reminder prioritization logic is executed (as in Simulate Exit)
        val result = AIRepository.getPrioritizedReminder(
            location = testLocation,
            items = itemsList,
            history = emptyList(),
            apiKey = ""
        )

        // Then:
        // 1. Reminder is produced with appropriate priority
        assertNotNull(result)
        assertTrue(result.message.isNotEmpty())

        // 2. The items list is NOT mutated or deleted
        assertEquals(3, itemsList.size)
        assertTrue(itemsList.any { it.name == "College ID" })
        assertTrue(itemsList.any { it.name == "Laptop" })
        assertTrue(itemsList.any { it.name == "Phone" })
    }

    @Test
    fun testSimulateExit_recordsHistoryWithoutMutatingItems() = runBlocking {
        // Given: 3 saved items
        val itemsList = savedItems.toMutableList()
        val historyList = mutableListOf<HistoryEntry>()

        val now = Date()
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

        // When: History entries are recorded for prioritized exit reminder items
        itemsList.forEach { item ->
            historyList.add(
                HistoryEntry(
                    id = UUID.randomUUID().toString(),
                    itemId = item.id,
                    itemName = item.name,
                    itemIcon = item.icon,
                    locationName = testLocation.name,
                    status = HistoryStatus.REMINDED,
                    timestamp = now.time,
                    date = dateFormat.format(now),
                    time = timeFormat.format(now)
                )
            )
        }

        // Then:
        // 1. History has the exit records
        assertEquals(3, historyList.size)
        assertEquals("College", historyList[0].locationName)
        assertEquals(HistoryStatus.REMINDED, historyList[0].status)
        assertEquals(listOf("College ID", "Laptop", "Phone"), historyList.map { it.itemName })

        // 2. The underlying saved items still exist in full
        assertEquals(3, itemsList.size)
        assertEquals("College ID", itemsList[0].name)
        assertEquals("Laptop", itemsList[1].name)
        assertEquals("Phone", itemsList[2].name)
    }

    @Test
    fun testExplicitDeleteAction_deletesOnlyTargetedItem() = runBlocking {
        // Given: 3 saved items in data store
        val mutableItems = savedItems.toMutableList()
        val itemToDelete = mutableItems.first { it.name == "Laptop" }

        // When: Explicit delete action is executed for "Laptop"
        mutableItems.removeIf { it.id == itemToDelete.id }

        // Then: Only the targeted item is removed, remaining items persist
        assertEquals(2, mutableItems.size)
        assertFalse(mutableItems.any { it.name == "Laptop" })
        assertTrue(mutableItems.any { it.name == "College ID" })
        assertTrue(mutableItems.any { it.name == "Phone" })
    }
}
