package com.example.voice_engine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

enum class VoiceWakeState(val badge: String) {
    OFF("OFF"),
    LISTENING("LISTENING"),
    TRIGGERED("CALLED!"),
    UNAVAILABLE("NO STT"),
}

/**
 * Pure-Kotlin matcher detecting when the user calls "Anya" (including common STT spellings).
 * Uses word boundaries so words like "many", "company", or "banana" never false-trigger.
 */
object AnyaWakeWordMatcher {
    private val wakeRegex = Regex(
        "\\b(?:anya|aniya|annya|on\\s+ya|hey\\s+anya|hi\\s+anya|ok\\s+anya|wake\\s+up\\s+anya)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun containsWakeWord(transcript: String): Boolean {
        val cleaned = transcript.trim().lowercase(Locale.US)
        if (cleaned.isEmpty()) return false
        return wakeRegex.containsMatchIn(cleaned)
    }
}

/**
 * Real foreground Android SpeechRecognizer listener that watches for "Anya"
 * while the user explicitly enables Listen mode (Play-policy compliant, zero hidden mic access).
 */
class AnyaWakeWordController(
    context: Context,
    private val onWakeWordDetected: (heardPhrase: String) -> Unit,
    private val onTranscriptUpdate: (text: String) -> Unit,
    private val onStateChange: (VoiceWakeState) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var lastTriggerMs = 0L

    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun start() {
        if (active) return
        if (!isAvailable) {
            onStateChange(VoiceWakeState.UNAVAILABLE)
            return
        }
        active = true
        onStateChange(VoiceWakeState.LISTENING)
        mainHandler.post { createAndListen() }
    }

    fun stop() {
        active = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
        onStateChange(VoiceWakeState.OFF)
    }

    private fun createAndListen() {
        if (!active) return
        if (recognizer == null) {
            recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
            if (recognizer == null) {
                active = false
                onStateChange(VoiceWakeState.UNAVAILABLE)
                return
            }
            recognizer?.setRecognitionListener(listener)
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
        runCatching { recognizer?.startListening(intent) }.onFailure {
            scheduleRestart(900L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!active) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (active) {
                onStateChange(VoiceWakeState.LISTENING)
                createAndListen()
            }
        }, delayMs)
    }

    private fun handleCandidates(candidates: List<String>?) {
        val text = candidates?.firstOrNull().orEmpty().trim()
        if (text.isNotEmpty()) {
            onTranscriptUpdate(text)
        }
        val matched = candidates?.firstOrNull { AnyaWakeWordMatcher.containsWakeWord(it) }
        if (matched != null) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTriggerMs > 3200L) {
                lastTriggerMs = now
                onStateChange(VoiceWakeState.TRIGGERED)
                onWakeWordDetected(matched)
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (active) onStateChange(VoiceWakeState.LISTENING)
        }
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            if (!active) return
            val backoff = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1100L
                SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    active = false
                    onStateChange(VoiceWakeState.UNAVAILABLE)
                    return
                }
                else -> 650L
            }
            scheduleRestart(backoff)
        }

        override fun onResults(results: Bundle?) {
            handleCandidates(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
            scheduleRestart(350L)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            handleCandidates(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
