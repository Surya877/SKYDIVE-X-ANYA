package com.example.voice_engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.animation_engine.RealTimeLipSyncBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID

private const val TAG = "EnglishTtsProvider"

/**
 * Phase 1 English MVP VoiceProvider powered by the device's Android TextToSpeech engine.
 * Prioritizes natural prosody, phrase pacing, AudioFocus, honest offline detection,
 * instant interruption, and real latency measurement.
 */
class EnglishTtsVoiceProvider(
    context: Context,
) : VoiceProvider {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val initMutex = Mutex()

    override val providerId: String = "android_local_tts"
    override val providerName: String = "Android Local TTS (English MVP)"
    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        supportsStreaming = false,
        supportsPitchControl = true,
        supportsSpeedControl = true,
        supportsVolumeControl = true,
        supportsPauseResume = true,
        supportsOfflineSynthesis = true,
        supportsWhisper = false,
        supportsVisemes = false,
        supportsCrossLanguageIdentity = false,
    )

    private val _playbackState = MutableStateFlow<VoicePlaybackState>(VoicePlaybackState.Initializing)
    override val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    private val _currentEngineName = MutableStateFlow("Detecting TTS engine...")
    override val currentEngineName: StateFlow<String> = _currentEngineName.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var rawVoicesById: Map<String, Voice> = emptyMap()
    private var cachedEnglishVoices: List<VoiceCandidate> = emptyList()
    private var audioFocusRequest: AudioFocusRequest? = null

    // Pause / Resume tracking state for phrase-level playback.
    private var activeRunId: String = ""
    private var activeSampleId: String = ""
    private var activeVoiceName: String = ""
    private var activeProfile: VoiceProfile? = null
    private var activeVoiceOverride: VoiceCandidate? = null
    private var activePhrases: List<SpokenPhrase> = emptyList()
    private var currentPhraseIndex: Int = 0
    private var speakCalledAtMs: Long = 0L
    private var measuredLatencyMs: Long = 0L
    private var firstChunkStarted = false

    private var chunkListener: ((SpeechChunkEvent) -> Unit)? = null

    override suspend fun initialize(): Result<Unit> = initMutex.withLock {
        if (isInitialized && tts != null) {
            refreshVoicesLocked()
            return Result.success(Unit)
        }
        _playbackState.value = VoicePlaybackState.Initializing
        val deferred = CompletableDeferred<Int>()
        try {
            val engine = TextToSpeech(appContext) { status ->
                deferred.complete(status)
            }
            val status = deferred.await()
            if (status == TextToSpeech.SUCCESS) {
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setOnUtteranceProgressListener(progressListener)
                tts = engine
                isInitialized = true
                val defaultEngine = engine.defaultEngine.orEmpty()
                _currentEngineName.value = defaultEngine.ifBlank { "Android Default TTS" }
                refreshVoicesLocked()
                _playbackState.value = VoicePlaybackState.Idle
                Result.success(Unit)
            } else {
                engine.shutdown()
                val msg = "Android TextToSpeech failed to initialize (status $status). Check device TTS settings."
                _playbackState.value = VoicePlaybackState.Error(msg)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Android TTS", e)
            val msg = e.localizedMessage ?: "Unable to access Android TextToSpeech on this device."
            _playbackState.value = VoicePlaybackState.Error(msg)
            Result.failure(e)
        }
    }

    fun refreshVoices(): List<VoiceCandidate> {
        return refreshVoicesLocked()
    }

    fun getInstalledLanguageCounts(): Map<AnyaLanguage, Int> {
        val raw = rawVoicesById.values
        return AnyaLanguage.entries.associateWith { lang ->
            raw.count { voice ->
                voice.locale?.language?.equals(lang.isoCode, ignoreCase = true) == true
            }
        }
    }

    private fun findBestRawVoiceForLanguage(lang: AnyaLanguage): Voice? {
        return rawVoicesById.values
            .filter { it.locale?.language?.equals(lang.isoCode, ignoreCase = true) == true }
            .sortedByDescending { v ->
                val offlineBonus = if (!v.isNetworkConnectionRequired) 100 else 0
                offlineBonus + v.quality
            }
            .firstOrNull()
    }

    private fun refreshVoicesLocked(): List<VoiceCandidate> {
        val engine = tts ?: return emptyList()
        val raw = try {
            engine.voices.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read TTS voices", e)
            emptySet()
        }
        val enginePkg = engine.defaultEngine.orEmpty().ifBlank { "android.tts" }
        _currentEngineName.value = friendlyEngineName(enginePkg)
        rawVoicesById = raw.associateBy { it.name }
        cachedEnglishVoices = VoiceQualityRanker.rankEnglishVoices(raw, enginePkg)
        return cachedEnglishVoices
    }

    override suspend fun generateSpeech(request: SpeechRequest): Result<Long> {
        val initResult = if (!isInitialized || tts == null) initialize() else Result.success(Unit)
        if (initResult.isFailure) return Result.failure(initResult.exceptionOrNull()!!)

        val engine = tts ?: return Result.failure(IllegalStateException("TTS engine unavailable."))
        stopSpeech()

        val directive = EmotionMetadataParser.parse(request.text, fallbackEmotion = request.emotion)
        val effectiveEmotion = directive.emotion ?: request.emotion
        val effectiveIntensity = directive.intensity ?: request.emotionIntensity
        if (directive.silent || directive.spokenText.isBlank()) {
            _playbackState.value = VoicePlaybackState.Idle
            return Result.success(0L)
        }

        val blended = SmoothEmotionTransition.blend(
            baseProfile = request.profile,
            from = request.previousEmotion,
            to = effectiveEmotion,
            intensity = effectiveIntensity,
            progress = 1f,
        )

        val phrases = NaturalProsodyFormatter.format(
            rawText = directive.spokenText,
            naturalPausingEnabled = request.profile.naturalPausingEnabled,
            softenPunctuationEnabled = request.profile.softenPunctuationEnabled,
            pauseScale = blended.pauseScale,
        )
        if (phrases.isEmpty()) {
            return Result.failure(IllegalArgumentException("Preview text cannot be empty."))
        }

        val lang = request.profile.activeLanguage
        val nonEnglishRawVoice = if (lang != AnyaLanguage.ENGLISH) {
            findBestRawVoiceForLanguage(lang)
                ?: run {
                    val msg = "No local ${lang.displayName} (${lang.bcp47Tag}) voice is installed on this device. Tap 'Install Japanese / Telugu Device Voices' or use Sweet Neural (Gemini)."
                    _playbackState.value = VoicePlaybackState.Error(msg)
                    return Result.failure(IllegalStateException(msg))
                }
        } else {
            null
        }

        val targetCandidate = if (lang == AnyaLanguage.ENGLISH) {
            request.voiceOverride
                ?: cachedEnglishVoices.firstOrNull { it.id == request.profile.voiceId }
                ?: cachedEnglishVoices.firstOrNull()
        } else {
            null
        }

        val appliedVoiceName = if (nonEnglishRawVoice != null) {
            "${lang.displayName} Local (${nonEnglishRawVoice.name.takeLast(12)}) · ${effectiveEmotion.label}"
        } else {
            "${targetCandidate?.displayName ?: "System Default English"} · ${effectiveEmotion.label}"
        }
        val adjustedProfile = request.profile.copy(
            pitch = blended.pitch,
            speechRate = blended.speechRate,
            volume = blended.volume,
            pauseScale = blended.pauseScale,
        )
        if (nonEnglishRawVoice != null) {
            engine.voice = nonEnglishRawVoice
            engine.setPitch(adjustedProfile.pitch.coerceIn(0.85f, 1.50f))
            engine.setSpeechRate(adjustedProfile.speechRate.coerceIn(0.75f, 1.30f))
        } else {
            applyVoiceAndProsody(engine, targetCandidate, adjustedProfile)
        }

        activeRunId = UUID.randomUUID().toString()
        activeSampleId = request.sampleId
        activeVoiceName = appliedVoiceName
        activeProfile = adjustedProfile
        activeVoiceOverride = targetCandidate
        activePhrases = phrases
        currentPhraseIndex = 0
        measuredLatencyMs = 0L
        firstChunkStarted = false

        requestAudioFocus()
        _playbackState.value = VoicePlaybackState.Preparing(request.sampleId, appliedVoiceName)
        speakCalledAtMs = SystemClock.elapsedRealtime()
        enqueuePhrases(engine, startIndex = 0, runId = activeRunId, volume = blended.volume)
        return Result.success(0L)
    }

    override fun streamSpeech(request: SpeechRequest): Flow<SpeechChunkEvent> = callbackFlow {
        chunkListener = { event -> trySend(event) }
        val result = generateSpeech(request)
        if (result.isFailure) {
            close(result.exceptionOrNull())
        }
        awaitClose {
            chunkListener = null
        }
    }

    override fun stopSpeech() {
        activeRunId = ""
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS", e)
        }
        RealTimeLipSyncBus.reset()
        abandonAudioFocus()
        if (isInitialized) {
            _playbackState.value = VoicePlaybackState.Idle
        }
    }

    override fun pauseSpeech() {
        val current = _playbackState.value
        if (current is VoicePlaybackState.Speaking || current is VoicePlaybackState.Preparing) {
            activeRunId = ""
            try {
                tts?.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Error pausing TTS", e)
            }
            RealTimeLipSyncBus.reset()
            abandonAudioFocus()
            _playbackState.value = VoicePlaybackState.Paused(
                sampleId = activeSampleId,
                voiceName = activeVoiceName,
                resumeFromIndex = currentPhraseIndex.coerceIn(0, (activePhrases.size - 1).coerceAtLeast(0)),
            )
        }
    }

    override fun resumeSpeech() {
        val paused = _playbackState.value as? VoicePlaybackState.Paused ?: return
        val engine = tts ?: return
        val profile = activeProfile ?: return
        if (activePhrases.isEmpty()) return

        applyVoiceAndProsody(engine, activeVoiceOverride, profile)
        activeRunId = UUID.randomUUID().toString()
        requestAudioFocus()
        speakCalledAtMs = SystemClock.elapsedRealtime()
        firstChunkStarted = false
        enqueuePhrases(
            engine = engine,
            startIndex = paused.resumeFromIndex,
            runId = activeRunId,
            volume = profile.volume,
        )
    }

    override fun getSupportedLanguages(): List<Locale> {
        val engine = tts ?: return listOf(Locale.US)
        return try {
            engine.availableLanguages.orEmpty()
                .filter { it.language.equals("en", ignoreCase = true) }
                .distinctBy { it.toLanguageTag() }
                .sortedBy { it.displayName }
        } catch (e: Exception) {
            listOf(Locale.US)
        }
    }

    override fun getAvailableVoices(): List<VoiceCandidate> = cachedEnglishVoices

    override fun release() {
        stopSpeech()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TTS", e)
        } finally {
            tts = null
            isInitialized = false
        }
    }

    private fun applyVoiceAndProsody(
        engine: TextToSpeech,
        candidate: VoiceCandidate?,
        profile: VoiceProfile,
    ) {
        val voiceObj = candidate?.let { rawVoicesById[it.id] }
        if (voiceObj != null) {
            engine.voice = voiceObj
        } else {
            val locale = Locale.forLanguageTag(profile.localeTag.ifBlank { "en-US" })
            engine.language = locale
        }
        // Keep pitch and rate within natural human comfort bounds (avoid shrill robotic distortion).
        engine.setPitch(profile.pitch.coerceIn(0.85f, 1.50f))
        engine.setSpeechRate(profile.speechRate.coerceIn(0.75f, 1.30f))
    }

    private fun enqueuePhrases(
        engine: TextToSpeech,
        startIndex: Int,
        runId: String,
        volume: Float,
    ) {
        for (idx in startIndex until activePhrases.size) {
            val phrase = activePhrases[idx]
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0.1f, 1.0f))
            }
            val queueMode = if (idx == startIndex) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = "$runId::$idx::${activePhrases.size}"
            engine.speak(phrase.text, queueMode, params, utteranceId)

            if (phrase.pauseAfterMs > 0L) {
                engine.playSilentUtterance(
                    phrase.pauseAfterMs,
                    TextToSpeech.QUEUE_ADD,
                    "$runId::pause::$idx",
                )
            }
        }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val parts = utteranceId?.split("::") ?: return
            if (parts.size < 3 || parts[0] != activeRunId || parts[1] == "pause") return
            val idx = parts[1].toIntOrNull() ?: return
            val total = parts[2].toIntOrNull() ?: activePhrases.size
            currentPhraseIndex = idx
            if (!firstChunkStarted) {
                firstChunkStarted = true
                measuredLatencyMs = (SystemClock.elapsedRealtime() - speakCalledAtMs).coerceAtLeast(1L)
            }
            val phraseText = activePhrases.getOrNull(idx)?.text.orEmpty()
            RealTimeLipSyncBus.pushFallbackPulse(0.62f)
            _playbackState.value = VoicePlaybackState.Speaking(
                sampleId = activeSampleId,
                voiceName = activeVoiceName,
                activePhrase = phraseText,
                phraseIndex = idx,
                totalPhrases = total,
                measuredLatencyMs = measuredLatencyMs,
            )
            chunkListener?.invoke(
                SpeechChunkEvent(
                    phraseIndex = idx,
                    totalPhrases = total,
                    phraseText = phraseText,
                    isSpeaking = true,
                    measuredLatencyMs = measuredLatencyMs,
                )
            )
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (utteranceId == null || !utteranceId.startsWith(activeRunId)) return
            val span = (end - start).coerceIn(1, 10)
            val energy = (0.32f + (span / 10f) * 0.52f).coerceIn(0.25f, 0.88f)
            RealTimeLipSyncBus.pushFallbackPulse(energy)
        }

        override fun onDone(utteranceId: String?) {
            val parts = utteranceId?.split("::") ?: return
            if (parts.size < 3 || parts[0] != activeRunId || parts[1] == "pause") return
            val idx = parts[1].toIntOrNull() ?: return
            val total = parts[2].toIntOrNull() ?: activePhrases.size
            if (idx >= total - 1) {
                val totalDuration = (SystemClock.elapsedRealtime() - speakCalledAtMs).coerceAtLeast(1L)
                RealTimeLipSyncBus.reset()
                abandonAudioFocus()
                _playbackState.value = VoicePlaybackState.Completed(
                    sampleId = activeSampleId,
                    voiceName = activeVoiceName,
                    measuredLatencyMs = measuredLatencyMs,
                    totalDurationMs = totalDuration,
                )
                chunkListener?.invoke(
                    SpeechChunkEvent(
                        phraseIndex = idx,
                        totalPhrases = total,
                        phraseText = "",
                        isSpeaking = false,
                        measuredLatencyMs = measuredLatencyMs,
                    )
                )
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            handleUtteranceError(utteranceId, "Speech synthesis error occurred.")
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            handleUtteranceError(utteranceId, "Speech synthesis error (code $errorCode). Try a local offline voice.")
        }
    }

    private fun handleUtteranceError(utteranceId: String?, fallbackMessage: String) {
        if (utteranceId == null || !utteranceId.startsWith(activeRunId)) return
        RealTimeLipSyncBus.reset()
        abandonAudioFocus()
        _playbackState.value = VoicePlaybackState.Error(fallbackMessage)
    }

    private fun requestAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request failed", e)
        }
    }

    private fun abandonAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus abandon failed", e)
        }
    }

    private fun friendlyEngineName(pkg: String): String = when {
        "google.android.tts" in pkg -> "Google Speech Services"
        "samsung" in pkg -> "Samsung TTS"
        "vivo" in pkg -> "Vivo Speech Engine"
        else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}
