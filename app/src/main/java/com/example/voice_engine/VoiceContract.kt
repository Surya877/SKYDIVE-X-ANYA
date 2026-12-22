package com.example.voice_engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

enum class VoiceEngineMode(val label: String, val badge: String) {
    NEURAL_GEMINI("Sweet Neural", "GEMINI"),
    ON_DEVICE_NEURAL("On-Device", "KOKORO/PIPER"),
    OFFLINE_ANDROID("Local TTS", "ANDROID"),
}

/**
 * Curated expressive youthful female Gemini TTS voices (via Firebase AI Logic).
 */
enum class NeuralVoicePersona(
    val voiceId: String,
    val displayName: String,
    val vibe: String,
    val deliveryNote: String,
) {
    LEDA(
        voiceId = "Leda",
        displayName = "Leda · Sweet Kid",
        vibe = "Youthful, bright, cheerful smile",
        deliveryNote = "Read aloud in a bright, upbeat, friendly animated voice with a warm smile and clear, lively pronunciation.",
    ),
    ZEPHYR(
        voiceId = "Zephyr",
        displayName = "Zephyr · Bubbly Bright",
        vibe = "Lively, bouncy, playful anime energy",
        deliveryNote = "Read aloud in a lively, cheerful, energetic animated voice with sparkling enthusiasm and natural warmth.",
    ),
    AOEDE(
        voiceId = "Aoede",
        displayName = "Aoede · Warm & Gentle",
        vibe = "Soft, kind, cozy storytelling tone",
        deliveryNote = "Read aloud in a gentle, warm, friendly storytelling voice with clear articulation and relaxed pleasant pacing.",
    ),
    CALLIRRHOE(
        voiceId = "Callirrhoe",
        displayName = "Callirrhoe · Playful Soft",
        vibe = "Relaxed, cute, lighthearted tone",
        deliveryNote = "Read aloud in a lighthearted, cheerful, expressive animated voice with natural conversational timing.",
    ),
}

data class ProviderCapabilities(
    val supportsStreaming: Boolean,
    val supportsPitchControl: Boolean,
    val supportsSpeedControl: Boolean,
    val supportsVolumeControl: Boolean,
    val supportsPauseResume: Boolean,
    val supportsOfflineSynthesis: Boolean,
    val supportsWhisper: Boolean,
    val supportsVisemes: Boolean,
    val supportsCrossLanguageIdentity: Boolean,
)

data class VoiceCandidate(
    val id: String,
    val displayName: String,
    val localeTag: String,
    val regionLabel: String,
    val qualityTier: QualityTier,
    val qualityScore: Int,
    val isOfflineCapable: Boolean,
    val latencyLabel: String,
    val recommendationScore: Int,
    val recommendationReason: String,
    val enginePackage: String,
)

enum class QualityTier(val label: String) {
    VERY_HIGH("Studio / Neural"),
    HIGH("High Quality"),
    NORMAL("Standard"),
    LOW("Compact"),
}

enum class VoiceStylePreset(
    val label: String,
    val description: String,
    val pitch: Float,
    val speechRate: Float,
    val volume: Float,
    val pauseScale: Float,
) {
    SWEET_KID(
        label = "Sweet Kid",
        description = "Bright, cute, youthful warmth with flowing natural phrasing",
        pitch = 1.24f,
        speechRate = 1.04f,
        volume = 0.96f,
        pauseScale = 0.85f,
    ),
    WARM_NATURAL(
        label = "Warm & Sweet",
        description = "Gentle friendly girl tone pleasant for long conversations",
        pitch = 1.14f,
        speechRate = 0.98f,
        volume = 0.95f,
        pauseScale = 0.95f,
    ),
    PLAYFUL_SPARK(
        label = "Playful Spark",
        description = "Bouncier energy and lively cheerful rhythm",
        pitch = 1.32f,
        speechRate = 1.08f,
        volume = 0.96f,
        pauseScale = 0.80f,
    ),
    SOFT_COMPANION(
        label = "Soft & Cozy",
        description = "Quiet sweet bedtime-friendly cadence",
        pitch = 1.08f,
        speechRate = 0.93f,
        volume = 0.86f,
        pauseScale = 1.08f,
    ),
    CUSTOM(
        label = "Custom",
        description = "Fine-tuned manually to your exact ear",
        pitch = 1.24f,
        speechRate = 1.04f,
        volume = 0.96f,
        pauseScale = 0.85f,
    ),
}

data class VoiceProfile(
    val engineMode: VoiceEngineMode = VoiceEngineMode.NEURAL_GEMINI,
    val neuralPersona: NeuralVoicePersona = NeuralVoicePersona.LEDA,
    val voiceId: String = "",
    val voiceDisplayName: String = "Leda · Sweet Kid",
    val localeTag: String = "en-US",
    val preset: VoiceStylePreset = VoiceStylePreset.SWEET_KID,
    val pitch: Float = VoiceStylePreset.SWEET_KID.pitch,
    val speechRate: Float = VoiceStylePreset.SWEET_KID.speechRate,
    val volume: Float = VoiceStylePreset.SWEET_KID.volume,
    val naturalPausingEnabled: Boolean = true,
    val softenPunctuationEnabled: Boolean = true,
    val pauseScale: Float = VoiceStylePreset.SWEET_KID.pauseScale,
    val preferCachedNeuralOffline: Boolean = true,
    val sherpaModelId: String = LocalNeuralModelCatalog.KOKORO_MULTI_LANG_INT8.id,
    val sherpaSpeakerId: Int = 3, // af_heart (sweetest warm Kokoro v1.0 voice)
    val activeLanguage: AnyaLanguage = AnyaLanguage.ENGLISH,
    val savedAtMillis: Long = 0L,
)

data class EnglishPreviewSample(
    val id: String,
    val title: String,
    val focusTag: String,
    val text: String,
)

val StandardEnglishSamples = listOf(
    EnglishPreviewSample(
        id = "primary_greeting",
        title = "Sweet Greeting",
        focusTag = "Identity",
        text = "Hi there! What are we doing today?",
    ),
    EnglishPreviewSample(
        id = "warmth_check",
        title = "Happy Welcome",
        focusTag = "Warmth",
        text = "Oh, I'm so happy to see you! Let's do something fun together.",
    ),
    EnglishPreviewSample(
        id = "playful_timing",
        title = "Playful Idea",
        focusTag = "Rhythm",
        text = "Wait a second! Did you see that? Okay, I just had a really fun idea!",
    ),
    EnglishPreviewSample(
        id = "clarity_check",
        title = "Morning Clarity",
        focusTag = "Clarity",
        text = "Good morning! It is Tuesday at seven thirty, and everything is ready for you.",
    ),
)

/**
 * Curated everyday companion lines saved permanently into the Offline Neural Voice Bank
 * so Offline Local mode can replay the exact same Gemini Sweet Neural voice with zero internet.
 */
val CoreOfflineNeuralPhrases: List<String> = (
    StandardEnglishSamples.map { it.text } + listOf(
        "Okay! I'm right here whenever you need me.",
        "Got it! Let me handle that for you right now.",
        "Yay! All done! Everything worked out great.",
        "Hmm, let me think about that for just a second.",
        "Oops, something went a little wrong. Want me to try again?",
        "Good night! Sleep well, and I'll be right here in the morning.",
        "Welcome back! I missed hanging out with you.",
        "Ooh, that sounds really cool! Tell me more!",
        "Sure thing! Just give me one tiny moment.",
        "Wait a second, I'm checking that for you now.",
        "You did awesome today! Take a little break, okay?",
        "I couldn't reach the internet, so I'm using my saved voice right now.",
    )
).distinct()

data class SpeechRequest(
    val text: String,
    val sampleId: String = "custom",
    val profile: VoiceProfile,
    val voiceOverride: VoiceCandidate? = null,
    val neuralPersonaOverride: NeuralVoicePersona? = null,
    val emotion: AnyaEmotion = AnyaEmotion.NEUTRAL,
    val previousEmotion: AnyaEmotion = AnyaEmotion.NEUTRAL,
    val emotionIntensity: Float = AnyaEmotion.NEUTRAL.defaultIntensity,
    val priority: SpeechPriorityTier = SpeechPriorityTier.USER_DIRECT,
)

data class SpeechChunkEvent(
    val phraseIndex: Int,
    val totalPhrases: Int,
    val phraseText: String,
    val isSpeaking: Boolean,
    val measuredLatencyMs: Long? = null,
)

sealed interface VoicePlaybackState {
    data object Initializing : VoicePlaybackState
    data object Idle : VoicePlaybackState
    data class Preparing(val sampleId: String, val voiceName: String) : VoicePlaybackState
    data class Speaking(
        val sampleId: String,
        val voiceName: String,
        val activePhrase: String,
        val phraseIndex: Int,
        val totalPhrases: Int,
        val measuredLatencyMs: Long,
        val servedFromCache: Boolean = false,
    ) : VoicePlaybackState
    data class Paused(val sampleId: String, val voiceName: String, val resumeFromIndex: Int) : VoicePlaybackState
    data class Completed(
        val sampleId: String,
        val voiceName: String,
        val measuredLatencyMs: Long,
        val totalDurationMs: Long,
        val servedFromCache: Boolean = false,
    ) : VoicePlaybackState
    data class Error(val message: String) : VoicePlaybackState
}

interface VoiceProvider {
    val providerId: String
    val providerName: String
    val capabilities: ProviderCapabilities
    val playbackState: StateFlow<VoicePlaybackState>
    val currentEngineName: StateFlow<String>

    suspend fun initialize(): Result<Unit>
    suspend fun generateSpeech(request: SpeechRequest): Result<Long>
    fun streamSpeech(request: SpeechRequest): Flow<SpeechChunkEvent>
    fun stopSpeech()
    fun pauseSpeech()
    fun resumeSpeech()
    fun getSupportedLanguages(): List<Locale>
    fun getAvailableVoices(): List<VoiceCandidate>
    fun release()
}
