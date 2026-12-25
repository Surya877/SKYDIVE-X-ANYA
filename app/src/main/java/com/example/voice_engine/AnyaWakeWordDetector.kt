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
    private val leadingWakeStripRegex = Regex(
        "^\\s*(?:(?:hey|hi|ok|okay|yo|hello|wake\\s+up)\\s+)?(?:anya|aniya|annya|on\\s+ya)[,!.\\s]*",
        RegexOption.IGNORE_CASE,
    )
    private val trailingWakeOnlyRegex = Regex(
        "^\\s*(?:(?:hey|hi|ok|okay|please)\\s+)?(?:anya|aniya|annya|on\\s+ya)[,!.\\s]*$",
        RegexOption.IGNORE_CASE,
    )

    fun containsWakeWord(transcript: String): Boolean {
        val cleaned = transcript.trim().lowercase(Locale.US)
        if (cleaned.isEmpty()) return false
        return wakeRegex.containsMatchIn(cleaned)
    }

    /**
     * Extracts the spoken command following a wake word, e.g.:
     * "Hey Anya open YouTube and search MrBeast" -> "open YouTube and search MrBeast"
     * "Anya" -> "" (wake-only, trigger parachute drop!)
     */
    fun extractCommandAfterWakeWord(transcript: String): String {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty() || trailingWakeOnlyRegex.matches(trimmed)) return ""
        val match = wakeRegex.find(trimmed) ?: return ""
        val after = trimmed.substring(match.range.last + 1)
            .trim(' ', ',', '.', '!', '?', ':', ';')
        return if (after.isNotEmpty()) {
            after
        } else {
            leadingWakeStripRegex.replaceFirst(trimmed, "").trim(' ', ',', '.', '!', '?', ':', ';')
        }
    }

    fun stripLeadingWakeWord(transcript: String): String =
        leadingWakeStripRegex.replaceFirst(transcript.trim(), "")
            .trim(' ', ',', '.', '!', '?', ':', ';')
}

/**
 * Real foreground Android SpeechRecognizer listener that watches for "Anya" AND spoken commands
 * (e.g. "Hey Anya open YouTube and search MrBeast", "3 2 1", "get ready it's time to flight",
 * "hide", "come out") while the user explicitly enables Listen mode (Play-policy compliant).
 */
class AnyaWakeWordController(
    context: Context,
    private val onWakeWordDetected: (heardPhrase: String) -> Unit,
    private val onTranscriptUpdate: (text: String) -> Unit,
    private val onStateChange: (VoiceWakeState) -> Unit,
    private val onVoiceCommandDetected: ((commandText: String, rawTranscript: String) -> Unit)? = null,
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

    private var lastCommandMs = 0L
    private var lastCommandNorm = ""

    private fun handleCandidates(candidates: List<String>?, isFinal: Boolean) {
        val text = candidates?.firstOrNull().orEmpty().trim()
        if (text.isNotEmpty()) {
            onTranscriptUpdate(text)
        }
        val now = SystemClock.elapsedRealtime()

        // 1) Wake-word phrase detected (e.g. "Anya" OR "Hey Anya open YouTube and search MrBeast")
        val wakeMatched = candidates?.firstOrNull { AnyaWakeWordMatcher.containsWakeWord(it) }
        if (wakeMatched != null) {
            val extractedCmd = AnyaWakeWordMatcher.extractCommandAfterWakeWord(wakeMatched)
            if (extractedCmd.isNotEmpty()) {
                // Only fire full commands on final results so we don't cut off the user mid-sentence
                if (isFinal) {
                    val norm = extractedCmd.lowercase(Locale.US)
                    if (norm != lastCommandNorm || now - lastCommandMs > 2200L) {
                        lastCommandMs = now
                        lastCommandNorm = norm
                        lastTriggerMs = now
                        onStateChange(VoiceWakeState.TRIGGERED)
                        if (onVoiceCommandDetected != null) {
                            onVoiceCommandDetected.invoke(extractedCmd, wakeMatched)
                        } else {
                            onWakeWordDetected(wakeMatched)
                        }
                    }
                }
                return
            }
            // Bare "Anya!" call -> fast parachute drop even on partial result
            if (now - lastTriggerMs > 3000L) {
                lastTriggerMs = now
                onStateChange(VoiceWakeState.TRIGGERED)
                onWakeWordDetected(wakeMatched)
            }
            return
        }

        // 2) Direct hands-free triggers while Mic Listen is active:
        //    - Flight/visibility commands ("3 2 1", "get ready...", "hide", "come out")
        //    - Pending WhatsApp/action approval ("yes send it", "no cancel")
        if (isFinal && text.isNotEmpty() && onVoiceCommandDetected != null) {
            val isFlightCmd = com.example.anya_companion.AnyaTravelPlanner.parseFlightCommand(text) !=
                com.example.anya_companion.AnyaFlightCommand.NONE
            val isVisCmd = com.example.anya_companion.AnyaBuddyBrain.parseVisibilityCommand(text) !=
                com.example.anya_companion.AnyaVisibilityCommand.NONE
            val isPendingApprovalAnswer = com.example.overlay_engine.AnyaOverlayStateBus.hasPendingVoiceApproval &&
                com.example.agent_orchestrator.SkydiveSafetyGate.parseVoiceConfirmation(text) !=
                com.example.agent_orchestrator.VoiceConfirmDecision.NONE
            if (isFlightCmd || isVisCmd || isPendingApprovalAnswer) {
                val norm = text.lowercase(Locale.US)
                if (norm != lastCommandNorm || now - lastCommandMs > 2200L) {
                    lastCommandMs = now
                    lastCommandNorm = norm
                    lastTriggerMs = now
                    onStateChange(VoiceWakeState.TRIGGERED)
                    onVoiceCommandDetected.invoke(text, text)
                }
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
            handleCandidates(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION), isFinal = true)
            scheduleRestart(350L)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            handleCandidates(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION), isFinal = false)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
