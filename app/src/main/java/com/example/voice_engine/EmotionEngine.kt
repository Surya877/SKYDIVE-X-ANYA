package com.example.voice_engine

import kotlin.math.PI
import kotlin.math.cos

/**
 * 12 expressive emotion states for Anya.
 * Each state provides gentle, natural offsets for local TTS AND natural voice-acting
 * directions for Gemini Sweet Neural TTS—never shrill distortion.
 */
enum class AnyaEmotion(
    val label: String,
    val badge: String,
    val pitchOffset: Float,
    val rateOffset: Float,
    val pauseScaleMultiplier: Float,
    val volumeMultiplier: Float,
    val defaultIntensity: Float,
    val neuralActingDirection: String,
    val sampleLine: String,
) {
    NEUTRAL(
        label = "Calm",
        badge = "NEUTRAL",
        pitchOffset = 0.00f,
        rateOffset = 0.00f,
        pauseScaleMultiplier = 1.00f,
        volumeMultiplier = 0.96f,
        defaultIntensity = 0.55f,
        neuralActingDirection = "Speak naturally, warmly, and calmly with gentle friendly brightness.",
        sampleLine = "Hi there! What are we doing today?",
    ),
    HAPPY(
        label = "Happy",
        badge = "HAPPY",
        pitchOffset = 0.06f,
        rateOffset = 0.04f,
        pauseScaleMultiplier = 0.92f,
        volumeMultiplier = 1.00f,
        defaultIntensity = 0.78f,
        neuralActingDirection = "Tone: genuinely joyful, bright, and smiling.",
        sampleLine = "Yay, that makes me so happy! Everything looks awesome right now!",
    ),
    EXCITED(
        label = "Excited",
        badge = "EXCITED",
        pitchOffset = 0.12f,
        rateOffset = 0.10f,
        pauseScaleMultiplier = 0.80f,
        volumeMultiplier = 1.00f,
        defaultIntensity = 0.90f,
        neuralActingDirection = "Tone: super excited, bouncy, and enthusiastic with crisp clarity.",
        sampleLine = "Whoa, no way! We actually pulled it off! That was so cool!",
    ),
    PLAYFUL(
        label = "Playful",
        badge = "PLAYFUL",
        pitchOffset = 0.07f,
        rateOffset = 0.05f,
        pauseScaleMultiplier = 0.88f,
        volumeMultiplier = 0.98f,
        defaultIntensity = 0.80f,
        neuralActingDirection = "Tone: cheerful, playful, and upbeat with lively timing.",
        sampleLine = "Wait a second, I just had the sneakiest, funniest idea ever!",
    ),
    SHY(
        label = "Shy",
        badge = "SHY",
        pitchOffset = 0.02f,
        rateOffset = -0.08f,
        pauseScaleMultiplier = 1.18f,
        volumeMultiplier = 0.82f,
        defaultIntensity = 0.65f,
        neuralActingDirection = "Tone: polite, slightly hesitant, gentle, and quiet.",
        sampleLine = "Oh, um, thank you! You really think I did a good job?",
    ),
    CURIOUS(
        label = "Curious",
        badge = "CURIOUS",
        pitchOffset = 0.05f,
        rateOffset = 0.01f,
        pauseScaleMultiplier = 0.98f,
        volumeMultiplier = 0.95f,
        defaultIntensity = 0.72f,
        neuralActingDirection = "Sound genuinely curious and fascinated with bright upward questioning intonation.",
        sampleLine = "Ooh, what is that? Can you show me how it works?",
    ),
    PROUD(
        label = "Proud",
        badge = "PROUD",
        pitchOffset = 0.04f,
        rateOffset = -0.03f,
        pauseScaleMultiplier = 1.04f,
        volumeMultiplier = 1.00f,
        defaultIntensity = 0.82f,
        neuralActingDirection = "Tone: cheerfully proud, confident, and upbeat.",
        sampleLine = "Ta-da! All done on the first try. Pretty smart, right?",
    ),
    CONFUSED(
        label = "Confused",
        badge = "CONFUSED",
        pitchOffset = -0.02f,
        rateOffset = -0.06f,
        pauseScaleMultiplier = 1.16f,
        volumeMultiplier = 0.92f,
        defaultIntensity = 0.68f,
        neuralActingDirection = "Tone: puzzled and thoughtful, rising slightly on the question.",
        sampleLine = "Huh? Wait, I don't quite get that part. Can you say it one more time?",
    ),
    SURPRISED(
        label = "Surprised",
        badge = "SURPRISED",
        pitchOffset = 0.14f,
        rateOffset = 0.07f,
        pauseScaleMultiplier = 0.85f,
        volumeMultiplier = 1.00f,
        defaultIntensity = 0.88f,
        neuralActingDirection = "Tone: surprised and amazed with bright energetic lift.",
        sampleLine = "Oh! I did not expect that at all! Look how fast it worked!",
    ),
    SLEEPY(
        label = "Sleepy",
        badge = "SLEEPY",
        pitchOffset = -0.08f,
        rateOffset = -0.14f,
        pauseScaleMultiplier = 1.32f,
        volumeMultiplier = 0.78f,
        defaultIntensity = 0.70f,
        neuralActingDirection = "Tone: calm, relaxed, drowsy, and slower-paced.",
        sampleLine = "Good night. I'm getting kinda sleepy now, see you tomorrow.",
    ),
    SAD(
        label = "Sad",
        badge = "SAD",
        pitchOffset = -0.10f,
        rateOffset = -0.11f,
        pauseScaleMultiplier = 1.24f,
        volumeMultiplier = 0.84f,
        defaultIntensity = 0.66f,
        neuralActingDirection = "Tone: gently sympathetic, soft, and slower-paced.",
        sampleLine = "Aww, that didn't work out. I'm sorry, want to try again together?",
    ),
    WORRIED(
        label = "Worried",
        badge = "WORRIED",
        pitchOffset = 0.03f,
        rateOffset = -0.04f,
        pauseScaleMultiplier = 1.12f,
        volumeMultiplier = 0.90f,
        defaultIntensity = 0.74f,
        neuralActingDirection = "Tone: gently concerned, careful, and helpful.",
        sampleLine = "Hey, wait a second. Are you sure you want me to delete that?",
    ),
}

data class EmotionSnapshot(
    val currentEmotion: AnyaEmotion = AnyaEmotion.NEUTRAL,
    val previousEmotion: AnyaEmotion = AnyaEmotion.NEUTRAL,
    val intensity: Float = AnyaEmotion.NEUTRAL.defaultIntensity,
    val transitionProgress: Float = 1f,
    val reason: String = "Default companion state",
)

data class EffectiveProsody(
    val pitch: Float,
    val speechRate: Float,
    val volume: Float,
    val pauseScale: Float,
)

/**
 * Smoothly blends prosody offsets between two emotions using cosine easing so
 * voice tone shifts organically instead of snapping robotically.
 */
object SmoothEmotionTransition {
    fun easeInOutCosine(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return (0.5f - 0.5f * cos(clamped * PI)).toFloat()
    }

    fun blend(
        baseProfile: VoiceProfile,
        from: AnyaEmotion,
        to: AnyaEmotion,
        intensity: Float,
        progress: Float,
    ): EffectiveProsody {
        val w = easeInOutCosine(progress)
        val strength = intensity.coerceIn(0f, 1f)

        val pitchOffset = lerp(from.pitchOffset, to.pitchOffset, w) * strength
        val rateOffset = lerp(from.rateOffset, to.rateOffset, w) * strength
        val pauseMult = lerp(
            1f + (from.pauseScaleMultiplier - 1f) * strength,
            1f + (to.pauseScaleMultiplier - 1f) * strength,
            w,
        )
        val volMult = lerp(
            1f + (from.volumeMultiplier - 1f) * strength,
            1f + (to.volumeMultiplier - 1f) * strength,
            w,
        )

        return EffectiveProsody(
            pitch = (baseProfile.pitch + pitchOffset).coerceIn(0.85f, 1.50f),
            speechRate = (baseProfile.speechRate + rateOffset).coerceIn(0.75f, 1.30f),
            volume = (baseProfile.volume * volMult).coerceIn(0.20f, 1.00f),
            pauseScale = (baseProfile.pauseScale * pauseMult).coerceIn(0.60f, 1.55f),
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

data class ParsedSpeechDirective(
    val spokenText: String,
    val emotion: AnyaEmotion?,
    val intensity: Float?,
    val extraPauseMs: Long,
    val silent: Boolean,
    val hadMetadata: Boolean,
)

/**
 * Extracts structured emotion/silence metadata from LLM or user test strings and
 * strictly strips all JSON/tag markup so Anya NEVER reads metadata aloud.
 *
 * Supported formats:
 * - Leading JSON: `{"emotion":"EXCITED","intensity":0.9,"pause_ms":180,"silent":false} Yay!`
 * - Bracket tags: `[emotion:happy] Hello!` or `<emotion=shy> Hi...`
 */
object EmotionMetadataParser {
    private val leadingJsonRegex = Regex("^\\s*(\\{[^{}]*\\})\\s*")
    private val bracketEmotionRegex = Regex("\\[\\s*emotion\\s*[:=]\\s*([a-zA-Z_]+)\\s*\\]", RegexOption.IGNORE_CASE)
    private val angleTagRegex = Regex("<[^>]*>")
    private val genericJsonRegex = Regex("\\{[^{}]*\\}")
    private val whitespaceRegex = Regex("\\s+")

    fun parse(rawText: String, fallbackEmotion: AnyaEmotion? = null): ParsedSpeechDirective {
        var remaining = rawText
        var detectedEmotion: AnyaEmotion? = null
        var detectedIntensity: Float? = null
        var extraPauseMs = 0L
        var isSilent = false
        var hadMetadata = false

        val jsonMatch = leadingJsonRegex.find(remaining)
        if (jsonMatch != null) {
            val jsonBlock = jsonMatch.groupValues[1]
            hadMetadata = true
            val emotionRaw = Regex("\"emotion\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
                .find(jsonBlock)?.groupValues?.getOrNull(1)?.trim()?.uppercase()
            if (!emotionRaw.isNullOrBlank()) {
                detectedEmotion = AnyaEmotion.entries.firstOrNull {
                    it.name == emotionRaw || it.badge == emotionRaw || it.label.uppercase() == emotionRaw
                }
            }
            val intensityRaw = Regex("\"intensity\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
                .find(jsonBlock)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            if (intensityRaw != null) {
                detectedIntensity = intensityRaw.coerceIn(0f, 1f)
            }
            val pauseRaw = Regex("\"pause_ms\"\\s*:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(jsonBlock)?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (pauseRaw != null) {
                extraPauseMs = pauseRaw.coerceIn(0L, 1200L)
            }
            val silentRaw = Regex("\"silent\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE)
                .find(jsonBlock)?.groupValues?.getOrNull(1)?.lowercase()
            if (silentRaw == "true") {
                isSilent = true
            }
            remaining = remaining.removeRange(jsonMatch.range)
        }

        val bracketMatch = bracketEmotionRegex.find(remaining)
        if (bracketMatch != null) {
            hadMetadata = true
            if (detectedEmotion == null) {
                val key = bracketMatch.groupValues[1].trim().uppercase()
                detectedEmotion = AnyaEmotion.entries.firstOrNull {
                    it.name == key || it.badge == key || it.label.uppercase() == key
                }
            }
            remaining = remaining.replace(bracketEmotionRegex, " ")
        }

        if (angleTagRegex.containsMatchIn(remaining) || genericJsonRegex.containsMatchIn(remaining)) {
            hadMetadata = true
        }

        val cleanedText = remaining
            .replace(genericJsonRegex, " ")
            .replace(angleTagRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

        return ParsedSpeechDirective(
            spokenText = cleanedText,
            emotion = detectedEmotion ?: fallbackEmotion,
            intensity = detectedIntensity,
            extraPauseMs = extraPauseMs,
            silent = isSilent,
            hadMetadata = hadMetadata,
        )
    }
}

sealed interface SilenceDecision {
    data object Speak : SilenceDecision
    data class Suppress(val reason: String) : SilenceDecision
}

/**
 * Prevents Anya from speaking empty markup, pure punctuation, explicit silent cues,
 * or repetitive low-priority remarks back-to-back.
 */
class SmartSilenceFilter(
    private val duplicateCooldownMs: Long = 2_500L,
) {
    private var lastNormalizedText: String = ""
    private var lastSpokenAtMs: Long = -10_000L

    fun evaluate(
        directive: ParsedSpeechDirective,
        priority: SpeechPriorityTier,
        nowMs: Long,
    ): SilenceDecision {
        if (directive.silent) {
            return SilenceDecision.Suppress("Marked silent by directive")
        }
        val strippedAlphaNum = directive.spokenText.filter { it.isLetterOrDigit() }
        if (strippedAlphaNum.isEmpty()) {
            return SilenceDecision.Suppress("No speakable words after stripping metadata")
        }
        val normalized = directive.spokenText.lowercase().trim()
        val isDuplicate = normalized == lastNormalizedText &&
            (nowMs - lastSpokenAtMs) in 0 until duplicateCooldownMs
        if (isDuplicate && priority.level <= SpeechPriorityTier.COMPANION_CHAT.level) {
            return SilenceDecision.Suppress("Duplicate low-priority line within cooldown")
        }
        return SilenceDecision.Speak
    }

    fun recordSpoken(text: String, nowMs: Long) {
        lastNormalizedText = text.lowercase().trim()
        lastSpokenAtMs = nowMs
    }

    fun reset() {
        lastNormalizedText = ""
        lastSpokenAtMs = -10_000L
    }
}

/**
 * Pure-Kotlin autonomous emotion detector that infers Anya's natural emotional reaction
 * from what the user says, what action is being performed, or the time/event context.
 */
object AutonomousEmotionInference {
    fun inferFromText(rawText: String, fallback: AnyaEmotion = AnyaEmotion.CURIOUS): Pair<AnyaEmotion, String> {
        val q = rawText.trim().lowercase()
        if (q.isEmpty()) return fallback to "Calm idle state"

        return when {
            listOf("wow", "awesome", "amazing", "yay", "blast off", "3 2 1", "rocket", "let's go", "lets go", "party", "cool").any { it in q } ->
                AnyaEmotion.EXCITED to "Hyped by \"$rawText\""
            listOf("thank", "love", "sweet", "cute", "good job", "great", "best", "happy", "smile", "nice").any { it in q } ->
                AnyaEmotion.HAPPY to "Warm reaction to your words"
            listOf("haha", "lol", "funny", "joke", "trick", "sneaky", "tickle", "play").any { it in q } ->
                AnyaEmotion.PLAYFUL to "Playful vibe detected"
            listOf("sorry", "sad", "hurt", "cry", "miss", "bad day", "tired of", "upset").any { it in q } ->
                AnyaEmotion.SAD to "Empathetic response"
            listOf("shy", "blush", "embarrass", "cute", "pretty", "hide", "blanket", "secret").any { it in q } ->
                AnyaEmotion.SHY to "Feeling shy"
            listOf("careful", "danger", "delete", "reset", "warning", "stop", "scared", "afraid", "dizzy").any { it in q } ->
                AnyaEmotion.WORRIED to "Stay-safe alert mood"
            listOf("sleep", "good night", "goodnight", "bed", "nap", "yawn", "night").any { it in q } ->
                AnyaEmotion.SLEEPY to "Wind-down sleepy mood"
            listOf("what?!", "whoa", "no way", "oh!", "surpris", "omg", "stranger", "unbelievable").any { it in q } ->
                AnyaEmotion.SURPRISED to "Caught off guard!"
            listOf("did it", "finished", "nailed", "win", "won", "smart", "genius", "proud", "passed").any { it in q } ->
                AnyaEmotion.PROUD to "Proud of the result!"
            listOf("huh", "weird", "confus", "don't understand", "dont understand", "lost").any { it in q } ->
                AnyaEmotion.CONFUSED to "Thinking it through"
            listOf("open", "search", "find", "check", "fact", "why", "how", "what", "who", "where", "youtube", "chrome").any { it in q } ->
                AnyaEmotion.CURIOUS to "Curious about your task"
            else -> fallback to "Listening naturally"
        }
    }
}
