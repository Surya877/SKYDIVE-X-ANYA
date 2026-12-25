package com.example

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.AnyaShakeMonitor
import com.example.anya_companion.CompanionPreviewMode
import com.example.core.configureAppCheck
import com.example.overlay_engine.AnyaOverlayStateBus
import com.example.overlay_engine.OverlayBuddyEvent
import com.example.ui.skydive.SkydiveAgentViewModel
import com.example.ui.theme.SkydiveAnyaTheme
import com.example.ui.voice.EnglishVoiceStudioScreen
import com.example.ui.voice.EnglishVoiceViewModel

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Optional Firebase App Check initialization before Compose/ViewModels (never blocks local mode).
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            SkydiveAnyaTheme {
                val voiceViewModel: EnglishVoiceViewModel = viewModel()
                val skydiveViewModel: SkydiveAgentViewModel = viewModel()
                val voiceUiState by voiceViewModel.uiState.collectAsStateWithLifecycle()
                val skydiveUiState by skydiveViewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                // Wire bi-directional talking between SKYDIVE brain and Anya companion
                LaunchedEffect(voiceViewModel, skydiveViewModel) {
                    skydiveViewModel.speakCallback = { text, emotion ->
                        voiceViewModel.speakAgentReply(text, emotion)
                    }
                    skydiveViewModel.visibilityCommandCallback = { cmd ->
                        voiceViewModel.handleVisibilityCommand(cmd)
                    }
                    skydiveViewModel.flightCommandCallback = { cmd ->
                        voiceViewModel.handleFlightCommand(cmd)
                    }
                    voiceViewModel.onAskAnyaPrompt = { prompt ->
                        skydiveViewModel.submitCommand(prompt)
                    }
                }

                // Track whether the in-app UI is alive so AnyaOverlayService can run full AI tasks headlessly if closed
                DisposableEffect(Unit) {
                    AnyaOverlayStateBus.setUiAttached(true)
                    onDispose {
                        AnyaOverlayStateBus.setUiAttached(false)
                    }
                }

                // Listen for hit-zone pokes, camera peek exit, travel arrival taps, voice commands, and heavy phone shakes triggered on the floating overlay
                LaunchedEffect(voiceViewModel, skydiveViewModel) {
                    AnyaOverlayStateBus.events.collect { event ->
                        when (event) {
                            is OverlayBuddyEvent.Hit -> voiceViewModel.handleBuddyHitZone(event.zone, event.recentCount)
                            OverlayBuddyEvent.HeavyShake -> voiceViewModel.handleHeavyShake()
                            OverlayBuddyEvent.ExitCameraPeek -> voiceViewModel.syncExitCameraPeek()
                            is OverlayBuddyEvent.TravelArrived ->
                                skydiveViewModel.performOverlayArrivedTap(event.targetX, event.targetY, event.label)
                            is OverlayBuddyEvent.TravelPatRetry ->
                                voiceViewModel.speakAgentReply(
                                    "Yay! Thanks for patting me! Going to ${event.label} again!",
                                    com.example.voice_engine.AnyaEmotion.HAPPY,
                                )
                            is OverlayBuddyEvent.VoiceWakeParachute ->
                                voiceViewModel.triggerParachuteDropIn(event.heardPhrase)
                            is OverlayBuddyEvent.VoiceCommand -> {
                                voiceViewModel.updateWakeTranscript(event.rawTranscript)
                                voiceViewModel.handleVoiceCommand(event.commandText, fromOverlayService = true)
                            }
                            is OverlayBuddyEvent.VoiceApproval -> {
                                voiceViewModel.updateWakeTranscript(event.rawTranscript)
                                when (event.decision) {
                                    com.example.agent_orchestrator.VoiceConfirmDecision.APPROVE -> skydiveViewModel.approvePendingStep()
                                    com.example.agent_orchestrator.VoiceConfirmDecision.CANCEL -> skydiveViewModel.cancelPendingStep()
                                    com.example.agent_orchestrator.VoiceConfirmDecision.NONE -> Unit
                                }
                            }
                        }
                    }
                }

                // Real Android Accelerometer shake detection while app is open (avoids double-firing when overlay service is running)
                val shakeMonitor = remember {
                    AnyaShakeMonitor(applicationContext) {
                        if (!AnyaOverlayStateBus.state.value.isServiceRunning) {
                            voiceViewModel.handleHeavyShake()
                        }
                    }
                }
                DisposableEffect(lifecycleOwner, shakeMonitor) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> shakeMonitor.start()
                            Lifecycle.Event.ON_PAUSE -> shakeMonitor.stop()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        shakeMonitor.stop()
                    }
                }

                // Keep the floating WindowManager overlay synced to live emotion, pose, tears, fainted state, speech bubble & custom sprites
                LaunchedEffect(
                    voiceUiState.emotionSnapshot.currentEmotion,
                    voiceUiState.specialPoseOverride,
                    voiceUiState.companionPreviewMode,
                    voiceUiState.customSpritePaths,
                    voiceUiState.isCrying,
                    voiceUiState.isFainted,
                    voiceUiState.buddySpeechBubble,
                ) {
                    val emotion = voiceUiState.emotionSnapshot.currentEmotion
                    val pose = when (voiceUiState.companionPreviewMode) {
                        CompanionPreviewMode.PEEK -> AnyaPoseKey.PEEK_EDGE
                        CompanionPreviewMode.WALK -> AnyaPoseKey.WALK
                        CompanionPreviewMode.LIVE -> voiceUiState.specialPoseOverride ?: AnyaPoseKey.forEmotion(emotion)
                    }
                    AnyaOverlayStateBus.updateCompanion(
                        emotion = emotion,
                        pose = pose,
                        customSpritePaths = voiceUiState.customSpritePaths,
                        speechBubbleText = voiceUiState.buddySpeechBubble.orEmpty(),
                        isCrying = voiceUiState.isCrying,
                        isFainted = voiceUiState.isFainted,
                    )
                }

                LaunchedEffect(skydiveUiState.emergencyStopped) {
                    AnyaOverlayStateBus.setEmergencyStopped(skydiveUiState.emergencyStopped)
                }

                EnglishVoiceStudioScreen(
                    viewModel = voiceViewModel,
                    skydiveViewModel = skydiveViewModel,
                )
            }
        }
    }
}
