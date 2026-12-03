package com.rajsv.exitsense.data.assistant

import com.rajsv.exitsense.data.model.DayOfWeek
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.model.safety.SafetyScoreResult
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.service.safety.SafetyScoreCalculator
import com.rajsv.exitsense.data.repository.HistoryStats
import java.util.Locale
import java.util.UUID

enum class AssistantActionType {
    // Read Actions
    GET_ALL_ITEMS,
    GET_ALL_LOCATIONS,
    GET_ITEMS_FOR_LOCATION,
    GET_RECENT_HISTORY,
    GET_ITEM_BY_NAME,
    GET_LOCATION_BY_NAME,
    GET_IMPORTANT_ITEMS,
    GET_HISTORY_STATS,
    CHECK_BEFORE_LEAVING,
    GET_SAFETY_STATUS,
    GET_ALL_SAFETY_ZONES,
    EXPLAIN_SAFETY_SCORE,
    GENERAL_QUERY,

    // Write Actions
    ACTION_ADD_ITEM,
    ACTION_EDIT_ITEM,
    ACTION_DELETE_ITEM,
    ACTION_PIN_ITEM,
    ACTION_TOGGLE_ITEM_ACTIVE,
    ACTION_ADD_LOCATION,
    ACTION_EDIT_LOCATION,
    ACTION_DELETE_LOCATION,
    ACTION_PIN_LOCATION,
    ACTION_TOGGLE_LOCATION_ACTIVE,
    ACTION_CLEAR_HISTORY,

    // Special States
    ENTITY_NOT_FOUND,
    AMBIGUOUS_ENTITY,
    INVALID_PAYLOAD,
    SLOT_PROMPT,
    CANCELLED
}

data class AssistantIntent(
    val actionType: AssistantActionType,
    val targetEntity: String? = null,
    val secondaryEntity: String? = null,
    val flag: Boolean = true,
    val pendingAction: PendingAction? = null,
    val validationError: String? = null
)

data class ToolExecutionResult(
    val actionType: AssistantActionType,
    val items: List<ReminderItem> = emptyList(),
    val locations: List<Location> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val stats: HistoryStats? = null,
    val safetyZones: List<SafetyZone> = emptyList(),
    val safetyResult: SafetyScoreResult? = null,
    val targetEntity: String? = null,
    val isLocationFound: Boolean = true,
    val isItemFound: Boolean = true,
    val pendingAction: PendingAction? = null,
    val executionMessage: String? = null
)

data class SessionTurnResult(
    val sessionState: SessionState,
    val responseText: String,
    val pendingAction: PendingAction? = null,
    val autoExecute: Boolean = false,
    val isCancelled: Boolean = false,
    val actionType: AssistantActionType = AssistantActionType.GENERAL_QUERY
)

object AssistantTools {

    fun isCancellation(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.getDefault()).trim('?', '.', '!')
        val phrases = listOf(
            "cancel", "never mind", "nevermind", "don't save", "don't save it",
            "do not save", "abort", "stop", "forget it", "discard", "no don't save",
            "no cancel", "dismiss", "no", "nah", "nope"
        )
        return phrases.contains(clean) || phrases.any { clean.startsWith("$it ") }
    }

    fun isConfirmation(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.getDefault()).trim('?', '.', '!')
        val phrases = listOf(
            "yes", "confirm", "save", "save it", "sure", "ok", "okay", "proceed",
            "yes please", "yep", "yeah", "do it", "save changes", "yes save it",
            "save this", "yes confirm", "add it", "yes add it", "correct", "right", "fine"
        )
        return phrases.contains(clean) || phrases.any { clean.startsWith("$it ") }
    }

    fun isCorrection(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.getDefault())
        return clean.startsWith("actually ") ||
               clean.startsWith("make that ") ||
               clean.startsWith("make it ") ||
               clean.startsWith("change it to ") ||
               clean.startsWith("change to ") ||
               clean.startsWith("change priority to ") ||
               clean.startsWith("set priority to ") ||
               clean.startsWith("change location to ") ||
               clean.startsWith("change name to ") ||
               clean.startsWith("use ") ||
               clean.startsWith("set ")
    }

    fun parseCondition(text: String): ReminderCondition? {
        val clean = text.lowercase(Locale.getDefault())
        return when {
            clean.contains("when i leave") || clean.contains("leaving") || clean.contains("on exit") ||
            clean.contains("leave") || clean.contains("before leaving") || clean.contains("exit") ||
            clean.contains("when leaving") || clean.contains("departure") -> ReminderCondition.LEAVING_LOCATION

            clean.contains("battery") || clean.contains("low battery") -> ReminderCondition.LOW_BATTERY
            clean.contains("weather") || clean.contains("rain") || clean.contains("rainy") -> ReminderCondition.WEATHER_BASED
            clean.contains("always") || clean.contains("every time") || clean.contains("whenever") -> ReminderCondition.ALWAYS

            clean.contains("at ") || clean.contains("time") || clean.contains("am") || clean.contains("pm") ||
            clean.contains("clock") || clean.contains("scheduled") -> ReminderCondition.TIME_BASED

            else -> null
        }
    }

    fun parseImportance(text: String): ImportanceLevel? {
        val clean = text.lowercase(Locale.getDefault())
        return when {
            clean.contains("critical") || clean.contains("highest") || clean.contains("urgent") -> ImportanceLevel.CRITICAL
            clean.contains("high priority") || clean.contains("high") || clean == "hi" || clean.contains("important") -> ImportanceLevel.HIGH
            clean.contains("low priority") || clean.contains("low") -> ImportanceLevel.LOW
            clean.contains("medium priority") || clean.contains("medium") || clean.contains("normal") || clean.contains("regular") -> ImportanceLevel.MEDIUM
            else -> null
        }
    }

    fun parseRadius(text: String): Int? {
        val digits = Regex("(\\d+)").find(text)?.value?.toIntOrNull()
        return if (digits != null && digits in 20..5000) digits else null
    }

    fun normalizeCanonicalItem(raw: String): Pair<String, ItemIcon> {
        var clean = SpeechTextNormalizer.convertSpokenNumbers(raw.trim()).lowercase(Locale.getDefault())
        // Clean leading articles, possessives, speech artifacts, and demonstratives
        val prefixes = listOf(
            "my ", "the ", "a ", "an ", "our ", "some ", "both ", "all ", "this ", "that ",
            "to take my ", "to take ", "to bring my ", "to bring ", "to carry my ", "to carry ",
            "aj ", "a j ", "ad ", "at ", "ah ", "uh ", "um ", "er ", "egg ", "apt ", "app ", "and "
        )
        val suffixes = listOf(
            " and", " &", " with", " also", " too", " please", " as well", " as well as", " plus"
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in prefixes) {
                if (clean.startsWith(prefix)) {
                    clean = clean.removePrefix(prefix).trim()
                    changed = true
                }
            }
            for (suffix in suffixes) {
                if (clean.endsWith(suffix)) {
                    clean = clean.removeSuffix(suffix).trim()
                    changed = true
                }
            }
        }
        clean = clean.trim('?', '.', '!', ',', ';', ':', ' ', '"', '\'', '-', '_')

        return when {
            // Laptop / Computer
            clean == "laptop" || clean == "laptop computer" || clean == "macbook" || clean == "notebook computer" || clean == "pc" || clean == "computer" ->
                Pair("Laptop", ItemIcon.LAPTOP)

            // Phone / Mobile
            clean == "phone" || clean == "mobile" || clean == "mobile phone" || clean == "cellphone" || clean == "cell phone" || clean == "iphone" || clean == "smartphone" || clean == "telephone" ->
                Pair("Phone", ItemIcon.PHONE)

            // College ID / Student ID
            clean == "college id" || clean == "college id card" || clean == "student id" || clean == "student id card" || clean == "campus id" || clean == "university id" || clean == "school id" ->
                Pair("College ID", ItemIcon.ID_CARD)

            // ID Card / Badge
            clean == "id card" || clean == "id" || clean == "identity card" || clean == "badge" || clean == "work id" || clean == "office id" ->
                Pair("ID Card", ItemIcon.ID_CARD)

            // Power Bank
            clean == "power bank" || clean == "powerbank" || clean == "battery pack" || clean == "portable charger" ->
                Pair("Power Bank", ItemIcon.CHARGER)

            // Charger / Adapter
            clean == "charger" || clean == "phone charger" || clean == "laptop charger" || clean == "power adapter" || clean == "charging cable" || clean == "cable" || clean == "adapter" || clean == "power cord" ->
                Pair("Charger", ItemIcon.CHARGER)

            // Keys
            clean == "keys" || clean == "key" || clean == "house keys" || clean == "car keys" || clean == "room keys" || clean == "bike keys" || clean == "hostel keys" || clean == "dorm keys" ->
                Pair("Keys", ItemIcon.KEYS)

            // Wallet
            clean == "wallet" || clean == "purse" || clean == "money clip" || clean == "billfold" || clean == "money" || clean == "cash" ->
                Pair("Wallet", ItemIcon.WALLET)

            // Bag / Backpack
            clean == "bag" || clean == "backpack" || clean == "school bag" || clean == "college bag" || clean == "laptop bag" || clean == "tote bag" || clean == "handbag" ->
                Pair("Bag", ItemIcon.BAG)

            clean == "gym bag" || clean == "gym gear" || clean == "workout clothes" || clean == "gym clothes" ->
                Pair("Gym Bag", ItemIcon.GYM)

            // Water Bottle
            clean == "water bottle" || clean == "bottle" || clean == "water" || clean == "flask" || clean == "sipper" || clean == "tumbler" ->
                Pair("Water Bottle", ItemIcon.WATER_BOTTLE)

            // Headphones / Earbuds
            clean == "headphones" || clean == "headphone" || clean == "earbuds" || clean == "earphones" || clean == "airpods" || clean == "headset" || clean == "ear pods" ->
                Pair("Headphones", ItemIcon.HEADPHONES)

            // Glasses
            clean == "glasses" || clean == "spectacles" || clean == "specs" || clean == "sunglasses" || clean == "reading glasses" || clean == "goggles" ->
                Pair("Glasses", ItemIcon.GLASSES)

            // Umbrella
            clean == "umbrella" || clean == "raincoat" || clean == "parasol" ->
                Pair("Umbrella", ItemIcon.UMBRELLA)

            // Watch
            clean == "watch" || clean == "smartwatch" || clean == "wrist watch" || clean == "apple watch" ->
                Pair("Watch", ItemIcon.WATCH)

            // Medicine
            clean == "medicine" || clean == "medicines" || clean == "meds" || clean == "pills" || clean == "tablet" || clean == "tablets" || clean == "medical kit" || clean == "first aid" ->
                Pair("Medicine", ItemIcon.MEDICINE)

            // Documents & Lab Files
            clean == "document" || clean == "documents" || clean == "files" || clean == "file" || clean == "folder" || clean == "passport" || clean == "assignment" || clean == "lab record" || clean == "lab file" || clean == "notes" || clean == "papers" -> {
                val icon = if (clean.contains("file") || clean.contains("folder")) ItemIcon.FOLDER else ItemIcon.DOCUMENT
                val name = clean.split(" ").filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                Pair(name, icon)
            }

            // Books / Notebook
            clean == "book" || clean == "books" || clean == "textbook" || clean == "textbooks" ->
                Pair("Book", ItemIcon.BOOK)

            clean == "notebook" || clean == "notebooks" || clean == "register" || clean == "diary" ->
                Pair("Notebook", ItemIcon.NOTEBOOK)

            // Lunch
            clean == "lunch box" || clean == "lunch" || clean == "tiffin" || clean == "lunchbox" || clean == "food" ->
                Pair("Lunch Box", ItemIcon.LUNCH_BOX)

            // Fallback for custom / other items
            else -> {
                val icon = resolveItemIcon(clean)
                val titleCased = clean.split(" ").filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                Pair(if (titleCased.isNotBlank()) titleCased else "Item", icon)
            }
        }
    }

    fun resolveItemIcon(name: String): ItemIcon {
        val lower = name.lowercase(Locale.getDefault())
        return when {
            lower.contains("charger") || lower.contains("cable") || lower.contains("adapter") -> ItemIcon.CHARGER
            lower.contains("laptop") || lower.contains("macbook") || lower.contains("computer") -> ItemIcon.LAPTOP
            lower.contains("phone") || lower.contains("mobile") || lower.contains("iphone") || lower.contains("cell") -> ItemIcon.PHONE
            lower.contains("key") || lower.contains("keys") -> ItemIcon.KEYS
            lower.contains("wallet") || lower.contains("purse") -> ItemIcon.WALLET
            lower.contains("bag") || lower.contains("backpack") -> ItemIcon.BAG
            lower.contains("card") || lower.contains("id") || lower.contains("badge") -> ItemIcon.ID_CARD
            lower.contains("document") || lower.contains("passport") || lower.contains("file") -> ItemIcon.DOCUMENT
            lower.contains("water") || lower.contains("bottle") -> ItemIcon.WATER_BOTTLE
            lower.contains("medicine") || lower.contains("pill") || lower.contains("drug") -> ItemIcon.MEDICINE
            lower.contains("glasses") || lower.contains("sunglasses") || lower.contains("specs") -> ItemIcon.GLASSES
            lower.contains("headphone") || lower.contains("earbud") || lower.contains("airpod") -> ItemIcon.HEADPHONES
            lower.contains("watch") -> ItemIcon.WATCH
            lower.contains("umbrella") -> ItemIcon.UMBRELLA
            lower.contains("gym") -> ItemIcon.GYM
            lower.contains("book") -> ItemIcon.BOOK
            lower.contains("lunch") -> ItemIcon.LUNCH_BOX
            else -> ItemIcon.OTHER
        }
    }

    fun resolveLocationIcon(name: String): LocationIcon {
        val lower = name.lowercase(Locale.getDefault())
        return when {
            lower.contains("home") || lower.contains("house") || lower.contains("flat") || lower.contains("apartment") -> LocationIcon.HOME
            lower.contains("office") || lower.contains("work") || lower.contains("workplace") -> LocationIcon.OFFICE
            lower.contains("college") || lower.contains("university") || lower.contains("campus") -> LocationIcon.COLLEGE
            lower.contains("school") -> LocationIcon.SCHOOL
            lower.contains("gym") || lower.contains("fitness") -> LocationIcon.GYM
            lower.contains("library") -> LocationIcon.LIBRARY
            lower.contains("hospital") || lower.contains("clinic") -> LocationIcon.HOSPITAL
            lower.contains("hostel") || lower.contains("dorm") -> LocationIcon.HOSTEL
            lower.contains("cafe") || lower.contains("coffee") || lower.contains("starbucks") -> LocationIcon.CAFE
            lower.contains("restaurant") || lower.contains("diner") -> LocationIcon.RESTAURANT
            lower.contains("shop") || lower.contains("mall") || lower.contains("store") -> LocationIcon.SHOP
            lower.contains("park") -> LocationIcon.PARK
            else -> LocationIcon.OTHER
        }
    }

    fun findMatchingItems(target: String, items: List<ReminderItem>): List<ReminderItem> {
        val clean = target.trim().lowercase(Locale.getDefault())
        if (clean.isBlank()) return emptyList()
        val containsMatches = items.filter { it.name.lowercase(Locale.getDefault()).contains(clean) }
        if (containsMatches.size > 1) return containsMatches
        val exactMatches = items.filter { it.name.trim().lowercase(Locale.getDefault()) == clean }
        if (exactMatches.isNotEmpty()) return exactMatches
        return containsMatches
    }

    fun findMatchingLocations(target: String, locations: List<Location>): List<Location> {
        val clean = target.trim().lowercase(Locale.getDefault())
        if (clean.isBlank()) return emptyList()
        val exactMatches = locations.filter { it.name.trim().lowercase(Locale.getDefault()) == clean }
        if (exactMatches.isNotEmpty()) return exactMatches
        return locations.filter { it.name.lowercase(Locale.getDefault()).contains(clean) }
    }

    fun splitItemNames(text: String): List<String> {
        val clean = text.trim()
        if (clean.isBlank()) return emptyList()
        val parts = clean.split(Regex(",\\s*(?:and\\s+|aur\\s+|te\\s+)?|\\s+(?:and|aur|te|or|plus)\\s+|\\s*&\\s*", RegexOption.IGNORE_CASE))
        return parts.mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isBlank() || trimmed.lowercase(Locale.getDefault()) in listOf("and", "aur", "te", "or", "plus", "item", "items", "something", "kuch")) {
                null
            } else {
                val (canonicalName, _) = normalizeCanonicalItem(trimmed)
                if (canonicalName.isNotBlank() && canonicalName.lowercase(Locale.getDefault()) !in listOf("and", "aur", "te", "or", "plus", "item", "items", "something", "kuch")) {
                    canonicalName
                } else null
            }
        }.distinct()
    }

    /**
     * Master multi-turn conversational session engine.
     * Manages natural slot collection, in-flight corrections, cancellation, conversational editing,
     * deterministic write actions, and read operations.
     */
    suspend fun processSessionTurn(
        query: String,
        currentState: SessionState,
        dataProvider: AssistantDataProvider
    ): SessionTurnResult {
        val clean = query.trim()
        val cleanLower = clean.lowercase(Locale.getDefault())

        val knownLocations = dataProvider.getLocations()
        val knownItems = dataProvider.getItems()

        // -------------------------------------------------------------
        // 1. CANCELLATION CHECK
        // -------------------------------------------------------------
        if (isCancellation(cleanLower)) {
            return if (currentState != SessionState.Idle) {
                SessionTurnResult(
                    sessionState = SessionState.Idle,
                    responseText = "No problem. I won't save that.",
                    pendingAction = null,
                    isCancelled = true,
                    actionType = AssistantActionType.CANCELLED
                )
            } else {
                SessionTurnResult(
                    sessionState = SessionState.Idle,
                    responseText = "Nothing to cancel. What can I help you with?",
                    actionType = AssistantActionType.GENERAL_QUERY
                )
            }
        }

        // -------------------------------------------------------------
        // 2. ACTIVE STATE: ConfirmingPendingAction
        // -------------------------------------------------------------
        if (currentState is SessionState.ConfirmingPendingAction) {
            val action = currentState.action

            // A. User confirms
            if (isConfirmation(cleanLower)) {
                val successMessage = when (action) {
                    is PendingAction.AddItem -> {
                        val locInfo = if (!action.item.locationName.isNullOrBlank()) " for ${action.item.locationName}" else ""
                        val condInfo = when (action.item.condition) {
                            ReminderCondition.LEAVING_LOCATION -> " I'll remind you when you leave."
                            ReminderCondition.TIME_BASED -> " I'll remind you at ${action.item.reminderTime ?: "the scheduled time"}."
                            else -> ""
                        }
                        "Done. Your ${action.item.name} is saved$locInfo.$condInfo"
                    }
                    is PendingAction.AddMultipleItems -> {
                        val namesList = action.items.joinToString(" and ") { it.name }
                        val locInfo = if (!action.items.firstOrNull()?.locationName.isNullOrBlank()) " for ${action.items.first().locationName}" else ""
                        "Done. $namesList have been saved$locInfo."
                    }
                    is PendingAction.EditItem -> {
                        val locInfo = if (!action.item.locationName.isNullOrBlank()) " for ${action.item.locationName}" else ""
                        "Done. Updated ${action.item.name}$locInfo."
                    }
                    is PendingAction.DeleteItem -> "Done. Your ${action.item.name} has been deleted."
                    is PendingAction.AddLocation -> "Done. ${action.location.name} has been added to your places."
                    is PendingAction.EditLocation -> "Done. Updated place ${action.location.name}."
                    is PendingAction.DeleteLocation -> "Done. Place ${action.location.name} has been removed."
                    is PendingAction.ClearHistory -> "Done. Reminder history has been cleared."
                    else -> "Done."
                }

                return SessionTurnResult(
                    sessionState = SessionState.Idle,
                    responseText = successMessage,
                    pendingAction = action,
                    autoExecute = true,
                    actionType = when (action) {
                        is PendingAction.AddItem,
                        is PendingAction.AddMultipleItems -> AssistantActionType.ACTION_ADD_ITEM
                        is PendingAction.EditItem -> AssistantActionType.ACTION_EDIT_ITEM
                        is PendingAction.DeleteItem -> AssistantActionType.ACTION_DELETE_ITEM
                        is PendingAction.AddLocation -> AssistantActionType.ACTION_ADD_LOCATION
                        is PendingAction.EditLocation -> AssistantActionType.ACTION_EDIT_LOCATION
                        is PendingAction.DeleteLocation -> AssistantActionType.ACTION_DELETE_LOCATION
                        is PendingAction.ClearHistory -> AssistantActionType.ACTION_CLEAR_HISTORY
                        else -> AssistantActionType.GENERAL_QUERY
                    }
                )
            }

            // B. User makes an in-flight correction to pending Item or Location
            if (isCorrection(cleanLower) || cleanLower.contains("priority") || cleanLower.contains("condition") || cleanLower.contains("place") || cleanLower.contains("location") || cleanLower.contains("leave") || cleanLower.contains("block")) {
                if (action is PendingAction.AddItem) {
                    var item = action.item

                    val newImportance = parseImportance(cleanLower)
                    if (newImportance != null) {
                        item = item.copy(importance = newImportance)
                    }

                    val newCondition = parseCondition(cleanLower)
                    if (newCondition != null) {
                        item = item.copy(condition = newCondition)
                    }

                    for (loc in knownLocations) {
                        if (cleanLower.contains(loc.name.lowercase(Locale.getDefault()))) {
                            item = item.copy(locationId = loc.id, locationName = loc.name)
                            break
                        }
                    }
                    if (cleanLower.contains("anywhere") || cleanLower.contains("no location") || cleanLower.contains("none")) {
                        item = item.copy(locationId = null, locationName = null)
                    }

                    val updatedAction = PendingAction.AddItem(item)
                    val summary = buildItemConfirmationSummary(item, isEdit = false)
                    return SessionTurnResult(
                        sessionState = SessionState.ConfirmingPendingAction(updatedAction),
                        responseText = "Sure, I updated that. $summary",
                        pendingAction = updatedAction,
                        actionType = AssistantActionType.ACTION_ADD_ITEM
                    )
                } else if (action is PendingAction.AddMultipleItems) {
                    var items = action.items

                    val newImportance = parseImportance(cleanLower)
                    if (newImportance != null) {
                        items = items.map { it.copy(importance = newImportance) }
                    }

                    val newCondition = parseCondition(cleanLower)
                    if (newCondition != null) {
                        items = items.map { it.copy(condition = newCondition) }
                    }

                    for (loc in knownLocations) {
                        if (cleanLower.contains(loc.name.lowercase(Locale.getDefault()))) {
                            items = items.map { it.copy(locationId = loc.id, locationName = loc.name) }
                            break
                        }
                    }
                    if (cleanLower.contains("anywhere") || cleanLower.contains("no location") || cleanLower.contains("none")) {
                        items = items.map { it.copy(locationId = null, locationName = null) }
                    }

                    val updatedAction = PendingAction.AddMultipleItems(items)
                    val draftForSummary = ItemDraft(
                        names = items.map { it.name },
                        locationName = items.firstOrNull()?.locationName,
                        condition = items.firstOrNull()?.condition,
                        importance = items.firstOrNull()?.importance ?: ImportanceLevel.MEDIUM
                    )
                    val summary = buildItemConfirmationSummary(draftForSummary, isEdit = false)
                    return SessionTurnResult(
                        sessionState = SessionState.ConfirmingPendingAction(updatedAction),
                        responseText = "Sure, I updated that. $summary",
                        pendingAction = updatedAction,
                        actionType = AssistantActionType.ACTION_ADD_ITEM
                    )
                } else if (action is PendingAction.EditItem) {
                    var item = action.item

                    val newImportance = parseImportance(cleanLower)
                    if (newImportance != null) {
                        item = item.copy(importance = newImportance)
                    }

                    val newCondition = parseCondition(cleanLower)
                    if (newCondition != null) {
                        item = item.copy(condition = newCondition)
                    }

                    for (loc in knownLocations) {
                        if (cleanLower.contains(loc.name.lowercase(Locale.getDefault()))) {
                            item = item.copy(locationId = loc.id, locationName = loc.name)
                            break
                        }
                    }

                    val updatedAction = PendingAction.EditItem(item)
                    val summary = buildItemConfirmationSummary(item, isEdit = true)
                    return SessionTurnResult(
                        sessionState = SessionState.ConfirmingPendingAction(updatedAction),
                        responseText = "Sure, I updated that. $summary",
                        pendingAction = updatedAction,
                        actionType = AssistantActionType.ACTION_EDIT_ITEM
                    )
                }
            }
        }

        // -------------------------------------------------------------
        // 3. ACTIVE STATE: CollectingItem (Multi-turn Slot Filling)
        // -------------------------------------------------------------
        if (currentState is SessionState.CollectingItem) {
            var draft = currentState.draft
            val currentSlot = draft.targetSlot

            // A. Check for in-flight corrections or pronoun references (e.g. "Actually Block 29", "Make it high priority", "Add my phone too", "Don't add the college ID")
            val parsedImp = parseImportance(cleanLower)
            if (parsedImp != null && (isCorrection(cleanLower) || currentSlot == SlotToCollect.ITEM_IMPORTANCE || cleanLower.contains("priority") || cleanLower == "high" || cleanLower == "medium" || cleanLower == "low" || cleanLower == "critical")) {
                draft = draft.copy(importance = parsedImp, importanceExplicitlySet = true)
            }

            // In-flight adding extra item to multi-item draft:
            if ((cleanLower.startsWith("add my ") || cleanLower.startsWith("add ")) && cleanLower.endsWith(" too")) {
                val addedName = cleanLower.removePrefix("add my ").removePrefix("add ").removeSuffix(" too").trim()
                if (addedName.isNotBlank()) {
                    draft = draft.copy(names = draft.allItemNames + addedName)
                    val next = draft.nextMissingSlot()
                    val question = buildNextQuestion(draft, next)
                    return SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = next)),
                        responseText = "Got it, I added $addedName too. $question",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
            }

            // In-flight removing an item from draft:
            if (cleanLower.startsWith("don't add ") || cleanLower.startsWith("do not add ") || cleanLower.startsWith("remove ")) {
                val removeName = cleanLower.removePrefix("don't add ").removePrefix("do not add ").removePrefix("remove ").removePrefix("the ").removePrefix("my ").trim()
                val remaining = draft.allItemNames.filter { !it.equals(removeName, ignoreCase = true) }
                if (remaining.isNotEmpty()) {
                    draft = draft.copy(names = remaining)
                    val next = draft.nextMissingSlot()
                    val question = buildNextQuestion(draft, next)
                    return SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = next)),
                        responseText = "Understood, removed $removeName. $question",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
            }

            // Check if user is correcting the location (e.g. "Actually Block 29" or "Use Home instead")
            if (cleanLower.startsWith("actually ") || cleanLower.startsWith("use ") || cleanLower.startsWith("change location to ")) {
                val rawLoc = cleanLower.removePrefix("actually ").removePrefix("use ").removePrefix("change location to ").removeSuffix(" instead").trim()
                val matchedLoc = knownLocations.firstOrNull { rawLoc.contains(it.name.lowercase(Locale.getDefault())) }
                    ?: findMatchingLocations(rawLoc, knownLocations).firstOrNull()
                if (matchedLoc != null) {
                    draft = draft.copy(locationId = matchedLoc.id, locationName = matchedLoc.name)
                    val next = draft.nextMissingSlot()
                    val question = buildNextQuestion(draft, next)
                    return SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = next)),
                        responseText = "Sure, I'll use ${matchedLoc.name} instead. $question",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
            }

            // B. Fill the active target slot
            when (currentSlot) {
                SlotToCollect.ITEM_LOCATION -> {
                    if (cleanLower.contains("anywhere") || cleanLower.contains("none") || cleanLower.contains("no location") || cleanLower.contains("everywhere")) {
                        draft = draft.copy(locationId = "anywhere", locationName = "Anywhere")
                    } else {
                        val matchingLocs = findMatchingLocations(clean, knownLocations)
                        if (matchingLocs.size == 1) {
                            val matchedLoc = matchingLocs.first()
                            draft = draft.copy(locationId = matchedLoc.id, locationName = matchedLoc.name)
                        } else if (matchingLocs.size > 1) {
                            val targetLabel = if (draft.allItemNames.size > 1) "items" else "item"
                            return SessionTurnResult(
                                sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_LOCATION)),
                                responseText = "I found ${matchingLocs.size} places matching '$clean'. Which one did you mean?",
                                actionType = AssistantActionType.AMBIGUOUS_ENTITY
                            )
                        } else {
                            val candidate = knownLocations.firstOrNull { cleanLower.contains(it.name.lowercase(Locale.getDefault())) }
                            if (candidate != null) {
                                draft = draft.copy(locationId = candidate.id, locationName = candidate.name)
                            } else {
                                val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
                                return SessionTurnResult(
                                    sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_LOCATION)),
                                    responseText = "I couldn't find a saved place called '$clean'. Where do you usually need $targetName?",
                                    actionType = AssistantActionType.SLOT_PROMPT
                                )
                            }
                        }
                    }

                    val cond = parseCondition(cleanLower)
                    if (cond != null) {
                        draft = draft.copy(condition = cond)
                    }
                    if (parsedImp != null) {
                        draft = draft.copy(importance = parsedImp, importanceExplicitlySet = true)
                    }
                }

                SlotToCollect.ITEM_CONDITION -> {
                    val cond = parseCondition(cleanLower)
                    if (cond != null) {
                        draft = draft.copy(condition = cond)
                        if (cond == ReminderCondition.TIME_BASED) {
                            val timeStr = extractTimeString(clean)
                            if (timeStr != null) {
                                draft = draft.copy(reminderTime = timeStr)
                            }
                        }
                    } else {
                        val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
                        return SessionTurnResult(
                            sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_CONDITION)),
                            responseText = "When should I remind you about $targetName — when you leave ${draft.locationName ?: "there"} or at a specific time?",
                            actionType = AssistantActionType.SLOT_PROMPT
                        )
                    }
                    if (parsedImp != null) {
                        draft = draft.copy(importance = parsedImp, importanceExplicitlySet = true)
                    }
                }

                SlotToCollect.ITEM_IMPORTANCE -> {
                    val imp = parseImportance(cleanLower) ?: ImportanceLevel.MEDIUM
                    draft = draft.copy(importance = imp, importanceExplicitlySet = true)
                }

                SlotToCollect.ITEM_TIME -> {
                    val timeStr = extractTimeString(clean) ?: clean
                    draft = draft.copy(reminderTime = timeStr)
                }

                SlotToCollect.ITEM_NAME -> {
                    if (clean.isNotBlank()) {
                        val parsed = splitItemNames(clean)
                        draft = draft.copy(names = parsed, name = parsed.firstOrNull())
                    }
                }

                else -> {
                    val cond = parseCondition(cleanLower)
                    if (cond != null) draft = draft.copy(condition = cond)
                    val matchedLoc = knownLocations.firstOrNull { cleanLower.contains(it.name.lowercase(Locale.getDefault())) }
                    if (matchedLoc != null) draft = draft.copy(locationId = matchedLoc.id, locationName = matchedLoc.name)
                }
            }

            // C. Advance to next missing slot or show confirmation summary
            val nextSlot = draft.nextMissingSlot()
            return when (nextSlot) {
                SlotToCollect.ITEM_LOCATION -> {
                    val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
                    SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_LOCATION)),
                        responseText = "Sure! Where do you usually need $targetName?",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
                SlotToCollect.ITEM_CONDITION -> {
                    val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
                    val locInfo = if (!draft.locationName.isNullOrBlank()) " when you leave ${draft.locationName}" else " when you leave"
                    SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_CONDITION)),
                        responseText = "When should I remind you about $targetName —$locInfo or at a specific time?",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
                SlotToCollect.ITEM_IMPORTANCE -> {
                    SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_IMPORTANCE)),
                        responseText = "How important should the reminder be — Low, Medium, High, or Critical?",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
                SlotToCollect.ITEM_TIME -> {
                    val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
                    SessionTurnResult(
                        sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_TIME)),
                        responseText = "What time should I remind you about $targetName?",
                        actionType = AssistantActionType.SLOT_PROMPT
                    )
                }
                else -> {
                    val items = draft.toReminderItems()
                    val action = if (items.size > 1) PendingAction.AddMultipleItems(items) else (if (draft.isEdit) PendingAction.EditItem(items.first()) else PendingAction.AddItem(items.first()))
                    val summary = buildItemConfirmationSummary(draft, isEdit = draft.isEdit)
                    SessionTurnResult(
                        sessionState = SessionState.ConfirmingPendingAction(action),
                        responseText = summary,
                        pendingAction = action,
                        actionType = if (draft.isEdit) AssistantActionType.ACTION_EDIT_ITEM else AssistantActionType.ACTION_ADD_ITEM
                    )
                }
            }
        }

        // -------------------------------------------------------------
        // 4. ACTIVE STATE: CollectingLocation (Multi-turn Location Filling)
        // -------------------------------------------------------------
        if (currentState is SessionState.CollectingLocation) {
            var draft = currentState.draft

            when (draft.targetSlot) {
                SlotToCollect.LOCATION_NAME -> {
                    if (clean.isNotBlank()) {
                        draft = draft.copy(name = clean)
                    }
                }
                SlotToCollect.LOCATION_RADIUS -> {
                    val rad = parseRadius(clean) ?: 100
                    draft = draft.copy(radiusInMeters = rad, radiusExplicitlySet = true)
                }
                SlotToCollect.LOCATION_ADDRESS -> {
                    draft = draft.copy(address = clean)
                }
                else -> {}
            }

            if (draft.name.isNullOrBlank()) {
                return SessionTurnResult(
                    sessionState = SessionState.CollectingLocation(draft.copy(targetSlot = SlotToCollect.LOCATION_NAME)),
                    responseText = "Sure. What should I call this place?",
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }

            if (!draft.radiusExplicitlySet) {
                return SessionTurnResult(
                    sessionState = SessionState.CollectingLocation(draft.copy(targetSlot = SlotToCollect.LOCATION_RADIUS)),
                    responseText = "Got it. What radius should I use? 100 meters is the default.",
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }

            val loc = draft.toLocation()
            val action = if (draft.isEdit) PendingAction.EditLocation(loc) else PendingAction.AddLocation(loc)
            val summary = "Perfect. I'll save ${loc.name} with a ${loc.radiusInMeters}-meter exit radius. Should I add it?"
            return SessionTurnResult(
                sessionState = SessionState.ConfirmingPendingAction(action),
                responseText = summary,
                pendingAction = action,
                actionType = if (draft.isEdit) AssistantActionType.ACTION_EDIT_LOCATION else AssistantActionType.ACTION_ADD_LOCATION
            )
        }

        // -------------------------------------------------------------
        // 5. IDLE STATE: Classify Intent & Handle Conversational Actions
        // -------------------------------------------------------------

        // A. Conversational Editing (e.g. "Change my laptop reminder to when I leave College")
        if (cleanLower.startsWith("change ") || cleanLower.startsWith("update ") ||
            cleanLower.startsWith("edit ") || cleanLower.startsWith("modify ") || cleanLower.startsWith("set ")
        ) {
            val editResult = handleConversationalEdit(clean, knownItems, knownLocations)
            if (editResult != null) {
                return editResult
            }
        }

        // B. Add Location Multi-Turn
        if (cleanLower == "add a place" || cleanLower == "add place" || cleanLower == "new place" ||
            cleanLower == "add a location" || cleanLower == "add location" || cleanLower == "new location" ||
            cleanLower == "add my college" || cleanLower == "add my home" || cleanLower == "add my office" ||
            cleanLower == "add my gym" || cleanLower == "add my school" ||
            cleanLower == "add college" || cleanLower == "add home" || cleanLower == "add office" ||
            cleanLower.startsWith("add a place called ") || cleanLower.startsWith("add a location called ")
        ) {
            val draft = LocationDraft(targetSlot = SlotToCollect.LOCATION_NAME)
            return SessionTurnResult(
                sessionState = SessionState.CollectingLocation(draft),
                responseText = "Sure. What should I call this place?",
                actionType = AssistantActionType.SLOT_PROMPT
            )
        }

        // C. Add Item (Multi-turn slot collection or complete single turn)
        val itemPrefixes = listOf(
            "i will need my ", "i will need ", "i'll need my ", "i'll need ",
            "i need my ", "i need ", "need my ", "need ",
            "remind me to take my ", "remind me to take ", "remind me to bring my ", "remind me to bring ",
            "remind me to carry my ", "remind me to carry ", "remind me about my ", "remind me about ",
            "add these three for ", "add these for ",
            "add a reminder called ", "create a reminder called ",
            "add an item called ", "add an item named ", "add item called ", "add item named ",
            "create an item called ", "create item called ", "create reminder called ",
            "new item called ", "new reminder called ",
            "add an item ", "add a reminder ", "create an item ", "create a reminder ", "create item ", "create reminder ",
            "new item ", "new reminder ",
            "add an item", "add a reminder", "create an item", "create a reminder", "create item", "create reminder",
            "add item ", "add item", "new item",
            "add my ", "add ", "add"
        ).sortedByDescending { it.length }

        val hindiAddSuffixes = listOf(" add kar do", " add kr do", " add kar dena", " daal do", " daal dena", " jod do", " jod dena", " rakh do")
        val matchedHindiSuffix = hindiAddSuffixes.firstOrNull { cleanLower.endsWith(it) }
        if (matchedHindiSuffix != null) {
            val rawNamePart = clean.substring(0, clean.length - matchedHindiSuffix.length).trim('?', '.', '!', ' ')
            return handleAddItemTurn(rawNamePart, cleanLower, knownLocations)
        }

        val matchedItemPrefix = itemPrefixes.firstOrNull { cleanLower.startsWith(it) }
        if (matchedItemPrefix != null) {
            val rawNamePart = clean.substring(matchedItemPrefix.length).trim('?', '.', '!', ' ')
            return handleAddItemTurn(rawNamePart, cleanLower, knownLocations)
        }

        // D. Standard Intent Classification for other operations (Add Location, Delete, Pin, Toggle, Read Queries)
        val intent = classifyIntent(query, knownLocations, knownItems)
        val toolResult = executeAction(intent, dataProvider)

        if (toolResult.pendingAction != null) {
            val action = toolResult.pendingAction
            val summary = formatFactualResponse(toolResult)

            return if (action.isDestructive || action is PendingAction.AddItem || action is PendingAction.AddMultipleItems || action is PendingAction.AddLocation || action is PendingAction.EditItem || action is PendingAction.EditLocation) {
                SessionTurnResult(
                    sessionState = SessionState.ConfirmingPendingAction(action),
                    responseText = summary,
                    pendingAction = action,
                    autoExecute = false,
                    actionType = toolResult.actionType
                )
            } else {
                SessionTurnResult(
                    sessionState = SessionState.Idle,
                    responseText = summary,
                    pendingAction = action,
                    autoExecute = true,
                    actionType = toolResult.actionType
                )
            }
        }

        // E. Read Queries / Validation errors
        val answer = toolResult.executionMessage ?: formatFactualResponse(toolResult)
        return SessionTurnResult(
            sessionState = SessionState.Idle,
            responseText = answer,
            actionType = toolResult.actionType
        )
    }

    private fun buildNextQuestion(draft: ItemDraft, nextSlot: SlotToCollect): String {
        val targetName = if (draft.allItemNames.size > 1) "them" else "your ${draft.allItemNames.firstOrNull() ?: "item"}"
        return when (nextSlot) {
            SlotToCollect.ITEM_LOCATION -> "Where do you usually need $targetName?"
            SlotToCollect.ITEM_CONDITION -> "When should I remind you?"
            SlotToCollect.ITEM_IMPORTANCE -> if (draft.allItemNames.size > 1) "How important should the reminders be?" else "How important is it?"
            SlotToCollect.ITEM_TIME -> "What time should I remind you?"
            else -> "Everything is ready. Should I save it?"
        }
    }

    private fun handleAddItemTurn(
        rawNamePart: String,
        fullCleanLower: String,
        knownLocations: List<Location>
    ): SessionTurnResult {
        if (rawNamePart.isBlank()) {
            val draft = ItemDraft(targetSlot = SlotToCollect.ITEM_NAME)
            return SessionTurnResult(
                sessionState = SessionState.CollectingItem(draft),
                responseText = "What should I call the item?",
                actionType = AssistantActionType.SLOT_PROMPT
            )
        }

        var workingText = rawNamePart

        // 1. Extract Importance
        val importance = parseImportance(fullCleanLower)
        val hasExplicitImportance = importance != null
        val finalImportance = importance ?: ImportanceLevel.MEDIUM
        val modifiers = listOf(
            "with critical priority", "with high priority", "with low priority", "with medium priority",
            "with high", "with low", "with critical",
            "critical priority", "high priority", "low priority", "medium priority"
        )
        for (mod in modifiers) {
            val modIdx = workingText.lowercase(Locale.getDefault()).indexOf(mod)
            if (modIdx >= 0) {
                workingText = (workingText.substring(0, modIdx) + workingText.substring(modIdx + mod.length)).trim('?', '.', '!', ' ')
            }
        }

        // 2. Extract Condition
        val condition = parseCondition(fullCleanLower)
        val conditionPhrases = listOf(
            "and remind me when i leave", "and remind me when leaving",
            "remind me when i leave", "remind me when leaving",
            "when i leave", "when leaving", "on exit", "se nikalte waqt",
            "and remind me when i arrive", "and remind me when arriving",
            "remind me when i arrive", "remind me when arriving",
            "when i arrive", "when arriving", "on arrival"
        )
        for (cp in conditionPhrases) {
            val cpIdx = workingText.lowercase(Locale.getDefault()).indexOf(cp)
            if (cpIdx >= 0) {
                workingText = (workingText.substring(0, cpIdx) + workingText.substring(cpIdx + cp.length)).trim('?', '.', '!', ' ')
            }
        }

        // 3. Extract Location (English & Hindi patterns)
        var matchedLoc: Location? = null
        for (loc in knownLocations) {
            val locLower = loc.name.lowercase(Locale.getDefault())
            val workingLower = workingText.lowercase(Locale.getDefault())
            if (locLower.isNotEmpty()) {
                val locPatterns = listOf(
                    " for $locLower", " at $locLower", " to $locLower", " in $locLower",
                    " both at $locLower", " both for $locLower",
                    "$locLower ke liye ", "$locLower ke liye",
                    "$locLower checklist mein ", "$locLower checklist mein",
                    "$locLower checklist me ", "$locLower checklist me",
                    "$locLower mein ", "$locLower me ",
                    "$locLower se "
                )
                for (pat in locPatterns) {
                    val pIdx = workingLower.indexOf(pat)
                    if (pIdx >= 0) {
                        matchedLoc = loc
                        workingText = (workingText.substring(0, pIdx) + workingText.substring(pIdx + pat.length)).trim('?', '.', '!', ' ')
                        break
                    }
                }
            }
            if (matchedLoc != null) break
        }

        // Check if an unknown location was mentioned (e.g. "add phone to Mars")
        if (matchedLoc == null) {
            val toMatch = Regex("\\s+(?:to|for|in)\\s+([a-zA-Z0-9_]+)$", RegexOption.IGNORE_CASE).find(workingText)
            if (toMatch != null) {
                val candidatePlace = toMatch.groupValues[1].trim()
                if (candidatePlace.lowercase(Locale.getDefault()) !in listOf("take", "bring", "carry", "me", "my", "it", "them", "checklist")) {
                    val matching = findMatchingLocations(candidatePlace, knownLocations)
                    if (matching.isEmpty()) {
                        return SessionTurnResult(
                            sessionState = SessionState.Idle,
                            responseText = "I don't have a $candidatePlace location saved yet. Would you like me to add it?",
                            actionType = AssistantActionType.SLOT_PROMPT
                        )
                    }
                }
            }
        }

        // 4. Clean Item Name & Parse multiple entities
        val parsedNames = splitItemNames(workingText)
        if (parsedNames.isEmpty()) {
            return SessionTurnResult(
                sessionState = SessionState.CollectingItem(ItemDraft(targetSlot = SlotToCollect.ITEM_NAME)),
                responseText = "What should I call the item?",
                actionType = AssistantActionType.SLOT_PROMPT
            )
        }

        val draft = ItemDraft(
            names = parsedNames,
            name = parsedNames.firstOrNull(),
            locationId = matchedLoc?.id,
            locationName = matchedLoc?.name,
            condition = condition,
            importance = finalImportance,
            importanceExplicitlySet = hasExplicitImportance
        )

        // 5. Check if complete in one message (names + location + condition present)
        val isSingleTurnComplete = draft.allItemNames.isNotEmpty() && draft.locationName != null && draft.condition != null
        val nextSlot = draft.nextMissingSlot(isSingleTurnComplete = isSingleTurnComplete)

        return when (nextSlot) {
            SlotToCollect.ITEM_LOCATION -> {
                val promptText = if (parsedNames.size > 1) {
                    "Got it — I'll add ${parsedNames.joinToString(" and ")} separately. Where do you usually need them?"
                } else {
                    "Sure! Where do you usually need your ${parsedNames.first()}?"
                }
                SessionTurnResult(
                    sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_LOCATION)),
                    responseText = promptText,
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }
            SlotToCollect.ITEM_CONDITION -> {
                val locInfo = if (!draft.locationName.isNullOrBlank()) " ${draft.locationName}" else ""
                SessionTurnResult(
                    sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_CONDITION)),
                    responseText = "Got it. When should I remind you — when you leave$locInfo or at a specific time?",
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }
            SlotToCollect.ITEM_IMPORTANCE -> {
                val promptText = if (parsedNames.size > 1) "How important should the reminders be?" else "How important is it?"
                SessionTurnResult(
                    sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_IMPORTANCE)),
                    responseText = "Perfect. $promptText",
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }
            SlotToCollect.ITEM_TIME -> {
                val promptName = if (parsedNames.size > 1) "them" else "your ${parsedNames.first()}"
                SessionTurnResult(
                    sessionState = SessionState.CollectingItem(draft.copy(targetSlot = SlotToCollect.ITEM_TIME)),
                    responseText = "What time should I remind you about $promptName?",
                    actionType = AssistantActionType.SLOT_PROMPT
                )
            }
            else -> {
                val items = draft.toReminderItems()
                val action = if (items.size > 1) PendingAction.AddMultipleItems(items) else PendingAction.AddItem(items.first())
                val summary = buildItemConfirmationSummary(draft, isEdit = false)
                SessionTurnResult(
                    sessionState = SessionState.ConfirmingPendingAction(action),
                    responseText = summary,
                    pendingAction = action,
                    actionType = AssistantActionType.ACTION_ADD_ITEM
                )
            }
        }
    }

    private fun handleConversationalEdit(
        query: String,
        knownItems: List<ReminderItem>,
        knownLocations: List<Location>
    ): SessionTurnResult? {
        val cleanLower = query.lowercase(Locale.getDefault())

        val matchedItems = findMatchingItems(
            cleanLower
                .removePrefix("change ")
                .removePrefix("update ")
                .removePrefix("edit ")
                .removePrefix("modify ")
                .removePrefix("set ")
                .removePrefix("my ")
                .trim(),
            knownItems
        )

        val targetItem = if (matchedItems.isNotEmpty()) {
            matchedItems.first()
        } else {
            knownItems.firstOrNull { cleanLower.contains(it.name.lowercase(Locale.getDefault())) }
        } ?: return null

        var updatedItem = targetItem

        for (loc in knownLocations) {
            if (cleanLower.contains(loc.name.lowercase(Locale.getDefault()))) {
                updatedItem = updatedItem.copy(locationId = loc.id, locationName = loc.name)
                break
            }
        }
        if (cleanLower.contains("anywhere") || cleanLower.contains("no location") || cleanLower.contains("none")) {
            updatedItem = updatedItem.copy(locationId = null, locationName = null)
        }

        val newCondition = parseCondition(cleanLower)
        if (newCondition != null) {
            updatedItem = updatedItem.copy(condition = newCondition)
        }

        val newImp = parseImportance(cleanLower)
        if (newImp != null) {
            updatedItem = updatedItem.copy(importance = newImp)
        }

        val timeStr = extractTimeString(query)
        if (timeStr != null) {
            updatedItem = updatedItem.copy(reminderTime = timeStr, condition = ReminderCondition.TIME_BASED)
        }

        val action = PendingAction.EditItem(updatedItem)
        val summary = buildItemConfirmationSummary(updatedItem, isEdit = true)

        return SessionTurnResult(
            sessionState = SessionState.ConfirmingPendingAction(action),
            responseText = summary,
            pendingAction = action,
            actionType = AssistantActionType.ACTION_EDIT_ITEM
        )
    }

    private fun buildItemConfirmationSummary(item: ReminderItem, isEdit: Boolean): String {
        return buildItemConfirmationSummary(
            draft = ItemDraft(
                name = item.name,
                locationId = item.locationId,
                locationName = item.locationName,
                condition = item.condition,
                reminderTime = item.reminderTime,
                importance = item.importance,
                isEdit = isEdit
            ),
            isEdit = isEdit
        )
    }

    private fun buildItemConfirmationSummary(draft: ItemDraft, isEdit: Boolean): String {
        val names = draft.allItemNames
        val locInfo = if (!draft.locationName.isNullOrBlank()) "linked to ${draft.locationName}" else ""
        val condInfo = when (draft.condition) {
            ReminderCondition.LEAVING_LOCATION -> "when you leave"
            ReminderCondition.TIME_BASED -> "at ${draft.reminderTime ?: "the scheduled time"}"
            ReminderCondition.LOW_BATTERY -> "when your battery is low"
            ReminderCondition.WEATHER_BASED -> "based on the weather"
            ReminderCondition.ALWAYS -> "always"
            null -> "when you leave"
        }
        val impText = when (draft.importance) {
            ImportanceLevel.CRITICAL -> "critical-priority"
            ImportanceLevel.HIGH -> "high-priority"
            ImportanceLevel.LOW -> "low-priority"
            ImportanceLevel.MEDIUM -> "normal"
        }

        return if (names.size > 1) {
            val namesFormatted = names.joinToString(" and ")
            if (!draft.locationName.isNullOrBlank()) {
                "$namesFormatted will both be $locInfo and reminded $condInfo. Want me to add them?"
            } else {
                "I'll add $namesFormatted separately and remind you $condInfo. Should I save them?"
            }
        } else {
            val singleName = names.firstOrNull() ?: "item"
            val singleLoc = if (!draft.locationName.isNullOrBlank()) " for ${draft.locationName}" else ""
            if (isEdit) {
                "I'll update '$singleName'$singleLoc ($condInfo, $impText). Should I save these changes?"
            } else {
                if (draft.importance == ImportanceLevel.MEDIUM) {
                    "Got it. I'll add your $singleName$singleLoc and remind you $condInfo. Should I save it?"
                } else {
                    "I'll save your $singleName$singleLoc as a $impText reminder $condInfo. Should I add it?"
                }
            }
        }
    }

    private fun extractTimeString(text: String): String? {
        val regex = Regex("(\\d{1,2}:\\d{2}\\s*(?:am|pm|AM|PM)?)")
        val match = regex.find(text)
        return match?.value?.trim()
    }

    /**
     * Determines user intent, parses write operations, and resolves target entities against live repository data.
     */
    fun classifyIntent(
        query: String,
        knownLocations: List<Location> = emptyList(),
        knownItems: List<ReminderItem> = emptyList()
    ): AssistantIntent {
        val clean = query.trim().lowercase(Locale.getDefault())

        // -------------------------------------------------------------
        // 1. CLEAR HISTORY
        // -------------------------------------------------------------
        if (clean.contains("clear my history") || clean.contains("clear history") ||
            clean.contains("delete all history") || clean.contains("reset history") ||
            clean.contains("wipe history")
        ) {
            return AssistantIntent(
                actionType = AssistantActionType.ACTION_CLEAR_HISTORY,
                pendingAction = PendingAction.ClearHistory
            )
        }

        // -------------------------------------------------------------
        // 2. PIN / UNPIN ITEMS & LOCATIONS
        // -------------------------------------------------------------
        if (clean.startsWith("pin ") || clean.startsWith("unpin ")) {
            val isPin = clean.startsWith("pin ")
            val rawTarget = if (isPin) clean.removePrefix("pin ") else clean.removePrefix("unpin ")
            val targetName = rawTarget
                .removePrefix("item ")
                .removePrefix("location ")
                .removePrefix("place ")
                .removePrefix("my ")
                .trim('?', '.', '!', ' ')

            if (targetName.isBlank()) {
                return AssistantIntent(actionType = AssistantActionType.INVALID_PAYLOAD, validationError = "Please specify what you want to ${if (isPin) "pin" else "unpin"}.")
            }

            val isExplicitLocation = rawTarget.startsWith("location ") || rawTarget.startsWith("place ")

            if (!isExplicitLocation) {
                val matchingItems = findMatchingItems(targetName, knownItems)
                if (matchingItems.size == 1) {
                    val item = matchingItems.first()
                    return AssistantIntent(
                        actionType = AssistantActionType.ACTION_PIN_ITEM,
                        targetEntity = item.name,
                        flag = isPin,
                        pendingAction = PendingAction.PinItem(item = item, pin = isPin)
                    )
                } else if (matchingItems.size > 1) {
                    return AssistantIntent(
                        actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                        targetEntity = targetName,
                        validationError = "I found multiple items called '$targetName'. Which one do you mean?"
                    )
                }
            }

            val matchingLocations = findMatchingLocations(targetName, knownLocations)
            if (matchingLocations.size == 1) {
                val loc = matchingLocations.first()
                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_PIN_LOCATION,
                    targetEntity = loc.name,
                    flag = isPin,
                    pendingAction = PendingAction.PinLocation(location = loc, pin = isPin)
                )
            } else if (matchingLocations.size > 1) {
                return AssistantIntent(
                    actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                    targetEntity = targetName,
                    validationError = "I found multiple places called '$targetName'. Which one do you mean?"
                )
            }

            return AssistantIntent(
                actionType = AssistantActionType.ENTITY_NOT_FOUND,
                targetEntity = targetName,
                validationError = "I couldn't find a saved item or place called '$targetName'."
            )
        }

        // -------------------------------------------------------------
        // 3. ACTIVATE / DEACTIVATE ITEMS & LOCATIONS
        // -------------------------------------------------------------
        if (clean.startsWith("activate ") || clean.startsWith("deactivate ") ||
            clean.startsWith("enable ") || clean.startsWith("disable ") ||
            clean.startsWith("turn on ") || clean.startsWith("turn off ")
        ) {
            val isActivate = clean.startsWith("activate ") || clean.startsWith("enable ") || clean.startsWith("turn on ")
            val rawTarget = clean
                .removePrefix("activate ")
                .removePrefix("deactivate ")
                .removePrefix("enable ")
                .removePrefix("disable ")
                .removePrefix("turn on ")
                .removePrefix("turn off ")
                .removePrefix("geofence for ")
                .removePrefix("item ")
                .removePrefix("location ")
                .removePrefix("place ")
                .removePrefix("my ")
                .removeSuffix(" reminder")
                .trim('?', '.', '!', ' ')

            if (rawTarget.isBlank()) {
                return AssistantIntent(actionType = AssistantActionType.INVALID_PAYLOAD, validationError = "Please specify what you want to ${if (isActivate) "activate" else "deactivate"}.")
            }

            val matchingItems = findMatchingItems(rawTarget, knownItems)
            if (matchingItems.size == 1) {
                val item = matchingItems.first()
                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_TOGGLE_ITEM_ACTIVE,
                    targetEntity = item.name,
                    flag = isActivate,
                    pendingAction = PendingAction.ToggleItemActive(item = item, active = isActivate)
                )
            } else if (matchingItems.size > 1) {
                return AssistantIntent(
                    actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                    targetEntity = rawTarget,
                    validationError = "I found multiple items called '$rawTarget'. Which one do you mean?"
                )
            }

            val matchingLocations = findMatchingLocations(rawTarget, knownLocations)
            if (matchingLocations.size == 1) {
                val loc = matchingLocations.first()
                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_TOGGLE_LOCATION_ACTIVE,
                    targetEntity = loc.name,
                    flag = isActivate,
                    pendingAction = PendingAction.ToggleLocationActive(location = loc, active = isActivate)
                )
            } else if (matchingLocations.size > 1) {
                return AssistantIntent(
                    actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                    targetEntity = rawTarget,
                    validationError = "I found multiple places called '$rawTarget'. Which one do you mean?"
                )
            }

            return AssistantIntent(
                actionType = AssistantActionType.ENTITY_NOT_FOUND,
                targetEntity = rawTarget,
                validationError = "I couldn't find a saved item or place called '$rawTarget'."
            )
        }

        // -------------------------------------------------------------
        // 4. DELETE ITEM OR LOCATION
        // -------------------------------------------------------------
        val deletePrefixes = listOf("delete ", "remove ", "hata do ", "remove kar do ")
        val isDeleteMatch = deletePrefixes.any { clean.startsWith(it) } || clean.endsWith(" hata do") || clean.endsWith(" remove kar do") || clean == "remove them" || clean == "delete them"
        if (isDeleteMatch) {
            // Check 4A: "Remove all items in [Location]" / "Remove everything from [Location]" / "[Location] ke saare items hata do"
            val allInLocPatterns = listOf(
                "all items in ", "all items from ", "everything in ", "everything from ",
                "all items for ", "items in ", "items from "
            )
            val matchedPattern = allInLocPatterns.firstOrNull { clean.contains(it) }
            val isHindiAllLoc = clean.contains("ke saare items") || clean.contains("ke sabhi items") || clean.contains("de saare items")

            if (matchedPattern != null || isHindiAllLoc) {
                val locQuery = if (matchedPattern != null) {
                    val idx = clean.indexOf(matchedPattern) + matchedPattern.length
                    clean.substring(idx).removeSuffix(" checklist").trim('?', '.', '!', ' ')
                } else {
                    val idx = if (clean.contains("ke saare items")) clean.indexOf("ke saare items") else clean.indexOf("de saare items")
                    clean.substring(0, idx).trim('?', '.', '!', ' ')
                }

                val matchedLoc = knownLocations.firstOrNull { it.name.equals(locQuery, ignoreCase = true) }
                    ?: findMatchingLocations(locQuery, knownLocations).firstOrNull()

                if (matchedLoc == null) {
                    return AssistantIntent(
                        actionType = AssistantActionType.ENTITY_NOT_FOUND,
                        targetEntity = locQuery,
                        validationError = "I couldn't find a saved place called \"$locQuery\"."
                    )
                }

                val placeItems = knownItems.filter { item ->
                    item.isActive && ((matchedLoc.id.isNotBlank() && item.locationId == matchedLoc.id) || item.locationName.equals(matchedLoc.name, ignoreCase = true))
                }

                if (placeItems.isEmpty()) {
                    return AssistantIntent(
                        actionType = AssistantActionType.GENERAL_QUERY,
                        targetEntity = matchedLoc.name,
                        validationError = "${matchedLoc.name} has no items configured."
                    )
                }

                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_DELETE_ITEM,
                    targetEntity = matchedLoc.name,
                    pendingAction = PendingAction.DeleteMultipleItems(placeItems)
                )
            }

            var rawTarget = clean
                .removePrefix("delete ")
                .removePrefix("remove ")
                .removePrefix("hata do ")
                .removePrefix("remove kar do ")
                .removeSuffix(" hata do")
                .removeSuffix(" remove kar do")
                .removeSuffix(" delete kar do")
                .removePrefix("item ")
                .removePrefix("location ")
                .removePrefix("place ")
                .removePrefix("the ")
                .removePrefix("my ")
                .trim('?', '.', '!', ' ')

            val isExplicitLocation = clean.contains("location") || clean.contains("place")

            if (rawTarget.isBlank() || rawTarget in listOf("them", "unhe", "these", "those")) {
                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_DELETE_ITEM,
                    targetEntity = rawTarget,
                    validationError = "Please specify which item you want to remove."
                )
            }

            if (!isExplicitLocation) {
                val matchingItems = findMatchingItems(rawTarget, knownItems)
                if (matchingItems.size == 1) {
                    val item = matchingItems.first()
                    return AssistantIntent(
                        actionType = AssistantActionType.ACTION_DELETE_ITEM,
                        targetEntity = item.name,
                        pendingAction = PendingAction.DeleteItem(item = item)
                    )
                } else if (matchingItems.size > 1) {
                    return AssistantIntent(
                        actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                        targetEntity = rawTarget,
                        validationError = "I found multiple items called '$rawTarget'. Which one do you mean?"
                    )
                }
            }

            val matchingLocations = findMatchingLocations(rawTarget, knownLocations)
            if (matchingLocations.size == 1) {
                val loc = matchingLocations.first()
                return AssistantIntent(
                    actionType = AssistantActionType.ACTION_DELETE_LOCATION,
                    targetEntity = loc.name,
                    pendingAction = PendingAction.DeleteLocation(location = loc)
                )
            } else if (matchingLocations.size > 1) {
                return AssistantIntent(
                    actionType = AssistantActionType.AMBIGUOUS_ENTITY,
                    targetEntity = rawTarget,
                    validationError = "I found multiple places called '$rawTarget'. Which one do you mean?"
                )
            }

            val notFoundMessage = if (isExplicitLocation) {
                "I couldn't find a saved place called \"$rawTarget\"."
            } else {
                "I couldn't find a saved item called \"$rawTarget\"."
            }

            return AssistantIntent(
                actionType = AssistantActionType.ENTITY_NOT_FOUND,
                targetEntity = rawTarget,
                validationError = notFoundMessage
            )
        }

        // -------------------------------------------------------------
        // 5. ADD LOCATION (Single turn with parameters)
        // -------------------------------------------------------------
        val locationPrefixes = listOf(
            "add a location called ", "add a place called ", "add location called ", "add place called ",
            "add a location named ", "add a place named ", "add location named ", "add place named ",
            "create a location called ", "create a place called ", "create location called ", "create place called ",
            "new location called ", "new place called ",
            "add a location ", "add a place ", "add location ", "add place ",
            "create a location ", "create a place ", "create location ", "create place ",
            "new location ", "new place "
        ).sortedByDescending { it.length }

        val matchedLocPrefix = locationPrefixes.firstOrNull { clean.startsWith(it) }
        if (matchedLocPrefix != null) {
            val prefixLen = matchedLocPrefix.length
            val rawFromOriginal = if (query.length >= prefixLen) query.substring(prefixLen).trim('?', '.', '!', ' ') else ""

            var cleanName = rawFromOriginal
            val lowerClean = cleanName.lowercase(Locale.getDefault())

            if (lowerClean.contains(" with address ")) {
                val idx = lowerClean.indexOf(" with address ")
                cleanName = cleanName.substring(0, idx).trim()
            } else if (lowerClean.contains(" at ")) {
                val idx = lowerClean.indexOf(" at ")
                cleanName = cleanName.substring(0, idx).trim()
            } else if (lowerClean.contains(" radius ")) {
                val idx = lowerClean.indexOf(" radius ")
                cleanName = cleanName.substring(0, idx).trim()
            }

            cleanName = cleanName.trim('?', '.', '!', ' ')

            if (cleanName.isBlank()) {
                return AssistantIntent(
                    actionType = AssistantActionType.INVALID_PAYLOAD,
                    validationError = "Place name cannot be blank."
                )
            }

            var address = ""
            val lowerQuery = query.lowercase(Locale.getDefault())
            if (lowerQuery.contains(" with address ")) {
                address = query.substring(lowerQuery.indexOf(" with address ") + 14).trim().trim('?', '.', '!')
            } else if (lowerQuery.contains(" at ")) {
                val addrPart = query.substring(lowerQuery.indexOf(" at ") + 4).trim().trim('?', '.', '!')
                if (addrPart.isNotEmpty() && !addrPart.equals(cleanName, ignoreCase = true)) {
                    address = addrPart
                }
            }

            val icon = resolveLocationIcon(cleanName)
            val newLocation = Location(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                icon = icon,
                address = address,
                radiusInMeters = 100,
                isActive = true,
                createdAt = System.currentTimeMillis()
            )

            return AssistantIntent(
                actionType = AssistantActionType.ACTION_ADD_LOCATION,
                targetEntity = newLocation.name,
                pendingAction = PendingAction.AddLocation(location = newLocation)
            )
        }

        // =============================================================
        // READ QUERIES (Phase 2 & Phase 5F)
        // =============================================================

        // 5.5 Safety Queries (Phase 5F)
        if (clean.contains("safety score mean") || clean.contains("score mean") || clean.contains("explain safety score") ||
            clean.contains("explain my safety score") || clean.contains("how is safety score calculated") ||
            clean.contains("score ka kya matlab") || clean.contains("score ka matlab") || clean.contains("safety score da ki matlab")
        ) {
            return AssistantIntent(AssistantActionType.EXPLAIN_SAFETY_SCORE)
        }

        if (clean.contains("safety zone") || clean.contains("safety zones") || clean.contains("suraksha zone") ||
            clean.contains("safe zone") || clean.contains("safe zones")
        ) {
            return AssistantIntent(AssistantActionType.GET_ALL_SAFETY_ZONES)
        }

        if (clean.contains("safety status") || clean.contains("safety score") || clean.contains("is this area safe") ||
            clean.contains("am i safe") || clean.contains("current safety") || clean.contains("safety indicator") ||
            clean.contains("safety information") || clean.contains("safety info") || clean.contains("safety rating") ||
            clean.contains("meri safety") || clean.contains("mera safety") || clean.contains("suraksha sthiti") ||
            clean.contains("suraksha score") || clean.contains("surakhia score") || clean.contains("surakhia sthiti") ||
            clean.contains("kya ye area safe hai") || clean.contains("area safe hai") || clean.contains("safe hai")
        ) {
            return AssistantIntent(AssistantActionType.GET_SAFETY_STATUS)
        }

        // 6. Check Departure / Leaving
        if (clean.contains("check before leaving") || clean.contains("before i leave") ||
            clean.contains("leaving soon") || clean.contains("ready to leave") || clean.contains("what should i take")
        ) {
            return AssistantIntent(AssistantActionType.CHECK_BEFORE_LEAVING)
        }

        // 7. History Queries
        if (clean.contains("history") || clean.contains("remind me") || clean.contains("reminded me") ||
            clean.contains("past reminders") || clean.contains("recent reminders") || clean.contains("recent notifications") ||
            clean.contains("recently")
        ) {
            return AssistantIntent(AssistantActionType.GET_RECENT_HISTORY)
        }

        // 8. Statistics
        if (clean.contains("stats") || clean.contains("statistics") || clean.contains("streak") || clean.contains("success rate")) {
            return AssistantIntent(AssistantActionType.GET_HISTORY_STATS)
        }

        // 9. Important / Pinned Items
        if (clean.contains("important") || clean.contains("high priority") || clean.contains("pinned") || clean.contains("critical")) {
            return AssistantIntent(AssistantActionType.GET_IMPORTANT_ITEMS)
        }

        // 10. General Items List Queries
        if (clean.contains("what items") || clean.contains("show items") || clean.contains("show my items") ||
            clean.contains("all items") || clean.contains("list items") || clean.contains("my items") ||
            clean == "items" || clean == "what do i have?" || clean == "what do i have" || clean.contains("item list")
        ) {
            return AssistantIntent(AssistantActionType.GET_ALL_ITEMS)
        }

        // 11. General Locations List Queries
        if (clean.contains("places") || clean.contains("locations") || clean.contains("all locations") || clean.contains("saved locations") || clean.contains("where are my locations")) {
            return AssistantIntent(AssistantActionType.GET_ALL_LOCATIONS)
        }

        // 12. Location-specific item queries
        for (loc in knownLocations) {
            val locLower = loc.name.lowercase(Locale.getDefault())
            if (locLower.isNotEmpty() && clean.contains(locLower)) {
                if (clean.contains("item") || clean.contains("need") || clean.contains("bring") || clean.contains("take") || clean.contains("linked") || clean.contains(" at ") || clean.contains(" for ") || clean.contains("when i leave")) {
                    return AssistantIntent(AssistantActionType.GET_ITEMS_FOR_LOCATION, targetEntity = loc.name)
                }
            }
        }

        val locationTriggerPhrases = listOf(" at ", " for ", " linked to ", " associated with ", " in ", "when i leave ")
        for (phrase in locationTriggerPhrases) {
            if (clean.contains(phrase)) {
                val candidate = query.substring(clean.indexOf(phrase) + phrase.length).trim().trim('?', '.', '!')
                if (candidate.isNotBlank() && (clean.contains("item") || clean.contains("need") || clean.contains("bring") || clean.contains("take") || clean.contains("what"))) {
                    return AssistantIntent(AssistantActionType.GET_ITEMS_FOR_LOCATION, targetEntity = candidate)
                }
            }
        }

        // 13. Check specific item presence
        if (clean.startsWith("do i have ") || clean.startsWith("is ") || clean.contains("saved?") || clean.contains("in my items") || clean.contains("in the checklist")) {
            for (item in knownItems) {
                if (clean.contains(item.name.lowercase(Locale.getDefault()))) {
                    return AssistantIntent(AssistantActionType.GET_ITEM_BY_NAME, targetEntity = item.name)
                }
            }
            val extracted = clean
                .removePrefix("do i have ")
                .removePrefix("is ")
                .removePrefix("check for ")
                .removeSuffix(" saved?")
                .removeSuffix(" in my items?")
                .removeSuffix(" saved")
                .trim('?', '.', '!', ' ')
            if (extracted.isNotBlank() && !extracted.contains("place") && !extracted.contains("location")) {
                return AssistantIntent(AssistantActionType.GET_ITEM_BY_NAME, targetEntity = extracted)
            }
        }

        // 14. Fallback item list query
        if (clean.contains("items") || clean.contains("checklist")) {
            return AssistantIntent(AssistantActionType.GET_ALL_ITEMS)
        }

        return AssistantIntent(AssistantActionType.GENERAL_QUERY, targetEntity = clean)
    }

    /**
     * Executes read-only action or packages write-action against the provided data provider.
     */
    suspend fun executeAction(intent: AssistantIntent, dataProvider: AssistantDataProvider): ToolExecutionResult {
        return when (intent.actionType) {
            AssistantActionType.ACTION_ADD_ITEM,
            AssistantActionType.ACTION_EDIT_ITEM,
            AssistantActionType.ACTION_DELETE_ITEM,
            AssistantActionType.ACTION_PIN_ITEM,
            AssistantActionType.ACTION_TOGGLE_ITEM_ACTIVE,
            AssistantActionType.ACTION_ADD_LOCATION,
            AssistantActionType.ACTION_EDIT_LOCATION,
            AssistantActionType.ACTION_DELETE_LOCATION,
            AssistantActionType.ACTION_PIN_LOCATION,
            AssistantActionType.ACTION_TOGGLE_LOCATION_ACTIVE,
            AssistantActionType.ACTION_CLEAR_HISTORY -> {
                ToolExecutionResult(
                    actionType = intent.actionType,
                    targetEntity = intent.targetEntity,
                    pendingAction = intent.pendingAction
                )
            }

            AssistantActionType.ENTITY_NOT_FOUND,
            AssistantActionType.AMBIGUOUS_ENTITY,
            AssistantActionType.INVALID_PAYLOAD,
            AssistantActionType.SLOT_PROMPT,
            AssistantActionType.CANCELLED -> {
                ToolExecutionResult(
                    actionType = intent.actionType,
                    targetEntity = intent.targetEntity,
                    executionMessage = intent.validationError
                )
            }

            AssistantActionType.GET_ALL_ITEMS -> {
                val items = dataProvider.getItems()
                ToolExecutionResult(actionType = intent.actionType, items = items)
            }
            AssistantActionType.GET_ALL_LOCATIONS -> {
                val locations = dataProvider.getLocations()
                ToolExecutionResult(actionType = intent.actionType, locations = locations)
            }
            AssistantActionType.GET_ITEMS_FOR_LOCATION -> {
                val targetLocName = intent.targetEntity ?: ""
                val allLocations = dataProvider.getLocations()
                val matchedLoc = allLocations.firstOrNull { it.name.equals(targetLocName, ignoreCase = true) }
                    ?: allLocations.firstOrNull { it.name.contains(targetLocName, ignoreCase = true) }

                val allItems = dataProvider.getItems()
                if (matchedLoc != null) {
                    val matchingItems = allItems.filter {
                        it.locationId == matchedLoc.id || it.locationName.equals(matchedLoc.name, ignoreCase = true)
                    }
                    ToolExecutionResult(
                        actionType = intent.actionType,
                        items = matchingItems,
                        locations = listOf(matchedLoc),
                        targetEntity = matchedLoc.name,
                        isLocationFound = true
                    )
                } else {
                    ToolExecutionResult(
                        actionType = intent.actionType,
                        items = emptyList(),
                        locations = allLocations,
                        targetEntity = targetLocName,
                        isLocationFound = false
                    )
                }
            }
            AssistantActionType.GET_RECENT_HISTORY -> {
                val history = dataProvider.getHistoryEntries().take(10)
                ToolExecutionResult(actionType = intent.actionType, history = history)
            }
            AssistantActionType.GET_HISTORY_STATS -> {
                val stats = dataProvider.getHistoryStats()
                ToolExecutionResult(actionType = intent.actionType, stats = stats)
            }
            AssistantActionType.GET_IMPORTANT_ITEMS -> {
                val items = dataProvider.getItems().filter {
                    it.importance == ImportanceLevel.HIGH || it.importance == ImportanceLevel.CRITICAL || it.isPinned
                }
                ToolExecutionResult(actionType = intent.actionType, items = items)
            }
            AssistantActionType.GET_ITEM_BY_NAME -> {
                val targetName = intent.targetEntity ?: ""
                val allItems = dataProvider.getItems()
                val matches = allItems.filter { it.name.contains(targetName, ignoreCase = true) }
                ToolExecutionResult(
                    actionType = intent.actionType,
                    items = matches,
                    targetEntity = targetName,
                    isItemFound = matches.isNotEmpty()
                )
            }
            AssistantActionType.GET_LOCATION_BY_NAME -> {
                val targetName = intent.targetEntity ?: ""
                val allLocations = dataProvider.getLocations()
                val matches = allLocations.filter { it.name.contains(targetName, ignoreCase = true) }
                ToolExecutionResult(
                    actionType = intent.actionType,
                    locations = matches,
                    targetEntity = targetName,
                    isLocationFound = matches.isNotEmpty()
                )
            }
            AssistantActionType.CHECK_BEFORE_LEAVING -> {
                val items = dataProvider.getItems().filter { it.isActive }
                val locations = dataProvider.getLocations()
                ToolExecutionResult(
                    actionType = intent.actionType,
                    items = items,
                    locations = locations
                )
            }
            AssistantActionType.GET_SAFETY_STATUS -> {
                val zones = dataProvider.getSafetyZones()
                val activeZone = zones.firstOrNull { it.isActive }
                val safetyResult = SafetyScoreCalculator.calculate(activeZone)
                ToolExecutionResult(
                    actionType = intent.actionType,
                    safetyZones = zones,
                    safetyResult = safetyResult
                )
            }
            AssistantActionType.GET_ALL_SAFETY_ZONES -> {
                val zones = dataProvider.getSafetyZones()
                ToolExecutionResult(
                    actionType = intent.actionType,
                    safetyZones = zones
                )
            }
            AssistantActionType.EXPLAIN_SAFETY_SCORE -> {
                val zones = dataProvider.getSafetyZones()
                val activeZone = zones.firstOrNull { it.isActive }
                val safetyResult = SafetyScoreCalculator.calculate(activeZone)
                ToolExecutionResult(
                    actionType = intent.actionType,
                    safetyZones = zones,
                    safetyResult = safetyResult
                )
            }
            AssistantActionType.GENERAL_QUERY -> {
                val items = dataProvider.getItems()
                val locations = dataProvider.getLocations()
                ToolExecutionResult(
                    actionType = intent.actionType,
                    items = items,
                    locations = locations,
                    targetEntity = intent.targetEntity
                )
            }
        }
    }

    /**
     * Formats factual grounded responses for tool execution results.
     */
    fun formatFactualResponse(result: ToolExecutionResult): String {
        return when (result.actionType) {
            AssistantActionType.ACTION_DELETE_ITEM -> {
                if (result.pendingAction is PendingAction.DeleteMultipleItems) {
                    val items = result.pendingAction.items
                    val listStr = items.joinToString("\n") { "• ${it.name}" }
                    val locName = result.targetEntity?.let { "for $it" } ?: ""
                    "I found ${items.size} items $locName:\n$listStr\n\nRemove all ${items.size}?"
                } else {
                    val item = (result.pendingAction as? PendingAction.DeleteItem)?.item
                    val itemName = item?.name ?: result.targetEntity ?: "this item"
                    "I found your $itemName. Are you sure you want to delete it?"
                }
            }
            AssistantActionType.ACTION_DELETE_LOCATION -> {
                val loc = (result.pendingAction as? PendingAction.DeleteLocation)?.location
                val locName = loc?.name ?: result.targetEntity ?: "this place"
                "I found place '$locName'. Are you sure you want to delete this place and remove its exit geofence?"
            }
            AssistantActionType.ACTION_CLEAR_HISTORY -> {
                "Are you sure you want to clear all reminder history? This will permanently erase your reminder logs."
            }
            AssistantActionType.ACTION_ADD_ITEM -> {
                val item = (result.pendingAction as? PendingAction.AddItem)?.item
                val locInfo = if (!item?.locationName.isNullOrBlank()) " for ${item?.locationName}" else ""
                "Done. Your ${item?.name} is saved$locInfo."
            }
            AssistantActionType.ACTION_ADD_LOCATION -> {
                val loc = (result.pendingAction as? PendingAction.AddLocation)?.location
                "Done. ${loc?.name} has been added to your places."
            }
            AssistantActionType.ACTION_PIN_ITEM -> {
                val action = result.pendingAction as? PendingAction.PinItem
                val statusText = if (action?.pin == true) "pinned to the top" else "unpinned"
                "${action?.item?.name} has been $statusText."
            }
            AssistantActionType.ACTION_TOGGLE_ITEM_ACTIVE -> {
                val action = result.pendingAction as? PendingAction.ToggleItemActive
                val statusText = if (action?.active == true) "activated" else "deactivated"
                "${action?.item?.name} has been $statusText."
            }
            AssistantActionType.ACTION_PIN_LOCATION -> {
                val action = result.pendingAction as? PendingAction.PinLocation
                val statusText = if (action?.pin == true) "pinned" else "unpinned"
                "${action?.location?.name} has been $statusText."
            }
            AssistantActionType.ACTION_TOGGLE_LOCATION_ACTIVE -> {
                val action = result.pendingAction as? PendingAction.ToggleLocationActive
                val statusText = if (action?.active == true) "activated with geofencing enabled" else "deactivated with geofencing disabled"
                "${action?.location?.name} has been $statusText."
            }
            AssistantActionType.ACTION_EDIT_ITEM,
            AssistantActionType.ACTION_EDIT_LOCATION -> {
                "Action prepared."
            }

            AssistantActionType.ENTITY_NOT_FOUND,
            AssistantActionType.AMBIGUOUS_ENTITY,
            AssistantActionType.INVALID_PAYLOAD,
            AssistantActionType.SLOT_PROMPT,
            AssistantActionType.CANCELLED -> {
                result.executionMessage ?: "I was unable to understand that request."
            }

            AssistantActionType.GET_ALL_ITEMS -> {
                if (result.items.isEmpty()) {
                    "You don't have any items in your checklist yet. Say 'Add laptop' to create one."
                } else {
                    val count = result.items.size
                    val listStr = result.items.joinToString("\n") { item ->
                        val loc = if (!item.locationName.isNullOrBlank()) " (${item.locationName})" else ""
                        "• ${item.name}$loc"
                    }
                    "You have $count item${if (count > 1) "s" else ""} in your checklist:\n$listStr"
                }
            }

            AssistantActionType.GET_ALL_LOCATIONS -> {
                if (result.locations.isEmpty()) {
                    "You don't have any saved locations yet. Say 'Add place Home' to register a place."
                } else {
                    val count = result.locations.size
                    val listStr = result.locations.joinToString("\n") { loc ->
                        val addr = if (loc.address.isNotBlank()) " — ${loc.address}" else ""
                        "• ${loc.name}$addr"
                    }
                    "You have $count saved place${if (count > 1) "s" else ""}:\n$listStr"
                }
            }

            AssistantActionType.GET_ITEMS_FOR_LOCATION -> {
                val locName = result.targetEntity ?: "this place"
                if (!result.isLocationFound) {
                    "I couldn't find a place called '$locName'."
                } else if (result.items.isEmpty()) {
                    "You don't have any items linked to '$locName'."
                } else {
                    val count = result.items.size
                    val listStr = result.items.joinToString("\n") { "• ${it.name}" }
                    "You currently have $count item${if (count > 1) "s" else ""} for $locName:\n$listStr"
                }
            }

            AssistantActionType.GET_RECENT_HISTORY -> {
                if (result.history.isEmpty()) {
                    "No recent reminder history found."
                } else {
                    val listStr = result.history.joinToString("\n") { entry ->
                        val loc = if (!entry.locationName.isNullOrBlank()) " at ${entry.locationName}" else ""
                        "• ${entry.itemName}$loc on ${entry.date} (${entry.status.name.lowercase().replaceFirstChar { it.uppercase() }})"
                    }
                    "Recent reminders:\n$listStr"
                }
            }

            AssistantActionType.GET_HISTORY_STATS -> {
                val stats = result.stats
                if (stats == null || stats.totalReminders == 0) {
                    "You don't have any reminder statistics logged yet."
                } else {
                    "Here are your ExitSense statistics:\n" +
                            "• Total Reminders: ${stats.totalReminders}\n" +
                            "• Acknowledged: ${stats.acknowledged}\n" +
                            "• Forgotten: ${stats.forgotten}\n" +
                            "• Current Streak: ${stats.streak} days\n" +
                            "• Success Rate: ${(stats.successRate * 100).toInt()}%"
                }
            }

            AssistantActionType.GET_IMPORTANT_ITEMS -> {
                if (result.items.isEmpty()) {
                    "You don't have any high priority or pinned items."
                } else {
                    val listStr = result.items.joinToString("\n") { item ->
                        val badge = if (item.isPinned) "[Pinned]" else "[${item.importance.name}]"
                        "• $badge ${item.name}"
                    }
                    "Here are your important items:\n$listStr"
                }
            }

            AssistantActionType.GET_ITEM_BY_NAME -> {
                val target = result.targetEntity ?: "item"
                if (!result.isItemFound) {
                    "I couldn't find a saved item called '$target'."
                } else {
                    val item = result.items.first()
                    val loc = if (!item.locationName.isNullOrBlank()) " linked to ${item.locationName}" else ""
                    "Yes, '${item.name}' is saved in your checklist$loc."
                }
            }

            AssistantActionType.GET_LOCATION_BY_NAME -> {
                val target = result.targetEntity ?: "place"
                if (!result.isLocationFound) {
                    "I couldn't find a saved place called '$target'."
                } else {
                    val loc = result.locations.first()
                    val addr = if (loc.address.isNotBlank()) " at ${loc.address}" else ""
                    "Yes, '${loc.name}' is saved$addr."
                }
            }

            AssistantActionType.CHECK_BEFORE_LEAVING -> {
                if (result.items.isEmpty()) {
                    "You're all set! No active checklist items to bring right now."
                } else {
                    val listStr = result.items.joinToString("\n") { "• ${it.name}" }
                    "Before leaving, make sure you have:\n$listStr"
                }
            }

            AssistantActionType.GET_SAFETY_STATUS -> {
                val res = result.safetyResult
                if (res == null || !res.isBasedOnSafetyZone) {
                    "I don't have sufficient configured safety-zone information for your location right now."
                } else {
                    val zoneInfo = res.zoneName?.let { " in $it" } ?: ""
                    val riskDisplay = res.riskLevel?.displayName ?: "Unknown"
                    "Your current ExitSense safety indicator is ${res.score}/100 ($riskDisplay$zoneInfo). Advisory: ${res.advisory}"
                }
            }

            AssistantActionType.GET_ALL_SAFETY_ZONES -> {
                if (result.safetyZones.isEmpty()) {
                    "You don't have any configured safety zones."
                } else {
                    val count = result.safetyZones.size
                    val listStr = result.safetyZones.joinToString("\n") { "• ${it.name} (${it.zoneType.displayName})" }
                    "You have $count configured safety zone${if (count > 1) "s" else ""}:\n$listStr"
                }
            }

            AssistantActionType.EXPLAIN_SAFETY_SCORE -> {
                "Your ExitSense safety indicator is derived from locally configured SafetyZone information. It is not an official government safety rating, verified crime statistic, or prediction of personal harm."
            }

            AssistantActionType.GENERAL_QUERY -> {
                val itemCount = result.items.size
                val locCount = result.locations.size
                val raw = result.targetEntity?.trim()?.lowercase(Locale.getDefault())?.trim('?', '.', '!') ?: ""
                val isGreeting = raw in setOf(
                    "hi", "hi there", "hello", "hey", "hey there", "good morning",
                    "good afternoon", "good evening", "namaste", "hii"
                )
                val isThanks = raw in setOf("thanks", "thank you", "thx", "ok thanks", "okay thanks")
                val isHelp = raw in setOf("help", "what can you do", "what do you do", "commands")
                when {
                    isGreeting -> "Hi! You currently have $itemCount tracked item${if (itemCount == 1) "" else "s"} across $locCount saved place${if (locCount == 1) "" else "s"}. Would you like to check your items, add something, or review a place?"
                    isThanks -> "You're welcome. Let me know whenever you want to update your checklist."
                    isHelp -> "I can list your items or places, check what you need before leaving a place, add or delete items, and summarize your reminder history."
                    else -> "I'm in on-device mode right now, so I can only handle checklist items, saved places, reminders, and history. You have $itemCount item${if (itemCount == 1) "" else "s"} and $locCount saved place${if (locCount == 1) "" else "s"}. Connect an AI gateway in Settings for open-ended questions."
                }
            }
        }
    }
}
