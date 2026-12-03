package com.rajsv.exitsense.data.assistant

import android.content.Context
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import kotlinx.coroutines.flow.first

interface AssistantActionExecutor {
    suspend fun execute(action: PendingAction): ActionResult
}

class RepositoryActionExecutor(
    private val context: Context
) : AssistantActionExecutor {

    override suspend fun execute(action: PendingAction): ActionResult {
        return try {
            when (action) {
                is PendingAction.AddItem -> {
                    if (action.item.name.isBlank()) {
                        return ActionResult(success = false, message = "Item name cannot be blank", error = "BLANK_NAME")
                    }
                    ItemsRepository.addItem(context, action.item)
                    
                    // Post-write persistence verification
                    val persistedItems = ItemsRepository.getItems(context).first()
                    if (persistedItems.none { it.id == action.item.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify item persistence in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Added item '${action.item.name}' to your checklist."
                    )
                }

                is PendingAction.AddMultipleItems -> {
                    if (action.items.isEmpty()) {
                        return ActionResult(success = false, message = "No items to add", error = "EMPTY_ITEMS")
                    }
                    for (item in action.items) {
                        if (item.name.isBlank()) {
                            return ActionResult(success = false, message = "Item name cannot be blank", error = "BLANK_NAME")
                        }
                        ItemsRepository.addItem(context, item)
                    }
                    
                    // Post-write persistence verification for all added items
                    val persistedItems = ItemsRepository.getItems(context).first()
                    val missing = action.items.filter { item -> persistedItems.none { it.id == item.id } }
                    if (missing.isNotEmpty()) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify storage persistence for: ${missing.joinToString { it.name }}",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    val namesList = action.items.joinToString(" and ") { it.name }
                    ActionResult(
                        success = true,
                        message = "Added $namesList to your checklist."
                    )
                }

                is PendingAction.EditItem -> {
                    if (action.item.name.isBlank()) {
                        return ActionResult(success = false, message = "Item name cannot be blank", error = "BLANK_NAME")
                    }
                    ItemsRepository.updateItem(context, action.item)
                    
                    // Post-write persistence verification
                    val persistedItems = ItemsRepository.getItems(context).first()
                    if (persistedItems.none { it.id == action.item.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify item update in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Updated item '${action.item.name}'."
                    )
                }

                is PendingAction.DeleteItem -> {
                    ItemsRepository.deleteItem(context, action.item.id)
                    
                    // Post-delete persistence verification
                    val persistedItems = ItemsRepository.getItems(context).first()
                    if (persistedItems.any { it.id == action.item.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify item deletion in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Deleted item '${action.item.name}'."
                    )
                }

                is PendingAction.DeleteMultipleItems -> {
                    for (item in action.items) {
                        ItemsRepository.deleteItem(context, item.id)
                    }
                    
                    // Post-delete persistence verification
                    val persistedItems = ItemsRepository.getItems(context).first()
                    val deletedIds = action.items.map { it.id }.toSet()
                    val stillPresent = persistedItems.filter { it.id in deletedIds }
                    if (stillPresent.isNotEmpty()) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify deletion in storage for: ${stillPresent.joinToString { it.name }}",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    val namesList = action.items.joinToString(", ") { it.name }
                    ActionResult(
                        success = true,
                        message = "Deleted ${action.items.size} items ($namesList)."
                    )
                }

                is PendingAction.PinItem -> {
                    val updated = action.item.copy(isPinned = action.pin)
                    ItemsRepository.updateItem(context, updated)
                    val statusText = if (action.pin) "pinned" else "unpinned"
                    ActionResult(
                        success = true,
                        message = "${action.item.name} has been $statusText."
                    )
                }

                is PendingAction.ToggleItemActive -> {
                    val updated = action.item.copy(isActive = action.active)
                    ItemsRepository.updateItem(context, updated)
                    val statusText = if (action.active) "activated" else "deactivated"
                    ActionResult(
                        success = true,
                        message = "${action.item.name} has been $statusText."
                    )
                }

                is PendingAction.AddLocation -> {
                    if (action.location.name.isBlank()) {
                        return ActionResult(success = false, message = "Location name cannot be blank", error = "BLANK_NAME")
                    }
                    if (action.location.latitude !in -90.0..90.0 || action.location.longitude !in -180.0..180.0) {
                        return ActionResult(success = false, message = "Invalid location coordinates", error = "INVALID_COORDINATES")
                    }
                    LocationsRepository.addLocation(context, action.location)
                    
                    // Post-write persistence verification
                    val persistedLocations = LocationsRepository.getLocations(context).first()
                    if (persistedLocations.none { it.id == action.location.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify location persistence in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Added place '${action.location.name}' and registered its exit geofence."
                    )
                }

                is PendingAction.EditLocation -> {
                    if (action.location.name.isBlank()) {
                        return ActionResult(success = false, message = "Location name cannot be blank", error = "BLANK_NAME")
                    }
                    LocationsRepository.updateLocation(context, action.location)
                    
                    // Post-write persistence verification
                    val persistedLocations = LocationsRepository.getLocations(context).first()
                    if (persistedLocations.none { it.id == action.location.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify location update in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Updated place '${action.location.name}'."
                    )
                }

                is PendingAction.DeleteLocation -> {
                    LocationsRepository.deleteLocation(context, action.location.id)
                    
                    // Post-delete persistence verification
                    val persistedLocations = LocationsRepository.getLocations(context).first()
                    if (persistedLocations.any { it.id == action.location.id }) {
                        return ActionResult(
                            success = false,
                            message = "Failed to verify location deletion in storage.",
                            error = "PERSISTENCE_VERIFICATION_FAILED"
                        )
                    }
                    
                    ActionResult(
                        success = true,
                        message = "Deleted place '${action.location.name}' and removed its exit geofence."
                    )
                }

                is PendingAction.PinLocation -> {
                    val updated = action.location.copy(isPinned = action.pin)
                    LocationsRepository.updateLocation(context, updated)
                    val statusText = if (action.pin) "pinned" else "unpinned"
                    ActionResult(
                        success = true,
                        message = "${action.location.name} has been $statusText."
                    )
                }

                is PendingAction.ToggleLocationActive -> {
                    val updated = action.location.copy(isActive = action.active)
                    LocationsRepository.updateLocation(context, updated)
                    val statusText = if (action.active) "activated (geofence active)" else "deactivated (geofence disabled)"
                    ActionResult(
                        success = true,
                        message = "${action.location.name} has been $statusText."
                    )
                }

                is PendingAction.ClearHistory -> {
                    HistoryRepository.clearHistory(context)
                    ActionResult(
                        success = true,
                        message = "Reminder history has been cleared."
                    )
                }
            }
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to execute action: ${e.message}",
                error = e.localizedMessage
            )
        }
    }
}
