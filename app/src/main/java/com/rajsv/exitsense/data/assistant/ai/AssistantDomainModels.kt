package com.rajsv.exitsense.data.assistant.ai

import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.ZoneType

/**
 * Extensible language representation for multilingual voice & text input.
 * Supports English, Hindi, Punjabi, Hinglish, and mixed-language input.
 */
enum class AssistantLanguage(
    val code: String,
    val displayName: String,
    val localeTag: String
) {
    ENGLISH("en", "English", "en-IN"),
    HINDI("hi", "Hindi", "hi-IN"),
    PUNJABI("pa", "Punjabi", "pa-IN"),
    HINGLISH("hi-en", "Hinglish", "en-IN"),
    AUTO("auto", "Auto Detect", "en-IN");

    companion object {
        fun fromCode(code: String?): AssistantLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AUTO
        }
    }
}

/**
 * Standard semantic intents understood by the ExitSense Assistant.
 * Decouples user natural language understanding from internal application data and actions.
 */
enum class AssistantIntent(val description: String) {
    GET_ITEMS("Retrieve all active checklist items"),
    GET_PLACE_ITEMS("Retrieve checklist items associated with a specific place"),
    ADD_ITEM("Add one or more items to the checklist"),
    REMOVE_ITEM("Delete or remove an item from the checklist"),
    GET_REMINDER_HISTORY("Query past reminder logs and streak statistics"),
    GET_PLACES("List saved locations and geofences"),
    GET_PLACE_DETAILS("Get details or settings for a specific location"),
    CREATE_REMINDER("Configure a new location-based or time-based reminder"),
    GET_SAFETY_STATUS("Query tourist safety indicator, score, or advisories"),
    GET_SAFETY_ZONES("List configured tourist safety zones"),
    GENERAL_ASSISTANT_QUERY("General assistance, help, or departure query"),
    UNKNOWN("Intent could not be determined");

    val isWriteAction: Boolean
        get() = this == ADD_ITEM || this == REMOVE_ITEM || this == CREATE_REMINDER
}

/**
 * Minimal structured safety context for AI explanation.
 */
data class SafetyAssistantContext(
    val score: Int?,
    val riskLevel: RiskLevel?,
    val zoneName: String?,
    val zoneType: ZoneType?,
    val advisory: String,
    val isBasedOnSafetyZone: Boolean,
    val configuredZonesSummary: List<String> = emptyList(),
    val totalConfiguredZones: Int = 0
)

/**
 * Privacy-preserving, minimal application context object for AI reasoning.
 * Follows the strict security rule: never blindly send the entire local database.
 */
data class AssistantContext(
    val currentLocation: Location? = null,
    val relevantPlace: Location? = null,
    val relevantItems: List<ReminderItem> = emptyList(),
    val savedPlacesSummary: List<String> = emptyList(),
    val recentHistorySummary: List<HistoryEntry> = emptyList(),
    val safetyContext: SafetyAssistantContext? = null,
    val localDateTime: String = "",
    val preferredLanguage: AssistantLanguage = AssistantLanguage.ENGLISH,
    val activeScreen: String = "AssistantScreen",
    val sessionDraftSummary: String? = null
)

/**
 * Structured request object passed to the AI Provider abstraction.
 */
data class AssistantRequest(
    val userMessage: String,
    val inputLanguage: AssistantLanguage = AssistantLanguage.AUTO,
    val currentScreen: String = "AssistantScreen",
    val currentLocation: Location? = null,
    val context: AssistantContext
)

/**
 * Structured, verifiable response object returned by the AI Provider abstraction.
 */
data class AssistantResponse(
    val text: String,
    val language: AssistantLanguage = AssistantLanguage.ENGLISH,
    val intent: AssistantIntent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
    val confidence: Float? = null,
    val targetPlace: String? = null,
    val targetItem: String? = null,
    val pendingAction: PendingAction? = null,
    val isAiGenerated: Boolean = false,
    val executionMessage: String? = null,
    val errorMessage: String? = null
) {
    fun toLegacyResponse(sessionState: com.rajsv.exitsense.data.assistant.SessionState = com.rajsv.exitsense.data.assistant.SessionState.Idle): com.rajsv.exitsense.data.repository.AssistantResponse {
        val mappedActionType = when (intent) {
            AssistantIntent.GET_ITEMS -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_ALL_ITEMS
            AssistantIntent.GET_PLACE_ITEMS -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_ITEMS_FOR_LOCATION
            AssistantIntent.ADD_ITEM -> com.rajsv.exitsense.data.assistant.AssistantActionType.ACTION_ADD_ITEM
            AssistantIntent.REMOVE_ITEM -> com.rajsv.exitsense.data.assistant.AssistantActionType.ACTION_DELETE_ITEM
            AssistantIntent.GET_REMINDER_HISTORY -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_RECENT_HISTORY
            AssistantIntent.GET_PLACES -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_ALL_LOCATIONS
            AssistantIntent.GET_PLACE_DETAILS -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_LOCATION_BY_NAME
            AssistantIntent.CREATE_REMINDER -> com.rajsv.exitsense.data.assistant.AssistantActionType.CHECK_BEFORE_LEAVING
            AssistantIntent.GET_SAFETY_STATUS -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_SAFETY_STATUS
            AssistantIntent.GET_SAFETY_ZONES -> com.rajsv.exitsense.data.assistant.AssistantActionType.GET_ALL_SAFETY_ZONES
            AssistantIntent.GENERAL_ASSISTANT_QUERY -> com.rajsv.exitsense.data.assistant.AssistantActionType.GENERAL_QUERY
            AssistantIntent.UNKNOWN -> com.rajsv.exitsense.data.assistant.AssistantActionType.GENERAL_QUERY
        }

        return com.rajsv.exitsense.data.repository.AssistantResponse(
            answer = text,
            actionType = mappedActionType,
            isAiGenerated = isAiGenerated,
            pendingAction = pendingAction,
            newSessionState = if (pendingAction != null && pendingAction.isDestructive) {
                com.rajsv.exitsense.data.assistant.SessionState.ConfirmingPendingAction(pendingAction)
            } else sessionState,
            autoExecute = pendingAction != null && !pendingAction.isDestructive,
            errorMessage = errorMessage
        )
    }
}

