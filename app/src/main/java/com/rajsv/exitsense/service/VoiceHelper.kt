package com.rajsv.exitsense.service

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

object VoiceHelper : TextToSpeech.OnInitListener {

    private const val TAG = "VoiceHelper"
    private var textToSpeech: TextToSpeech? = null
    private var isInitialized = false
    private var isInitializing = false
    private var pendingText: String? = null

    private var pendingOnDone: (() -> Unit)? = null
    private var currentOnDone: (() -> Unit)? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Initializes the TextToSpeech engine eagerly in the background.
     */
    fun init(context: Context) {
        try {
            val appContext = context.applicationContext
            synchronized(this) {
                if (textToSpeech == null && !isInitializing) {
                    isInitializing = true
                    textToSpeech = TextToSpeech(appContext, this)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during eager TTS initialization: ${e.message}", e)
        }
    }

    /**
     * Speaks the provided [text] using Android's native TextToSpeech engine.
     * Safe to call from any thread. Uses Application context and handles asynchronous initialization.
     * Optional [onDone] is invoked on the Main Looper after speech finishes with a short buffer to allow audio focus release.
     */
    fun speak(context: Context, text: String, onDone: (() -> Unit)? = null) {
        val sanitizedText = cleanTextForSpeech(text)
        if (sanitizedText.isBlank()) {
            onDone?.let { mainHandler.post(it) }
            return
        }

        try {
            val appContext = context.applicationContext
            synchronized(this) {
                if (textToSpeech == null && !isInitializing) {
                    isInitializing = true
                    pendingText = sanitizedText
                    pendingOnDone = onDone
                    textToSpeech = TextToSpeech(appContext, this)
                    return
                }

                if (!isInitialized) {
                    // Still initializing, record the pending text and callback to speak once ready
                    pendingText = sanitizedText
                    pendingOnDone = onDone
                    return
                }

                currentOnDone = onDone
                speakInternal(sanitizedText)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error while attempting to speak text: ${e.message}", e)
            onDone?.let { mainHandler.post(it) }
        }
    }

    override fun onInit(status: Int) {
        synchronized(this) {
            isInitializing = false
            if (status == TextToSpeech.SUCCESS) {
                try {
                    val tts = textToSpeech
                    if (tts != null) {
                        configureTtsEngine(tts)
                        isInitialized = true
                        Log.d(TAG, "TextToSpeech initialized and configured successfully")

                        pendingText?.let { textToSpeak ->
                            pendingText = null
                            currentOnDone = pendingOnDone
                            pendingOnDone = null
                            speakInternal(textToSpeak)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Exception during TTS configuration: ${e.message}", e)
                    isInitialized = false
                    val cb = pendingOnDone
                    pendingOnDone = null
                    cb?.let { mainHandler.post(it) }
                }
            } else {
                Log.w(TAG, "TextToSpeech initialization failed with status: $status")
                isInitialized = false
                pendingText = null
                val cb = pendingOnDone
                pendingOnDone = null
                cb?.let { mainHandler.post(it) }
            }
        }
    }

    private fun configureTtsEngine(tts: TextToSpeech) {
        // Set optimal audio attributes for speech
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            tts.setAudioAttributes(audioAttributes)
        }

        // Configure natural speech rate and pitch
        tts.setPitch(1.0f)
        tts.setSpeechRate(0.98f)

        // Set locale - prefer en-IN or default, with English fallback
        var targetLocale = Locale("en", "IN")
        var langResult = tts.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            targetLocale = Locale.getDefault()
            langResult = tts.setLanguage(targetLocale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                targetLocale = Locale.US
                langResult = tts.setLanguage(targetLocale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    targetLocale = Locale.ENGLISH
                    tts.setLanguage(targetLocale)
                }
            }
        }

        // Select the highest quality voice for target locale if available
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val availableVoices = tts.voices
                if (!availableVoices.isNullOrEmpty()) {
                    val bestVoice = availableVoices
                        .filter { it.locale.language == targetLocale.language && !it.isNetworkConnectionRequired }
                        .maxByOrNull { it.quality }
                    if (bestVoice != null) {
                        tts.voice = bestVoice
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not set custom voice: ${e.message}")
            }
        }

        // Set utterance progress listener for debugging and lifecycle monitoring
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                Log.d(TAG, "TTS started speaking: $utteranceId")
            }

            override fun onDone(utteranceId: String?) {
                Log.d(TAG, "TTS finished speaking: $utteranceId")
                val cb = synchronized(VoiceHelper) {
                    if (utteranceId == currentUtteranceId) {
                        val callback = currentOnDone
                        currentOnDone = null
                        currentUtteranceId = null
                        callback
                    } else null
                }
                // Settling delay to ensure audio pipeline focus is released cleanly before listening starts
                if (cb != null) {
                    mainHandler.postDelayed({ cb() }, 250L)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                Log.w(TAG, "TTS error speaking: $utteranceId")
                val cb = synchronized(VoiceHelper) {
                    if (utteranceId == currentUtteranceId) {
                        val callback = currentOnDone
                        currentOnDone = null
                        currentUtteranceId = null
                        callback
                    } else null
                }
                if (cb != null) {
                    mainHandler.postDelayed({ cb() }, 250L)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.w(TAG, "TTS error ($errorCode) speaking: $utteranceId")
                val cb = synchronized(VoiceHelper) {
                    if (utteranceId == currentUtteranceId) {
                        val callback = currentOnDone
                        currentOnDone = null
                        currentUtteranceId = null
                        callback
                    } else null
                }
                if (cb != null) {
                    mainHandler.postDelayed({ cb() }, 250L)
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                Log.d(TAG, "TTS stopped/interrupted: $utteranceId (interrupted=$interrupted)")
                synchronized(VoiceHelper) {
                    if (utteranceId == currentUtteranceId) {
                        currentOnDone = null
                        currentUtteranceId = null
                    }
                }
            }
        })
    }

    private var currentUtteranceId: String? = null

    private fun speakInternal(text: String) {
        try {
            val tts = textToSpeech ?: return
            val utteranceId = "ExitSenseAssistant_${System.currentTimeMillis()}"
            currentUtteranceId = utteranceId
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (e: Exception) {
            Log.e(TAG, "Exception during TTS speak: ${e.message}", e)
            val cb = synchronized(this) {
                val callback = currentOnDone
                currentOnDone = null
                currentUtteranceId = null
                callback
            }
            cb?.let { mainHandler.post(it) }
        }
    }

    /**
     * Cleans emoji characters and excessive punctuation from text before sending to TTS.
     */
    private fun cleanTextForSpeech(text: String): String {
        return text
            // Remove emoji symbols and pictographs
            .replace(Regex("[\\p{So}\\p{Sk}\\p{Cn}\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), " ")
            // Normalize multiple spaces
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Stops any currently active speech.
     */
    fun stop() {
        try {
            synchronized(this) {
                currentOnDone = null
                pendingOnDone = null
                pendingText = null
                textToSpeech?.stop()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS: ${e.message}", e)
        }
    }

    /**
     * Releases TextToSpeech resources.
     */
    fun shutdown() {
        try {
            synchronized(this) {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
                isInitialized = false
                isInitializing = false
                pendingText = null
                pendingOnDone = null
                currentOnDone = null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS: ${e.message}", e)
        }
    }
}
