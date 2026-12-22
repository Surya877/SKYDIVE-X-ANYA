package com.example.voice_engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.example.animation_engine.RealTimeLipSyncBus
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.Locale

private const val TAG = "GeminiTtsProvider"
private const val DEFAULT_SAMPLE_RATE = 24_000
private const val SYNTHESIS_TIMEOUT_MS = 25_000L

/**
 * High-quality neural anime kid voice powered by Firebase AI Logic (`gemini-3.1-flash-tts-preview`).
 * Synthesizes warm, genuinely expressive human-like speech (NOT robotic pitch-shifted TTS),
 * plays 16-bit PCM smoothly via AudioTrack, and caches clips locally for instant offline replay.
 */
class GeminiTtsVoiceProvider(
    context: Context,
) : VoiceProvider {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Permanent app-private storage so Android never auto-evicts saved offline neural clips.
    private val cacheDir = File(appContext.filesDir, "anya_neural_voice_bank").apply { mkdirs() }
    private val legacyCacheDir = File(appContext.cacheDir, "anya_neural_tts_cache")

    init {
        migrateLegacyCacheIfPresent()
    }

    override val providerId: String = "gemini_neural_tts"
    override val providerName: String = "Sweet Neural Voice (Gemini TTS)"
    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        supportsStreaming = false,
        supportsPitchControl = false, // Natural neural acting handles warmth/youth without artificial pitch warp
        supportsSpeedControl = false,
        supportsVolumeControl = true,
        supportsPauseResume = true,
        supportsOfflineSynthesis = false, // Cached clips replay offline; new synthesis needs internet
        supportsWhisper = true,
        supportsVisemes = true,
        supportsCrossLanguageIdentity = true,
    )

    private val _playbackState = MutableStateFlow<VoicePlaybackState>(VoicePlaybackState.Idle)
    override val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    private val _currentEngineName = MutableStateFlow("Gemini 3.1 Flash TTS (Neural)")
    override val currentEngineName: StateFlow<String> = _currentEngineName.asStateFlow()

    private var activePlaybackJob: Job? = null
    private var activeAudioTrack: AudioTrack? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    @Volatile private var pausedPcmBytes: ByteArray? = null
    @Volatile private var pausedSampleRate: Int = DEFAULT_SAMPLE_RATE
    @Volatile private var pausedByteOffset: Int = 0
    @Volatile private var pausedSampleId: String = ""
    @Volatile private var pausedVoiceName: String = ""
    @Volatile private var pausedVolume: Float = 0.95f
    @Volatile private var pausedText: String = ""

    override suspend fun initialize(): Result<Unit> {
        _playbackState.value = VoicePlaybackState.Idle
        return Result.success(Unit)
    }

    @OptIn(PublicPreviewAPI::class)
    override suspend fun generateSpeech(request: SpeechRequest): Result<Long> {
        stopSpeech()
        val persona = request.neuralPersonaOverride ?: request.profile.neuralPersona
        val directive = EmotionMetadataParser.parse(request.text, fallbackEmotion = request.emotion)
        val effectiveEmotion = directive.emotion ?: request.emotion
        val effectiveIntensity = directive.intensity ?: request.emotionIntensity
        val cleanText = NaturalProsodyFormatter.cleanForNeuralTts(directive.spokenText)
        if (directive.silent || cleanText.isEmpty()) {
            _playbackState.value = VoicePlaybackState.Idle
            return Result.success(0L)
        }

        val voiceLabel = "${persona.displayName} · ${effectiveEmotion.label}"
        val startMs = SystemClock.elapsedRealtime()
        _playbackState.value = VoicePlaybackState.Preparing(request.sampleId, voiceLabel)

        return try {
            val lang = request.profile.activeLanguage
            val cacheFile = cacheFileFor(persona, request.profile.preset, effectiveEmotion, cleanText, lang)
            val reusableFile = if (cacheFile.exists() && cacheFile.length() > 100L) {
                cacheFile
            } else {
                findBestCachedFile(persona, request.profile.preset, effectiveEmotion, cleanText, lang)
            }
            val pcmAndRate: Pair<ByteArray, Int>
            val fromCache: Boolean

            if (reusableFile != null) {
                val cachedBytes = withContext(Dispatchers.IO) { reusableFile.readBytes() }
                pcmAndRate = parseAudioPayload(cachedBytes, "audio/L16;rate=$DEFAULT_SAMPLE_RATE")
                fromCache = true
            } else {
                val styleNote = styleDirectionFor(persona, request.profile.preset, effectiveEmotion, effectiveIntensity)
                val parsed = synthesizeAudio(
                    voiceId = persona.voiceId,
                    languageCode = lang.bcp47Tag,
                    styleNote = styleNote,
                    cleanText = cleanText,
                )
                withContext(Dispatchers.IO) {
                    // Save raw PCM bytes so replays work instantaneously even offline.
                    cacheFile.writeBytes(parsed.first)
                }
                pcmAndRate = parsed
                fromCache = false
            }

            val latencyMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            startPcmPlayback(
                pcmBytes = pcmAndRate.first,
                sampleRate = pcmAndRate.second,
                startOffset = 0,
                volume = request.profile.volume,
                sampleId = request.sampleId,
                voiceName = voiceLabel,
                text = cleanText,
                latencyMs = latencyMs,
                servedFromCache = fromCache,
                startedAtMs = startMs,
            )
            Result.success(latencyMs)
        } catch (e: TimeoutCancellationException) {
            val msg = "Neural voice timed out. Check connection or switch to Offline Local TTS."
            Log.e(TAG, msg, e)
            _playbackState.value = VoicePlaybackState.Error(msg)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseStoppedException) {
            val msg = "Cloud TTS safety filter blocked this line. Switch to On-Device (Kokoro/Piper) or rephrase the sentence."
            Log.w(TAG, "Gemini TTS stopped: ${e.message}", e)
            _playbackState.value = VoicePlaybackState.Error(msg)
            Result.failure(e)
        } catch (e: Exception) {
            val msg = "Neural voice error: ${e.localizedMessage ?: "Unavailable"}. You can switch to Offline Local TTS anytime."
            Log.e(TAG, "Gemini TTS failed", e)
            _playbackState.value = VoicePlaybackState.Error(msg)
            Result.failure(e)
        }
    }

    /**
     * Replays an exact permanently stored Sweet Neural clip with ZERO network calls.
     * Returns true if a matching clip was found and playback started.
     */
    suspend fun playCachedClipIfAvailable(request: SpeechRequest): Boolean {
        val persona = request.neuralPersonaOverride ?: request.profile.neuralPersona
        val directive = EmotionMetadataParser.parse(request.text, fallbackEmotion = request.emotion)
        val effectiveEmotion = directive.emotion ?: request.emotion
        val cleanText = NaturalProsodyFormatter.cleanForNeuralTts(directive.spokenText)
        if (directive.silent || cleanText.isEmpty()) return false

        val lang = request.profile.activeLanguage
        val clipFile = findBestCachedFile(persona, request.profile.preset, effectiveEmotion, cleanText, lang) ?: return false
        stopSpeech()
        val startMs = SystemClock.elapsedRealtime()
        val voiceLabel = "${persona.displayName} (Saved Offline)"
        val cachedBytes = withContext(Dispatchers.IO) { clipFile.readBytes() }
        val pcmAndRate = parseAudioPayload(cachedBytes, "audio/L16;rate=$DEFAULT_SAMPLE_RATE")
        val latencyMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)

        startPcmPlayback(
            pcmBytes = pcmAndRate.first,
            sampleRate = pcmAndRate.second,
            startOffset = 0,
            volume = request.profile.volume,
            sampleId = request.sampleId,
            voiceName = voiceLabel,
            text = cleanText,
            latencyMs = latencyMs,
            servedFromCache = true,
            startedAtMs = startMs,
        )
        return true
    }

    /**
     * Sequentially downloads and permanently saves the core Anya companion voice bank
     * in the chosen Sweet Neural persona + mood so Offline Local mode speaks identically.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun downloadCorePack(
        persona: NeuralVoicePersona,
        preset: VoiceStylePreset,
        onProgress: (completed: Int, total: Int, currentLine: String) -> Unit,
    ): Result<Int> {
        val phrases = CoreOfflineNeuralPhrases
        var newlySaved = 0
        return try {
            phrases.forEachIndexed { index, phrase ->
                val cleanText = NaturalProsodyFormatter.cleanForNeuralTts(phrase)
                val targetFile = cacheFileFor(persona, preset, AnyaEmotion.NEUTRAL, cleanText)
                val alreadySaved = findBestCachedFile(persona, preset, AnyaEmotion.NEUTRAL, cleanText) != null
                onProgress(index, phrases.size, cleanText)
                if (!alreadySaved) {
                    val styleNote = styleDirectionFor(persona, preset, AnyaEmotion.NEUTRAL, AnyaEmotion.NEUTRAL.defaultIntensity)
                    val parsed = synthesizeAudio(
                        voiceId = persona.voiceId,
                        languageCode = AnyaLanguage.ENGLISH.bcp47Tag,
                        styleNote = styleNote,
                        cleanText = cleanText,
                    )
                    withContext(Dispatchers.IO) {
                        targetFile.writeBytes(parsed.first)
                    }
                    newlySaved++
                }
            }
            onProgress(phrases.size, phrases.size, "Offline pack ready!")
            Result.success(newlySaved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Core offline neural pack download failed", e)
            Result.failure(e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun synthesizeAudio(
        voiceId: String,
        languageCode: String,
        styleNote: String,
        cleanText: String,
    ): Pair<ByteArray, Int> {
        val model = Firebase.ai.generativeModel(
            modelName = "gemini-3.1-flash-tts-preview",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(
                    voice = Voice(voiceId),
                    languageCode = languageCode,
                )
            },
        )
        val styledPrompt = "$styleNote\nTranscript:\n$cleanText"
        val response = try {
            withTimeout(SYNTHESIS_TIMEOUT_MS) {
                model.generateContent(styledPrompt)
            }
        } catch (e: ResponseStoppedException) {
            // Retry once with the bare transcript so style wording never causes a false-positive safety stop.
            Log.w(TAG, "Styled TTS prompt stopped (${e.message}); retrying with plain transcript.")
            withTimeout(SYNTHESIS_TIMEOUT_MS) {
                model.generateContent(cleanText)
            }
        }
        val inlinePart = response.candidates.firstOrNull()
            ?.content?.parts
            ?.filterIsInstance<InlineDataPart>()
            ?.firstOrNull()
            ?: throw IllegalStateException("Neural TTS returned no audio data. Try On-Device or Local TTS.")
        return parseAudioPayload(inlinePart.inlineData, inlinePart.mimeType)
    }

    override fun streamSpeech(request: SpeechRequest): Flow<SpeechChunkEvent> = flow {
        val result = generateSpeech(request)
        if (result.isSuccess) {
            emit(
                SpeechChunkEvent(
                    phraseIndex = 0,
                    totalPhrases = 1,
                    phraseText = request.text,
                    isSpeaking = true,
                    measuredLatencyMs = result.getOrNull(),
                )
            )
        }
    }

    private fun startPcmPlayback(
        pcmBytes: ByteArray,
        sampleRate: Int,
        startOffset: Int,
        volume: Float,
        sampleId: String,
        voiceName: String,
        text: String,
        latencyMs: Long,
        servedFromCache: Boolean,
        startedAtMs: Long,
    ) {
        activePlaybackJob?.cancel()
        activePlaybackJob = scope.launch {
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(4096)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()

                track.setVolume(volume.coerceIn(0.15f, 1.0f))
                activeAudioTrack = track

                pausedPcmBytes = pcmBytes
                pausedSampleRate = sampleRate
                pausedSampleId = sampleId
                pausedVoiceName = voiceName
                pausedVolume = volume
                pausedText = text
                pausedByteOffset = startOffset

                requestAudioFocus()
                track.play()

                _playbackState.value = VoicePlaybackState.Speaking(
                    sampleId = sampleId,
                    voiceName = voiceName,
                    activePhrase = text,
                    phraseIndex = 0,
                    totalPhrases = 1,
                    measuredLatencyMs = latencyMs,
                    servedFromCache = servedFromCache,
                )

                val chunkSize = 2048
                var offset = startOffset - (startOffset % 2)
                while (offset < pcmBytes.size) {
                    val toWrite = minOf(chunkSize, pcmBytes.size - offset)
                    val written = track.write(pcmBytes, offset, toWrite)
                    if (written <= 0) break
                    RealTimeLipSyncBus.pushPcmChunk(pcmBytes, offset, written)
                    offset += written
                    pausedByteOffset = offset
                }

                if (offset >= pcmBytes.size) {
                    val durationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(1L)
                    pausedPcmBytes = null
                    pausedByteOffset = 0
                    RealTimeLipSyncBus.reset()
                    abandonAudioFocus()
                    _playbackState.value = VoicePlaybackState.Completed(
                        sampleId = sampleId,
                        voiceName = voiceName,
                        measuredLatencyMs = latencyMs,
                        totalDurationMs = durationMs,
                        servedFromCache = servedFromCache,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AudioTrack playback failed", e)
                RealTimeLipSyncBus.reset()
                abandonAudioFocus()
                _playbackState.value = VoicePlaybackState.Error("Audio playback failed: ${e.localizedMessage}")
            } finally {
                try {
                    track?.pause()
                    track?.flush()
                    track?.release()
                } catch (_: Exception) {
                }
                if (activeAudioTrack === track) activeAudioTrack = null
            }
        }
    }

    override fun pauseSpeech() {
        val current = _playbackState.value
        if (current is VoicePlaybackState.Speaking && pausedPcmBytes != null) {
            activePlaybackJob?.cancel()
            try {
                activeAudioTrack?.pause()
            } catch (_: Exception) {
            }
            RealTimeLipSyncBus.reset()
            abandonAudioFocus()
            _playbackState.value = VoicePlaybackState.Paused(
                sampleId = pausedSampleId,
                voiceName = pausedVoiceName,
                resumeFromIndex = 0,
            )
        }
    }

    override fun resumeSpeech() {
        val bytes = pausedPcmBytes ?: return
        if (_playbackState.value !is VoicePlaybackState.Paused) return
        startPcmPlayback(
            pcmBytes = bytes,
            sampleRate = pausedSampleRate,
            startOffset = pausedByteOffset,
            volume = pausedVolume,
            sampleId = pausedSampleId,
            voiceName = pausedVoiceName,
            text = pausedText,
            latencyMs = 1L,
            servedFromCache = true,
            startedAtMs = SystemClock.elapsedRealtime(),
        )
    }

    override fun stopSpeech() {
        activePlaybackJob?.cancel()
        activePlaybackJob = null
        try {
            activeAudioTrack?.pause()
            activeAudioTrack?.flush()
            activeAudioTrack?.release()
        } catch (_: Exception) {
        } finally {
            activeAudioTrack = null
        }
        pausedPcmBytes = null
        pausedByteOffset = 0
        RealTimeLipSyncBus.reset()
        abandonAudioFocus()
        if (_playbackState.value !is VoicePlaybackState.Idle) {
            _playbackState.value = VoicePlaybackState.Idle
        }
    }

    override fun getSupportedLanguages(): List<Locale> = listOf(
        Locale.US,
        Locale.JAPAN,
        Locale.forLanguageTag("te-IN"),
    )

    override fun getAvailableVoices(): List<VoiceCandidate> {
        return NeuralVoicePersona.entries.mapIndexed { idx, persona ->
            VoiceCandidate(
                id = persona.voiceId,
                displayName = persona.displayName,
                localeTag = "en-US",
                regionLabel = "Neural English",
                qualityTier = QualityTier.VERY_HIGH,
                qualityScore = 500,
                isOfflineCapable = false,
                latencyLabel = "Cloud + Cached",
                recommendationScore = (98 - idx * 4).coerceAtLeast(80),
                recommendationReason = persona.vibe,
                enginePackage = "gemini-3.1-flash-tts-preview",
            )
        }
    }

    override fun release() {
        stopSpeech()
        scope.cancel()
    }

    fun getCacheSizeBytes(): Long = cacheDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun getCachedClipCount(): Int = cacheDir.listFiles()?.count { it.extension == "pcm" && it.length() > 100L } ?: 0

    fun hasCachedClip(
        persona: NeuralVoicePersona,
        preset: VoiceStylePreset,
        rawText: String,
        emotion: AnyaEmotion = AnyaEmotion.NEUTRAL,
    ): Boolean {
        val cleanText = NaturalProsodyFormatter.cleanForNeuralTts(
            EmotionMetadataParser.parse(rawText, emotion).spokenText
        )
        if (cleanText.isEmpty()) return false
        return findBestCachedFile(persona, preset, emotion, cleanText) != null
    }

    fun getCachedCorePhraseCount(persona: NeuralVoicePersona, preset: VoiceStylePreset): Int =
        CoreOfflineNeuralPhrases.count { hasCachedClip(persona, preset, it) }

    fun clearCache() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun findBestCachedFile(
        persona: NeuralVoicePersona,
        preset: VoiceStylePreset,
        emotion: AnyaEmotion,
        cleanText: String,
        language: AnyaLanguage = AnyaLanguage.ENGLISH,
    ): File? {
        val exactEmotion = cacheFileFor(persona, preset, emotion, cleanText, language)
        if (exactEmotion.exists() && exactEmotion.length() > 100L) return exactEmotion
        // Backwards compatibility with Phase 1 clips saved without emotion tag.
        if (language == AnyaLanguage.ENGLISH && emotion == AnyaEmotion.NEUTRAL) {
            val legacyNeutral = legacyCacheFileFor(persona, preset, cleanText)
            if (legacyNeutral.exists() && legacyNeutral.length() > 100L) return legacyNeutral
            for (altPreset in VoiceStylePreset.entries) {
                val alt = legacyCacheFileFor(persona, altPreset, cleanText)
                if (alt.exists() && alt.length() > 100L) return alt
            }
        }
        // Fallback: same persona + exact text under any saved mood preset.
        for (altPreset in VoiceStylePreset.entries) {
            val alt = cacheFileFor(persona, altPreset, emotion, cleanText, language)
            if (alt.exists() && alt.length() > 100L) return alt
        }
        return null
    }

    private fun migrateLegacyCacheIfPresent() {
        try {
            if (!legacyCacheDir.exists()) return
            legacyCacheDir.listFiles()?.forEach { oldFile ->
                if (oldFile.isFile && oldFile.extension == "pcm") {
                    val dest = File(cacheDir, oldFile.name)
                    if (!dest.exists()) {
                        oldFile.copyTo(dest, overwrite = false)
                    }
                    oldFile.delete()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Legacy TTS cache migration skipped", e)
        }
    }

    private fun styleDirectionFor(
        persona: NeuralVoicePersona,
        preset: VoiceStylePreset,
        emotion: AnyaEmotion,
        intensity: Float,
    ): String {
        val moodHint = when (preset) {
            VoiceStylePreset.SWEET_KID -> "Bright, cheerful, upbeat animated delivery."
            VoiceStylePreset.WARM_NATURAL -> "Warm, calm, friendly natural pacing."
            VoiceStylePreset.PLAYFUL_SPARK -> "Lively, cheerful, energetic sparkle."
            VoiceStylePreset.SOFT_COMPANION -> "Soft, calm, quiet storytelling tone."
            VoiceStylePreset.CUSTOM -> "Warm, natural, friendly delivery."
        }
        val intensityWord = when {
            intensity >= 0.85f -> "clear"
            intensity >= 0.55f -> "moderate"
            else -> "subtle"
        }
        return "${persona.deliveryNote} $moodHint Expression ($intensityWord ${emotion.label.lowercase(Locale.US)}): ${emotion.neuralActingDirection}"
    }

    private fun parseAudioPayload(bytes: ByteArray, mimeType: String?): Pair<ByteArray, Int> {
        val rateFromMime = Regex("rate=(\\d+)").find(mimeType.orEmpty())
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        // If response includes a WAV RIFF header (44 bytes), strip it safely so AudioTrack plays clean PCM.
        val isWav = bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        if (isWav) {
            val wavRate = (bytes[24].toInt() and 0xFF) or
                ((bytes[25].toInt() and 0xFF) shl 8) or
                ((bytes[26].toInt() and 0xFF) shl 16) or
                ((bytes[27].toInt() and 0xFF) shl 24)
            return bytes.copyOfRange(44, bytes.size) to (if (wavRate in 8000..48000) wavRate else DEFAULT_SAMPLE_RATE)
        }
        return bytes to (rateFromMime ?: DEFAULT_SAMPLE_RATE)
    }

    private fun cacheFileFor(
        persona: NeuralVoicePersona,
        preset: VoiceStylePreset,
        emotion: AnyaEmotion,
        text: String,
        language: AnyaLanguage = AnyaLanguage.ENGLISH,
    ): File {
        val key = if (language == AnyaLanguage.ENGLISH) {
            "${persona.voiceId}|${preset.name}|${emotion.name}|$text"
        } else {
            "${language.bcp47Tag}|${persona.voiceId}|${preset.name}|${emotion.name}|$text"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hash = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(cacheDir, "$hash.pcm")
    }

    private fun legacyCacheFileFor(persona: NeuralVoicePersona, preset: VoiceStylePreset, text: String): File {
        val key = "${persona.voiceId}|${preset.name}|$text"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hash = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(cacheDir, "$hash.pcm")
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
}
