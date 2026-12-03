package com.rajsv.exitsense.data.repository

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rajsv.exitsense.BuildConfig
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.service.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class AIPriority {
    LOW,
    MEDIUM,
    HIGH
}

data class AIReminderResult(
    val priority: AIPriority,
    val selectedItemIds: List<String>,
    val selectedItems: List<ReminderItem>,
    val reason: String,
    val message: String,
    val isAiGenerated: Boolean
)

object AIRepository {

    private const val TAG = "AIRepository"
    private const val OPENAI_API_URL = "https://api.openai.com/v1/chat/completions"
    const val MODEL_NAME = "gpt-4o-mini"
    private const val REQUEST_TIMEOUT_SECONDS = 8L
    private const val DEBOUNCE_WINDOW_MS = 5000L

    private val lastTriggerTimestamp = AtomicLong(0L)
    private var lastLocationId: String? = null

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val gson = Gson()

    /**
     * Builds structured JSON context strictly using real application state.
     */
    fun buildContextJson(
        location: Location,
        items: List<ReminderItem>,
        history: List<HistoryEntry>,
        currentDateTime: Date = Date()
    ): JsonObject {
        val root = JsonObject()

        // 1. Location
        val locationObj = JsonObject().apply {
            addProperty("id", location.id)
            addProperty("name", location.name)
            addProperty("address", location.address)
        }
        root.add("location", locationObj)

        // 2. Items
        val itemsArray = JsonArray()
        items.forEach { item ->
            val itemObj = JsonObject().apply {
                addProperty("id", item.id)
                addProperty("name", item.name)
                addProperty("importance", item.importance.name)
                addProperty("condition", item.condition.name)
                addProperty("timesReminded", item.timesReminded)
                addProperty("timesForgotten", item.timesForgotten)
            }
            itemsArray.add(itemObj)
        }
        root.add("items", itemsArray)

        // 3. Relevant History (filter to entries matching location or items, max 10 entries)
        val relevantHistory = history
            .filter { entry ->
                entry.locationName.equals(location.name, ignoreCase = true) ||
                items.any { it.id == entry.itemId }
            }
            .take(10)

        val historyArray = JsonArray()
        relevantHistory.forEach { entry ->
            val historyObj = JsonObject().apply {
                addProperty("itemId", entry.itemId)
                addProperty("itemName", entry.itemName)
                addProperty("locationName", entry.locationName ?: "")
                addProperty("status", entry.status.name)
                addProperty("timestamp", entry.timestamp)
                addProperty("date", entry.date)
                addProperty("time", entry.time)
            }
            historyArray.add(historyObj)
        }
        root.add("history", historyArray)

        // 4. Current Context
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val dayFormat = SimpleDateFormat("EEEE", Locale.getDefault())
        val contextObj = JsonObject().apply {
            addProperty("localDateTime", sdf.format(currentDateTime))
            addProperty("dayOfWeek", dayFormat.format(currentDateTime).uppercase(Locale.getDefault()))
        }
        root.add("currentContext", contextObj)

        return root
    }

    /**
     * Builds system prompt and OpenAI request JSON body.
     */
    fun buildOpenAIRequestBody(contextJson: JsonObject, model: String = MODEL_NAME): String {
        val systemPrompt = """
            You are the AI reasoning engine for ExitSense, an intelligent exit-based reminder Android application.
            Your task is to analyze an exact geofence exit event, the real items associated with the exited location, and relevant reminder history.
            Select the most critical/relevant item(s) to prioritize and generate a short, natural, spoken reminder phrase appropriate for Text-to-Speech.

            CRITICAL CONSTRAINTS:
            1. You MUST select 'selectedItemIds' strictly as a non-empty subset of the provided item IDs. NEVER invent or hallucinate item IDs.
            2. The 'priority' must be one of: LOW, MEDIUM, HIGH.
            3. The 'reason' must be a concise, evidence-based explanation referencing only the provided context.
            4. The 'message' must be a single concise, natural sentence (under 160 characters, no emojis) suitable for notification body and voice TTS, using only the provided location and item names.
            5. Never mention items or locations not provided in the input.

            Output ONLY valid JSON matching this schema:
            {
              "priority": "LOW" | "MEDIUM" | "HIGH",
              "selectedItemIds": ["string"],
              "reason": "string",
              "message": "string"
            }
        """.trimIndent()

        val requestObj = JsonObject().apply {
            addProperty("model", model)
            addProperty("temperature", 0.2)

            val responseFormat = JsonObject().apply {
                addProperty("type", "json_object")
            }
            add("response_format", responseFormat)

            val messagesArray = JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", systemPrompt)
                })
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", contextJson.toString())
                })
            }
            add("messages", messagesArray)
        }

        return gson.toJson(requestObj)
    }

    /**
     * Strictly validates the raw AI JSON response against all hackathon and safety rules.
     * Returns validated AIReminderResult on success, or null if any validation check fails.
     */
    fun validateAndParseResponse(
        rawJsonResponse: String,
        inputItems: List<ReminderItem>,
        locationName: String
    ): AIReminderResult? {
        if (rawJsonResponse.isBlank()) {
            Log.w(TAG, "Validation failed: raw JSON response is blank")
            return null
        }

        try {
            val jsonElement = JsonParser.parseString(rawJsonResponse)
            if (!jsonElement.isJsonObject) {
                Log.w(TAG, "Validation failed: root JSON is not an object")
                return null
            }

            val jsonObj = jsonElement.asJsonObject

            // 1. Validate priority
            val priorityStr = jsonObj.get("priority")?.asString?.trim()?.uppercase(Locale.getDefault()) ?: ""
            val priority = try {
                AIPriority.valueOf(priorityStr)
            } catch (e: Exception) {
                Log.w(TAG, "Validation failed: invalid priority '$priorityStr'")
                return null
            }

            // 2. Validate selectedItemIds
            val selectedIdsArray = jsonObj.getAsJsonArray("selectedItemIds")
            if (selectedIdsArray == null || (inputItems.isNotEmpty() && selectedIdsArray.size() == 0)) {
                Log.w(TAG, "Validation failed: selectedItemIds is empty when input items exist")
                return null
            }

            val validItemMap = inputItems.associateBy { it.id }
            val selectedIds = mutableListOf<String>()

            for (i in 0 until selectedIdsArray.size()) {
                val id = selectedIdsArray.get(i).asString
                if (!validItemMap.containsKey(id)) {
                    Log.w(TAG, "Validation failed: selected item ID '$id' was not in supplied items (hallucination rejected)")
                    return null
                }
                if (!selectedIds.contains(id)) {
                    selectedIds.add(id)
                }
            }

            val selectedItems = selectedIds.mapNotNull { validItemMap[it] }

            // 3. Validate reason
            val reason = jsonObj.get("reason")?.asString?.trim() ?: ""
            if (reason.isBlank()) {
                Log.w(TAG, "Validation failed: reason is blank")
                return null
            }

            // 4. Validate message
            val message = jsonObj.get("message")?.asString?.trim() ?: ""
            if (message.isBlank()) {
                Log.w(TAG, "Validation failed: message is blank")
                return null
            }

            // Message voice length check (<= 250 characters)
            if (message.length > 250) {
                Log.w(TAG, "Validation failed: message exceeds safe TTS length (${message.length} chars)")
                return null
            }

            return AIReminderResult(
                priority = priority,
                selectedItemIds = selectedIds,
                selectedItems = selectedItems,
                reason = reason,
                message = message,
                isAiGenerated = true
            )
        } catch (e: Exception) {
            Log.w(TAG, "Validation failed: exception while parsing AI response: ${e.message}")
            return null
        }
    }

    /**
     * Generates a deterministic fallback reminder using real application state.
     */
    fun buildFallbackReminder(
        location: Location,
        items: List<ReminderItem>
    ): AIReminderResult {
        val fallbackMessage = NotificationHelper.buildReminderMessage(
            locationName = location.name,
            items = items.map { it.name }
        )

        val fallbackPriority = when {
            items.any { it.importance == ImportanceLevel.CRITICAL } -> AIPriority.HIGH
            items.any { it.importance == ImportanceLevel.HIGH } -> AIPriority.MEDIUM
            else -> AIPriority.LOW
        }

        return AIReminderResult(
            priority = fallbackPriority,
            selectedItemIds = items.map { it.id },
            selectedItems = items,
            reason = "Deterministic reminder based on configured location essentials.",
            message = fallbackMessage,
            isAiGenerated = false
        )
    }

    /**
     * Executes the OpenAI API call and returns a validated result or fallback.
     */
    suspend fun getPrioritizedReminder(
        location: Location,
        items: List<ReminderItem>,
        history: List<HistoryEntry>,
        client: OkHttpClient = okHttpClient,
        apiKey: String = BuildConfig.OPENAI_API_KEY
    ): AIReminderResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext buildFallbackReminder(location, emptyList())
        }

        if (apiKey.isBlank() || apiKey.startsWith("PLACEHOLDER") || apiKey == "null") {
            Log.w(TAG, "OpenAI API key is missing or unconfigured; using deterministic fallback")
            return@withContext buildFallbackReminder(location, items)
        }

        try {
            val contextJson = buildContextJson(location, items, history)
            val requestBodyString = buildOpenAIRequestBody(contextJson)

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = requestBodyString.toRequestBody(mediaType)

            val request = Request.Builder()
                .url(OPENAI_API_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBody)
                .build()

            val startTime = System.currentTimeMillis()
            val response = client.newCall(request).execute()
            val latencyMs = System.currentTimeMillis() - startTime

            if (!response.isSuccessful) {
                val errorCode = response.code
                Log.w(TAG, "OpenAI API request failed with HTTP status $errorCode in ${latencyMs}ms")
                response.close()
                return@withContext buildFallbackReminder(location, items)
            }

            val responseBody = response.body?.string() ?: ""
            response.close()

            if (responseBody.isBlank()) {
                Log.w(TAG, "OpenAI API returned empty response body")
                return@withContext buildFallbackReminder(location, items)
            }

            // Extract content from OpenAI JSON choices
            val rootElement = JsonParser.parseString(responseBody).asJsonObject
            val choices = rootElement.getAsJsonArray("choices")
            if (choices == null || choices.size() == 0) {
                Log.w(TAG, "OpenAI response missing 'choices'")
                return@withContext buildFallbackReminder(location, items)
            }

            val messageObj = choices.get(0).asJsonObject.getAsJsonObject("message")
            val contentString = messageObj?.get("content")?.asString ?: ""

            Log.d(TAG, "OpenAI reasoning completed in ${latencyMs}ms")

            val validatedResult = validateAndParseResponse(contentString, items, location.name)
            if (validatedResult != null) {
                return@withContext validatedResult
            } else {
                Log.w(TAG, "AI response failed validation; falling back to deterministic reminder")
                return@withContext buildFallbackReminder(location, items)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Exception during AI prioritization (${e.javaClass.simpleName}): ${e.message}; using fallback")
            return@withContext buildFallbackReminder(location, items)
        }
    }

    /**
     * Unified entry point for both Real Geofence Exits and Simulate Exit.
     * Prevents duplicate executions, executes AI prioritization, triggers notification + voice,
     * and records history.
     */
    suspend fun processExitReminder(
        context: Context,
        location: Location,
        items: List<ReminderItem>
    ): AIReminderResult {
        // Debounce check to prevent duplicate exit runs within short window
        val now = System.currentTimeMillis()
        val lastTime = lastTriggerTimestamp.get()
        if (lastLocationId == location.id && (now - lastTime) < DEBOUNCE_WINDOW_MS) {
            Log.d(TAG, "Debouncing rapid duplicate exit trigger for location '${location.name}'")
            return buildFallbackReminder(location, items)
        }
        lastTriggerTimestamp.set(now)
        lastLocationId = location.id

        // 1. Fetch real history from existing repository
        val historyEntries = try {
            HistoryRepository.getHistoryEntries(context).first()
        } catch (e: Exception) {
            Log.w(TAG, "Could not load history entries: ${e.message}")
            emptyList()
        }

        // 2. Perform AI reasoning with fallback safety net
        val reminderResult = getPrioritizedReminder(
            location = location,
            items = items,
            history = historyEntries
        )

        // 3. Deliver Notification + Voice
        val itemNames = if (reminderResult.selectedItems.isNotEmpty()) {
            reminderResult.selectedItems.map { it.name }
        } else {
            items.map { it.name }
        }

        val notificationTitle = NotificationHelper.buildReminderTitle(
            locationName = location.name,
            items = itemNames
        )

        NotificationHelper.showReminderNotification(
            context = context,
            notificationId = if (location.name.isNotBlank()) location.name.hashCode() else 1003,
            title = notificationTitle,
            message = reminderResult.message,
            items = itemNames,
            speakVoice = true,
            voiceText = reminderResult.message
        )

        // 4. Record history for the prioritized item(s)
        val itemsToRecord = if (reminderResult.selectedItems.isNotEmpty()) {
            reminderResult.selectedItems
        } else {
            items.take(1)
        }

        itemsToRecord.forEach { item ->
            try {
                HistoryRepository.addHistoryEntry(
                    context = context,
                    itemId = item.id,
                    itemName = item.name,
                    itemIcon = item.icon,
                    locationName = location.name.ifBlank { "ExitSense" },
                    status = HistoryStatus.REMINDED
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error recording history for ${item.name}: ${e.message}")
            }
        }

        return reminderResult
    }
}
