package com.example.ui.voice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data_layer.VoiceEvaluationEntity
import com.example.ui.companion.AnyaCompanionTab
import com.example.ui.settings.Phase7DeviceGuideCard
import com.example.ui.skydive.SkydiveAgentTab
import com.example.ui.skydive.SkydiveAgentViewModel
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.VoidCanvas
import com.example.voice_engine.NeuralVoicePersona
import com.example.voice_engine.VoiceEngineMode
import com.example.voice_engine.VoiceStylePreset
import java.util.Locale

@Composable
fun EnglishVoiceStudioScreen(
    viewModel: EnglishVoiceViewModel,
    skydiveViewModel: SkydiveAgentViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val lipSyncFrame by viewModel.lipSyncFrame.collectAsStateWithLifecycle()
    val evaluations by viewModel.evaluations.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = listOf("Voice", "Anya", "ANYADIVE", "Emotions", "Voices", "Log")

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = VoidCanvas,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = viewModel::restoreDefaults,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("restore_defaults_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = stringResource(R.string.cd_reset_defaults),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Reset")
                        }
                        Button(
                            onClick = viewModel::saveProfile,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_voice_profile_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.hasUnsavedChanges) Icons.Outlined.Save else Icons.Outlined.BookmarkAdded,
                                contentDescription = stringResource(R.string.cd_save_profile),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (uiState.hasUnsavedChanges) "Save Voice Identity" else "Voice Identity Saved",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ElectricBlue.copy(alpha = 0.08f),
                            VoidCanvas,
                            VoidCanvas,
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
            ) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusChip(
                            label = stringResource(R.string.phase_badge),
                            accent = ElectricBlueGlow,
                        )
                        StatusChip(
                            label = when (uiState.draftProfile.engineMode) {
                                VoiceEngineMode.NEURAL_GEMINI -> "NEURAL + CACHE"
                                VoiceEngineMode.ON_DEVICE_NEURAL -> "OFFLINE NEURAL"
                                VoiceEngineMode.OFFLINE_ANDROID -> "OFFLINE LOCAL"
                            },
                            accent = when (uiState.draftProfile.engineMode) {
                                VoiceEngineMode.NEURAL_GEMINI -> AnyaRose
                                VoiceEngineMode.ON_DEVICE_NEURAL -> ElectricBlueGlow
                                VoiceEngineMode.OFFLINE_ANDROID -> EmeraldSpark
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.studio_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.studio_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Segmented tab navigation
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = VoidCanvas,
                    contentColor = ElectricBlueGlow,
                    edgePadding = 12.dp,
                ) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("voice_tab_$idx"),
                            text = {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }

                when {
                    uiState.isInitializing -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = ElectricBlueGlow)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Inspecting installed English TTS voices...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    selectedTab == 0 -> PreviewAndTuneTab(
                        uiState = uiState,
                        playbackState = playbackState,
                        viewModel = viewModel,
                    )

                    selectedTab == 1 -> AnyaCompanionTab(
                        uiState = uiState,
                        playbackState = playbackState,
                        lipSyncFrame = lipSyncFrame,
                        onPreviewEmotion = viewModel::previewEmotionForCompanion,
                        onPatAnya = viewModel::patAnya,
                        onHitSprite = viewModel::handleBuddyHitAt,
                        onHitZoneDirect = viewModel::handleBuddyHitZone,
                        onHeavyShake = viewModel::handleHeavyShake,
                        onVisibilityCommand = viewModel::handleVisibilityCommand,
                        onToggleAutoMood = viewModel::toggleAutoLiveMood,
                        onDragBehaviorChange = viewModel::setDragBehavior,
                        onAskAnyaChange = viewModel::updateAskAnyaInput,
                        onSubmitAskAnya = viewModel::submitAskAnya,
                        onSelectPreviewMode = viewModel::selectCompanionPreviewMode,
                        onSelectSpecialPose = viewModel::selectSpecialPose,
                        onSpeakGreeting = viewModel::previewActiveSample,
                        onStopSpeech = viewModel::stopSpeech,
                        onImportCustomSprite = viewModel::importCustomSprite,
                        onResetCustomSprites = viewModel::resetCustomSprites,
                        onDismissBanner = viewModel::dismissBanner,
                        onTriggerParachuteDrop = viewModel::triggerParachuteDropIn,
                        onVoiceCommand = { cmd -> viewModel.handleVoiceCommand(cmd, fromOverlayService = false) },
                        onWakeWordStateChange = viewModel::updateWakeWordState,
                        onWakeTranscript = viewModel::updateWakeTranscript,
                        onOwnerCheckResult = viewModel::handleOwnerCheckResult,
                        onOwnerNameChange = viewModel::updateOwnerNameInput,
                        onSaveOwnerName = viewModel::saveOwnerName,
                    )

                    selectedTab == 2 -> SkydiveAgentTab(
                        viewModel = skydiveViewModel,
                    )

                    selectedTab == 3 -> EmotionsTab(
                        uiState = uiState,
                        viewModel = viewModel,
                    )

                    selectedTab == 4 -> VoicesAndCompareTab(
                        uiState = uiState,
                        viewModel = viewModel,
                    )

                    else -> QualityLogTab(
                        uiState = uiState,
                        evaluations = evaluations,
                        viewModel = viewModel,
                        onOpenAccessibilitySettings = skydiveViewModel::openAccessibilitySettings,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewAndTuneTab(
    uiState: EnglishVoiceUiState,
    playbackState: com.example.voice_engine.VoicePlaybackState,
    viewModel: EnglishVoiceViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            DismissibleBanner(
                message = uiState.errorMessage ?: uiState.statusBanner,
                isError = uiState.errorMessage != null,
                onDismiss = viewModel::dismissBanner,
                actionLabel = if (uiState.showOfflineFallbackAction) "Try Offline Local TTS" else null,
                onAction = if (uiState.showOfflineFallbackAction) viewModel::switchToOfflineAndPreview else null,
            )
        }

        item {
            EngineModeSwitcher(
                selectedMode = uiState.draftProfile.engineMode,
                onSelectMode = viewModel::setEngineMode,
            )
        }

        item {
            CompactLanguageSwitcherRow(
                selectedLanguage = uiState.draftProfile.activeLanguage,
                installedCounts = uiState.installedLanguageCounts,
                onSelectLanguage = viewModel::selectLanguage,
            )
        }

        item {
            AnyaVoiceHeroCard(
                voiceName = uiState.displayedVoiceName,
                engineName = uiState.activeEngineName,
                presetLabel = uiState.draftProfile.preset.label,
                isNeuralMode = uiState.isNeuralMode,
                activeTestText = uiState.activeTestText,
                playbackState = playbackState,
                lastLatencyMs = uiState.lastLatencyMs,
                onPlayClick = viewModel::previewActiveSample,
                onPauseClick = viewModel::pauseSpeech,
                onResumeClick = viewModel::resumeSpeech,
                onStopClick = viewModel::stopSpeech,
            )
        }

        if (uiState.isOnDeviceNeuralMode) {
            item {
                LocalNeuralModelsCard(
                    selectedModelId = uiState.draftProfile.sherpaModelId,
                    selectedSpeakerId = uiState.draftProfile.sherpaSpeakerId,
                    isOnDeviceModeActive = true,
                    installedModelIds = uiState.installedSherpaModels,
                    installProgress = uiState.sherpaInstallProgress,
                    onDownloadModel = viewModel::downloadSherpaModel,
                    onCancelDownload = viewModel::cancelSherpaDownload,
                    onDeleteModel = viewModel::deleteSherpaModel,
                    onSelectSpeaker = viewModel::selectSherpaSpeaker,
                    onPreviewSpeaker = viewModel::previewSherpaSpeaker,
                )
            }
        }

        // Standard English Test Sentences
        item {
            SectionCard(title = "English Listening Samples", icon = Icons.Outlined.GraphicEq) {
                uiState.samples.forEach { sample ->
                    val selected = uiState.customTestText.isBlank() && uiState.selectedSampleId == sample.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { viewModel.previewSpecificSample(sample) }
                            .testTag("sample_${sample.id}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = sample.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    StatusChip(label = sample.focusTag.uppercase(), accent = AnyaRose)
                                    if (sample.id in uiState.cachedSampleIds) {
                                        StatusChip(label = "SAVED", accent = EmeraldSpark)
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = sample.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { viewModel.previewSpecificSample(sample) },
                                modifier = Modifier.testTag("play_sample_${sample.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayCircle,
                                    contentDescription = "Play ${sample.title}",
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uiState.customTestText,
                    onValueChange = viewModel::updateCustomTestText,
                    label = { Text("Try your own English line") },
                    placeholder = { Text("Type a natural sentence to test phrasing...") },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_preview_input"),
                )
            }
        }

        // Natural Style Presets (delivery mood for neural OR pitch/rate for local)
        item {
            SectionCard(
                title = when (uiState.draftProfile.engineMode) {
                    VoiceEngineMode.NEURAL_GEMINI -> "Sweet Kid Delivery Mood"
                    VoiceEngineMode.ON_DEVICE_NEURAL -> "On-Device Pace & Mood"
                    VoiceEngineMode.OFFLINE_ANDROID -> "Natural Delivery Presets"
                },
                icon = Icons.Outlined.Tune,
            ) {
                Text(
                    text = when (uiState.draftProfile.engineMode) {
                        VoiceEngineMode.NEURAL_GEMINI -> "Guides Gemini's natural acting tone—no robotic pitch shifting."
                        VoiceEngineMode.ON_DEVICE_NEURAL -> "Adjusts Kokoro/Piper speaking speed and emotion offsets offline."
                        VoiceEngineMode.OFFLINE_ANDROID -> "Balanced for a sweet, youthful female voice on your device's TTS engine."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = VoiceStylePreset.entries.filter { it != VoiceStylePreset.CUSTOM }
                    items(presets) { preset ->
                        val active = uiState.draftProfile.preset == preset
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { viewModel.applyPreset(preset) }
                                .testTag("preset_${preset.name.lowercase()}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) AnyaRose.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (active) AnyaRose else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) AnyaRose else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when (uiState.draftProfile.engineMode) {
                                        VoiceEngineMode.NEURAL_GEMINI -> preset.description.take(26)
                                        VoiceEngineMode.ON_DEVICE_NEURAL -> "Speed ${String.format(Locale.US, "%.2f", preset.speechRate)}×"
                                        VoiceEngineMode.OFFLINE_ANDROID -> "P ${String.format(Locale.US, "%.2f", preset.pitch)} · R ${String.format(Locale.US, "%.2f", preset.speechRate)}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Only show controls genuinely supported by the active provider
        item {
            val caps = uiState.capabilities
            val supportsPitch = caps?.supportsPitchControl == true
            val supportsRate = caps?.supportsSpeedControl == true
            SectionCard(
                title = if (supportsPitch) "Prosody Fine-Tuning" else "Playback & Offline Cache",
                icon = Icons.Outlined.Tune,
            ) {
                if (supportsPitch) {
                    LabeledSlider(
                        title = "Kid Brightness / Pitch",
                        valueText = "${String.format(Locale.US, "%.2f", uiState.draftProfile.pitch)}×",
                        value = uiState.draftProfile.pitch,
                        range = 0.85f..1.50f,
                        onValueChange = viewModel::updatePitch,
                        testTag = "pitch_slider",
                    )
                }
                if (supportsRate) {
                    LabeledSlider(
                        title = "Speaking Pace",
                        valueText = "${String.format(Locale.US, "%.2f", uiState.draftProfile.speechRate)}×",
                        value = uiState.draftProfile.speechRate,
                        range = 0.78f..1.25f,
                        onValueChange = viewModel::updateSpeechRate,
                        testTag = "rate_slider",
                    )
                }
                LabeledSlider(
                    title = "Output Volume",
                    valueText = "${(uiState.draftProfile.volume * 100).toInt()}%",
                    value = uiState.draftProfile.volume,
                    range = 0.2f..1.0f,
                    onValueChange = viewModel::updateVolume,
                    testTag = "volume_slider",
                )
                if (supportsRate) {
                    LabeledSlider(
                        title = "Natural Breath Pauses",
                        valueText = "${String.format(Locale.US, "%.2f", uiState.draftProfile.pauseScale)}×",
                        value = uiState.draftProfile.pauseScale,
                        range = 0.65f..1.45f,
                        onValueChange = viewModel::updatePauseScale,
                        testTag = "pause_slider",
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleOptionRow(
                        title = "Smooth sentence pausing",
                        subtitle = "Keeps greetings flowing naturally without awkward gaps",
                        checked = uiState.draftProfile.naturalPausingEnabled,
                        onCheckedChange = viewModel::toggleNaturalPausing,
                    )
                    ToggleOptionRow(
                        title = "Strip robotic typed laughs",
                        subtitle = "Stops Android TTS from reading \"hehe\" as \"hey hey\"",
                        checked = uiState.draftProfile.softenPunctuationEnabled,
                        onCheckedChange = viewModel::toggleSoftenPunctuation,
                    )
                }
            }
        }

        // Permanent Offline Exact Neural Voice Bank card (visible in both modes!)
        item {
            OfflineNeuralPackCard(
                personaName = uiState.draftProfile.neuralPersona.voiceId,
                cachedCoreCount = uiState.cachedCoreCount,
                totalCorePhrases = uiState.totalCorePhrases,
                cachedClipCount = uiState.cachedClipCount,
                cacheSizeBytes = uiState.cacheSizeBytes,
                preferCachedNeuralOffline = uiState.draftProfile.preferCachedNeuralOffline,
                progressCompleted = uiState.corePackProgress?.completed,
                progressTotal = uiState.corePackProgress?.total,
                progressLine = uiState.corePackProgress?.currentLine,
                onTogglePreferCached = viewModel::togglePreferCachedNeuralOffline,
                onDownloadPack = viewModel::downloadOfflineNeuralPack,
                onCancelDownload = viewModel::cancelOfflineNeuralPack,
                onClearPack = viewModel::clearNeuralCache,
            )
        }

        // Honest provider capabilities card
        item {
            val caps = uiState.capabilities
            if (caps != null) {
                SectionCard(title = "Provider Capabilities (Honest Check)", icon = Icons.Outlined.Settings) {
                    CapabilityBadgeRow(
                        "Offline Synthesis",
                        caps.supportsOfflineSynthesis,
                        when (uiState.draftProfile.engineMode) {
                            VoiceEngineMode.ON_DEVICE_NEURAL -> "100% offline Kokoro/Piper CPU synthesis for ANY new text"
                            VoiceEngineMode.OFFLINE_ANDROID -> "Zero internet required for installed local voices"
                            VoiceEngineMode.NEURAL_GEMINI -> "Cached clips replay offline; new lines use Gemini TTS"
                        },
                    )
                    CapabilityBadgeRow(
                        "Pitch / Pace Sliders",
                        caps.supportsPitchControl || caps.supportsSpeedControl,
                        when (uiState.draftProfile.engineMode) {
                            VoiceEngineMode.OFFLINE_ANDROID -> "Supported natively by Android TTS"
                            VoiceEngineMode.ON_DEVICE_NEURAL -> "Natural neural speed control (no metallic pitch warp)"
                            VoiceEngineMode.NEURAL_GEMINI -> "Managed by neural voice acting instead of pitch warp"
                        },
                    )
                    CapabilityBadgeRow(
                        "Pause & Resume",
                        caps.supportsPauseResume,
                        if (caps.supportsPauseResume) "Active for this engine" else "Not available",
                    )
                    CapabilityBadgeRow("Emotion Transitions", true, "Phase 2 · 12 states + smooth cosine blending")
                    CapabilityBadgeRow("Lip-Sync Visemes", caps.supportsVisemes, "Phase 3 amplitude / viseme sync")
                }
            }
        }
    }
}

@Composable
private fun VoicesAndCompareTab(
    uiState: EnglishVoiceUiState,
    viewModel: EnglishVoiceViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DismissibleBanner(
                message = uiState.errorMessage ?: uiState.statusBanner,
                isError = uiState.errorMessage != null,
                onDismiss = viewModel::dismissBanner,
                actionLabel = if (uiState.showOfflineFallbackAction) "Try Offline Local TTS" else null,
                onAction = if (uiState.showOfflineFallbackAction) viewModel::switchToOfflineAndPreview else null,
            )
        }

        item {
            EngineModeSwitcher(
                selectedMode = uiState.draftProfile.engineMode,
                onSelectMode = viewModel::setEngineMode,
            )
        }

        // Phase 4: Separate Japanese & Telugu Evaluation + Switcher
        item {
            LanguageEvaluationCard(
                selectedLanguage = uiState.draftProfile.activeLanguage,
                installedCounts = uiState.installedLanguageCounts,
                onSelectAndPreview = viewModel::selectAndPreviewLanguage,
                onInstallSystemVoices = viewModel::openInstallTtsVoices,
            )
        }

        // Open-weight On-Device Neural TTS (Kokoro-82M / Piper VITS via sherpa-onnx)
        item {
            LocalNeuralModelsCard(
                selectedModelId = uiState.draftProfile.sherpaModelId,
                selectedSpeakerId = uiState.draftProfile.sherpaSpeakerId,
                isOnDeviceModeActive = uiState.isOnDeviceNeuralMode,
                installedModelIds = uiState.installedSherpaModels,
                installProgress = uiState.sherpaInstallProgress,
                onDownloadModel = viewModel::downloadSherpaModel,
                onCancelDownload = viewModel::cancelSherpaDownload,
                onDeleteModel = viewModel::deleteSherpaModel,
                onSelectSpeaker = viewModel::selectSherpaSpeaker,
                onPreviewSpeaker = viewModel::previewSherpaSpeaker,
            )
        }

        // Neural Gemini Voices (Sweet Kid Personas)
        item {
            SectionCard(title = "Sweet Kid Neural Voices (Gemini TTS)", icon = Icons.Outlined.GraphicEq) {
                Text(
                    text = "Expressive human-like voices via Firebase AI Logic. Played clips cache locally for instant offline replay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeuralVoicePersona.entries.forEachIndexed { index, persona ->
                        NeuralPersonaCard(
                            persona = persona,
                            isSelected = uiState.isNeuralMode && uiState.draftProfile.neuralPersona == persona,
                            isTopPick = index == 0,
                            onSelect = { viewModel.selectNeuralPersona(persona) },
                            onPreview = { viewModel.previewNeuralPersona(persona) },
                        )
                    }
                }
            }
        }

        // Engine actions card
        item {
            SectionCard(title = "Offline Local Speech Engine", icon = Icons.Outlined.Settings) {
                Text(
                    text = uiState.localEngineName,
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlueGlow,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${uiState.installedVoices.size} local English voices detected · Ranked with verified female voices first (male voices pushed down).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = viewModel::refreshVoices,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("rescan_voices_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rescan", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = viewModel::openSystemTtsSettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_tts_settings_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Settings", maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = viewModel::openInstallTtsVoices,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("install_tts_voices_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Download Higher-Quality Offline Voices")
                }
            }
        }

        // Side-by-side A/B Comparison Deck
        if (uiState.compareVoiceA != null || uiState.compareVoiceB != null) {
            item {
                SectionCard(title = "A/B Blind Listening Compare", icon = Icons.Outlined.GraphicEq) {
                    Text(
                        text = "Plays the exact same English test line with identical pitch and pacing so you judge real voice quality.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ComparePlayCard(
                            slot = "VOICE A",
                            voiceName = uiState.compareVoiceA?.displayName ?: "Not set",
                            accent = ElectricBlueGlow,
                            enabled = uiState.compareVoiceA != null,
                            onClick = {
                                uiState.compareVoiceA?.let { viewModel.previewVoiceCandidate(it, "compare_a") }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        ComparePlayCard(
                            slot = "VOICE B",
                            voiceName = uiState.compareVoiceB?.displayName ?: "Not set",
                            accent = AnyaRose,
                            enabled = uiState.compareVoiceB != null,
                            onClick = {
                                uiState.compareVoiceB?.let { viewModel.previewVoiceCandidate(it, "compare_b") }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (uiState.installedVoices.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, AmberSignal.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "No English voices reported yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberSignal,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "On Vivo T4 5G / Android 15–16, install English voice data inside Google Speech Services, then tap Rescan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(uiState.installedVoices, key = { _, v -> v.id }) { index, candidate ->
                VoiceCandidateCard(
                    candidate = candidate,
                    isSelected = uiState.draftProfile.engineMode == VoiceEngineMode.OFFLINE_ANDROID && candidate.id == uiState.draftProfile.voiceId,
                    isTopPick = index == 0,
                    isCompareA = candidate.id == uiState.compareVoiceA?.id,
                    isCompareB = candidate.id == uiState.compareVoiceB?.id,
                    onSelect = { viewModel.selectVoice(candidate) },
                    onPreview = { viewModel.previewVoiceCandidate(candidate) },
                    onSetA = { viewModel.setCompareVoiceA(candidate) },
                    onSetB = { viewModel.setCompareVoiceB(candidate) },
                )
            }
        }
    }
}

@Composable
private fun QualityLogTab(
    uiState: EnglishVoiceUiState,
    evaluations: List<VoiceEvaluationEntity>,
    viewModel: EnglishVoiceViewModel,
    onOpenAccessibilitySettings: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            DismissibleBanner(
                message = uiState.errorMessage ?: uiState.statusBanner,
                isError = uiState.errorMessage != null,
                onDismiss = viewModel::dismissBanner,
            )
        }

        item {
            SectionCard(title = "Score Current Voice Quality", icon = Icons.Outlined.Tune) {
                Text(
                    text = "${uiState.displayedVoiceName} · ${uiState.draftProfile.engineMode.badge} · ${uiState.draftProfile.preset.label}",
                    style = MaterialTheme.typography.titleSmall,
                    color = AnyaRose,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (uiState.lastLatencyMs > 0L) {
                        val cacheNote = if (uiState.lastServedFromCache) " (cached)" else ""
                        "Last measured latency: ${uiState.lastLatencyMs} ms$cacheNote · Duration: ${uiState.lastDurationMs} ms"
                    } else {
                        "Preview a sample first to capture real synthesis latency."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                RatingSliderRow("Naturalness", uiState.ratingDraft.naturalness, { viewModel.updateRating(naturalness = it) })
                RatingSliderRow("Clarity", uiState.ratingDraft.clarity, { viewModel.updateRating(clarity = it) })
                RatingSliderRow("Warmth", uiState.ratingDraft.warmth, { viewModel.updateRating(warmth = it) })
                RatingSliderRow("Intonation", uiState.ratingDraft.intonation, { viewModel.updateRating(intonation = it) })
                RatingSliderRow("Consistency", uiState.ratingDraft.consistency, { viewModel.updateRating(consistency = it) })
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = viewModel::saveCurrentEvaluation,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_evaluation_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Log Listening Benchmark")
                }
            }
        }

        // Honest Phase Gate Status
        item {
            SectionCard(title = "Phase Milestone Status", icon = Icons.Outlined.Settings) {
                CapabilityBadgeRow("Phase 1 · English Voice MVP", true, "Gemini Sweet Neural + Offline Bank + Android TTS")
                CapabilityBadgeRow("On-Device Neural (Kokoro / Piper)", true, "sherpa-onnx 2.0.4 bundled with in-app downloader")
                CapabilityBadgeRow("Phase 2 · 12 Emotions & Queue", true, "Cosine transitions + Smart Silence + 5-tier queue")
                CapabilityBadgeRow("Phase 3 · Lip-Sync & Sprites", true, "15 transparent 240×240 RGBA sprites + PCM RMS sync")
                CapabilityBadgeRow("Phase 4 · JA / TE Evaluation", true, "Separate cloud + sherpa-onnx + device voice checks")
                CapabilityBadgeRow("Phase 5 · ANYADIVE Agent & Ollama LAN", true, "AccessibilityService + Gemini/Ollama + Safety Gate + STOP")
                CapabilityBadgeRow("Phase 6 · Overlay & Real Peek Mode", true, "Foreground Service + WindowManager + lip-sync bounce")
                CapabilityBadgeRow("Phase 7 · Final Tests & Vivo T4 5G Guide", true, "Live readiness checks, icon & full checklist ready")
            }
        }

        // Phase 7: Live Device Readiness, Vivo T4 5G & Android 16 Guide, and Real-Device Checklist
        item {
            Phase7DeviceGuideCard(
                installedSherpaModels = uiState.installedSherpaModels.size,
                cachedNeuralClips = uiState.cachedClipCount,
                onOpenTtsSettings = viewModel::openSystemTtsSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            )
        }

        if (evaluations.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        text = "No saved listening benchmarks yet. Preview two voices, score them above, and log your results in local Room storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(evaluations, key = { it.id }) { eval ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = eval.voiceDisplayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                StatusChip(
                                    label = "${String.format(Locale.US, "%.1f", eval.averageScore)}/5",
                                    accent = EmeraldSpark,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${eval.presetName} · ${eval.sampleTitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "NAT ${eval.naturalness}  CLR ${eval.clarity}  WRM ${eval.warmth}  INT ${eval.intonation}  CON ${eval.consistency}  ·  ${eval.measuredLatencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlueGlow,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteEvaluation(eval.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete benchmark entry",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparePlayCard(
    slot: String,
    voiceName: String,
    accent: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(92.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("compare_play_${slot.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = if (enabled) 0.14f else 0.06f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (enabled) 0.5f else 0.2f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(slot, style = MaterialTheme.typography.labelSmall, color = accent)
                Icon(
                    imageVector = Icons.Outlined.PlayCircle,
                    contentDescription = "Play $slot",
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = voiceName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ElectricBlueGlow,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun LabeledSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = ElectricBlueGlow,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AnyaRose,
                activeTrackColor = ElectricBlue,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
        )
    }
}

@Composable
private fun ToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
