package com.rajsv.exitsense.data.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

sealed class SpeechRecognitionState {
    object Idle : SpeechRecognitionState()
    object ReadyForSpeech : SpeechRecognitionState()
    object Listening : SpeechRecognitionState()
    data class PartialResult(val text: String) : SpeechRecognitionState()
    data class Success(val text: String, val candidates: List<String> = listOf(text)) : SpeechRecognitionState()
    data class Recovering(val reason: String) : SpeechRecognitionState()
    data class Error(val message: String, val errorCode: Int, val isRecoverable: Boolean = false) : SpeechRecognitionState()
}

enum class RecognizerInternalState {
    IDLE,
    STARTING,
    LISTENING,
    SPEECH_DETECTED,
    WAITING_FOR_TTS,
    RECOVERING,
    STOPPED
}

/**
 * Production Android SpeechRecognizer wrapper for robust multi-turn voice interaction.
 * Addresses physical-device Android / Samsung SpeechService behavior:
 * 1. Maintains an active voice session across multiple turns without premature destruction.
 * 2. If the remote RecognitionService binder disconnects while TTS is speaking (WAITING_FOR_TTS),
 *    it does NOT fire immediate overlapping restarts; it safely marks the recognizer for clean
 *    reconnection when TTS finishes speaking.
 * 3. Enforces an explicit state machine preventing overlapping startListening() calls.
 * 4. Gracefully recovers from ERROR_SERVER_DISCONNECTED (11) without exposing transient errors to the UI.
 */
class SpeechRecognitionHelper(
    private val context: Context,
    private val onStateChanged: (SpeechRecognitionState) -> Unit
) {
    companion object {
        private const val TAG = "SpeechRecognitionHelper"
        private const val MAX_RECOVERABLE_RETRIES = 5
        private const val RECONNECT_DELAY_MS = 400L
        private const val SILENCE_RETRY_DELAY_MS = 250L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isSessionActive = false
    private var internalState = RecognizerInternalState.IDLE
    private var turnCount = 0
    private var retryCount = 0
    private var usedExplicitGoogleService = false
    private var preferDefaultRecognizer = false

    fun isRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun isSessionActive(): Boolean = isSessionActive

    /**
     * Starts or continues a voice listening turn.
     * Guaranteed to run on the Main thread.
     */
    fun startListening() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { startListening() }
            return
        }

        if (!isRecognitionAvailable()) {
            Log.w(TAG, "Speech recognition is not available on this device")
            onStateChanged(SpeechRecognitionState.Error("Speech recognition is not available on this device.", -1, false))
            return
        }

        if (!isSessionActive) {
            isSessionActive = true
            turnCount = 1
            retryCount = 0
            Log.d(TAG, "VOICE_START [Voice Turn #$turnCount]")
        } else {
            turnCount++
            Log.d(TAG, "LISTENING_RESTART [Voice Turn #$turnCount]")
        }

        // Check state machine: do not invoke startListening if already listening or starting
        if (internalState == RecognizerInternalState.LISTENING || internalState == RecognizerInternalState.STARTING) {
            Log.w(TAG, "[Voice Turn #$turnCount] startListening ignored: already in state $internalState")
            return
        }

        startListeningInternal()
    }

    private fun startListeningInternal() {
        internalState = RecognizerInternalState.STARTING

        try {
            ensureRecognizerInstance()

            val intent = createRecognitionIntent()
            Log.d(TAG, "LISTENING_START [Voice Turn #$turnCount]")
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Exception starting speech recognition [Voice Turn #$turnCount]: ${e.message}", e)
            handleRecoverableError(SpeechRecognizer.ERROR_CLIENT, "Failed to start recognition: ${e.message}")
        }
    }

    private fun ensureRecognizerInstance() {
        if (speechRecognizer == null) {
            Log.d(TAG, "RECOGNIZER_CREATED [Voice Turn #$turnCount]")
            speechRecognizer = createRecognizer().apply {
                setRecognitionListener(createRecognitionListener())
            }
        }
    }

    private fun createRecognizer(): SpeechRecognizer {
        if (preferDefaultRecognizer) {
            usedExplicitGoogleService = false
            Log.d(TAG, "Using default system Speech Recognition Service")
            return SpeechRecognizer.createSpeechRecognizer(context)
        }
        return try {
            val googleServiceComponent = android.content.ComponentName(
                "com.google.android.googlequicksearchbox",
                "com.google.android.voicesearch.service.RecognitionService"
            )
            val serviceIntent = Intent(android.speech.RecognitionService.SERVICE_INTERFACE).apply {
                component = googleServiceComponent
            }
            val services = context.packageManager.queryIntentServices(serviceIntent, 0)
            if (services.isNotEmpty()) {
                usedExplicitGoogleService = true
                Log.d(TAG, "Using Google Speech Recognition Service")
                SpeechRecognizer.createSpeechRecognizer(context, googleServiceComponent)
            } else {
                usedExplicitGoogleService = false
                Log.d(TAG, "Using default Speech Recognition Service")
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (e: Exception) {
            usedExplicitGoogleService = false
            Log.w(TAG, "Fallback to default SpeechRecognizer: ${e.message}")
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }

    private fun createRecognitionIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.d(TAG, "ON_READY [Voice Turn #$turnCount]")
                internalState = RecognizerInternalState.LISTENING
                retryCount = 0
                onStateChanged(SpeechRecognitionState.ReadyForSpeech)
            }

            override fun onBeginningOfSpeech() {
                Log.d(TAG, "ON_BEGINNING_OF_SPEECH [Voice Turn #$turnCount]")
                internalState = RecognizerInternalState.SPEECH_DETECTED
                onStateChanged(SpeechRecognitionState.Listening)
            }

            override fun onRmsChanged(rmsdB: Float) {}

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                Log.d(TAG, "ON_END_OF_SPEECH [Voice Turn #$turnCount]")
                // onEndOfSpeech is NOT an error or session termination; we wait for onResults or onError.
            }

            override fun onError(error: Int) {
                val errorMsg = mapErrorCodeToMessage(error)
                Log.w(TAG, "RECOGNIZER_ERROR: $error ($errorMsg) [Voice Turn #$turnCount] | State: $internalState | SessionActive: $isSessionActive")

                // If error occurs while waiting for TTS (e.g. remote service timed out its idle binder while assistant spoke a long sentence):
                if (internalState == RecognizerInternalState.WAITING_FOR_TTS) {
                    Log.d(TAG, "[Voice Turn #$turnCount] Service disconnected while waiting for TTS. Recognizer marked for clean recreation on next turn.")
                    cleanUpRecognizer() // Null out recognizer; next turn will freshly create it with zero conflict
                    // Keep isSessionActive = true and internalState = WAITING_FOR_TTS
                    // Do NOT schedule overlapping restart while TTS is speaking!
                    return
                }

                if (isSessionActive && isSilenceErrorCode(error)) {
                    // Normal silence timeout while waiting for user speech - keep session active and smoothly resume listening
                    Log.d(TAG, "Silence detected in active voice session [Voice Turn #$turnCount]. Resuming listening...")
                    internalState = RecognizerInternalState.IDLE
                    mainHandler.postDelayed({
                        if (isSessionActive && internalState == RecognizerInternalState.IDLE) {
                            startListeningInternal()
                        }
                    }, SILENCE_RETRY_DELAY_MS)
                    return
                }

                if (error == SpeechRecognizer.ERROR_CLIENT && usedExplicitGoogleService && !preferDefaultRecognizer && isSessionActive) {
                    Log.w(TAG, "Google recognizer failed with ERROR_CLIENT; falling back to system default recognizer")
                    preferDefaultRecognizer = true
                    cleanUpRecognizer()
                    internalState = RecognizerInternalState.IDLE
                    mainHandler.post {
                        if (isSessionActive && internalState == RecognizerInternalState.IDLE) {
                            startListeningInternal()
                        }
                    }
                    return
                }

                if (isSessionActive && isRecoverableErrorCode(error)) {
                    handleRecoverableError(error, errorMsg)
                } else {
                    internalState = RecognizerInternalState.IDLE
                    isSessionActive = false
                    retryCount = 0
                    cleanUpRecognizer()
                    onStateChanged(SpeechRecognitionState.Error(errorMsg, error, isRecoverable = false))
                }
            }

            override fun onResults(results: Bundle?) {
                internalState = RecognizerInternalState.WAITING_FOR_TTS
                retryCount = 0

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val nonBlank = matches?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()

                if (nonBlank.isNotEmpty()) {
                    val primaryMatch = nonBlank.first()
                    Log.d(TAG, "ON_RESULTS [Voice Turn #$turnCount]: '$primaryMatch' (Candidates: ${nonBlank.size})")
                    onStateChanged(SpeechRecognitionState.Success(primaryMatch, nonBlank))
                } else {
                    Log.d(TAG, "ON_RESULTS [Voice Turn #$turnCount]: Blank result")
                    onStateChanged(SpeechRecognitionState.Idle)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull { it.isNotBlank() }?.trim() ?: ""
                if (text.isNotBlank()) {
                    onStateChanged(SpeechRecognitionState.PartialResult(text))
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private fun handleRecoverableError(errorCode: Int, message: String) {
        // If the service disconnected (error 11) or is busy (error 8), tear down the stale binder
        if (errorCode == SpeechRecognizer.ERROR_SERVER_DISCONNECTED || errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || speechRecognizer == null) {
            Log.d(TAG, "RECOVERY_START: Tearing down stale recognizer after error $errorCode [Voice Turn #$turnCount]")
            cleanUpRecognizer()
        }

        if (isSessionActive && retryCount < MAX_RECOVERABLE_RETRIES) {
            retryCount++
            internalState = RecognizerInternalState.RECOVERING
            Log.d(TAG, "RECOVERY_START: Scheduling auto-reconnect retry #$retryCount in ${RECONNECT_DELAY_MS}ms [Voice Turn #$turnCount]")
            onStateChanged(SpeechRecognitionState.Recovering("Connecting speech service..."))

            mainHandler.postDelayed({
                if (isSessionActive && internalState == RecognizerInternalState.RECOVERING) {
                    internalState = RecognizerInternalState.IDLE
                    Log.d(TAG, "RECOVERY_SUCCESS: Reconnecting [Voice Turn #$turnCount]")
                    startListeningInternal()
                }
            }, RECONNECT_DELAY_MS)
        } else {
            Log.w(TAG, "Recovery limit reached for turn #$turnCount")
            internalState = RecognizerInternalState.IDLE
            isSessionActive = false
            retryCount = 0
            cleanUpRecognizer()
            onStateChanged(SpeechRecognitionState.Error("Voice recognition temporarily unavailable. Tap the microphone to try again.", errorCode, isRecoverable = false))
        }
    }

    private fun isSilenceErrorCode(errorCode: Int): Boolean {
        return errorCode == SpeechRecognizer.ERROR_NO_MATCH || errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
    }

    private fun isRecoverableErrorCode(errorCode: Int): Boolean {
        return when (errorCode) {
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED, // 11
            SpeechRecognizer.ERROR_SERVER,             // 3
            SpeechRecognizer.ERROR_NETWORK,            // 2
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,    // 1
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> true // 8
            else -> false
        }
    }

    /**
     * Explicitly terminates the continuous voice session.
     */
    fun stopListening() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopListening() }
            return
        }

        Log.d(TAG, "VOICE_STOP [Voice Turn #$turnCount]")
        isSessionActive = false
        turnCount = 0
        retryCount = 0
        internalState = RecognizerInternalState.STOPPED
        cleanUpRecognizer()
        onStateChanged(SpeechRecognitionState.Idle)
    }

    private fun cleanUpRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            Log.d(TAG, "RECOGNIZER_DESTROYED")
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying speech recognizer: ${e.message}")
        } finally {
            speechRecognizer = null
        }
    }

    private fun mapErrorCodeToMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Please check your microphone."
            SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
            SpeechRecognizer.ERROR_NETWORK -> "Network error occurred during speech recognition."
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network connection timed out."
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech could be recognized."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy."
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Speech recognition server disconnected."
            SpeechRecognizer.ERROR_SERVER -> "Speech server temporarily unavailable."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
            else -> "Speech recognition error ($error)."
        }
    }
}
