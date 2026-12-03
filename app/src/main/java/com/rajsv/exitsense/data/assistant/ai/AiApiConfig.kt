package com.rajsv.exitsense.data.assistant.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Centralized configuration for AI API gateway integration.
 *
 * Supports flexible configuration for development and production environments:
 * - Android Emulator: http://10.0.2.2:3001
 * - Physical Device (Local LAN): http://<DEVELOPMENT_MACHINE_IP>:3001
 * - Self-hosted / Cloud Gateway: https://<your-gateway-url>
 */
data class AiApiConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS,
    val enabled: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "http://10.0.2.2:3001"
        const val DEFAULT_MODEL = "auto"
        const val DEFAULT_TIMEOUT_SECONDS = 20L
    }
}

/**
 * Singleton manager providing runtime access to the active [AiApiConfig].
 */
object AiConfigManager {

    @Volatile
    private var currentConfig: AiApiConfig = AiApiConfig()

    fun getConfig(): AiApiConfig = currentConfig

    fun updateConfig(config: AiApiConfig) {
        currentConfig = config
    }

    fun updateBaseUrl(baseUrl: String) {
        currentConfig = currentConfig.copy(baseUrl = baseUrl.trim())
    }

    fun updateApiKey(apiKey: String) {
        currentConfig = currentConfig.copy(apiKey = apiKey.trim())
    }

    fun updateModel(model: String) {
        currentConfig = currentConfig.copy(model = model.trim())
    }

    fun setEnabled(enabled: Boolean) {
        currentConfig = currentConfig.copy(enabled = enabled)
    }

    fun resetToDefaults() {
        currentConfig = AiApiConfig()
    }
}

/**
 * Result of testing gateway connectivity.
 */
sealed class AiConnectionResult {
    data class Success(val latencyMs: Long, val message: String) : AiConnectionResult()
    data class Error(val message: String, val httpCode: Int? = null) : AiConnectionResult()
}

/**
 * Lightweight tester for verifying FreeLLMAPI gateway reachability and credentials.
 */
object AiConnectionTester {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(
        config: AiApiConfig,
        client: okhttp3.OkHttpClient? = null
    ): AiConnectionResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val trimmedUrl = config.baseUrl.trim()
        if (trimmedUrl.isBlank() || (!trimmedUrl.startsWith("http://", ignoreCase = true) && !trimmedUrl.startsWith("https://", ignoreCase = true))) {
            return@withContext AiConnectionResult.Error("Invalid URL format. Please include http:// or https://")
        }

        val endpoint = "${trimmedUrl.trimEnd('/')}/v1/chat/completions"
        val timeout = config.timeoutSeconds.coerceIn(3L, 60L)

        val httpClient = client ?: okhttp3.OkHttpClient.Builder()
            .connectTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(timeout, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        val pingPayload = com.google.gson.JsonObject().apply {
            addProperty("model", config.model.ifBlank { "auto" })
            addProperty("max_tokens", 5)
            val messages = com.google.gson.JsonArray().apply {
                add(com.google.gson.JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", "ping")
                })
            }
            add("messages", messages)
        }

        val requestBody = pingPayload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val requestBuilder = okhttp3.Request.Builder()
            .url(endpoint)
            .post(requestBody)

        if (config.apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
        }

        val request = requestBuilder.build()
        val startTime = System.currentTimeMillis()

        try {
            val response = httpClient.newCall(request).execute()
            val latency = System.currentTimeMillis() - startTime
            val code = response.code
            val isSuccess = response.isSuccessful
            response.close()

            if (isSuccess) {
                AiConnectionResult.Success(latency, "Connected to FreeLLMAPI (${latency}ms)")
            } else {
                when (code) {
                    401, 403 -> AiConnectionResult.Error("Authentication failed (HTTP $code). Please verify Unified API Key.", code)
                    404 -> AiConnectionResult.Error("Endpoint not found (HTTP 404). Check gateway URL.", code)
                    429 -> AiConnectionResult.Error("Rate limit reached on gateway (HTTP 429).", code)
                    in 500..599 -> AiConnectionResult.Error("Gateway server error (HTTP $code).", code)
                    else -> AiConnectionResult.Error("Gateway returned HTTP $code.", code)
                }
            }
        } catch (e: java.net.ConnectException) {
            AiConnectionResult.Error("Connection refused. Make sure FreeLLMAPI is running at this IP & port.")
        } catch (e: java.net.SocketTimeoutException) {
            AiConnectionResult.Error("Connection timed out after ${timeout}s.")
        } catch (e: java.net.UnknownHostException) {
            AiConnectionResult.Error("Host not found. Please verify the IP address or hostname.")
        } catch (e: Exception) {
            AiConnectionResult.Error("Connection failed: ${e.message?.take(80) ?: "Unknown error"}")
        }
    }
}
