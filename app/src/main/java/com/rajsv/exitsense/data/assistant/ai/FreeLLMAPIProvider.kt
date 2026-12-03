package com.rajsv.exitsense.data.assistant.ai

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rajsv.exitsense.data.assistant.AssistantActionType
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.AssistantTools
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Real AI Assistant Provider utilizing FreeLLMAPI (or any OpenAI-compatible API gateway).
 *
 * Implements the core architectural rule:
 * 1. The LLM understands multilingual user requests and maps them to structured [AssistantIntent].
 * 2. The local application repositories remain the sole source of truth for items, places, reminders, and history.
 * 3. Verified local data is used to synthesize the final natural-language response.
 * 4. Transparent, zero-latency failover to [LocalFallbackAIProvider] if the API is unreachable or times out.
 */
class FreeLLMAPIProvider(
    private val dataProvider: AssistantDataProvider,
    private val config: AiApiConfig = AiConfigManager.getConfig(),
    private val fallbackProvider: AssistantAIProvider? = null,
    client: OkHttpClient? = null
) : AssistantAIProvider {

    companion object {
        private const val TAG = "FreeLLMAPIProvider"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private sealed class GatewayCallResult {
        data class Success(val content: String) : GatewayCallResult()
        data class Failure(val userFriendlyMessage: String) : GatewayCallResult()
    }

    override val providerId: String = "FreeLLMAPI"

    private val okHttpClient: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(config.timeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(config.timeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(config.timeoutSeconds, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    override fun isAvailable(): Boolean {
        return config.enabled && config.baseUrl.isNotBlank()
    }

    private suspend fun invokeLocalFallback(request: AssistantRequest): AssistantResponse {
        fallbackProvider?.let { return it.generateResponse(request) }
        val sessionResult = AssistantTools.processSessionTurn(
            query = request.userMessage,
            currentState = SessionState.Idle,
            dataProvider = dataProvider
        )
        return AssistantResponse(
            text = sessionResult.responseText,
            language = request.inputLanguage,
            intent = when (sessionResult.actionType) {
                AssistantActionType.GET_ITEMS_FOR_LOCATION -> AssistantIntent.GET_PLACE_ITEMS
                AssistantActionType.GET_ALL_ITEMS -> AssistantIntent.GET_ITEMS
                AssistantActionType.ACTION_ADD_ITEM -> AssistantIntent.ADD_ITEM
                AssistantActionType.ACTION_DELETE_ITEM -> AssistantIntent.REMOVE_ITEM
                AssistantActionType.GET_RECENT_HISTORY -> AssistantIntent.GET_REMINDER_HISTORY
                AssistantActionType.GET_ALL_LOCATIONS -> AssistantIntent.GET_PLACES
                AssistantActionType.GET_LOCATION_BY_NAME -> AssistantIntent.GET_PLACE_DETAILS
                AssistantActionType.CHECK_BEFORE_LEAVING -> AssistantIntent.CREATE_REMINDER
                AssistantActionType.GET_SAFETY_STATUS,
                AssistantActionType.EXPLAIN_SAFETY_SCORE -> AssistantIntent.GET_SAFETY_STATUS
                AssistantActionType.GET_ALL_SAFETY_ZONES -> AssistantIntent.GET_SAFETY_ZONES
                else -> AssistantIntent.GENERAL_ASSISTANT_QUERY
            },
            pendingAction = sessionResult.pendingAction,
            isAiGenerated = false
        )
    }

    override suspend fun generateResponse(request: AssistantRequest): AssistantResponse = withContext(Dispatchers.IO) {
        if (!isAvailable()) {
            Log.d(TAG, "FreeLLMAPI disabled or unconfigured; using on-device engine")
            return@withContext invokeLocalFallback(request)
        }

        when (val result = callFreeLLMAPI(request)) {
            is GatewayCallResult.Success -> {
                val parsedResponse = parseAndExecuteIntent(result.content, request)
                if (parsedResponse != null) {
                    return@withContext parsedResponse
                }
                val failureMsg = "The AI gateway returned an unreadable response."
                if (fallbackProvider != null) {
                    return@withContext fallbackProvider.generateResponse(request)
                }
                return@withContext AssistantResponse(
                    text = failureMsg,
                    language = request.inputLanguage,
                    intent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
                    isAiGenerated = false,
                    errorMessage = failureMsg
                )
            }
            is GatewayCallResult.Failure -> {
                Log.w(TAG, "FreeLLMAPI request failed: ${result.userFriendlyMessage}")
                if (fallbackProvider != null) {
                    return@withContext fallbackProvider.generateResponse(request)
                }
                return@withContext AssistantResponse(
                    text = result.userFriendlyMessage,
                    language = request.inputLanguage,
                    intent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
                    isAiGenerated = false,
                    errorMessage = result.userFriendlyMessage
                )
            }
        }
    }

    private fun callFreeLLMAPI(request: AssistantRequest): GatewayCallResult {
        val baseUrl = config.baseUrl.trim()
        if (!baseUrl.startsWith("http://", ignoreCase = true) && !baseUrl.startsWith("https://", ignoreCase = true)) {
            return GatewayCallResult.Failure("AI gateway URL is invalid. Update it in Settings → AI assistant gateway.")
        }
        val endpointUrl = "${baseUrl.trimEnd('/')}/v1/chat/completions"

        val systemPrompt = """
            You are ExitSense Assistant, an intelligent departure and checklist assistant.
            Your job is to understand natural-language requests in English, Hindi, Punjabi, Hinglish, or mixed languages and map them to structured ExitSense intents.

            CRITICAL RULES:
            1. Never invent items, places, reminders, or history not present in the application context.
            2. Map the user's request to one of the supported intents:
               - GET_ITEMS: user wants to see their active checklist items.
               - GET_PLACE_ITEMS: user asks what to take when leaving or visiting a specific place (e.g. College, Hostel, Home).
               - ADD_ITEM: user wants to add one or more items to their checklist.
               - REMOVE_ITEM: user wants to remove or delete an item, multiple items, or items from a place.
               - GET_REMINDER_HISTORY: user asks about past reminders, forgotten items, or streaks.
               - GET_PLACES: user asks what places/locations they have saved.
               - GET_PLACE_DETAILS: user asks for details/radius of a specific place.
               - CREATE_REMINDER: user wants to set a departure reminder for an item at a place.
               - GET_SAFETY_STATUS: user asks about their safety status, safety score, area risk level, advisories, or asks what their score means.
               - GET_SAFETY_ZONES: user asks to view or list configured tourist safety zones.
               - GENERAL_ASSISTANT_QUERY: general query, greetings, or app questions.
               - UNKNOWN: ambiguous or unrecognized request.
            3. Extract parameters:
               - 'targetPlace': exact place name if mentioned (e.g. "College", "Hostel", "Home", "Gym") or null.
               - 'targetItem': exact item name if single item, or null.
               - 'targetItems': array of strings if multiple items are mentioned (e.g. ["Phone", "Laptop", "ID Card"]), or empty array.
               - 'language': detected user language ("english", "hindi", "punjabi", "hinglish").
               - 'message': concise, helpful natural language response for the user.
            4. STRICT RESTRICTIONS:
               - Never return placeholder names like "Item", "New Item", "Essential Item", "something", or "kuch". If no item name is specified by the user, set targetItem to null and targetItems to [].
               - When user mentions multiple items like "phone, laptop and ID card", list them separately in targetItems array. Never combine them into a single string.

            Output strictly valid JSON matching this schema:
            {
              "intent": "GET_ITEMS" | "GET_PLACE_ITEMS" | "ADD_ITEM" | "REMOVE_ITEM" | "GET_REMINDER_HISTORY" | "GET_PLACES" | "GET_PLACE_DETAILS" | "CREATE_REMINDER" | "GET_SAFETY_STATUS" | "GET_SAFETY_ZONES" | "GENERAL_ASSISTANT_QUERY" | "UNKNOWN",
              "targetPlace": string | null,
              "targetItem": string | null,
              "targetItems": [string],
              "language": string,
              "message": string
            }
        """.trimIndent()

        // Build minimal factual context payload
        val contextJson = JsonObject().apply {
            request.context.relevantPlace?.let { place ->
                add("relevantPlace", JsonObject().apply {
                    addProperty("id", place.id)
                    addProperty("name", place.name)
                })
            }

            if (request.context.relevantItems.isNotEmpty()) {
                val itemsArray = JsonArray()
                request.context.relevantItems.forEach { item ->
                    itemsArray.add(JsonObject().apply {
                        addProperty("name", item.name)
                        addProperty("locationName", item.locationName ?: "")
                        addProperty("importance", item.importance.name)
                    })
                }
                add("relevantItems", itemsArray)
            }

            if (request.context.savedPlacesSummary.isNotEmpty()) {
                val placesArray = JsonArray()
                request.context.savedPlacesSummary.forEach { placesArray.add(it) }
                add("savedPlaces", placesArray)
            }

            request.context.safetyContext?.let { safety ->
                val safetyObj = JsonObject()
                if (safety.score != null) safetyObj.addProperty("score", safety.score)
                if (safety.riskLevel != null) safetyObj.addProperty("riskLevel", safety.riskLevel.name)
                if (safety.zoneName != null) safetyObj.addProperty("zoneName", safety.zoneName)
                if (safety.zoneType != null) safetyObj.addProperty("zoneType", safety.zoneType.displayName)
                safetyObj.addProperty("advisory", safety.advisory)
                safetyObj.addProperty("isBasedOnSafetyZone", safety.isBasedOnSafetyZone)
                safetyObj.addProperty("totalConfiguredZones", safety.totalConfiguredZones)
                add("safetyContext", safetyObj)
            }

            addProperty("preferredLanguage", request.inputLanguage.displayName)
            addProperty("localDateTime", request.context.localDateTime)
        }

        return executeChatCompletion(endpointUrl, systemPrompt, contextJson, request.userMessage, includeResponseFormat = true)
    }

    private fun executeChatCompletion(
        endpointUrl: String,
        systemPrompt: String,
        contextJson: JsonObject,
        userMessage: String,
        includeResponseFormat: Boolean
    ): GatewayCallResult {
        val requestPayload = JsonObject().apply {
            addProperty("model", config.model.ifBlank { AiApiConfig.DEFAULT_MODEL })
            addProperty("temperature", 0.2)

            if (includeResponseFormat) {
                val responseFormat = JsonObject().apply {
                    addProperty("type", "json_object")
                }
                add("response_format", responseFormat)
            }

            val messages = JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", systemPrompt)
                })
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", "Current Context: $contextJson")
                })
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", userMessage)
                })
            }
            add("messages", messages)
        }

        val requestBody = requestPayload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val httpRequestBuilder = Request.Builder()
            .url(endpointUrl)
            .post(requestBody)

        if (config.apiKey.isNotBlank()) {
            httpRequestBuilder.addHeader("Authorization", "Bearer ${config.apiKey}")
        }

        return try {
            val httpResponse = okHttpClient.newCall(httpRequestBuilder.build()).execute()
            val code = httpResponse.code
            val responseBodyString = httpResponse.body?.string() ?: ""
            httpResponse.close()

            if (!httpResponse.isSuccessful) {
                Log.w(TAG, "FreeLLMAPI returned HTTP $code")
                // Retry once without response_format if gateway rejects json_object schema parameter
                if (includeResponseFormat && (code == 400 || code == 422)) {
                    return executeChatCompletion(
                        endpointUrl = endpointUrl,
                        systemPrompt = systemPrompt,
                        contextJson = contextJson,
                        userMessage = userMessage,
                        includeResponseFormat = false
                    )
                }
                val errorMsg = when (code) {
                    401, 403 -> "AI gateway authentication failed (HTTP $code). Check your API key in Settings."
                    404 -> "AI gateway endpoint not found (HTTP 404). Check the base URL in Settings."
                    429 -> "AI gateway rate limit reached (HTTP 429). Please try again shortly."
                    in 500..599 -> "AI gateway server error (HTTP $code)."
                    else -> "AI gateway request failed (HTTP $code)."
                }
                return GatewayCallResult.Failure(errorMsg)
            }

            if (responseBodyString.isBlank()) {
                return GatewayCallResult.Failure("The AI gateway returned an empty response.")
            }

            val rootObj = JsonParser.parseString(responseBodyString).asJsonObject
            val choices = rootObj.getAsJsonArray("choices")
            if (choices == null || choices.size() == 0) {
                return GatewayCallResult.Failure("The AI gateway response did not include any choices.")
            }

            val content = choices.get(0).asJsonObject
                .getAsJsonObject("message")
                ?.get("content")
                ?.asString
                ?.trim()

            if (content.isNullOrBlank()) {
                GatewayCallResult.Failure("The AI gateway returned blank message content.")
            } else {
                GatewayCallResult.Success(content)
            }
        } catch (e: java.net.ConnectException) {
            GatewayCallResult.Failure("Could not connect to the AI gateway. Make sure it is running and reachable from this device.")
        } catch (e: java.net.SocketTimeoutException) {
            GatewayCallResult.Failure("AI gateway request timed out after ${config.timeoutSeconds}s.")
        } catch (e: java.net.UnknownHostException) {
            GatewayCallResult.Failure("Could not resolve AI gateway host. Verify the base URL in Settings.")
        } catch (e: java.net.UnknownServiceException) {
            GatewayCallResult.Failure("Unencrypted HTTP is blocked for this host on Android. Use HTTPS or localhost over ADB.")
        } catch (e: Exception) {
            Log.w(TAG, "AI gateway call failed: ${e.javaClass.simpleName}")
            GatewayCallResult.Failure("AI gateway request failed (${e.javaClass.simpleName}).")
        }
    }

    private suspend fun parseAndExecuteIntent(
        rawContent: String,
        request: AssistantRequest
    ): AssistantResponse? {
        try {
            val trimmed = rawContent.trim()
            val jsonString = if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                trimmed
            } else {
                // Extract embedded JSON if model wrapped in markdown code fence, or return plain AI prose directly
                val jsonMatch = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL).find(trimmed)
                jsonMatch?.value ?: return AssistantResponse(
                    text = trimmed,
                    language = request.inputLanguage,
                    intent = AssistantIntent.GENERAL_ASSISTANT_QUERY,
                    isAiGenerated = true
                )
            }

            val parsedJson = JsonParser.parseString(jsonString).asJsonObject

            val intentString = parsedJson.getNullableString("intent")?.uppercase(Locale.getDefault()) ?: "UNKNOWN"
            val targetPlaceName = parsedJson.getNullableString("targetPlace")
            val targetItemName = parsedJson.getNullableString("targetItem")
            val targetItemsArray = parsedJson.getAsJsonArray("targetItems")
            val extractedItems = mutableListOf<String>()
            if (targetItemsArray != null) {
                for (el in targetItemsArray) {
                    if (!el.isJsonNull && el.asString.isNotBlank()) {
                        extractedItems.add(el.asString.trim())
                    }
                }
            }
            if (extractedItems.isEmpty() && !targetItemName.isNullOrBlank()) {
                val split = AssistantTools.splitItemNames(targetItemName)
                if (split.isNotEmpty()) {
                    extractedItems.addAll(split)
                } else {
                    extractedItems.add(targetItemName)
                }
            }

            val languageString = parsedJson.getNullableString("language")?.lowercase(Locale.getDefault()) ?: "english"
            val fallbackMessage = parsedJson.getNullableString("message") ?: ""

            val intent = try {
                AssistantIntent.valueOf(intentString)
            } catch (e: Exception) {
                AssistantIntent.UNKNOWN
            }

            val resolvedLanguage = when {
                languageString.contains("hindi") -> AssistantLanguage.HINDI
                languageString.contains("punjabi") -> AssistantLanguage.PUNJABI
                languageString.contains("hinglish") -> AssistantLanguage.HINGLISH
                else -> request.inputLanguage
            }

            return executeVerifiedApplicationAction(
                intent = intent,
                targetPlaceName = targetPlaceName ?: request.context.relevantPlace?.name,
                targetItemName = targetItemName,
                extractedItems = extractedItems,
                language = resolvedLanguage,
                fallbackMessage = fallbackMessage,
                request = request
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse structured intent from AI response: ${e.message}")
            return null
        }
    }

    private fun isPlaceholderName(name: String?): Boolean {
        if (name.isNullOrBlank()) return true
        val clean = name.trim().lowercase(Locale.getDefault()).trim('?', '.', '!', '"', '\'')
        return clean in listOf(
            "item", "new item", "unknown item", "essential item", "something",
            "kuch", "null", "undefined", "things", "all items", "them", "these", "those"
        )
    }

    /**
     * Executes recognized intent using verified local application repositories.
     * Guarantees that the LLM is never the source of truth for actual data.
     */
    private suspend fun executeVerifiedApplicationAction(
        intent: AssistantIntent,
        targetPlaceName: String?,
        targetItemName: String?,
        extractedItems: List<String>,
        language: AssistantLanguage,
        fallbackMessage: String,
        request: AssistantRequest
    ): AssistantResponse {
        val allItems = dataProvider.getItems()
        val allLocations = dataProvider.getLocations()

        when (intent) {
            AssistantIntent.GET_PLACE_ITEMS -> {
                val effectivePlace = if (!targetPlaceName.isNullOrBlank()) {
                    allLocations.firstOrNull { it.name.equals(targetPlaceName, ignoreCase = true) }
                } else {
                    request.context.relevantPlace ?: allLocations.firstOrNull()
                }

                if (effectivePlace == null) {
                    val missingName = targetPlaceName ?: "this place"
                    return AssistantResponse(
                        text = "I don't have a $missingName location saved yet. Would you like me to add it?",
                        language = language,
                        intent = AssistantIntent.GET_PLACE_ITEMS,
                        targetPlace = targetPlaceName,
                        isAiGenerated = true
                    )
                }

                val placeItems = allItems.filter { item ->
                    item.isActive && (
                        (effectivePlace.id.isNotBlank() && item.locationId == effectivePlace.id) ||
                        item.locationName.equals(effectivePlace.name, ignoreCase = true)
                    )
                }

                val formattedText = AssistantLanguageFormatter.formatPlaceItems(
                    placeName = effectivePlace.name,
                    items = placeItems,
                    language = language
                )

                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_PLACE_ITEMS,
                    targetPlace = effectivePlace.name,
                    isAiGenerated = true
                )
            }

            AssistantIntent.GET_ITEMS -> {
                val activeItems = allItems.filter { it.isActive }
                val formattedText = AssistantLanguageFormatter.formatAllItems(
                    items = activeItems,
                    language = language
                )
                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_ITEMS,
                    isAiGenerated = true
                )
            }

            AssistantIntent.GET_REMINDER_HISTORY -> {
                val stats = dataProvider.getHistoryStats()
                val history = dataProvider.getHistoryEntries()
                val formattedText = AssistantLanguageFormatter.formatReminderHistory(
                    total = stats.totalReminders,
                    acknowledged = stats.acknowledged,
                    forgotten = stats.forgotten,
                    streak = stats.streak,
                    recentEntries = history.take(3),
                    language = language
                )
                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_REMINDER_HISTORY,
                    isAiGenerated = true
                )
            }

            AssistantIntent.GET_PLACES, AssistantIntent.GET_PLACE_DETAILS -> {
                val formattedText = AssistantLanguageFormatter.formatPlacesList(
                    locations = allLocations,
                    language = language
                )
                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_PLACES,
                    isAiGenerated = true
                )
            }

            AssistantIntent.ADD_ITEM -> {
                val validItemNames = extractedItems.filter { !isPlaceholderName(it) }
                if (validItemNames.isEmpty()) {
                    return AssistantResponse(
                        text = "What should I call the item?",
                        language = language,
                        intent = AssistantIntent.ADD_ITEM,
                        isAiGenerated = true
                    )
                }

                // Place / Location resolution
                var matchingPlace: Location? = null
                if (!targetPlaceName.isNullOrBlank()) {
                    val matchingPlaces = AssistantTools.findMatchingLocations(targetPlaceName, allLocations)
                    if (matchingPlaces.size == 1) {
                        matchingPlace = matchingPlaces.first()
                    } else if (matchingPlaces.size > 1) {
                        return AssistantResponse(
                            text = "I found multiple places matching '$targetPlaceName'. Which one did you mean?",
                            language = language,
                            intent = AssistantIntent.ADD_ITEM,
                            isAiGenerated = true
                        )
                    } else {
                        return AssistantResponse(
                            text = "I don't have a $targetPlaceName location saved yet. Would you like me to add it?",
                            language = language,
                            intent = AssistantIntent.ADD_ITEM,
                            isAiGenerated = true
                        )
                    }
                } else if (request.context.relevantPlace != null) {
                    matchingPlace = request.context.relevantPlace
                }

                val createdItems = validItemNames.map { rawName ->
                    val (canonical, defaultIcon) = AssistantTools.normalizeCanonicalItem(rawName)
                    val finalName = if (canonical.isNotBlank()) canonical else rawName
                    ReminderItem(
                        id = UUID.randomUUID().toString(),
                        name = finalName,
                        icon = defaultIcon,
                        locationId = matchingPlace?.id,
                        locationName = matchingPlace?.name,
                        condition = ReminderCondition.LEAVING_LOCATION,
                        importance = ImportanceLevel.MEDIUM,
                        isActive = true,
                        createdAt = System.currentTimeMillis()
                    )
                }

                if (createdItems.size > 1) {
                    val pendingAction = PendingAction.AddMultipleItems(createdItems)
                    val replyText = AssistantLanguageFormatter.formatAddMultipleItemsConfirmation(
                        itemNames = createdItems.map { it.name },
                        placeName = matchingPlace?.name,
                        language = language
                    )
                    return AssistantResponse(
                        text = replyText,
                        language = language,
                        intent = AssistantIntent.ADD_ITEM,
                        targetItem = createdItems.joinToString(", ") { it.name },
                        targetPlace = matchingPlace?.name,
                        pendingAction = pendingAction,
                        isAiGenerated = true
                    )
                } else {
                    val singleItem = createdItems.first()
                    val pendingAction = PendingAction.AddItem(singleItem)
                    val replyText = AssistantLanguageFormatter.formatAddItemConfirmation(
                        itemName = singleItem.name,
                        placeName = matchingPlace?.name,
                        language = language
                    )
                    return AssistantResponse(
                        text = replyText,
                        language = language,
                        intent = AssistantIntent.ADD_ITEM,
                        targetItem = singleItem.name,
                        targetPlace = matchingPlace?.name,
                        pendingAction = pendingAction,
                        isAiGenerated = true
                    )
                }
            }

            AssistantIntent.CREATE_REMINDER -> {
                val validItemNames = extractedItems.filter { !isPlaceholderName(it) }
                val cleanItemName = validItemNames.firstOrNull() ?: targetItemName?.takeIf { !isPlaceholderName(it) }
                if (cleanItemName.isNullOrBlank()) {
                    return AssistantResponse(
                        text = "What should I call the item?",
                        language = language,
                        intent = AssistantIntent.CREATE_REMINDER,
                        isAiGenerated = true
                    )
                }

                var matchingPlace: Location? = null
                if (!targetPlaceName.isNullOrBlank()) {
                    val matchingPlaces = AssistantTools.findMatchingLocations(targetPlaceName, allLocations)
                    if (matchingPlaces.size == 1) {
                        matchingPlace = matchingPlaces.first()
                    } else if (matchingPlaces.size > 1) {
                        return AssistantResponse(
                            text = "I found multiple places matching '$targetPlaceName'. Which one did you mean?",
                            language = language,
                            intent = AssistantIntent.CREATE_REMINDER,
                            isAiGenerated = true
                        )
                    } else {
                        return AssistantResponse(
                            text = "I don't have a $targetPlaceName location saved yet. Would you like me to add it?",
                            language = language,
                            intent = AssistantIntent.CREATE_REMINDER,
                            isAiGenerated = true
                        )
                    }
                } else {
                    matchingPlace = request.context.relevantPlace
                }

                val (canonical, defaultIcon) = AssistantTools.normalizeCanonicalItem(cleanItemName)
                val finalName = if (canonical.isNotBlank()) canonical else cleanItemName

                val newItem = ReminderItem(
                    id = UUID.randomUUID().toString(),
                    name = finalName,
                    icon = defaultIcon,
                    locationId = matchingPlace?.id,
                    locationName = matchingPlace?.name,
                    condition = ReminderCondition.LEAVING_LOCATION,
                    importance = ImportanceLevel.HIGH,
                    isActive = true,
                    createdAt = System.currentTimeMillis()
                )

                val pendingAction = PendingAction.AddItem(newItem)
                val replyText = AssistantLanguageFormatter.formatCreateReminderConfirmation(
                    itemName = finalName,
                    placeName = matchingPlace?.name,
                    language = language
                )

                return AssistantResponse(
                    text = replyText,
                    language = language,
                    intent = AssistantIntent.CREATE_REMINDER,
                    targetItem = finalName,
                    targetPlace = matchingPlace?.name,
                    pendingAction = pendingAction,
                    isAiGenerated = true
                )
            }

            AssistantIntent.REMOVE_ITEM -> {
                val cleanItem = targetItemName?.trim()?.lowercase(Locale.getDefault())

                // Case 1: Remove all in a location (e.g. "remove all items in college")
                if (!targetPlaceName.isNullOrBlank() && (cleanItem == null || cleanItem in listOf("all", "everything", "all items", "items", "saare items", "sab"))) {
                    val matchedLoc = allLocations.firstOrNull { it.name.equals(targetPlaceName, ignoreCase = true) }
                        ?: AssistantTools.findMatchingLocations(targetPlaceName, allLocations).firstOrNull()

                    if (matchedLoc == null) {
                        return AssistantResponse(
                            text = "I couldn't find a saved place called '$targetPlaceName'.",
                            language = language,
                            intent = AssistantIntent.REMOVE_ITEM,
                            isAiGenerated = true
                        )
                    }

                    val placeItems = allItems.filter { item ->
                        item.isActive && ((matchedLoc.id.isNotBlank() && item.locationId == matchedLoc.id) || item.locationName.equals(matchedLoc.name, ignoreCase = true))
                    }

                    if (placeItems.isEmpty()) {
                        return AssistantResponse(
                            text = "${matchedLoc.name} has no items configured.",
                            language = language,
                            intent = AssistantIntent.REMOVE_ITEM,
                            isAiGenerated = true
                        )
                    }

                    val pendingAction = PendingAction.DeleteMultipleItems(placeItems)
                    val replyText = "${matchedLoc.name} has ${placeItems.size} items:\n" +
                            placeItems.joinToString("\n") { "• ${it.name}" } +
                            "\n\nRemove all ${placeItems.size}?"

                    return AssistantResponse(
                        text = replyText,
                        language = language,
                        intent = AssistantIntent.REMOVE_ITEM,
                        targetPlace = matchedLoc.name,
                        pendingAction = pendingAction,
                        isAiGenerated = true
                    )
                }

                // Case 2: "Remove them" resolving against contextual items
                if (cleanItem == "them" || cleanItem == "unhe" || cleanItem == "unhe hata do" || cleanItem == "these" || cleanItem == "those") {
                    val contextItems = request.context.relevantItems
                    if (contextItems.isNotEmpty()) {
                        val pendingAction = if (contextItems.size > 1) {
                            PendingAction.DeleteMultipleItems(contextItems)
                        } else {
                            PendingAction.DeleteItem(contextItems.first())
                        }
                        val itemsList = contextItems.joinToString(" and ") { it.name }
                        val replyText = "I found ${contextItems.size} items from your last action: $itemsList. Remove all ${contextItems.size}?"
                        return AssistantResponse(
                            text = replyText,
                            language = language,
                            intent = AssistantIntent.REMOVE_ITEM,
                            pendingAction = pendingAction,
                            isAiGenerated = true
                        )
                    } else {
                        return AssistantResponse(
                            text = "Please specify which item you want to remove.",
                            language = language,
                            intent = AssistantIntent.REMOVE_ITEM,
                            isAiGenerated = true
                        )
                    }
                }

                // Case 3: Specific item or multiple items
                val itemsToRemove = if (extractedItems.isNotEmpty()) {
                    extractedItems.mapNotNull { name ->
                        allItems.firstOrNull { it.name.equals(name, ignoreCase = true) }
                            ?: AssistantTools.findMatchingItems(name, allItems).firstOrNull()
                    }
                } else if (!targetItemName.isNullOrBlank()) {
                    val matched = allItems.firstOrNull { it.name.equals(targetItemName, ignoreCase = true) }
                        ?: AssistantTools.findMatchingItems(targetItemName, allItems).firstOrNull()
                    if (matched != null) listOf(matched) else emptyList()
                } else emptyList()

                if (itemsToRemove.size > 1) {
                    val pendingAction = PendingAction.DeleteMultipleItems(itemsToRemove)
                    val replyText = "Are you sure you want to delete ${itemsToRemove.size} items (${itemsToRemove.joinToString(", ") { it.name }}) from your checklist?"
                    return AssistantResponse(
                        text = replyText,
                        language = language,
                        intent = AssistantIntent.REMOVE_ITEM,
                        pendingAction = pendingAction,
                        isAiGenerated = true
                    )
                } else if (itemsToRemove.size == 1) {
                    val single = itemsToRemove.first()
                    val pendingAction = PendingAction.DeleteItem(single)
                    val replyText = "Are you sure you want to delete '${single.name}' from your checklist?"
                    return AssistantResponse(
                        text = replyText,
                        language = language,
                        intent = AssistantIntent.REMOVE_ITEM,
                        targetItem = single.name,
                        pendingAction = pendingAction,
                        isAiGenerated = true
                    )
                } else {
                    val notFoundText = if (!targetItemName.isNullOrBlank()) {
                        "Item '$targetItemName' was not found in your checklist."
                    } else "Please specify which item you want to remove."
                    return AssistantResponse(
                        text = notFoundText,
                        language = language,
                        intent = AssistantIntent.REMOVE_ITEM,
                        isAiGenerated = true
                    )
                }
            }

            AssistantIntent.GET_SAFETY_STATUS -> {
                val lowerQuery = request.userMessage.lowercase(Locale.getDefault())
                if (lowerQuery.contains("score mean") || lowerQuery.contains("explain safety score") ||
                    lowerQuery.contains("what does my safety score mean") || lowerQuery.contains("score ka kya matlab") ||
                    lowerQuery.contains("safety score da ki matlab")
                ) {
                    val explanation = AssistantLanguageFormatter.formatSafetyScoreExplanation(language)
                    return AssistantResponse(
                        text = explanation,
                        language = language,
                        intent = AssistantIntent.GET_SAFETY_STATUS,
                        isAiGenerated = true
                    )
                }

                val zones = dataProvider.getSafetyZones()
                val activeZone = zones.firstOrNull { it.isActive }
                val safetyResult = com.rajsv.exitsense.service.safety.SafetyScoreCalculator.calculate(activeZone)
                val formattedText = AssistantLanguageFormatter.formatSafetyStatus(
                    result = safetyResult,
                    language = language
                )
                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_SAFETY_STATUS,
                    isAiGenerated = true
                )
            }

            AssistantIntent.GET_SAFETY_ZONES -> {
                val zones = dataProvider.getSafetyZones()
                val formattedText = AssistantLanguageFormatter.formatSafetyZonesList(
                    zones = zones,
                    language = language
                )
                return AssistantResponse(
                    text = formattedText,
                    language = language,
                    intent = AssistantIntent.GET_SAFETY_ZONES,
                    isAiGenerated = true
                )
            }

            AssistantIntent.GENERAL_ASSISTANT_QUERY, AssistantIntent.UNKNOWN -> {
                val text = if (fallbackMessage.isNotBlank()) fallbackMessage else {
                    when (language) {
                        AssistantLanguage.HINDI -> "मैं ExitSense असिस्टेंट हूँ। आप मुझसे अपनी चेकलिस्ट, स्थानों या प्रस्थान रिमाइंडर्स के बारे में पूछ सकते हैं।"
                        AssistantLanguage.PUNJABI -> "ਮੈਂ ExitSense ਸਹਾਇਕ ਹਾਂ। ਤੁਸੀਂ ਮੈਨੂੰ ਆਪਣੀ ਚੈਕਲਿਸਟ, ਸਥਾਨਾਂ ਜਾਂ ਰੀਮਾਈਂਡਰਾਂ ਬਾਰੇ ਪੁੱਛ ਸਕਦੇ ਹੋ।"
                        AssistantLanguage.HINGLISH -> "Main ExitSense Assistant hoon. Aap mujhse apni checklist, places ya departure reminders ke baare me pooch sakte hain."
                        AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "I am ExitSense Assistant. You can ask me about your essentials, places, or departure reminders."
                    }
                }
                return AssistantResponse(
                    text = text,
                    language = language,
                    intent = intent,
                    isAiGenerated = true
                )
            }
        }
    }

    private fun JsonObject.getNullableString(key: String): String? {
        val element = get(key) ?: return null
        if (element.isJsonNull) return null
        return try {
            element.asString?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        } catch (e: Exception) {
            null
        }
    }
}
