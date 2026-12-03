package com.rajsv.exitsense.ui.screens.assistant

import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import java.util.UUID

enum class AssistantStatus {
    READY,
    LISTENING,
    THINKING,
    RESPONDING,
    RECOVERING,
    ERROR
}

enum class MessageSender {
    USER,
    ASSISTANT
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: MessageSender,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class QuickAction(
    val id: String,
    val title: String,
    val prompt: String,
    val iconName: String = "bolt"
)

val defaultQuickActions = listOf(
    QuickAction(
        id = "add_item",
        title = "Add an item",
        prompt = "Add an item to my checklist",
        iconName = "add"
    ),
    QuickAction(
        id = "add_place",
        title = "Add a place",
        prompt = "Add a new place or location",
        iconName = "location"
    ),
    QuickAction(
        id = "check_before_leaving",
        title = "Check before leaving",
        prompt = "What should I take before I leave right now?",
        iconName = "check"
    ),
    QuickAction(
        id = "show_my_items",
        title = "Show my items",
        prompt = "Show all my saved reminder items",
        iconName = "inventory"
    ),
    QuickAction(
        id = "find_lost_item",
        title = "Find a lost item",
        prompt = "Where did I last leave my item?",
        iconName = "search"
    )
)

data class AssistantUiState(
    val status: AssistantStatus = AssistantStatus.READY,
    val messages: List<ChatMessage> = emptyList(),
    val quickActions: List<QuickAction> = defaultQuickActions,
    val errorMessage: String? = null,
    val inputText: String = "",
    val isVoiceMode: Boolean = false,
    val pendingAction: PendingAction? = null,
    val sessionState: SessionState = SessionState.Idle
)
