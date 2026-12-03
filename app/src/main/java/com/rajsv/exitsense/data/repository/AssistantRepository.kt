package com.rajsv.exitsense.data.repository

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rajsv.exitsense.BuildConfig
import com.rajsv.exitsense.data.assistant.AssistantActionType
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.AssistantTools
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.assistant.ToolExecutionResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class AssistantResponse(
    val answer: String,
    val actionType: AssistantActionType,
    val isAiGenerated: Boolean,
    val pendingAction: PendingAction? = null,
    val newSessionState: SessionState = SessionState.Idle,
    val autoExecute: Boolean = false,
    val errorMessage: String? = null
)

object AssistantRepository {

    private const val TAG = "AssistantRepository"
    private const val OPENAI_API_URL = "https://api.openai.com/v1/chat/completions"
    private const val MODEL_NAME = "gpt-4o-mini"
    private const val REQUEST_TIMEOUT_SECONDS = 7L

    var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    var customAiProvider: com.rajsv.exitsense.data.assistant.ai.AssistantAIProvider? = null

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val gson = Gson()

    fun isFastPathQuery(query: String): Boolean {
        val clean = query.trim().lowercase(java.util.Locale.getDefault()).trim('?', '.', '!')
        val fastQueries = setOf(
            "show my items", "show items", "list items", "my items", "what items do i have",
            "show all items", "get items", "all items", "items",
            "show my places", "show places", "list places", "saved places", "show locations", "list locations", "places", "locations",
            "clear history", "clear my history", "reset history",
            "check before leaving", "departure check", "check items",
            "what's my safety status", "what is my safety status", "safety status", "what is my safety score",
            "my safety score", "safety score", "is this area safe", "tell me about my current safety information",
            "show me safety information", "show safety zones", "list safety zones", "safety zones",
            "what safety zones are configured", "which safety zones do i have", "what does my safety score mean",
            "what does the safety score mean", "what does my score mean", "explain safety score",
            "meri safety kaisi hai", "mera safety score kya hai", "safety status batao",
            "meri safety kiven hai", "safety score ki hai", "safety score dasso"
        )
        return fastQueries.contains(clean)
    }

    /**
     * Executes query via pluggable AssistantAIProvider or deterministic fallback engine.
     */
    suspend fun processQueryWithProvider(
        dataProvider: AssistantDataProvider,
        userQuery: String,
        currentState: SessionState = SessionState.Idle,
        provider: com.rajsv.exitsense.data.assistant.ai.AssistantAIProvider? = customAiProvider,
        dispatcher: CoroutineDispatcher = ioDispatcher
    ): AssistantResponse = withContext(dispatcher) {
        // Fast-path obvious deterministic queries or multi-turn slot filling / confirmation
        if (currentState !is SessionState.Idle || isFastPathQuery(userQuery)) {
            return@withContext processQueryDeterministic(dataProvider, userQuery, currentState, dispatcher)
        }

        val effectiveProvider = provider ?: com.rajsv.exitsense.data.assistant.ai.FreeLLMAPIProvider(dataProvider)
        if (effectiveProvider.isAvailable()) {
            try {
                val request = com.rajsv.exitsense.data.assistant.ai.AssistantContextBuilder.buildRequest(
                    userMessage = userQuery,
                    dataProvider = dataProvider,
                    sessionState = currentState
                )
                val aiResponse = effectiveProvider.generateResponse(request)
                return@withContext aiResponse.toLegacyResponse(currentState)
            } catch (e: Exception) {
                Log.w(TAG, "AI Provider failed: ${e.javaClass.simpleName}")
                val failureMessage = "Configured AI provider failed: ${e.message ?: "Request could not be completed"}"
                return@withContext AssistantResponse(
                    answer = failureMessage,
                    actionType = AssistantActionType.GENERAL_QUERY,
                    isAiGenerated = false,
                    newSessionState = currentState,
                    errorMessage = failureMessage
                )
            }
        }
        return@withContext processQueryDeterministic(dataProvider, userQuery, currentState, dispatcher)
    }

    /**
     * Processes a user natural-language query through the multi-turn conversational session engine
     * querying existing repositories via [dataProvider] and formulating strictly grounded responses.
     */
    suspend fun processQuery(
        dataProvider: AssistantDataProvider,
        userQuery: String,
        currentState: SessionState = SessionState.Idle,
        dispatcher: CoroutineDispatcher = ioDispatcher
    ): AssistantResponse = processQueryWithProvider(dataProvider, userQuery, currentState, customAiProvider, dispatcher)

    /**
     * Deterministic local fallback execution engine using rule-based parsing.
     */
    suspend fun processQueryDeterministic(
        dataProvider: AssistantDataProvider,
        userQuery: String,
        currentState: SessionState = SessionState.Idle,
        dispatcher: CoroutineDispatcher = ioDispatcher
    ): AssistantResponse = withContext(dispatcher) {
        try {
            // 1. Process turn through multi-turn state machine & tools
            val turnResult = AssistantTools.processSessionTurn(
                query = userQuery,
                currentState = currentState,
                dataProvider = dataProvider
            )

            // 2. If turn resulted in write action proposal, slot prompt, cancellation, or error
            if (turnResult.pendingAction != null ||
                turnResult.sessionState !is SessionState.Idle ||
                turnResult.autoExecute ||
                turnResult.isCancelled ||
                turnResult.actionType == AssistantActionType.SLOT_PROMPT ||
                turnResult.actionType == AssistantActionType.ENTITY_NOT_FOUND ||
                turnResult.actionType == AssistantActionType.AMBIGUOUS_ENTITY ||
                turnResult.actionType == AssistantActionType.INVALID_PAYLOAD
            ) {
                return@withContext AssistantResponse(
                    answer = turnResult.responseText,
                    actionType = turnResult.actionType,
                    isAiGenerated = false,
                    pendingAction = turnResult.pendingAction,
                    newSessionState = turnResult.sessionState,
                    autoExecute = turnResult.autoExecute
                )
            }

            // 3. For general read queries, attempt OpenAI natural phrasing if API key is provided
            val apiKey = BuildConfig.OPENAI_API_KEY
            if (apiKey.isNotBlank()) {
                val intent = AssistantTools.classifyIntent(
                    query = userQuery,
                    knownLocations = dataProvider.getLocations(),
                    knownItems = dataProvider.getItems()
                )
                val toolResult = AssistantTools.executeAction(intent, dataProvider)
                val openAiResponse = callOpenAIForResponse(userQuery, toolResult, apiKey)
                if (!openAiResponse.isNullOrBlank()) {
                    return@withContext AssistantResponse(
                        answer = openAiResponse.trim(),
                        actionType = turnResult.actionType,
                        isAiGenerated = true,
                        newSessionState = SessionState.Idle
                    )
                }
            }

            // 4. Return deterministic factual response
            return@withContext AssistantResponse(
                answer = turnResult.responseText,
                actionType = turnResult.actionType,
                isAiGenerated = false,
                pendingAction = turnResult.pendingAction,
                newSessionState = turnResult.sessionState,
                autoExecute = turnResult.autoExecute
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error processing query: ${e.message}", e)
            return@withContext AssistantResponse(
                answer = "I ran into a temporary issue retrieving that information. Please try again.",
                actionType = AssistantActionType.GENERAL_QUERY,
                isAiGenerated = false,
                newSessionState = SessionState.Idle
            )
        }
    }

    private fun callOpenAIForResponse(
        userQuery: String,
        toolResult: ToolExecutionResult,
        apiKey: String
    ): String? {
        return try {
            val systemPrompt = """
                You are ExitSense Assistant, an intelligent departure and item-tracking assistant.
                Answer the user's inquiry strictly and exclusively using the provided ExitSense factual data.

                CRITICAL ANTI-HALLUCINATION RULES:
                1. You must ONLY state facts from the provided data.
                2. NEVER invent, hallucinate, or assume items, places, IDs, history, or dates.
                3. If the user asks about an item or location not present in the data, state clearly that it is not found.
                4. Keep responses concise, direct, helpful, and natural.
            """.trimIndent()

            val contextJson = buildDataPayload(toolResult)

            val requestJson = JsonObject().apply {
                addProperty("model", MODEL_NAME)
                addProperty("temperature", 0.3)
                addProperty("max_tokens", 350)

                val messages = JsonArray()

                // System Message
                messages.add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", systemPrompt)
                })

                // Factual Context Message
                messages.add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", "Current ExitSense Data Context:\n$contextJson")
                })

                // User Message
                messages.add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", userQuery)
                })

                add("messages", messages)
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = requestJson.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url(OPENAI_API_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(requestBody)
                .build()

            val response = okHttpClient.newCall(request).execute()
            val bodyString = response.body?.string()

            if (!response.isSuccessful || bodyString.isNullOrBlank()) {
                Log.w(TAG, "OpenAI API call returned code: ${response.code}")
                return null
            }

            val parsedRoot = JsonParser.parseString(bodyString).asJsonObject
            val choices = parsedRoot.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices.get(0).asJsonObject
                val messageObj = firstChoice.getAsJsonObject("message")
                return messageObj?.get("content")?.asString
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "OpenAI generation failed; falling back to local deterministic response: ${e.message}")
            null
        }
    }

    private fun buildDataPayload(result: ToolExecutionResult): JsonObject {
        val root = JsonObject()
        root.addProperty("actionType", result.actionType.name)
        result.targetEntity?.let { root.addProperty("targetEntity", it) }
        root.addProperty("isLocationFound", result.isLocationFound)
        root.addProperty("isItemFound", result.isItemFound)

        val itemsArr = JsonArray()
        result.items.forEach { item ->
            itemsArr.add(JsonObject().apply {
                addProperty("name", item.name)
                addProperty("locationName", item.locationName ?: "None")
                addProperty("importance", item.importance.name)
                addProperty("isActive", item.isActive)
                addProperty("isPinned", item.isPinned)
            })
        }
        root.add("items", itemsArr)

        val locsArr = JsonArray()
        result.locations.forEach { loc ->
            locsArr.add(JsonObject().apply {
                addProperty("name", loc.name)
                addProperty("address", loc.address)
                addProperty("radiusInMeters", loc.radiusInMeters)
            })
        }
        root.add("locations", locsArr)

        val histArr = JsonArray()
        result.history.forEach { entry ->
            histArr.add(JsonObject().apply {
                addProperty("itemName", entry.itemName)
                addProperty("locationName", entry.locationName ?: "")
                addProperty("status", entry.status.name)
                addProperty("date", entry.date)
                addProperty("time", entry.time)
            })
        }
        root.add("history", histArr)

        result.stats?.let { stats ->
            root.add("stats", JsonObject().apply {
                addProperty("totalReminders", stats.totalReminders)
                addProperty("acknowledged", stats.acknowledged)
                addProperty("forgotten", stats.forgotten)
                addProperty("streak", stats.streak)
                addProperty("successRate", stats.successRate)
            })
        }

        return root
    }
}
