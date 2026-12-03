package com.rajsv.exitsense.data.assistant

import com.rajsv.exitsense.data.model.DayOfWeek
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import java.util.UUID

enum class SlotToCollect {
    NONE,
    ITEM_NAME,
    ITEM_LOCATION,
    ITEM_CONDITION,
    ITEM_TIME,
    ITEM_DAYS,
    ITEM_IMPORTANCE,
    LOCATION_NAME,
    LOCATION_ADDRESS,
    LOCATION_RADIUS,
    CONFIRM_ACTION
}

enum class AwaitingInput {
    NONE,
    ITEM_NAME,
    ITEM_LOCATION,
    ITEM_CONDITION,
    ITEM_REMINDER_TIME,
    ITEM_IMPORTANCE,
    LOCATION_NAME,
    LOCATION_RADIUS,
    CONFIRMATION,
    DISAMBIGUATION
}

data class ConversationContext(
    val activeIntent: AssistantActionType = AssistantActionType.GENERAL_QUERY,
    val itemDraft: ItemDraft? = null,
    val locationDraft: LocationDraft? = null,
    val pendingAction: PendingAction? = null,
    val awaitingInput: AwaitingInput = AwaitingInput.NONE,
    val lastMentionedItem: String? = null,
    val lastMentionedItems: List<String> = emptyList(),
    val lastMentionedItemIds: List<String> = emptyList(),
    val lastAddedItemIds: List<String> = emptyList(),
    val lastMentionedLocation: String? = null,
    val lastMentionedLocationId: String? = null,
    val lastAssistantQuestion: String? = null,
    val ambiguousOptions: List<String> = emptyList()
)

data class ItemDraft(
    val id: String = UUID.randomUUID().toString(),
    val name: String? = null,
    val names: List<String> = emptyList(),
    val locationId: String? = null,
    val locationName: String? = null,
    val condition: ReminderCondition? = null,
    val reminderTime: String? = null,
    val daysNeeded: List<DayOfWeek> = emptyList(),
    val importance: ImportanceLevel = ImportanceLevel.MEDIUM,
    val importanceExplicitlySet: Boolean = false,
    val icon: ItemIcon? = null,
    val isEdit: Boolean = false,
    val originalItem: ReminderItem? = null,
    val targetSlot: SlotToCollect = SlotToCollect.NONE
) {
    val allItemNames: List<String>
        get() = if (names.isNotEmpty()) names else if (!name.isNullOrBlank()) listOf(name) else emptyList()

    fun isComplete(): Boolean {
        if (allItemNames.isEmpty()) return false
        if (locationName == null && locationId == null) return false
        if (condition == null) return false
        if (condition == ReminderCondition.TIME_BASED && reminderTime.isNullOrBlank()) return false
        return true
    }

    fun nextMissingSlot(isSingleTurnComplete: Boolean = false): SlotToCollect {
        return when {
            allItemNames.isEmpty() -> SlotToCollect.ITEM_NAME
            locationName == null && locationId == null -> SlotToCollect.ITEM_LOCATION
            condition == null -> SlotToCollect.ITEM_CONDITION
            condition == ReminderCondition.TIME_BASED && reminderTime.isNullOrBlank() -> SlotToCollect.ITEM_TIME
            !importanceExplicitlySet && !isSingleTurnComplete -> SlotToCollect.ITEM_IMPORTANCE
            else -> SlotToCollect.CONFIRM_ACTION
        }
    }

    fun toReminderItems(): List<ReminderItem> {
        val targetNames = allItemNames.ifEmpty { listOf(name ?: originalItem?.name ?: "Item") }
        val finalLocId = if (locationId == "anywhere" || locationId == "none") null else (locationId ?: originalItem?.locationId)
        val finalLocName = if (locationName == "Anywhere" || locationName == "None") null else (locationName ?: originalItem?.locationName)

        return targetNames.map { rawItemName ->
            val (canonicalName, defaultIcon) = AssistantTools.normalizeCanonicalItem(rawItemName)
            val resolvedIcon = icon ?: (if (targetNames.size == 1) originalItem?.icon else null) ?: defaultIcon
            ReminderItem(
                id = if (targetNames.size == 1 && originalItem != null) originalItem.id else UUID.randomUUID().toString(),
                name = canonicalName,
                icon = resolvedIcon,
                locationId = finalLocId,
                locationName = finalLocName,
                condition = condition ?: originalItem?.condition ?: ReminderCondition.LEAVING_LOCATION,
                reminderTime = reminderTime ?: originalItem?.reminderTime,
                daysNeeded = if (daysNeeded.isNotEmpty()) daysNeeded else (originalItem?.daysNeeded ?: emptyList()),
                importance = importance,
                isActive = originalItem?.isActive ?: true,
                isPinned = originalItem?.isPinned ?: false,
                createdAt = System.currentTimeMillis()
            )
        }
    }

    fun toReminderItem(): ReminderItem = toReminderItems().first()
}

data class LocationDraft(
    val id: String = UUID.randomUUID().toString(),
    val name: String? = null,
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusInMeters: Int = 100,
    val radiusExplicitlySet: Boolean = false,
    val icon: LocationIcon? = null,
    val isEdit: Boolean = false,
    val originalLocation: Location? = null,
    val targetSlot: SlotToCollect = SlotToCollect.NONE
) {
    fun isComplete(): Boolean = !name.isNullOrBlank()

    fun nextMissingSlot(): SlotToCollect {
        return when {
            name.isNullOrBlank() -> SlotToCollect.LOCATION_NAME
            !radiusExplicitlySet -> SlotToCollect.LOCATION_RADIUS
            else -> SlotToCollect.CONFIRM_ACTION
        }
    }

    fun toLocation(): Location {
        val finalName = name ?: originalLocation?.name ?: "Location"
        val resolvedIcon = icon ?: originalLocation?.icon ?: AssistantTools.resolveLocationIcon(finalName)
        return Location(
            id = originalLocation?.id ?: id,
            name = finalName,
            address = if (address.isNotBlank()) address else (originalLocation?.address ?: ""),
            latitude = if (latitude != 0.0) latitude else (originalLocation?.latitude ?: 0.0),
            longitude = if (longitude != 0.0) longitude else (originalLocation?.longitude ?: 0.0),
            radiusInMeters = radiusInMeters,
            icon = resolvedIcon,
            isActive = originalLocation?.isActive ?: true,
            isPinned = originalLocation?.isPinned ?: false,
            createdAt = originalLocation?.createdAt ?: System.currentTimeMillis()
        )
    }
}

sealed class SessionState {
    object Idle : SessionState()
    data class CollectingItem(
        val draft: ItemDraft,
        val context: ConversationContext = ConversationContext(
            itemDraft = draft,
            lastMentionedItem = draft.name,
            lastMentionedLocation = draft.locationName
        )
    ) : SessionState()

    data class CollectingLocation(
        val draft: LocationDraft,
        val context: ConversationContext = ConversationContext(
            locationDraft = draft,
            lastMentionedLocation = draft.name
        )
    ) : SessionState()

    data class ConfirmingPendingAction(
        val action: PendingAction,
        val context: ConversationContext = ConversationContext(
            pendingAction = action,
            awaitingInput = AwaitingInput.CONFIRMATION
        )
    ) : SessionState()
}
