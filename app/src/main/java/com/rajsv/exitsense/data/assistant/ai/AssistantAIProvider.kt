package com.rajsv.exitsense.data.assistant.ai

/**
 * Provider-agnostic abstraction for AI-powered assistant processing.
 *
 * This abstraction allows pluggable AI engines:
 * - LocalFallbackAIProvider (Zero-latency on-device deterministic rule engine)
 * - FreeLLMAPIProvider (Future capstone integration)
 * - OpenAIProvider (Cloud LLM)
 * - GeminiProvider (Google Gemini API / Gemini Nano)
 *
 * The application database and repositories remain the sole source of truth for
 * application data and action execution.
 */
interface AssistantAIProvider {

    /**
     * Unique identifier for this provider implementation.
     */
    val providerId: String

    /**
     * Determines whether this provider is currently available (e.g. online, configured).
     */
    fun isAvailable(): Boolean = true

    /**
     * Processes an [AssistantRequest] and returns a structured [AssistantResponse].
     * If the AI engine is unavailable or fails, it gracefully falls back.
     */
    suspend fun generateResponse(request: AssistantRequest): AssistantResponse
}

/**
 * Default offline local fallback provider.
 * Guarantees that the assistant remains 100% operational when no external AI API is configured.
 */
class LocalFallbackAIProvider(
    private val fallbackHandler: suspend (AssistantRequest) -> AssistantResponse
) : AssistantAIProvider {

    override val providerId: String = "LocalFallback"

    override fun isAvailable(): Boolean = true

    override suspend fun generateResponse(request: AssistantRequest): AssistantResponse {
        return fallbackHandler(request)
    }
}
