package com.rajsv.exitsense.data.assistant

import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem

enum class ActionType {
    ADD_ITEM,
    EDIT_ITEM,
    DELETE_ITEM,
    PIN_ITEM,
    TOGGLE_ITEM_ACTIVE,
    ADD_LOCATION,
    EDIT_LOCATION,
    DELETE_LOCATION,
    PIN_LOCATION,
    TOGGLE_LOCATION_ACTIVE,
    CLEAR_HISTORY
}

sealed class PendingAction {
    abstract val actionType: ActionType
    abstract val isDestructive: Boolean
    abstract val description: String
    abstract val targetName: String

    data class AddItem(
        val item: ReminderItem
    ) : PendingAction() {
        override val actionType = ActionType.ADD_ITEM
        override val isDestructive = false
        override val description = "Add new reminder item '${item.name}'"
        override val targetName = item.name
    }

    data class AddMultipleItems(
        val items: List<ReminderItem>
    ) : PendingAction() {
        override val actionType = ActionType.ADD_ITEM
        override val isDestructive = false
        override val description = "Add ${items.size} reminder items: ${items.joinToString(", ") { it.name }}"
        override val targetName = items.joinToString(", ") { it.name }
    }

    data class EditItem(
        val item: ReminderItem
    ) : PendingAction() {
        override val actionType = ActionType.EDIT_ITEM
        override val isDestructive = false
        override val description = "Update item '${item.name}'"
        override val targetName = item.name
    }

    data class DeleteItem(
        val item: ReminderItem
    ) : PendingAction() {
        override val actionType = ActionType.DELETE_ITEM
        override val isDestructive = true
        override val description = "Delete reminder item '${item.name}' permanently"
        override val targetName = item.name
    }

    data class DeleteMultipleItems(
        val items: List<ReminderItem>
    ) : PendingAction() {
        override val actionType = ActionType.DELETE_ITEM
        override val isDestructive = true
        override val description = "Delete ${items.size} items: ${items.joinToString(", ") { it.name }} permanently"
        override val targetName = items.joinToString(", ") { it.name }
    }

    data class PinItem(
        val item: ReminderItem,
        val pin: Boolean
    ) : PendingAction() {
        override val actionType = ActionType.PIN_ITEM
        override val isDestructive = false
        override val description = if (pin) "Pin '${item.name}' to top" else "Unpin '${item.name}'"
        override val targetName = item.name
    }

    data class ToggleItemActive(
        val item: ReminderItem,
        val active: Boolean
    ) : PendingAction() {
        override val actionType = ActionType.TOGGLE_ITEM_ACTIVE
        override val isDestructive = false
        override val description = if (active) "Activate reminder '${item.name}'" else "Deactivate reminder '${item.name}'"
        override val targetName = item.name
    }

    data class AddLocation(
        val location: Location
    ) : PendingAction() {
        override val actionType = ActionType.ADD_LOCATION
        override val isDestructive = false
        override val description = "Add place '${location.name}' (${location.address.ifBlank { "Radius: ${location.radiusInMeters}m" }})"
        override val targetName = location.name
    }

    data class EditLocation(
        val location: Location
    ) : PendingAction() {
        override val actionType = ActionType.EDIT_LOCATION
        override val isDestructive = false
        override val description = "Update place '${location.name}'"
        override val targetName = location.name
    }

    data class DeleteLocation(
        val location: Location
    ) : PendingAction() {
        override val actionType = ActionType.DELETE_LOCATION
        override val isDestructive = true
        override val description = "Delete place '${location.name}' and remove its active exit geofence"
        override val targetName = location.name
    }

    data class PinLocation(
        val location: Location,
        val pin: Boolean
    ) : PendingAction() {
        override val actionType = ActionType.PIN_LOCATION
        override val isDestructive = false
        override val description = if (pin) "Pin place '${location.name}'" else "Unpin place '${location.name}'"
        override val targetName = location.name
    }

    data class ToggleLocationActive(
        val location: Location,
        val active: Boolean
    ) : PendingAction() {
        override val actionType = ActionType.TOGGLE_LOCATION_ACTIVE
        override val isDestructive = false
        override val description = if (active) "Enable exit geofencing for '${location.name}'" else "Disable exit geofencing for '${location.name}'"
        override val targetName = location.name
    }

    data object ClearHistory : PendingAction() {
        override val actionType = ActionType.CLEAR_HISTORY
        override val isDestructive = true
        override val description = "Clear all reminder history logs and reset streak statistics"
        override val targetName = "All History"
    }
}

data class ActionResult(
    val success: Boolean,
    val message: String,
    val error: String? = null
)
