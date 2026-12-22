package com.example.ui.voice

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.animation_engine.LipSyncFrame
import com.example.animation_engine.RealTimeLipSyncBus
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.AnyaSpritePackManager
import com.example.anya_companion.CompanionPreviewMode
import com.example.data_layer.SkydiveLocalDatabase
import com.example.data_layer.VoiceEvaluationEntity
import com.example.data_layer.VoiceEvaluationRepository
import com.example.data_layer.VoicePreferencesStore
import com.example.voice_engine.AnyaEmotion
import com.example.voice_engine.AnyaLanguage
import com.example.voice_engine.CoreOfflineNeuralPhrases
import com.example.voice_engine.EmotionMetadataParser
import com.example.voice_engine.EmotionSnapshot
import com.example.voice_engine.EnglishPreviewSample
import com.example.voice_engine.EnglishTtsVoiceProvider
import com.example.voice_engine.GeminiTtsVoiceProvider
import com.example.voice_engine.LocalNeuralModelCatalog
import com.example.voice_engine.LocalNeuralModelSpec
import com.example.voice_engine.ModelInstallProgress
import com.example.voice_engine.NeuralVoicePersona
import com.example.voice_engine.ProviderCapabilities
import com.example.voice_engine.QueuedUtterance
import com.example.voice_engine.SherpaOnnxVoiceProvider
import com.example.voice_engine.SherpaSpeakerPreset
import com.example.voice_engine.SilenceDecision
import com.example.voice_engine.SmartSilenceFilter
import com.example.voice_engine.SpeechPriorityQueue
import com.example.voice_engine.SpeechPriorityTier
import com.example.voice_engine.SpeechRequest
import com.example.voice_engine.StandardEnglishSamples
import com.example.voice_engine.VoiceCandidate
import com.example.voice_engine.VoiceEngineMode
import com.example.voice_engine.VoicePlaybackState
import com.example.voice_engine.VoiceProfile
import com.example.voice_engine.VoiceProvider
import com.example.voice_engine.VoiceStylePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class RatingDraft(
    val naturalness: Int = 4,
    val clarity: Int = 4,
    val warmth: Int = 4,
    val intonation: Int = 3,
    val consistency: Int = 4,
)

data class CorePackProgress(
    val completed: Int,
    val total: Int,
    val currentLine: String,
)

data class EnglishVoiceUiState(
    val isInitializing: Boolean = true,
    val activeEngineName: String = "Gemini 3.1 Flash TTS (Neural)",
    val localEngineName: String = "Detecting local TTS engine...",
    val sherpaEngineName: String = "sherpa-onnx v2.0.4",
    val capabilities: ProviderCapabilities? = null,
    val neuralVoices: List<VoiceCandidate> = emptyList(),
    val installedVoices: List<VoiceCandidate> = emptyList(),
    val installedSherpaModels: Set<String> = emptySet(),
    val installedLanguageCounts: Map<AnyaLanguage, Int> = emptyMap(),
    val sherpaInstallProgress: ModelInstallProgress? = null,
    val cacheSizeBytes: Long = 0L,
    val cachedClipCount: Int = 0,
    val cachedCoreCount: Int = 0,
    val totalCorePhrases: Int = CoreOfflineNeuralPhrases.size,
    val cachedSampleIds: Set<String> = emptySet(),
    val corePackProgress: CorePackProgress? = null,
    val savedProfile: VoiceProfile = VoiceProfile(),
    val draftProfile: VoiceProfile = VoiceProfile(),
    val samples: List<EnglishPreviewSample> = StandardEnglishSamples,
    val selectedSampleId: String = StandardEnglishSamples.first().id,
    val customTestText: String = "",
    val compareVoiceA: VoiceCandidate? = null,
    val compareVoiceB: VoiceCandidate? = null,
    val lastLatencyMs: Long = 0L,
    val lastDurationMs: Long = 0L,
    val lastServedFromCache: Boolean = false,
    val ratingDraft: RatingDraft = RatingDraft(),
    val emotionSnapshot: EmotionSnapshot = EmotionSnapshot(),
    val metadataTestInput: String = "{\"emotion\":\"EXCITED\",\"intensity\":0.9,\"silent\":false} Yay! We actually pulled it off!",
    val quietModeSuppressAmbient: Boolean = false,
    val pendingQueue: List<QueuedUtterance> = emptyList(),
    val lastQueueEvent: String = "",
    val companionPreviewMode: CompanionPreviewMode = CompanionPreviewMode.LIVE,
    val specialPoseOverride: AnyaPoseKey? = null,
    val customSpritePaths: Map<AnyaPoseKey, String> = emptyMap(),
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val showOfflineFallbackAction: Boolean = false,
) {
    val hasUnsavedChanges: Boolean
        get() = savedProfile.copy(savedAtMillis = 0L) != draftProfile.copy(savedAtMillis = 0L)

    val activeTestText: String
        get() = when {
            customTestText.isNotBlank() -> customTestText.trim()
            draftProfile.activeLanguage != AnyaLanguage.ENGLISH -> draftProfile.activeLanguage.sampleLine
            else -> samples.firstOrNull { it.id == selectedSampleId }?.text ?: samples.first().text
        }

    val isNeuralMode: Boolean
        get() = draftProfile.engineMode == VoiceEngineMode.NEURAL_GEMINI

    val isOnDeviceNeuralMode: Boolean
        get() = draftProfile.engineMode == VoiceEngineMode.ON_DEVICE_NEURAL

    val displayedVoiceName: String
        get() = when (draftProfile.engineMode) {
            VoiceEngineMode.NEURAL_GEMINI -> draftProfile.neuralPersona.displayName
            VoiceEngineMode.ON_DEVICE_NEURAL -> {
                val spec = LocalNeuralModelCatalog.byId(draftProfile.sherpaModelId)
                (spec.speakers.firstOrNull { it.sid == draftProfile.sherpaSpeakerId }
                    ?: spec.speakers.first()).displayName
            }
            VoiceEngineMode.OFFLINE_ANDROID -> draftProfile.voiceDisplayName.ifBlank { "System Default English" }
        }
}

class EnglishVoiceViewModel @JvmOverloads constructor(
    application: Application,
) : AndroidViewModel(application) {

    private val geminiProvider = GeminiTtsVoiceProvider(application.applicationContext)
    private val sherpaProvider = SherpaOnnxVoiceProvider(application.applicationContext)
    private val localProvider = EnglishTtsVoiceProvider(application.applicationContext)
    private val prefsStore = VoicePreferencesStore(application.applicationContext)
    private val spritePackManager = AnyaSpritePackManager(application.applicationContext)
    private val silenceFilter = SmartSilenceFilter()
    private val speechQueue = SpeechPriorityQueue()
    private val evaluationRepo = VoiceEvaluationRepository(
        SkydiveLocalDatabase.getInstance(application.applicationContext).voiceEvaluationDao()
    )

    val lipSyncFrame: StateFlow<LipSyncFrame> = RealTimeLipSyncBus.frame

    private val _playbackState = MutableStateFlow<VoicePlaybackState>(VoicePlaybackState.Idle)
    val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    @Volatile private var playingSavedNeuralInOffline = false
    @Volatile private var patCycleIndex = 0
    private var corePackJob: Job? = null
    private var sherpaInstallJob: Job? = null

    val evaluations: StateFlow<List<VoiceEvaluationEntity>> = evaluationRepo.evaluations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList(),
        )

    private val _uiState = MutableStateFlow(
        EnglishVoiceUiState(
            capabilities = geminiProvider.capabilities,
            neuralVoices = geminiProvider.getAvailableVoices(),
            cacheSizeBytes = geminiProvider.getCacheSizeBytes(),
            cachedClipCount = geminiProvider.getCachedClipCount(),
        )
    )
    val uiState: StateFlow<EnglishVoiceUiState> = _uiState.asStateFlow()

    private fun activePlaybackProvider(): VoiceProvider = when (_uiState.value.draftProfile.engineMode) {
        VoiceEngineMode.NEURAL_GEMINI -> geminiProvider
        VoiceEngineMode.ON_DEVICE_NEURAL -> sherpaProvider
        VoiceEngineMode.OFFLINE_ANDROID -> if (playingSavedNeuralInOffline) geminiProvider else localProvider
    }

    init {
        viewModelScope.launch {
            observeProviderState(geminiProvider, VoiceEngineMode.NEURAL_GEMINI)
        }
        viewModelScope.launch {
            observeProviderState(sherpaProvider, VoiceEngineMode.ON_DEVICE_NEURAL)
        }
        viewModelScope.launch {
            observeProviderState(localProvider, VoiceEngineMode.OFFLINE_ANDROID)
        }
        viewModelScope.launch {
            bootstrapVoiceEngines()
        }
    }

    private suspend fun observeProviderState(provider: VoiceProvider, mode: VoiceEngineMode) {
        provider.playbackState.collect { state ->
            val currentMode = _uiState.value.draftProfile.engineMode
            val isSavedNeuralBridge = mode == VoiceEngineMode.NEURAL_GEMINI &&
                currentMode == VoiceEngineMode.OFFLINE_ANDROID &&
                playingSavedNeuralInOffline
            val isActiveLocal = mode == VoiceEngineMode.OFFLINE_ANDROID &&
                currentMode == VoiceEngineMode.OFFLINE_ANDROID &&
                !playingSavedNeuralInOffline
            if (currentMode != mode && !isSavedNeuralBridge) return@collect
            if (mode == VoiceEngineMode.OFFLINE_ANDROID && !isActiveLocal) return@collect

            _playbackState.value = state
            when (state) {
                is VoicePlaybackState.Speaking -> {
                    _uiState.update {
                        it.copy(
                            lastLatencyMs = state.measuredLatencyMs,
                            lastServedFromCache = state.servedFromCache,
                            errorMessage = null,
                            showOfflineFallbackAction = false,
                        )
                    }
                }
                is VoicePlaybackState.Completed -> {
                    if (isSavedNeuralBridge) playingSavedNeuralInOffline = false
                    refreshVoiceBankStats()
                    _uiState.update {
                        it.copy(
                            lastLatencyMs = state.measuredLatencyMs,
                            lastDurationMs = state.totalDurationMs,
                            lastServedFromCache = state.servedFromCache,
                        )
                    }
                }
                is VoicePlaybackState.Error -> {
                    if (isSavedNeuralBridge) playingSavedNeuralInOffline = false
                    _uiState.update {
                        it.copy(
                            errorMessage = state.message,
                            showOfflineFallbackAction = mode == VoiceEngineMode.NEURAL_GEMINI && !isSavedNeuralBridge,
                        )
                    }
                }
                is VoicePlaybackState.Idle -> {
                    if (isSavedNeuralBridge) playingSavedNeuralInOffline = false
                }
                else -> Unit
            }
        }
    }

    private suspend fun bootstrapVoiceEngines() {
        val persisted = prefsStore.voiceProfileFlow.first()
        geminiProvider.initialize()
        sherpaProvider.initialize()
        val localInit = localProvider.initialize()
        val localVoices = localProvider.getAvailableVoices()
        val neuralVoices = geminiProvider.getAvailableVoices()
        val localEngine = localProvider.currentEngineName.value
        val installedSherpa = sherpaProvider.getInstalledModelIds()
        val sherpaEngine = sherpaProvider.currentEngineName.value

        val resolvedProfile = when (persisted.engineMode) {
            VoiceEngineMode.OFFLINE_ANDROID -> {
                if (persisted.voiceId.isBlank() && localVoices.isNotEmpty()) {
                    val best = localVoices.first()
                    persisted.copy(
                        voiceId = best.id,
                        voiceDisplayName = best.displayName,
                        localeTag = best.localeTag,
                    )
                } else {
                    val match = localVoices.firstOrNull { it.id == persisted.voiceId }
                    if (match != null) {
                        persisted.copy(voiceDisplayName = match.displayName, localeTag = match.localeTag)
                    } else {
                        persisted
                    }
                }
            }
            VoiceEngineMode.ON_DEVICE_NEURAL -> {
                val spec = LocalNeuralModelCatalog.byId(persisted.sherpaModelId)
                val speaker = spec.speakers.firstOrNull { it.sid == persisted.sherpaSpeakerId }
                    ?: spec.speakers.first()
                persisted.copy(
                    sherpaModelId = spec.id,
                    sherpaSpeakerId = speaker.sid,
                    voiceDisplayName = speaker.displayName,
                )
            }
            VoiceEngineMode.NEURAL_GEMINI -> {
                val bestLocal = localVoices.firstOrNull()
                persisted.copy(
                    voiceId = persisted.voiceId.ifBlank { bestLocal?.id.orEmpty() },
                    voiceDisplayName = persisted.neuralPersona.displayName,
                )
            }
        }

        val activeProv = when (resolvedProfile.engineMode) {
            VoiceEngineMode.NEURAL_GEMINI -> geminiProvider
            VoiceEngineMode.ON_DEVICE_NEURAL -> sherpaProvider
            VoiceEngineMode.OFFLINE_ANDROID -> localProvider
        }

        _uiState.update {
            it.copy(
                isInitializing = false,
                activeEngineName = activeProv.currentEngineName.value,
                localEngineName = localEngine,
                sherpaEngineName = sherpaEngine,
                capabilities = activeProv.capabilities,
                neuralVoices = neuralVoices,
                installedVoices = localVoices,
                installedSherpaModels = installedSherpa,
                installedLanguageCounts = localProvider.getInstalledLanguageCounts(),
                customSpritePaths = spritePackManager.scanCustomOverrides(),
                savedProfile = persisted,
                draftProfile = resolvedProfile,
                compareVoiceA = localVoices.firstOrNull(),
                compareVoiceB = localVoices.getOrNull(1) ?: localVoices.firstOrNull(),
                errorMessage = if (resolvedProfile.engineMode == VoiceEngineMode.OFFLINE_ANDROID) {
                    localInit.exceptionOrNull()?.localizedMessage
                } else {
                    null
                },
            )
        }
        refreshVoiceBankStats()
        _playbackState.value = activeProv.playbackState.value
    }

    private fun refreshVoiceBankStats() {
        val profile = _uiState.value.draftProfile
        val cachedSampleIds = StandardEnglishSamples
            .filter { geminiProvider.hasCachedClip(profile.neuralPersona, profile.preset, it.text) }
            .map { it.id }
            .toSet()
        _uiState.update {
            it.copy(
                cacheSizeBytes = geminiProvider.getCacheSizeBytes(),
                cachedClipCount = geminiProvider.getCachedClipCount(),
                cachedCoreCount = geminiProvider.getCachedCorePhraseCount(profile.neuralPersona, profile.preset),
                cachedSampleIds = cachedSampleIds,
            )
        }
    }

    fun setEngineMode(mode: VoiceEngineMode) {
        if (_uiState.value.draftProfile.engineMode == mode) return
        // Stop all providers so audio never overlaps during mode switch.
        playingSavedNeuralInOffline = false
        geminiProvider.stopSpeech()
        sherpaProvider.stopSpeech()
        localProvider.stopSpeech()

        val targetProvider = when (mode) {
            VoiceEngineMode.NEURAL_GEMINI -> geminiProvider
            VoiceEngineMode.ON_DEVICE_NEURAL -> sherpaProvider
            VoiceEngineMode.OFFLINE_ANDROID -> localProvider
        }
        _uiState.update { state ->
            val updatedVoiceName = when (mode) {
                VoiceEngineMode.NEURAL_GEMINI -> state.draftProfile.neuralPersona.displayName
                VoiceEngineMode.ON_DEVICE_NEURAL -> {
                    val spec = LocalNeuralModelCatalog.byId(state.draftProfile.sherpaModelId)
                    (spec.speakers.firstOrNull { it.sid == state.draftProfile.sherpaSpeakerId }
                        ?: spec.speakers.first()).displayName
                }
                VoiceEngineMode.OFFLINE_ANDROID -> {
                    val match = state.installedVoices.firstOrNull { it.id == state.draftProfile.voiceId }
                        ?: state.installedVoices.firstOrNull()
                    match?.displayName ?: "System Default English"
                }
            }
            val updatedVoiceId = if (mode == VoiceEngineMode.OFFLINE_ANDROID && state.draftProfile.voiceId.isBlank()) {
                state.installedVoices.firstOrNull()?.id.orEmpty()
            } else {
                state.draftProfile.voiceId
            }
            val banner = when (mode) {
                VoiceEngineMode.NEURAL_GEMINI ->
                    "Switched to Sweet Neural Voice (Gemini TTS). Played clips save permanently for offline replay."
                VoiceEngineMode.ON_DEVICE_NEURAL -> {
                    val spec = LocalNeuralModelCatalog.byId(state.draftProfile.sherpaModelId)
                    if (spec.id in state.installedSherpaModels) {
                        "On-Device Neural active (${spec.displayName}). Speaks ANY new line 100% offline."
                    } else {
                        "Tap Download on Kokoro-82M or Piper VITS below to enable 100% offline neural speech."
                    }
                }
                VoiceEngineMode.OFFLINE_ANDROID -> if (state.draftProfile.preferCachedNeuralOffline) {
                    "Offline Local mode: saved clips replay exact ${state.draftProfile.neuralPersona.voiceId} neural audio; new lines use Android TTS."
                } else {
                    "Switched to Offline Local TTS (${state.installedVoices.size} English voices found)."
                }
            }
            state.copy(
                activeEngineName = targetProvider.currentEngineName.value,
                capabilities = targetProvider.capabilities,
                draftProfile = state.draftProfile.copy(
                    engineMode = mode,
                    voiceId = updatedVoiceId,
                    voiceDisplayName = updatedVoiceName,
                ),
                errorMessage = null,
                showOfflineFallbackAction = false,
                statusBanner = banner,
            )
        }
        _playbackState.value = VoicePlaybackState.Idle
    }

    fun downloadSherpaModel(spec: LocalNeuralModelSpec) {
        if (sherpaInstallJob?.isActive == true) return
        sherpaInstallJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    showOfflineFallbackAction = false,
                    sherpaInstallProgress = ModelInstallProgress.Downloading(spec.id, 0L, spec.expectedArchiveBytes),
                    statusBanner = "Downloading ${spec.displayName} (${spec.sizeLabelMb})...",
                )
            }
            try {
                val result = sherpaProvider.installer.downloadAndInstall(spec) { progress ->
                    _uiState.update { it.copy(sherpaInstallProgress = progress) }
                }
                sherpaProvider.initialize()
                val installed = sherpaProvider.getInstalledModelIds()
                if (result.isSuccess) {
                    val firstSpeaker = spec.speakers.first()
                    geminiProvider.stopSpeech()
                    localProvider.stopSpeech()
                    _uiState.update { state ->
                        state.copy(
                            installedSherpaModels = installed,
                            sherpaEngineName = sherpaProvider.currentEngineName.value,
                            sherpaInstallProgress = null,
                            activeEngineName = sherpaProvider.currentEngineName.value,
                            capabilities = sherpaProvider.capabilities,
                            draftProfile = state.draftProfile.copy(
                                engineMode = VoiceEngineMode.ON_DEVICE_NEURAL,
                                sherpaModelId = spec.id,
                                sherpaSpeakerId = firstSpeaker.sid,
                                voiceDisplayName = firstSpeaker.displayName,
                            ),
                            statusBanner = "Installed ${spec.displayName}! Tap Play to hear ${firstSpeaker.displayName} 100% offline.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            installedSherpaModels = installed,
                            sherpaInstallProgress = null,
                            errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Model download failed.",
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        sherpaInstallProgress = null,
                        statusBanner = "Model download cancelled.",
                    )
                }
            }
        }
    }

    fun cancelSherpaDownload() {
        sherpaInstallJob?.cancel()
        sherpaInstallJob = null
    }

    fun deleteSherpaModel(modelId: String) {
        viewModelScope.launch {
            sherpaProvider.deleteModel(modelId)
            val installed = sherpaProvider.getInstalledModelIds()
            _uiState.update { state ->
                val isCurrentModel = state.draftProfile.sherpaModelId == modelId
                val fallbackModelId = if (isCurrentModel) {
                    installed.firstOrNull() ?: LocalNeuralModelCatalog.KOKORO_MULTI_LANG_INT8.id
                } else {
                    state.draftProfile.sherpaModelId
                }
                val fallbackSpec = LocalNeuralModelCatalog.byId(fallbackModelId)
                val fallbackSpeaker = fallbackSpec.speakers.first()
                state.copy(
                    installedSherpaModels = installed,
                    sherpaEngineName = sherpaProvider.currentEngineName.value,
                    activeEngineName = if (state.isOnDeviceNeuralMode) {
                        sherpaProvider.currentEngineName.value
                    } else {
                        state.activeEngineName
                    },
                    draftProfile = if (isCurrentModel) {
                        state.draftProfile.copy(
                            sherpaModelId = fallbackSpec.id,
                            sherpaSpeakerId = fallbackSpeaker.sid,
                            voiceDisplayName = if (state.isOnDeviceNeuralMode) {
                                fallbackSpeaker.displayName
                            } else {
                                state.draftProfile.voiceDisplayName
                            },
                        )
                    } else {
                        state.draftProfile
                    },
                    statusBanner = "Removed on-device model ${LocalNeuralModelCatalog.byId(modelId).displayName}.",
                )
            }
        }
    }

    fun selectSherpaSpeaker(spec: LocalNeuralModelSpec, speaker: SherpaSpeakerPreset) {
        playingSavedNeuralInOffline = false
        geminiProvider.stopSpeech()
        localProvider.stopSpeech()
        _uiState.update { state ->
            state.copy(
                activeEngineName = sherpaProvider.currentEngineName.value,
                capabilities = sherpaProvider.capabilities,
                draftProfile = state.draftProfile.copy(
                    engineMode = VoiceEngineMode.ON_DEVICE_NEURAL,
                    sherpaModelId = spec.id,
                    sherpaSpeakerId = speaker.sid,
                    voiceDisplayName = speaker.displayName,
                ),
                errorMessage = null,
                showOfflineFallbackAction = false,
                statusBanner = "Selected ${speaker.displayName} (100% offline). Tap Save to keep permanently.",
            )
        }
    }

    fun previewSherpaSpeaker(spec: LocalNeuralModelSpec, speaker: SherpaSpeakerPreset) {
        selectSherpaSpeaker(spec, speaker)
        val state = _uiState.value
        val snap = state.emotionSnapshot
        speakRequest(
            provider = sherpaProvider,
            request = SpeechRequest(
                text = state.activeTestText,
                sampleId = "sherpa_${spec.id}_${speaker.sid}",
                profile = state.draftProfile.copy(
                    engineMode = VoiceEngineMode.ON_DEVICE_NEURAL,
                    sherpaModelId = spec.id,
                    sherpaSpeakerId = speaker.sid,
                    voiceDisplayName = speaker.displayName,
                ),
                emotion = snap.currentEmotion,
                previousEmotion = snap.previousEmotion,
                emotionIntensity = snap.intensity,
                priority = SpeechPriorityTier.USER_DIRECT,
            ),
        )
    }

    fun switchToOfflineAndPreview() {
        setEngineMode(VoiceEngineMode.OFFLINE_ANDROID)
        previewActiveSample()
    }

    fun selectNeuralPersona(persona: NeuralVoicePersona) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    engineMode = VoiceEngineMode.NEURAL_GEMINI,
                    neuralPersona = persona,
                    voiceDisplayName = persona.displayName,
                ),
                activeEngineName = geminiProvider.currentEngineName.value,
                capabilities = geminiProvider.capabilities,
                statusBanner = "Selected ${persona.displayName}. Tap Save to keep permanently.",
                errorMessage = null,
                showOfflineFallbackAction = false,
            )
        }
        refreshVoiceBankStats()
    }

    fun previewNeuralPersona(persona: NeuralVoicePersona) {
        val currentMode = _uiState.value.draftProfile.engineMode
        if (currentMode != VoiceEngineMode.NEURAL_GEMINI) {
            setEngineMode(VoiceEngineMode.NEURAL_GEMINI)
        }
        selectNeuralPersona(persona)
        val state = _uiState.value
        speakRequest(
            provider = geminiProvider,
            request = SpeechRequest(
                text = state.activeTestText,
                sampleId = "neural_${persona.voiceId.lowercase(Locale.US)}",
                profile = state.draftProfile.copy(
                    engineMode = VoiceEngineMode.NEURAL_GEMINI,
                    neuralPersona = persona,
                ),
                neuralPersonaOverride = persona,
            ),
        )
    }

    fun clearNeuralCache() {
        geminiProvider.clearCache()
        _uiState.update {
            it.copy(
                cacheSizeBytes = 0L,
                cachedClipCount = 0,
                cachedCoreCount = 0,
                cachedSampleIds = emptySet(),
                statusBanner = "Cleared saved offline neural voice clips.",
            )
        }
    }

    fun togglePreferCachedNeuralOffline(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(preferCachedNeuralOffline = enabled),
                statusBanner = if (enabled) {
                    "Offline mode will play exact saved ${state.draftProfile.neuralPersona.voiceId} neural clips whenever available."
                } else {
                    "Offline mode will use raw Android TTS for all lines."
                },
            )
        }
    }

    fun downloadOfflineNeuralPack() {
        if (corePackJob?.isActive == true) return
        val profile = _uiState.value.draftProfile
        corePackJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    showOfflineFallbackAction = false,
                    corePackProgress = CorePackProgress(
                        completed = 0,
                        total = CoreOfflineNeuralPhrases.size,
                        currentLine = "Starting ${profile.neuralPersona.voiceId} offline pack...",
                    ),
                )
            }
            try {
                val result = geminiProvider.downloadCorePack(
                    persona = profile.neuralPersona,
                    preset = profile.preset,
                ) { done, total, currentLine ->
                    _uiState.update {
                        it.copy(corePackProgress = CorePackProgress(done, total, currentLine))
                    }
                }
                refreshVoiceBankStats()
                if (result.isSuccess) {
                    val savedNow = result.getOrDefault(0)
                    _uiState.update {
                        it.copy(
                            corePackProgress = null,
                            statusBanner = if (savedNow > 0) {
                                "Saved $savedNow new ${profile.neuralPersona.voiceId} clips! Core lines now replay identically offline."
                            } else {
                                "All ${CoreOfflineNeuralPhrases.size} core ${profile.neuralPersona.voiceId} clips are already saved offline."
                            },
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            corePackProgress = null,
                            errorMessage = "Could not finish offline pack: ${result.exceptionOrNull()?.localizedMessage ?: "Check connection"}",
                        )
                    }
                }
            } catch (_: CancellationException) {
                refreshVoiceBankStats()
                _uiState.update {
                    it.copy(
                        corePackProgress = null,
                        statusBanner = "Offline pack download paused. Clips already saved remain available.",
                    )
                }
            }
        }
    }

    fun cancelOfflineNeuralPack() {
        corePackJob?.cancel()
        corePackJob = null
    }

    fun refreshVoices() {
        viewModelScope.launch {
            if (localProvider.getAvailableVoices().isEmpty()) {
                localProvider.initialize()
            }
            val voices = localProvider.refreshVoices()
            _uiState.update { state ->
                val updatedEngine = when (state.draftProfile.engineMode) {
                    VoiceEngineMode.NEURAL_GEMINI -> geminiProvider.currentEngineName.value
                    VoiceEngineMode.ON_DEVICE_NEURAL -> sherpaProvider.currentEngineName.value
                    VoiceEngineMode.OFFLINE_ANDROID -> localProvider.currentEngineName.value
                }
                state.copy(
                    activeEngineName = updatedEngine,
                    localEngineName = localProvider.currentEngineName.value,
                    installedVoices = voices,
                    installedLanguageCounts = localProvider.getInstalledLanguageCounts(),
                    compareVoiceA = state.compareVoiceA?.takeIf { a -> voices.any { it.id == a.id } }
                        ?: voices.firstOrNull(),
                    compareVoiceB = state.compareVoiceB?.takeIf { b -> voices.any { it.id == b.id } }
                        ?: voices.getOrNull(1)
                        ?: voices.firstOrNull(),
                    statusBanner = if (voices.isEmpty()) {
                        "No local English TTS voices detected yet. Tap Download Voices below."
                    } else {
                        "Found ${voices.size} local English voice${if (voices.size == 1) "" else "s"} (female-ranked first)."
                    },
                    errorMessage = null,
                    showOfflineFallbackAction = false,
                )
            }
        }
    }

    fun selectSample(sampleId: String) {
        _uiState.update {
            it.copy(
                selectedSampleId = sampleId,
                customTestText = "",
                errorMessage = null,
                showOfflineFallbackAction = false,
            )
        }
    }

    fun updateCustomTestText(text: String) {
        _uiState.update { it.copy(customTestText = text.take(220)) }
    }

    fun applyPreset(preset: VoiceStylePreset) {
        if (preset == VoiceStylePreset.CUSTOM) return
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    preset = preset,
                    pitch = preset.pitch,
                    speechRate = preset.speechRate,
                    volume = preset.volume,
                    pauseScale = preset.pauseScale,
                ),
                statusBanner = "Preset applied: ${preset.label}",
            )
        }
        refreshVoiceBankStats()
    }

    fun updatePitch(pitch: Float) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    preset = VoiceStylePreset.CUSTOM,
                    pitch = pitch.coerceIn(0.85f, 1.50f),
                )
            )
        }
    }

    fun updateSpeechRate(rate: Float) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    preset = VoiceStylePreset.CUSTOM,
                    speechRate = rate.coerceIn(0.78f, 1.25f),
                )
            )
        }
    }

    fun updateVolume(volume: Float) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    volume = volume.coerceIn(0.2f, 1.0f),
                )
            )
        }
    }

    fun updatePauseScale(scale: Float) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    preset = VoiceStylePreset.CUSTOM,
                    pauseScale = scale.coerceIn(0.65f, 1.45f),
                )
            )
        }
    }

    fun toggleNaturalPausing(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(draftProfile = state.draftProfile.copy(naturalPausingEnabled = enabled))
        }
    }

    fun toggleSoftenPunctuation(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(draftProfile = state.draftProfile.copy(softenPunctuationEnabled = enabled))
        }
    }

    fun selectVoice(candidate: VoiceCandidate) {
        _uiState.update { state ->
            state.copy(
                draftProfile = state.draftProfile.copy(
                    engineMode = VoiceEngineMode.OFFLINE_ANDROID,
                    voiceId = candidate.id,
                    voiceDisplayName = candidate.displayName,
                    localeTag = candidate.localeTag,
                ),
                activeEngineName = localProvider.currentEngineName.value,
                capabilities = localProvider.capabilities,
                statusBanner = "Selected ${candidate.displayName}. Tap Save to keep permanently.",
                errorMessage = null,
                showOfflineFallbackAction = false,
            )
        }
    }

    fun setCompareVoiceA(candidate: VoiceCandidate) {
        _uiState.update { it.copy(compareVoiceA = candidate) }
    }

    fun setCompareVoiceB(candidate: VoiceCandidate) {
        _uiState.update { it.copy(compareVoiceB = candidate) }
    }

    fun previewActiveSample() {
        val state = _uiState.value
        val sampleId = if (state.customTestText.isNotBlank()) "custom" else state.selectedSampleId
        val snap = state.emotionSnapshot
        speakWithSmartOfflineRouting(
            SpeechRequest(
                text = state.activeTestText,
                sampleId = sampleId,
                profile = state.draftProfile,
                emotion = snap.currentEmotion,
                previousEmotion = snap.previousEmotion,
                emotionIntensity = snap.intensity,
                priority = SpeechPriorityTier.USER_DIRECT,
            )
        )
    }

    fun previewSpecificSample(sample: EnglishPreviewSample) {
        _uiState.update { it.copy(selectedSampleId = sample.id, customTestText = "") }
        val state = _uiState.value
        val snap = state.emotionSnapshot
        speakWithSmartOfflineRouting(
            SpeechRequest(
                text = sample.text,
                sampleId = sample.id,
                profile = state.draftProfile,
                emotion = snap.currentEmotion,
                previousEmotion = snap.previousEmotion,
                emotionIntensity = snap.intensity,
                priority = SpeechPriorityTier.USER_DIRECT,
            )
        )
    }

    fun updateEmotionIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.15f, 1.0f)
        _uiState.update { state ->
            state.copy(emotionSnapshot = state.emotionSnapshot.copy(intensity = clamped))
        }
    }

    fun previewEmotion(emotion: AnyaEmotion) {
        val state = _uiState.value
        val prev = state.emotionSnapshot.currentEmotion
        val intensity = if (emotion == prev) state.emotionSnapshot.intensity else emotion.defaultIntensity
        _uiState.update {
            it.copy(
                emotionSnapshot = EmotionSnapshot(
                    currentEmotion = emotion,
                    previousEmotion = prev,
                    intensity = intensity,
                    transitionProgress = 1f,
                    reason = "User tapped ${emotion.label}",
                ),
                errorMessage = null,
                showOfflineFallbackAction = false,
            )
        }
        speakWithSmartOfflineRouting(
            SpeechRequest(
                text = emotion.sampleLine,
                sampleId = "emotion_${emotion.name.lowercase()}",
                profile = _uiState.value.draftProfile,
                emotion = emotion,
                previousEmotion = prev,
                emotionIntensity = intensity,
                priority = SpeechPriorityTier.USER_DIRECT,
            )
        )
    }

    fun updateMetadataTestInput(raw: String) {
        _uiState.update { it.copy(metadataTestInput = raw.take(300)) }
    }

    fun loadSilentDirectiveExample() {
        _uiState.update {
            it.copy(
                metadataTestInput = "{\"emotion\":\"SHY\",\"intensity\":0.7,\"silent\":true} ...",
                statusBanner = "Loaded silent directive example — tap Test Directive to verify suppression.",
            )
        }
    }

    fun runMetadataDirectiveTest() {
        val state = _uiState.value
        val parsed = EmotionMetadataParser.parse(state.metadataTestInput, state.emotionSnapshot.currentEmotion)
        val decision = silenceFilter.evaluate(
            directive = parsed,
            priority = SpeechPriorityTier.USER_DIRECT,
            nowMs = System.currentTimeMillis(),
        )
        when (decision) {
            is SilenceDecision.Suppress -> {
                _uiState.update {
                    it.copy(
                        emotionSnapshot = it.emotionSnapshot.copy(
                            currentEmotion = parsed.emotion ?: it.emotionSnapshot.currentEmotion,
                            previousEmotion = it.emotionSnapshot.currentEmotion,
                            intensity = parsed.intensity ?: it.emotionSnapshot.intensity,
                            reason = "Smart Silence: ${decision.reason}",
                        ),
                        statusBanner = "Smart Silence suppressed speech: ${decision.reason}",
                        errorMessage = null,
                    )
                }
            }
            SilenceDecision.Speak -> {
                val targetEmotion = parsed.emotion ?: state.emotionSnapshot.currentEmotion
                val targetIntensity = parsed.intensity ?: state.emotionSnapshot.intensity
                val prev = state.emotionSnapshot.currentEmotion
                silenceFilter.recordSpoken(parsed.spokenText, System.currentTimeMillis())
                _uiState.update {
                    it.copy(
                        emotionSnapshot = EmotionSnapshot(
                            currentEmotion = targetEmotion,
                            previousEmotion = prev,
                            intensity = targetIntensity,
                            transitionProgress = 1f,
                            reason = "Parsed metadata directive",
                        ),
                        statusBanner = "Parsed ${targetEmotion.label} (${(targetIntensity * 100).toInt()}%) · Metadata stripped before speech.",
                    )
                }
                speakWithSmartOfflineRouting(
                    SpeechRequest(
                        text = parsed.spokenText,
                        sampleId = "metadata_test",
                        profile = _uiState.value.draftProfile,
                        emotion = targetEmotion,
                        previousEmotion = prev,
                        emotionIntensity = targetIntensity,
                        priority = SpeechPriorityTier.USER_DIRECT,
                    )
                )
            }
        }
    }

    fun toggleQuietModeSuppressAmbient(enabled: Boolean) {
        _uiState.update {
            it.copy(
                quietModeSuppressAmbient = enabled,
                statusBanner = if (enabled) "Quiet Mode ON: P1 ambient idle remarks are dropped." else "Quiet Mode OFF: all 5 priority tiers enabled.",
            )
        }
    }

    fun enqueueDemoPriority(tier: SpeechPriorityTier) {
        val sample = when (tier) {
            SpeechPriorityTier.AMBIENT_IDLE -> Triple("Ooh, I'm just hanging out right here.", AnyaEmotion.SLEEPY, 0.50f)
            SpeechPriorityTier.COMPANION_CHAT -> Triple("Hey, wanna try something fun next?", AnyaEmotion.PLAYFUL, 0.72f)
            SpeechPriorityTier.TASK_STATUS -> Triple("All done! Your task finished cleanly.", AnyaEmotion.PROUD, 0.80f)
            SpeechPriorityTier.USER_DIRECT -> Triple("Hi there! What are we doing today?", AnyaEmotion.HAPPY, 0.82f)
            SpeechPriorityTier.SAFETY_CRITICAL -> Triple("Emergency stop triggered. Pausing everything right now.", AnyaEmotion.WORRIED, 0.95f)
        }
        val utterance = QueuedUtterance(
            text = sample.first,
            sampleId = "queue_${tier.shortTag.lowercase()}",
            emotion = sample.second,
            intensity = sample.third,
            priority = tier,
            enqueuedAtMs = System.currentTimeMillis(),
        )
        val outcome = speechQueue.enqueue(
            utterance = utterance,
            quietModeSuppressAmbient = _uiState.value.quietModeSuppressAmbient,
        )
        if (outcome == null) {
            _uiState.update {
                it.copy(
                    lastQueueEvent = "Quiet Mode dropped [${tier.shortTag}] ${tier.label}.",
                    pendingQueue = speechQueue.snapshot(),
                )
            }
            return
        }
        val note = buildString {
            append("Enqueued [${tier.shortTag}] ${tier.label}")
            if (outcome.preemptedActive) append(" · Preempted active line")
            if (outcome.droppedLowPriorityCount > 0) append(" · Cleared ${outcome.droppedLowPriorityCount} lower")
        }
        val next = speechQueue.startNext()
        _uiState.update {
            it.copy(
                lastQueueEvent = note,
                pendingQueue = speechQueue.snapshot(),
                emotionSnapshot = if (next != null) {
                    EmotionSnapshot(
                        currentEmotion = next.emotion,
                        previousEmotion = it.emotionSnapshot.currentEmotion,
                        intensity = next.intensity,
                        transitionProgress = 1f,
                        reason = "Queue ${next.priority.shortTag}",
                    )
                } else {
                    it.emotionSnapshot
                },
            )
        }
        if (next != null) {
            speakWithSmartOfflineRouting(
                SpeechRequest(
                    text = next.text,
                    sampleId = next.sampleId,
                    profile = _uiState.value.draftProfile,
                    emotion = next.emotion,
                    previousEmotion = _uiState.value.emotionSnapshot.previousEmotion,
                    emotionIntensity = next.intensity,
                    priority = next.priority,
                )
            )
        }
    }

    private fun speakWithSmartOfflineRouting(request: SpeechRequest) {
        when (request.profile.engineMode) {
            VoiceEngineMode.NEURAL_GEMINI -> {
                playingSavedNeuralInOffline = false
                speakRequest(geminiProvider, request)
                return
            }
            VoiceEngineMode.ON_DEVICE_NEURAL -> {
                playingSavedNeuralInOffline = false
                speakRequest(sherpaProvider, request)
                return
            }
            VoiceEngineMode.OFFLINE_ANDROID -> Unit
        }

        // Offline Local Mode: if enabled, replay the exact saved Sweet Neural clip first!
        if (request.profile.preferCachedNeuralOffline) {
            viewModelScope.launch {
                localProvider.stopSpeech()
                playingSavedNeuralInOffline = true
                val playedSavedNeural = geminiProvider.playCachedClipIfAvailable(request)
                if (playedSavedNeural) {
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            showOfflineFallbackAction = false,
                            statusBanner = "Playing exact saved ${request.profile.neuralPersona.voiceId} neural clip offline (0 internet).",
                        )
                    }
                } else {
                    playingSavedNeuralInOffline = false
                    speakRequest(localProvider, request)
                    _uiState.update {
                        it.copy(
                            statusBanner = "New uncached line — fell back to Android TTS. Play it once in Sweet Neural mode or tap Save Offline Pack to store the exact voice.",
                        )
                    }
                }
            }
        } else {
            playingSavedNeuralInOffline = false
            speakRequest(localProvider, request)
        }
    }

    fun previewVoiceCandidate(candidate: VoiceCandidate, sampleTag: String = "candidate_preview") {
        val currentMode = _uiState.value.draftProfile.engineMode
        if (currentMode != VoiceEngineMode.OFFLINE_ANDROID) {
            setEngineMode(VoiceEngineMode.OFFLINE_ANDROID)
        }
        playingSavedNeuralInOffline = false
        val state = _uiState.value
        speakRequest(
            provider = localProvider,
            request = SpeechRequest(
                text = state.activeTestText,
                sampleId = sampleTag,
                profile = state.draftProfile.copy(engineMode = VoiceEngineMode.OFFLINE_ANDROID),
                voiceOverride = candidate,
            ),
        )
    }

    private fun speakRequest(provider: VoiceProvider, request: SpeechRequest) {
        viewModelScope.launch {
            if (provider !== geminiProvider) {
                playingSavedNeuralInOffline = false
                geminiProvider.stopSpeech()
            }
            if (provider !== sherpaProvider) {
                sherpaProvider.stopSpeech()
            }
            if (provider !== localProvider) {
                localProvider.stopSpeech()
            }
            _uiState.update { it.copy(errorMessage = null, showOfflineFallbackAction = false) }
            val result = provider.generateSpeech(request)
            if (result.isFailure) {
                val isNeural = provider === geminiProvider
                _uiState.update {
                    it.copy(
                        errorMessage = result.exceptionOrNull()?.localizedMessage
                            ?: "Unable to synthesize speech.",
                        showOfflineFallbackAction = isNeural,
                    )
                }
            } else if (provider === geminiProvider) {
                refreshVoiceBankStats()
            }
        }
    }

    fun pauseSpeech() = activePlaybackProvider().pauseSpeech()
    fun resumeSpeech() = activePlaybackProvider().resumeSpeech()
    fun stopSpeech() {
        playingSavedNeuralInOffline = false
        geminiProvider.stopSpeech()
        sherpaProvider.stopSpeech()
        localProvider.stopSpeech()
    }

    fun saveProfile() {
        viewModelScope.launch {
            val profile = _uiState.value.draftProfile
            prefsStore.saveProfile(profile)
            val savedLabel = when (profile.engineMode) {
                VoiceEngineMode.NEURAL_GEMINI -> profile.neuralPersona.displayName
                VoiceEngineMode.ON_DEVICE_NEURAL -> {
                    val spec = LocalNeuralModelCatalog.byId(profile.sherpaModelId)
                    (spec.speakers.firstOrNull { it.sid == profile.sherpaSpeakerId }
                        ?: spec.speakers.first()).displayName
                }
                VoiceEngineMode.OFFLINE_ANDROID -> profile.voiceDisplayName
            }
            _uiState.update {
                it.copy(
                    savedProfile = profile.copy(savedAtMillis = System.currentTimeMillis()),
                    statusBanner = "Saved persistent English voice identity: $savedLabel",
                )
            }
        }
    }

    fun restoreDefaults() {
        val defaultPreset = VoiceStylePreset.SWEET_KID
        geminiProvider.stopSpeech()
        sherpaProvider.stopSpeech()
        localProvider.stopSpeech()
        _uiState.update { state ->
            val bestLocal = state.installedVoices.firstOrNull()
            val resetMode = VoiceEngineMode.NEURAL_GEMINI
            val defaultPersona = NeuralVoicePersona.LEDA
            state.copy(
                activeEngineName = geminiProvider.currentEngineName.value,
                capabilities = geminiProvider.capabilities,
                draftProfile = VoiceProfile(
                    engineMode = resetMode,
                    neuralPersona = defaultPersona,
                    voiceId = bestLocal?.id.orEmpty(),
                    voiceDisplayName = defaultPersona.displayName,
                    localeTag = "en-US",
                    preset = defaultPreset,
                    pitch = defaultPreset.pitch,
                    speechRate = defaultPreset.speechRate,
                    volume = defaultPreset.volume,
                    naturalPausingEnabled = true,
                    softenPunctuationEnabled = true,
                    pauseScale = defaultPreset.pauseScale,
                ),
                errorMessage = null,
                showOfflineFallbackAction = false,
                statusBanner = "Restored Sweet Kid default (${defaultPersona.displayName}).",
            )
        }
        _playbackState.value = VoicePlaybackState.Idle
    }

    fun updateRating(
        naturalness: Int? = null,
        clarity: Int? = null,
        warmth: Int? = null,
        intonation: Int? = null,
        consistency: Int? = null,
    ) {
        _uiState.update { state ->
            val current = state.ratingDraft
            state.copy(
                ratingDraft = current.copy(
                    naturalness = (naturalness ?: current.naturalness).coerceIn(1, 5),
                    clarity = (clarity ?: current.clarity).coerceIn(1, 5),
                    warmth = (warmth ?: current.warmth).coerceIn(1, 5),
                    intonation = (intonation ?: current.intonation).coerceIn(1, 5),
                    consistency = (consistency ?: current.consistency).coerceIn(1, 5),
                )
            )
        }
    }

    fun saveCurrentEvaluation() {
        viewModelScope.launch {
            val state = _uiState.value
            val sampleTitle = if (state.customTestText.isNotBlank()) {
                "Custom Phrase"
            } else {
                state.samples.firstOrNull { it.id == state.selectedSampleId }?.title ?: "English Sample"
            }
            val voiceId = when (state.draftProfile.engineMode) {
                VoiceEngineMode.NEURAL_GEMINI -> "gemini:${state.draftProfile.neuralPersona.voiceId}"
                VoiceEngineMode.ON_DEVICE_NEURAL -> "sherpa:${state.draftProfile.sherpaModelId}:${state.draftProfile.sherpaSpeakerId}"
                VoiceEngineMode.OFFLINE_ANDROID -> state.draftProfile.voiceId.ifBlank { "default" }
            }
            val entity = VoiceEvaluationEntity(
                voiceId = voiceId,
                voiceDisplayName = state.displayedVoiceName,
                presetName = "${state.draftProfile.engineMode.badge} · ${state.draftProfile.preset.label}",
                sampleTitle = sampleTitle,
                naturalness = state.ratingDraft.naturalness,
                clarity = state.ratingDraft.clarity,
                warmth = state.ratingDraft.warmth,
                intonation = state.ratingDraft.intonation,
                consistency = state.ratingDraft.consistency,
                measuredLatencyMs = state.lastLatencyMs,
                totalDurationMs = state.lastDurationMs,
            )
            evaluationRepo.saveEvaluation(entity)
            _uiState.update {
                it.copy(statusBanner = "Saved listening score (${String.format(Locale.US, "%.1f", entity.averageScore)} / 5.0) to local Room log.")
            }
        }
    }

    fun deleteEvaluation(id: Long) {
        viewModelScope.launch {
            evaluationRepo.deleteEvaluation(id)
        }
    }

    fun dismissBanner() {
        _uiState.update {
            it.copy(statusBanner = null, errorMessage = null, showOfflineFallbackAction = false)
        }
    }

    fun selectCompanionPreviewMode(mode: CompanionPreviewMode) {
        _uiState.update {
            it.copy(
                companionPreviewMode = mode,
                specialPoseOverride = null,
                statusBanner = when (mode) {
                    CompanionPreviewMode.LIVE -> "Live companion mode: synced to Anya's active emotion & voice."
                    CompanionPreviewMode.WALK -> "Walk animation preview using transparent Anya walk sprite."
                    CompanionPreviewMode.PEEK -> "Peek Mode preview — shows how Anya will peek from the screen edge in Phase 6."
                },
            )
        }
    }

    fun selectSpecialPose(poseKey: AnyaPoseKey) {
        val targetMode = when (poseKey) {
            AnyaPoseKey.WALK -> CompanionPreviewMode.WALK
            AnyaPoseKey.PEEK_EDGE -> CompanionPreviewMode.PEEK
            else -> CompanionPreviewMode.LIVE
        }
        _uiState.update {
            it.copy(
                companionPreviewMode = targetMode,
                specialPoseOverride = if (targetMode == CompanionPreviewMode.LIVE) poseKey else null,
                statusBanner = "Previewing ${poseKey.label} sprite pose.",
            )
        }
    }

    fun patAnya() {
        val cycle = listOf(AnyaEmotion.HAPPY, AnyaEmotion.PLAYFUL, AnyaEmotion.SHY, AnyaEmotion.SURPRISED)
        val nextEmotion = cycle[patCycleIndex % cycle.size]
        patCycleIndex++
        val prev = _uiState.value.emotionSnapshot.currentEmotion
        _uiState.update {
            it.copy(
                companionPreviewMode = CompanionPreviewMode.LIVE,
                specialPoseOverride = null,
                emotionSnapshot = EmotionSnapshot(
                    currentEmotion = nextEmotion,
                    previousEmotion = prev,
                    intensity = nextEmotion.defaultIntensity,
                    transitionProgress = 1f,
                    reason = "User tapped Anya",
                ),
            )
        }
        previewEmotion(nextEmotion)
    }

    fun previewEmotionForCompanion(emotion: AnyaEmotion) {
        _uiState.update {
            it.copy(companionPreviewMode = CompanionPreviewMode.LIVE, specialPoseOverride = null)
        }
        previewEmotion(emotion)
    }

    fun importCustomSprite(poseKey: AnyaPoseKey, uri: Uri) {
        viewModelScope.launch {
            val result = spritePackManager.importCustomSprite(
                context = getApplication<Application>(),
                poseKey = poseKey,
                sourceUri = uri,
            )
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        customSpritePaths = spritePackManager.scanCustomOverrides(),
                        statusBanner = "Imported custom transparent sprite for ${poseKey.label}.",
                        errorMessage = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to import custom sprite.",
                    )
                }
            }
        }
    }

    fun resetCustomSprites() {
        spritePackManager.clearAllCustomSprites()
        _uiState.update {
            it.copy(
                customSpritePaths = emptyMap(),
                statusBanner = "Restored all 15 built-in Eden Academy transparent sprites.",
            )
        }
    }

    fun selectLanguage(language: AnyaLanguage) {
        val localCount = _uiState.value.installedLanguageCounts[language] ?: 0
        val note = when {
            language == AnyaLanguage.ENGLISH -> "Switched to English (en-US)."
            _uiState.value.draftProfile.engineMode == VoiceEngineMode.ON_DEVICE_NEURAL ->
                "${language.displayName} has no official offline sherpa-onnx model yet. Switch to Sweet Neural (Gemini) or Local TTS."
            _uiState.value.draftProfile.engineMode == VoiceEngineMode.NEURAL_GEMINI ->
                "Switched to ${language.displayName} (${language.bcp47Tag}) via Sweet Neural — same persona identity (cached once played)."
            localCount > 0 ->
                "Switched to ${language.displayName} (${language.bcp47Tag}) — $localCount local voice${if (localCount == 1) "" else "s"} detected."
            else ->
                "No local ${language.displayName} voice installed on this device yet. Tap Install Device Voices or use Sweet Neural."
        }
        _uiState.update { state ->
            state.copy(
                customTestText = "",
                draftProfile = state.draftProfile.copy(activeLanguage = language),
                errorMessage = null,
                statusBanner = note,
            )
        }
    }

    fun selectAndPreviewLanguage(language: AnyaLanguage) {
        selectLanguage(language)
        val state = _uiState.value
        val snap = state.emotionSnapshot
        speakWithSmartOfflineRouting(
            SpeechRequest(
                text = language.sampleLine,
                sampleId = "lang_${language.isoCode}",
                profile = state.draftProfile.copy(activeLanguage = language),
                emotion = snap.currentEmotion,
                previousEmotion = snap.previousEmotion,
                emotionIntensity = snap.intensity,
                priority = SpeechPriorityTier.USER_DIRECT,
            )
        )
    }

    fun speakAgentReply(text: String, emotion: AnyaEmotion) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val state = _uiState.value
        val prev = state.emotionSnapshot.currentEmotion
        val intensity = emotion.defaultIntensity
        _uiState.update {
            it.copy(
                emotionSnapshot = EmotionSnapshot(
                    currentEmotion = emotion,
                    previousEmotion = prev,
                    intensity = intensity,
                    transitionProgress = 1f,
                    reason = "SKYDIVE reply",
                ),
            )
        }
        speakWithSmartOfflineRouting(
            SpeechRequest(
                text = trimmed,
                sampleId = "skydive_reply",
                profile = state.draftProfile,
                emotion = emotion,
                previousEmotion = prev,
                emotionIntensity = intensity,
                priority = SpeechPriorityTier.TASK_STATUS,
            )
        )
    }

    fun openSystemTtsSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = "Could not open Android TTS settings on this device.") }
        }
    }

    fun openInstallTtsVoices() {
        val ctx = getApplication<Application>()
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            openSystemTtsSettings()
        }
    }

    override fun onCleared() {
        super.onCleared()
        corePackJob?.cancel()
        sherpaInstallJob?.cancel()
        geminiProvider.release()
        sherpaProvider.release()
        localProvider.release()
    }
}
