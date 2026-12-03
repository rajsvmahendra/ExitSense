package com.rajsv.exitsense.data.assistant.ai

import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds privacy-preserving, minimal [AssistantContext] and [AssistantRequest] objects.
 *
 * Enforces the strict security rule:
 * - Never blindly dump the entire database to an AI provider.
 * - Extracts only the specific place, associated items, and top relevant history entries
 *   directly relevant to the user's query.
 */
object AssistantContextBuilder {

    private val devanagariRegex = Regex("[\\u0900-\\u097F]")
    private val gurmukhiRegex = Regex("[\\u0A00-\\u0A7F]")

    private val hinglishKeywords = setOf(
        "kya", "hai", "leke", "jana", "nikal", "raha", "rahi", "hu", "chahiye",
        "batao", "kaunse", "cheezein", "saman", "dhyan", "rakhna", "yaad",
        "rakho", "bhool", "mat", "kal", "aaj", "parson", "jana", "ghar", "hostel"
    )

    /**
     * Detects input language based on script heuristics and romanized vocabulary.
     */
    fun detectLanguage(text: String): AssistantLanguage {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return AssistantLanguage.ENGLISH

        if (gurmukhiRegex.containsMatchIn(trimmed)) {
            return AssistantLanguage.PUNJABI
        }

        if (devanagariRegex.containsMatchIn(trimmed)) {
            return AssistantLanguage.HINDI
        }

        val tokens = trimmed.lowercase(Locale.getDefault())
            .split(Regex("[^a-zA-Z0-9]+"))
            .filter { it.isNotBlank() }

        val hinglishMatchCount = tokens.count { hinglishKeywords.contains(it) }
        if (hinglishMatchCount >= 2 || (tokens.size <= 3 && hinglishMatchCount >= 1)) {
            return AssistantLanguage.HINGLISH
        }

        return AssistantLanguage.ENGLISH
    }

    /**
     * Constructs a tailored [AssistantRequest] with filtered, minimal contextual data.
     */
    suspend fun buildRequest(
        userMessage: String,
        dataProvider: AssistantDataProvider,
        sessionState: SessionState = SessionState.Idle,
        currentLocation: Location? = null,
        currentScreen: String = "AssistantScreen",
        preferredLanguageOverride: AssistantLanguage? = null,
        now: Date = Date()
    ): AssistantRequest {
        val detectedLanguage = preferredLanguageOverride
            ?: detectLanguage(userMessage)

        val allLocations = dataProvider.getLocations()
        val allItems = dataProvider.getItems()
        val allHistory = dataProvider.getHistoryEntries()

        // 1. Identify relevant place if mentioned in message or session
        val relevantPlace = findRelevantPlace(userMessage, sessionState, currentLocation, allLocations)

        // 2. Select only items relevant to that place, or active items if general query (max 10)
        val relevantItems = if (relevantPlace != null) {
            allItems.filter { item ->
                item.locationId == relevantPlace.id ||
                item.locationName.equals(relevantPlace.name, ignoreCase = true)
            }
        } else {
            findRelevantItems(userMessage, allItems)
        }

        // 3. Select top relevant history entries (max 5)
        val recentHistory = filterRelevantHistory(relevantPlace, relevantItems, allHistory)

        // 4. Summarize saved places by name only (no coordinates or sensitive attributes)
        val savedPlacesSummary = allLocations.map { it.name }

        // 5. Session draft summary if active
        val draftSummary = when (sessionState) {
            is SessionState.CollectingItem -> "Collecting item draft: ${sessionState.draft.allItemNames.joinToString(", ")}"
            is SessionState.CollectingLocation -> "Collecting location draft: ${sessionState.draft.name ?: "Unknown"}"
            is SessionState.ConfirmingPendingAction -> "Awaiting confirmation for: ${sessionState.action.description}"
            is SessionState.Idle -> null
        }

        val allSafetyZones = dataProvider.getSafetyZones()
        val activeSafetyZone = allSafetyZones.firstOrNull { it.isActive }
        val safetyResult = com.rajsv.exitsense.service.safety.SafetyScoreCalculator.calculate(activeSafetyZone)
        val safetyContext = SafetyAssistantContext(
            score = if (safetyResult.isBasedOnSafetyZone) safetyResult.score else null,
            riskLevel = if (safetyResult.isBasedOnSafetyZone) safetyResult.riskLevel else null,
            zoneName = safetyResult.zoneName,
            zoneType = safetyResult.zoneType,
            advisory = safetyResult.advisory,
            isBasedOnSafetyZone = safetyResult.isBasedOnSafetyZone,
            configuredZonesSummary = allSafetyZones.map { "${it.name} (${it.zoneType.displayName})" },
            totalConfiguredZones = allSafetyZones.size
        )

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm (EEEE)", Locale.getDefault())
        val formattedDate = sdf.format(now)

        val context = AssistantContext(
            currentLocation = currentLocation,
            relevantPlace = relevantPlace,
            relevantItems = relevantItems,
            savedPlacesSummary = savedPlacesSummary,
            recentHistorySummary = recentHistory,
            safetyContext = safetyContext,
            localDateTime = formattedDate,
            preferredLanguage = detectedLanguage,
            activeScreen = currentScreen,
            sessionDraftSummary = draftSummary
        )

        return AssistantRequest(
            userMessage = userMessage,
            inputLanguage = detectedLanguage,
            currentScreen = currentScreen,
            currentLocation = currentLocation,
            context = context
        )
    }

    private fun findRelevantPlace(
        query: String,
        sessionState: SessionState,
        currentLocation: Location?,
        locations: List<Location>
    ): Location? {
        val lowerQuery = query.lowercase(Locale.getDefault())

        // Check if query explicitly matches a known location name
        val matchedLocation = locations.firstOrNull { loc ->
            val locName = loc.name.lowercase(Locale.getDefault())
            lowerQuery.contains(locName) ||
            (locName == "college" && (lowerQuery.contains("college") || lowerQuery.contains("campus") || lowerQuery.contains("ਕਾਲਜ"))) ||
            (locName == "hostel" && (lowerQuery.contains("hostel") || lowerQuery.contains("ਹੋਸਟਲ"))) ||
            (locName == "home" && (lowerQuery.contains("home") || lowerQuery.contains("ghar") || lowerQuery.contains("घर") || lowerQuery.contains("ਘਰ"))) ||
            (locName == "gym" && (lowerQuery.contains("gym") || lowerQuery.contains("ਜਿਮ"))) ||
            (locName == "library" && (lowerQuery.contains("library") || lowerQuery.contains("ਲਾਇਬ੍ਰੇਰੀ")))
        }

        if (matchedLocation != null) return matchedLocation

        // Check active session state
        if (sessionState is SessionState.CollectingItem && !sessionState.draft.locationName.isNullOrBlank()) {
            val sessionLoc = locations.firstOrNull {
                it.id == sessionState.draft.locationId ||
                it.name.equals(sessionState.draft.locationName, ignoreCase = true)
            }
            if (sessionLoc != null) return sessionLoc
        }

        return currentLocation
    }

    private fun findRelevantItems(
        query: String,
        items: List<ReminderItem>
    ): List<ReminderItem> {
        val lowerQuery = query.lowercase(Locale.getDefault())
        val matched = items.filter { item ->
            lowerQuery.contains(item.name.lowercase(Locale.getDefault()))
        }
        return if (matched.isNotEmpty()) matched else items.filter { it.isActive }.take(10)
    }

    private fun filterRelevantHistory(
        place: Location?,
        items: List<ReminderItem>,
        history: List<HistoryEntry>
    ): List<HistoryEntry> {
        return history
            .filter { entry ->
                (place != null && entry.locationName.equals(place.name, ignoreCase = true)) ||
                items.any { it.id == entry.itemId || it.name.equals(entry.itemName, ignoreCase = true) }
            }
            .take(5)
    }
}
