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
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val TAG = "SherpaOnnxVoiceProvider"

/**
 * 100% offline generative neural TTS powered by bundled `sherpa-onnx-2.0.4.aar`.
 * Supports Kokoro-82M INT8 (`af_heart`, `af_bella`, `af_aoede`, `af_sky`) and Piper VITS
 * models (`amy`, `hfc_female`) synthesized directly on-device with ZERO internet!
 */
class SherpaOnnxVoiceProvider(
    context: Context,
) : VoiceProvider {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineMutex = Mutex()

    val installer = TarBz2ModelInstaller(File(appContext.filesDir, "sherpa_tts_models"))

    override val providerId: String = "sherpa_onnx_offline_neural"
    override val providerName: String = "On-Device Neural (Kokoro / Piper)"
    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        supportsStreaming = false,
        supportsPitchControl = false, // Natural open-weight neural model (no metallic pitch shifting)
        supportsSpeedControl = true,
        supportsVolumeControl = true,
        supportsPauseResume = true,
        supportsOfflineSynthesis = true, // 100% offline for ANY brand-new sentence!
        supportsWhisper = false,
        supportsVisemes = true,
        supportsCrossLanguageIdentity = false,
    )

    private val _playbackState = MutableStateFlow<VoicePlaybackState>(VoicePlaybackState.Idle)
    override val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    private val _currentEngineName = MutableStateFlow("sherpa-onnx v2.0.4 (No model installed)")
    override val currentEngineName: StateFlow<String> = _currentEngineName.asStateFlow()

    private var activeTts: OfflineTts? = null
    private var loadedModelId: String? = null

    private var activePlaybackJob: Job? = null
    private var activeAudioTrack: AudioTrack? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    @Volatile private var pausedPcmBytes: ByteArray? = null
    @Volatile private var pausedSampleRate: Int = 24_000
    @Volatile private var pausedByteOffset: Int = 0
    @Volatile private var pausedSampleId: String = ""
    @Volatile private var pausedVoiceName: String = ""
    @Volatile private var pausedVolume: Float = 0.96f
    @Volatile private var pausedText: String = ""

    override suspend fun initialize(): Result<Unit> {
        val installed = LocalNeuralModelCatalog.allModels.firstOrNull { installer.isModelInstalled(it) }
        _currentEngineName.value = if (installed != null) {
            "sherpa-onnx · ${installed.displayName}"
        } else {
            "sherpa-onnx v2.0.4 (Download model below)"
        }
        _playbackState.value = VoicePlaybackState.Idle
        return Result.success(Unit)
    }

    fun getInstalledModelIds(): Set<String> =
        LocalNeuralModelCatalog.allModels
            .filter { installer.isModelInstalled(it) }
            .map { it.id }
            .toSet()

    fun getInstalledSizeBytes(modelId: String): Long =
        installer.installedSizeBytes(LocalNeuralModelCatalog.byId(modelId))

    suspend fun deleteModel(modelId: String) = engineMutex.withLock {
        stopSpeech()
        if (loadedModelId == modelId) {
            try {
                activeTts?.release()
            } catch (_: Exception) {
            }
            activeTts = null
            loadedModelId = null
        }
        installer.deleteModel(LocalNeuralModelCatalog.byId(modelId))
        initialize()
    }

    private suspend fun ensureModelLoaded(spec: LocalNeuralModelSpec): Result<OfflineTts> =
        engineMutex.withLock {
            if (loadedModelId == spec.id && activeTts != null) {
                return@withLock Result.success(activeTts!!)
            }
            if (!installer.isModelInstalled(spec)) {
                return@withLock Result.failure(
                    IllegalStateException("${spec.displayName} is not downloaded yet. Tap Download in the On-Device Neural card.")
                )
            }

            withContext(Dispatchers.IO) {
                try {
                    activeTts?.release()
                    activeTts = null
                    loadedModelId = null

                    val modelDir = installer.modelDirFor(spec)
                    val onnxFile = modelDir.walkTopDown()
                        .filter { it.isFile && it.extension == "onnx" && it.length() > 1_000_000L }
                        .sortedByDescending { if ("int8" in it.name) 2 else 1 }
                        .firstOrNull()
                        ?: throw IllegalStateException("No ONNX model file found inside ${spec.folderName}.")
                    val tokensFile = File(modelDir, "tokens.txt")
                    val espeakDir = File(modelDir, "espeak-ng-data")
                    val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

                    val modelConfig = when (spec.architecture) {
                        SherpaModelArchitecture.KOKORO -> {
                            val voicesFile = File(modelDir, "voices.bin")
                            val lexiconUs = File(modelDir, "lexicon-us-en.txt")
                            val dictDir = File(modelDir, "dict")
                            OfflineTtsModelConfig(
                                kokoro = OfflineTtsKokoroModelConfig(
                                    model = onnxFile.absolutePath,
                                    voices = voicesFile.absolutePath,
                                    tokens = tokensFile.absolutePath,
                                    dataDir = if (espeakDir.exists()) espeakDir.absolutePath else "",
                                    lexicon = if (lexiconUs.exists()) lexiconUs.absolutePath else "",
                                    lang = "en-us",
                                    dictDir = if (dictDir.exists()) dictDir.absolutePath else "",
                                    lengthScale = 1.0f,
                                ),
                                numThreads = numThreads,
                                debug = false,
                                provider = "cpu",
                            )
                        }
                        SherpaModelArchitecture.VITS_PIPER -> {
                            OfflineTtsModelConfig(
                                vits = OfflineTtsVitsModelConfig(
                                    model = onnxFile.absolutePath,
                                    tokens = tokensFile.absolutePath,
                                    dataDir = if (espeakDir.exists()) espeakDir.absolutePath else "",
                                    lengthScale = 1.0f,
                                ),
                                numThreads = numThreads,
                                debug = false,
                                provider = "cpu",
                            )
                        }
                    }

                    val ttsConfig = OfflineTtsConfig(model = modelConfig)
                    val instance = OfflineTts(assetManager = null, config = ttsConfig)
                    activeTts = instance
                    loadedModelId = spec.id
                    _currentEngineName.value = "sherpa-onnx · ${spec.displayName}"
                    Result.success(instance)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load sherpa-onnx model ${spec.id}", e)
                    Result.failure(
                        IllegalStateException("Could not load ${spec.displayName}: ${e.localizedMessage ?: "native error"}")
                    )
                }
            }
        }

    override suspend fun generateSpeech(request: SpeechRequest): Result<Long> {
        stopSpeech()

        val directive = EmotionMetadataParser.parse(request.text, fallbackEmotion = request.emotion)
        val effectiveEmotion = directive.emotion ?: request.emotion
        val effectiveIntensity = directive.intensity ?: request.emotionIntensity
        val cleanText = NaturalProsodyFormatter.cleanForNeuralTts(directive.spokenText)
        if (directive.silent || cleanText.isEmpty()) {
            _playbackState.value = VoicePlaybackState.Idle
            return Result.success(0L)
        }

        val lang = request.profile.activeLanguage
        if (!lang.sherpaOfflineAvailable) {
            val msg = "No official offline sherpa-onnx model is bundled for ${lang.displayName} (${lang.bcp47Tag}) yet. Switch to Sweet Neural (Gemini) or Local TTS."
            _playbackState.value = VoicePlaybackState.Error(msg)
            return Result.failure(IllegalStateException(msg))
        }

        val spec = LocalNeuralModelCatalog.byId(request.profile.sherpaModelId)
        val speaker = spec.speakers.firstOrNull { it.sid == request.profile.sherpaSpeakerId }
            ?: spec.speakers.first()
        val voiceLabel = "${speaker.displayName} · ${effectiveEmotion.label}"

        val startMs = SystemClock.elapsedRealtime()
        _playbackState.value = VoicePlaybackState.Preparing(request.sampleId, voiceLabel)

        val ttsResult = ensureModelLoaded(spec)
        val tts = ttsResult.getOrElse { err ->
            val msg = err.localizedMessage ?: "On-device neural model unavailable."
            _playbackState.value = VoicePlaybackState.Error(msg)
            return Result.failure(err)
        }

        val blended = SmoothEmotionTransition.blend(
            baseProfile = request.profile,
            from = request.previousEmotion,
            to = effectiveEmotion,
            intensity = effectiveIntensity,
            progress = 1f,
        )
        val speed = blended.speechRate.coerceIn(0.75f, 1.35f)

        return try {
            val generated = withContext(Dispatchers.Default) {
                tts.generate(
                    text = cleanText,
                    sid = speaker.sid,
                    speed = speed,
                )
            }
            val pcmBytes = floatsToPcm16Le(generated.samples)
            if (pcmBytes.isEmpty()) {
                throw IllegalStateException("On-device neural engine returned empty audio.")
            }
            val latencyMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            startPcmPlayback(
                pcmBytes = pcmBytes,
                sampleRate = generated.sampleRate.coerceIn(8_000, 48_000),
                startOffset = 0,
                volume = blended.volume,
                sampleId = request.sampleId,
                voiceName = voiceLabel,
                text = cleanText,
                latencyMs = latencyMs,
                startedAtMs = startMs,
            )
            Result.success(latencyMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = "On-device synthesis error: ${e.localizedMessage ?: "unknown"}"
            Log.e(TAG, msg, e)
            _playbackState.value = VoicePlaybackState.Error(msg)
            Result.failure(e)
        }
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

    private fun floatsToPcm16Le(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        var i = 0
        for (sample in samples) {
            val clamped = sample.coerceIn(-1f, 1f)
            val s = (clamped * 32767f).toInt()
            out[i++] = (s and 0xFF).toByte()
            out[i++] = ((s shr 8) and 0xFF).toByte()
        }
        return out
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
                    servedFromCache = false,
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
                        servedFromCache = false,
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

    override fun getSupportedLanguages(): List<Locale> = listOf(Locale.US)

    override fun getAvailableVoices(): List<VoiceCandidate> {
        return LocalNeuralModelCatalog.allModels.flatMap { spec ->
            val installed = installer.isModelInstalled(spec)
            spec.speakers.mapIndexed { idx, speaker ->
                VoiceCandidate(
                    id = "${spec.id}:${speaker.sid}",
                    displayName = speaker.displayName,
                    localeTag = "en-US",
                    regionLabel = if (installed) "Installed Offline" else "Download ${spec.sizeLabelMb}",
                    qualityTier = if (spec.architecture == SherpaModelArchitecture.KOKORO) QualityTier.VERY_HIGH else QualityTier.HIGH,
                    qualityScore = if (spec.architecture == SherpaModelArchitecture.KOKORO) 460 else 360,
                    isOfflineCapable = true,
                    latencyLabel = "On-Device CPU",
                    recommendationScore = (95 - idx * 3).coerceAtLeast(75),
                    recommendationReason = speaker.vibe,
                    enginePackage = spec.id,
                )
            }
        }
    }

    override fun release() {
        stopSpeech()
        try {
            activeTts?.release()
        } catch (_: Exception) {
        }
        activeTts = null
        loadedModelId = null
        scope.cancel()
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
