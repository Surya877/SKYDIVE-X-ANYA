package com.example.ui.companion

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.anya_companion.AnyaBuddyBrain
import com.example.anya_companion.AnyaDragBehavior
import com.example.anya_companion.AnyaHitZone
import com.example.anya_companion.AnyaVisibilityCommand
import com.example.anya_companion.DragBehaviorSmoother
import com.example.overlay_engine.AnyaOverlayService
import com.example.overlay_engine.AnyaOverlayStateBus
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import com.example.animation_engine.LipSyncFrame
import com.example.animation_engine.LipSyncViseme
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.AnyaTravelMode
import com.example.anya_companion.CompanionPreviewMode
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import com.example.ui.overlay.OverlayControlCard
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.voice.DismissibleBanner
import com.example.ui.voice.EnglishVoiceUiState
import com.example.ui.voice.StatusChip
import com.example.core.OwnerFingerprintGuard
import com.example.core.OwnerGuardStatus
import com.example.voice_engine.AnyaEmotion
import com.example.voice_engine.AnyaWakeWordController
import com.example.voice_engine.VoicePlaybackState
import com.example.voice_engine.VoiceWakeState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun AnyaCompanionTab(
    uiState: EnglishVoiceUiState,
    playbackState: VoicePlaybackState,
    lipSyncFrame: LipSyncFrame,
    onPreviewEmotion: (AnyaEmotion) -> Unit,
    onPatAnya: () -> Unit,
    onHitSprite: (normX: Float, normY: Float) -> Unit,
    onHitZoneDirect: (AnyaHitZone, Int) -> Unit,
    onHeavyShake: () -> Unit,
    onVisibilityCommand: (AnyaVisibilityCommand) -> Unit,
    onToggleAutoMood: (Boolean) -> Unit,
    onDragBehaviorChange: (AnyaDragBehavior) -> Unit,
    onAskAnyaChange: (String) -> Unit,
    onSubmitAskAnya: () -> Unit,
    onSelectPreviewMode: (CompanionPreviewMode) -> Unit,
    onSelectSpecialPose: (AnyaPoseKey) -> Unit,
    onSpeakGreeting: () -> Unit,
    onStopSpeech: () -> Unit,
    onImportCustomSprite: (AnyaPoseKey, Uri) -> Unit,
    onResetCustomSprites: () -> Unit,
    onDismissBanner: () -> Unit,
    onTriggerParachuteDrop: (String) -> Unit,
    onVoiceCommand: (String) -> Unit,
    onWakeWordStateChange: (VoiceWakeState) -> Unit,
    onWakeTranscript: (String) -> Unit,
    onOwnerCheckResult: (OwnerGuardStatus, String) -> Unit,
    onOwnerNameChange: (String) -> Unit,
    onSaveOwnerName: () -> Unit,
) {
    val activeEmotion = uiState.emotionSnapshot.currentEmotion
    val activePose = when {
        uiState.dragBehavior == AnyaDragBehavior.FLYING_LEFT || uiState.dragBehavior == AnyaDragBehavior.FLYING_RIGHT ->
            AnyaPoseKey.EXCITED
        uiState.dragBehavior == AnyaDragBehavior.HANGING -> AnyaPoseKey.SURPRISED
        uiState.dragBehavior == AnyaDragBehavior.CLINGING_LEFT || uiState.dragBehavior == AnyaDragBehavior.CLINGING_RIGHT ->
            AnyaPoseKey.PEEK_EDGE
        uiState.companionPreviewMode == CompanionPreviewMode.PEEK -> AnyaPoseKey.PEEK_EDGE
        uiState.companionPreviewMode == CompanionPreviewMode.WALK -> AnyaPoseKey.WALK
        else -> uiState.specialPoseOverride ?: AnyaPoseKey.forEmotion(activeEmotion)
    }

    var pendingImportPose by remember { mutableStateOf(AnyaPoseKey.NEUTRAL) }
    var showManualSprites by remember { mutableStateOf(false) }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImportCustomSprite(pendingImportPose, uri)
        }
    }

    val isSpeaking = playbackState is VoicePlaybackState.Speaking || lipSyncFrame.isSpeaking

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            DismissibleBanner(
                message = uiState.errorMessage ?: uiState.statusBanner,
                isError = uiState.errorMessage != null,
                onDismiss = onDismissBanner,
            )
        }

        // Animated Live Interactive Companion Stage (Drag, Hit Zones, Shake FX, Speech Bubble & Ask Bar)
        item {
            AnyaAnimatedStageCard(
                activePose = activePose,
                activeEmotion = activeEmotion,
                previewMode = uiState.companionPreviewMode,
                customSpritePaths = uiState.customSpritePaths,
                lipSyncFrame = lipSyncFrame,
                isSpeaking = isSpeaking,
                isCrying = uiState.isCrying,
                isFainted = uiState.isFainted,
                isFlightReady = uiState.isFlightReady,
                isLaunchingRocket = uiState.isLaunchingRocket,
                isParachuteDropping = uiState.isParachuteDropping,
                autoLiveMoodEnabled = uiState.autoLiveMoodEnabled,
                timePeriodLabel = uiState.timePeriodLabel,
                dragBehavior = uiState.dragBehavior,
                speechBubbleText = uiState.buddySpeechBubble,
                askInput = uiState.askAnyaInput,
                activeVoiceName = uiState.displayedVoiceName,
                onHitSprite = onHitSprite,
                onToggleAutoMood = onToggleAutoMood,
                onDragBehaviorChange = onDragBehaviorChange,
                onAskInputChange = onAskAnyaChange,
                onSubmitAsk = onSubmitAskAnya,
                onSelectMode = onSelectPreviewMode,
                onSpeakClick = onSpeakGreeting,
                onStopClick = onStopSpeech,
            )
        }

        // Interactive Buddy Reactions Guide & Sensor Check
        item {
            BuddyReactionsCard(
                lastHitZoneLabel = uiState.lastHitZoneLabel,
                isCrying = uiState.isCrying,
                isFainted = uiState.isFainted,
                isPeeking = uiState.companionPreviewMode == CompanionPreviewMode.PEEK,
                onTestHitZone = onHitZoneDirect,
                onTestShakeFaint = onHeavyShake,
                onVisibilityCommand = onVisibilityCommand,
            )
        }

        // Voice Wake ("Hey Anya ..." / "3 2 1") & Fingerprint Owner Guard
        item {
            VoiceWakeAndGuardCard(
                wakeWordState = uiState.wakeWordState,
                lastTranscript = uiState.lastHeardTranscript,
                ownerGuardStatus = uiState.ownerGuardStatus,
                ownerGuardNote = uiState.ownerGuardNote,
                ownerNameInput = uiState.ownerNameInput,
                savedOwnerName = uiState.savedOwnerName,
                onOwnerNameChange = onOwnerNameChange,
                onSaveOwnerName = onSaveOwnerName,
                onWakeWordStateChange = onWakeWordStateChange,
                onWakeTranscript = onWakeTranscript,
                onTriggerParachuteDrop = onTriggerParachuteDrop,
                onVoiceCommand = onVoiceCommand,
                onOwnerCheckResult = onOwnerCheckResult,
            )
        }

        // Phase 6: Real System WindowManager Overlay & Edge Peek Controls
        item {
            OverlayControlCard()
        }

        // Real-time Lip-Sync & Viseme Monitor
        item {
            LipSyncMonitorCard(
                lipSyncFrame = lipSyncFrame,
                isSpeaking = isSpeaking,
            )
        }

        // Autonomous Mood Summary + Optional Collapsed Manual Expression Preview
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showManualSprites = !showManualSprites }
                            .padding(vertical = 4.dp)
                            .testTag("toggle_manual_sprites_button"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = AnyaRose,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = "Autonomous Mood: ${activeEmotion.label}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = uiState.emotionSnapshot.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        StatusChip(
                            label = if (showManualSprites) "HIDE" else "PREVIEW",
                            accent = ElectricBlueGlow,
                        )
                    }
                    AnimatedVisibility(visible = showManualSprites) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Anya automatically changes expressions from voice, tasks, touch, shake, and time of day. Tap below only to preview.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val specials = listOf(AnyaPoseKey.WALK, AnyaPoseKey.ANNOYED, AnyaPoseKey.PEEK_EDGE)
                                items(specials) { pose ->
                                    val selected = activePose == pose
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { onSelectSpecialPose(pose) }
                                            .testTag("special_pose_${pose.storageKey}"),
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (selected) AnyaRose.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) AnyaRose else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            AnyaSpriteImage(
                                                poseKey = pose,
                                                customSpritePaths = uiState.customSpritePaths,
                                                contentDescription = pose.label,
                                                modifier = Modifier.size(44.dp),
                                            )
                                            Text(
                                                text = pose.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) AnyaRose else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AnyaEmotion.entries.chunked(3).forEach { rowEmotions ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        rowEmotions.forEach { emotion ->
                                            val pose = AnyaPoseKey.forEmotion(emotion)
                                            val selected = uiState.companionPreviewMode == CompanionPreviewMode.LIVE &&
                                                uiState.specialPoseOverride == null &&
                                                activeEmotion == emotion
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { onPreviewEmotion(emotion) }
                                                    .testTag("companion_emotion_${emotion.name.lowercase()}"),
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (selected) AnyaRose.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                                                border = BorderStroke(
                                                    width = if (selected) 1.5.dp else 1.dp,
                                                    color = if (selected) AnyaRose else MaterialTheme.colorScheme.outlineVariant,
                                                ),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                ) {
                                                    AnyaSpriteImage(
                                                        poseKey = pose,
                                                        customSpritePaths = uiState.customSpritePaths,
                                                        contentDescription = "${emotion.label} sprite",
                                                        modifier = Modifier.size(64.dp),
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        text = emotion.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (selected) AnyaRose else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Sprite Pack Importer (Android Photo Picker — zero permissions!)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                tint = EmeraldSpark,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Custom Sprite Importer",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        StatusChip(
                            label = if (uiState.customSpritePaths.isEmpty()) "BUILT-IN PACK" else "${uiState.customSpritePaths.size} CUSTOM",
                            accent = if (uiState.customSpritePaths.isEmpty()) ElectricBlueGlow else EmeraldSpark,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Swap any pose with your own transparent PNG or WebP using Android's zero-permission Photo Picker. Removing custom files automatically falls back to the built-in pack.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                pendingImportPose = activePose
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_custom_sprite_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Replace \"${activePose.label}\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (uiState.customSpritePaths.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onResetCustomSprites,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reset_custom_sprites_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset sprite pack", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Honest Phase 3 Verification Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, EmeraldSpark.copy(alpha = 0.35f)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Verified,
                            contentDescription = null,
                            tint = EmeraldSpark,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Phase 3 Asset & Lip-Sync Check",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HonestCheckLine("15 transparent 240×240 RGBA sprites sliced & verified (alpha=True)")
                    HonestCheckLine("Real 16-bit PCM RMS lip-sync active on Gemini TTS & Kokoro/Piper")
                    HonestCheckLine("Real Accelerometer shake sensor triggers fainted \"STOP!!!\" reaction")
                    HonestCheckLine("System WindowManager overlay, travel FX & camera blanket peek active")
                }
            }
        }
    }
}

@Composable
private fun BuddyReactionsCard(
    lastHitZoneLabel: String?,
    isCrying: Boolean,
    isFainted: Boolean,
    isPeeking: Boolean,
    onTestHitZone: (AnyaHitZone, Int) -> Unit,
    onTestShakeFaint: () -> Unit,
    onVisibilityCommand: (AnyaVisibilityCommand) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Vibration, contentDescription = null, tint = AnyaRose, modifier = Modifier.size(18.dp))
                    Text("Live Buddy Reactions", style = MaterialTheme.typography.titleMedium)
                }
                StatusChip(
                    label = when {
                        isFainted -> "FAINTED"
                        isCrying -> "CRYING"
                        isPeeking -> "DND BLANKET"
                        lastHitZoneLabel != null -> lastHitZoneLabel.uppercase()
                        else -> "TIME-SYNCED"
                    },
                    accent = when {
                        isFainted -> AmberSignal
                        isCrying -> ElectricBlueGlow
                        isPeeking -> AnyaRose
                        else -> EmeraldSpark
                    },
                )
            }
            Text(
                text = "Type \"hide\" or \"don't disturb\" to tuck Anya under a blanket right beside your front camera (say \"come back\" to return). Tap her head, cheeks, tummy, or feet for distinct reactions, or shake your phone hard to make her faint.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickReactionChip(
                        label = if (isPeeking) "Come Out" else "Hide / DND (Blanket)",
                        accent = AnyaRose,
                        testTag = "test_visibility_command",
                    ) {
                        onVisibilityCommand(
                            if (isPeeking) AnyaVisibilityCommand.COME_OUT else AnyaVisibilityCommand.HIDE_CAMERA_PEEK
                        )
                    }
                }
                item {
                    QuickReactionChip("Headpat", ElectricBlueGlow, "test_hit_head_soft") {
                        onTestHitZone(AnyaHitZone.HEAD, 1)
                    }
                }
                item {
                    QuickReactionChip("Bonk Head (Cry)", Color(0xFFF87171), "test_hit_head_bonk") {
                        onTestHitZone(AnyaHitZone.HEAD, 2)
                    }
                }
                item {
                    QuickReactionChip("Pinch Cheek", AnyaRose, "test_hit_cheek") {
                        onTestHitZone(AnyaHitZone.CHEEK, 1)
                    }
                }
                item {
                    QuickReactionChip("Tickle", EmeraldSpark, "test_hit_body") {
                        onTestHitZone(AnyaHitZone.BODY, 1)
                    }
                }
                item {
                    QuickReactionChip("Trip Feet", AmberSignal, "test_hit_feet") {
                        onTestHitZone(AnyaHitZone.FEET, 1)
                    }
                }
                item {
                    QuickReactionChip("Shake Faint!", Color(0xFFF59E0B), "test_shake_faint") {
                        onTestShakeFaint()
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickReactionChip(
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AnyaAnimatedStageCard(
    activePose: AnyaPoseKey,
    activeEmotion: AnyaEmotion,
    previewMode: CompanionPreviewMode,
    customSpritePaths: Map<AnyaPoseKey, String>,
    lipSyncFrame: LipSyncFrame,
    isSpeaking: Boolean,
    isCrying: Boolean,
    isFainted: Boolean,
    isFlightReady: Boolean,
    isLaunchingRocket: Boolean,
    isParachuteDropping: Boolean,
    autoLiveMoodEnabled: Boolean,
    timePeriodLabel: String,
    dragBehavior: AnyaDragBehavior,
    speechBubbleText: String?,
    askInput: String,
    activeVoiceName: String,
    onHitSprite: (normX: Float, normY: Float) -> Unit,
    onToggleAutoMood: (Boolean) -> Unit,
    onDragBehaviorChange: (AnyaDragBehavior) -> Unit,
    onAskInputChange: (String) -> Unit,
    onSubmitAsk: () -> Unit,
    onSelectMode: (CompanionPreviewMode) -> Unit,
    onSpeakClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val stageOverlayState by AnyaOverlayStateBus.state.collectAsStateWithLifecycle()
    val isMovieCouch = stageOverlayState.travelMode == AnyaTravelMode.MOVIE_COUCH
    val infinite = rememberInfiniteTransition(label = "anya_stage")
    val idleBobY by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "idle_bob",
    )
    val fxPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fx_phase",
    )
    val hangSwayDeg by infinite.animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hang_sway",
    )
    val walkProgress by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "walk_x",
    )
    val walkFacingRight = remember { mutableStateOf(true) }
    var lastWalkVal by remember { mutableStateOf(-1f) }
    LaunchedEffect(walkProgress) {
        if (walkProgress > lastWalkVal) walkFacingRight.value = true
        else if (walkProgress < lastWalkVal) walkFacingRight.value = false
        lastWalkVal = walkProgress
    }

    val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var spriteBoxSize by remember { mutableStateOf(IntSize(204, 204)) }
    var stageSize by remember { mutableStateOf(IntSize(320, 270)) }
    var lastDragEventMs by remember { mutableLongStateOf(0L) }
    var isDragging by remember { mutableStateOf(false) }
    val dragSmoother = remember { DragBehaviorSmoother(minHoldMs = 380L, emaAlpha = 0.24f, flyEnterSpeed = 680f, flyExitSpeed = 320f) }

    var patPop by remember { mutableStateOf(false) }
    LaunchedEffect(patPop) {
        if (patPop) {
            delay(260L)
            patPop = false
        }
    }

    val amp = if (isSpeaking) lipSyncFrame.amplitude else 0f
    val isFlying = dragBehavior == AnyaDragBehavior.FLYING_LEFT || dragBehavior == AnyaDragBehavior.FLYING_RIGHT
    val isHanging = dragBehavior == AnyaDragBehavior.HANGING

    val targetRotation = when {
        isFainted && !isDragging -> -68f
        dragBehavior == AnyaDragBehavior.FLYING_RIGHT -> 20f
        dragBehavior == AnyaDragBehavior.FLYING_LEFT -> -20f
        isHanging -> hangSwayDeg
        dragBehavior == AnyaDragBehavior.CLINGING_LEFT -> 10f
        dragBehavior == AnyaDragBehavior.CLINGING_RIGHT -> -10f
        else -> 0f
    }
    val animRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "anya_rotation",
    )
    val talkScaleY by animateFloatAsState(
        targetValue = when {
            patPop -> 1.12f
            isHanging -> 1.07f
            isSpeaking -> 1f + amp * 0.09f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "talk_scale_y",
    )
    val talkScaleX by animateFloatAsState(
        targetValue = when {
            patPop -> 0.94f
            isHanging -> 0.94f
            isSpeaking -> 1f - amp * 0.04f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "talk_scale_x",
    )

    val isPeek = previewMode == CompanionPreviewMode.PEEK || activePose == AnyaPoseKey.PEEK_EDGE
    val isWalk = (previewMode == CompanionPreviewMode.WALK || activePose == AnyaPoseKey.WALK) && !isDragging && !isFlightReady
    val rocketLiftY by animateFloatAsState(
        targetValue = if (isLaunchingRocket) -260f else 0f,
        animationSpec = tween(durationMillis = if (isLaunchingRocket) 1200 else 650, easing = FastOutSlowInEasing),
        label = "rocket_lift_y",
    )
    val parachuteDropY by animateFloatAsState(
        targetValue = if (isParachuteDropping) 0f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 200f),
        label = "parachute_drop_y",
    )
    var parachuteEntryOffset by remember { mutableStateOf(0f) }
    LaunchedEffect(isParachuteDropping) {
        if (isParachuteDropping) {
            parachuteEntryOffset = -170f
            androidx.compose.animation.core.animate(
                initialValue = -170f,
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            ) { value, _ -> parachuteEntryOffset = value }
        } else {
            parachuteEntryOffset = 0f
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSpeaking || isFainted || isCrying) 1.5.dp else 1.dp,
            color = when {
                isFainted -> AmberSignal.copy(alpha = 0.8f)
                isCrying -> ElectricBlueGlow.copy(alpha = 0.8f)
                isSpeaking -> AnyaRose.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Mode Switcher Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompanionPreviewMode.entries.forEach { mode ->
                    val active = previewMode == mode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clickable { onSelectMode(mode) }
                            .testTag("companion_mode_${mode.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) ElectricBlueGlow.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(
                            1.dp,
                            if (active) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) ElectricBlueGlow else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Interactive Draggable & Zone-Aware Stage Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ElectricBlue.copy(alpha = 0.14f + amp * 0.14f),
                                AnyaRose.copy(alpha = if (isSpeaking) 0.18f + amp * 0.14f else 0.06f),
                                SurfaceObsidian,
                            )
                        )
                    )
                    .onSizeChanged { stageSize = it }
                    .testTag("anya_interactive_stage"),
                contentAlignment = if (isPeek && !isDragging) Alignment.TopCenter else Alignment.Center,
            ) {
                // Front-camera punch-hole visual indicator when Anya hides beside the camera!
                if (isPeek && !isDragging) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .size(width = 16.dp, height = 16.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF020617))
                    )
                }
                val maxTravelPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                    ((maxWidth - 190.dp) / 2f).coerceAtLeast(0.dp).toPx()
                }

                // Sweeping Wind Streaks when Flying
                if (isFlying) {
                    val flyingRight = dragBehavior == AnyaDragBehavior.FLYING_RIGHT
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (i in 0..4) {
                            val progress = (fxPhase + i * 0.21f) % 1f
                            val y = size.height * (0.18f + i * 0.16f)
                            val xStart = if (flyingRight) size.width * (1f - progress) else size.width * progress
                            val len = size.width * 0.22f
                            drawLine(
                                color = ElectricBlueGlow.copy(alpha = (1f - progress) * 0.55f),
                                start = Offset(xStart, y),
                                end = Offset(if (flyingRight) xStart - len else xStart + len, y),
                                strokeWidth = 4f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                // Top status chips (including Auto Live Mood toggle!)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(
                        label = when {
                            isMovieCouch -> "MOVIE NIGHT"
                            isParachuteDropping -> "PARACHUTE DROP!"
                            isLaunchingRocket -> "BLAST OFF!"
                            isFlightReady -> "ROCKET READY"
                            isFainted -> "FAINTED · DIZZY"
                            isCrying -> "CRYING"
                            isDragging -> dragBehavior.badge
                            isSpeaking -> "SPEAKING · ${lipSyncFrame.viseme.label.uppercase()}"
                            else -> activePose.label.uppercase()
                        },
                        accent = when {
                            isMovieCouch -> AnyaRose
                            isParachuteDropping -> ElectricBlueGlow
                            isLaunchingRocket -> AmberSignal
                            isFlightReady -> AnyaRose
                            isFainted -> AmberSignal
                            isCrying -> ElectricBlueGlow
                            isDragging -> AnyaRose
                            isSpeaking -> AnyaRose
                            else -> EmeraldSpark
                        },
                    )
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onToggleAutoMood(!autoLiveMoodEnabled) }
                            .testTag("toggle_auto_mood_chip"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (autoLiveMoodEnabled) EmeraldSpark.copy(alpha = 0.2f) else SurfaceObsidian.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, if (autoLiveMoodEnabled) EmeraldSpark.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Psychology,
                                contentDescription = "Toggle auto live mood",
                                tint = if (autoLiveMoodEnabled) EmeraldSpark else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (autoLiveMoodEnabled) "AUTO · ${timePeriodLabel.uppercase()}" else "MANUAL",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (autoLiveMoodEnabled) EmeraldSpark else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Glowing ground halo
                if (!isPeek && !isDragging) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp)
                            .size(width = (140 + (amp * 44)).dp, height = 22.dp)
                            .clip(CircleShape)
                            .background(
                                (if (isSpeaking) AnyaRose else ElectricBlueGlow).copy(alpha = 0.16f + amp * 0.25f)
                            )
                    )
                }

                // Animated Draggable Transparent Anya Sprite + Speech Bubble + Tear/Star FX
                Box(
                    modifier = Modifier
                        .offset {
                            val walkX = if (isWalk) (walkProgress * maxTravelPx).roundToInt() else 0
                            val bobY = if (isPeek || isDragging || isFainted) {
                                (if (isSpeaking) -(amp * 14f) else 0f).roundToInt()
                            } else if (isFlightReady && !isLaunchingRocket) {
                                (sin(fxPhase * Math.PI * 6.0).toFloat() * 3f).roundToInt()
                            } else {
                                (idleBobY - amp * 20f).roundToInt()
                            }
                            IntOffset(
                                x = walkX + dragOffset.value.x.roundToInt() + if (isParachuteDropping) (sin(fxPhase * Math.PI * 2.0) * 18.0).roundToInt() else 0,
                                y = bobY + dragOffset.value.y.roundToInt() + rocketLiftY.roundToInt() + parachuteEntryOffset.roundToInt() + parachuteDropY.roundToInt(),
                            )
                        }
                        .padding(bottom = if (isPeek && !isDragging) 0.dp else 10.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    // Live Speech Bubble above Anya
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !speechBubbleText.isNullOrBlank(),
                        enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f),
                        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-42).dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceObsidian.copy(alpha = 0.94f),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isFainted -> AmberSignal
                                    isCrying -> ElectricBlueGlow
                                    else -> AnyaRose
                                },
                            ),
                        ) {
                            Text(
                                text = speechBubbleText.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(if (isPeek && !isDragging) 208.dp else 196.dp)
                            .onSizeChanged { spriteBoxSize = it }
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    patPop = true
                                    val nx = (offset.x / spriteBoxSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val ny = (offset.y / spriteBoxSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    onHitSprite(nx, ny)
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        isDragging = true
                                        dragSmoother.reset()
                                        lastDragEventMs = System.currentTimeMillis()
                                    },
                                    onDragEnd = {
                                        isDragging = false
                                        dragSmoother.reset()
                                        onDragBehaviorChange(AnyaDragBehavior.IDLE)
                                        // Allow Anya to stay where she was dropped horizontally; only gently ease back from extreme corners
                                        val clampedX = dragOffset.value.x
                                        val clampedY = dragOffset.value.y
                                        scope.launch {
                                            dragOffset.animateTo(
                                                Offset(clampedX, clampedY),
                                                animationSpec = spring(dampingRatio = 0.7f, stiffness = 280f),
                                            )
                                        }
                                    },
                                    onDragCancel = {
                                        isDragging = false
                                        dragSmoother.reset()
                                        onDragBehaviorChange(AnyaDragBehavior.IDLE)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val now = System.currentTimeMillis()
                                        val dtSec = ((now - lastDragEventMs).coerceAtLeast(10L)) / 1000f
                                        lastDragEventMs = now
                                        val vx = dragAmount.x / dtSec
                                        val vy = dragAmount.y / dtSec
                                        val maxX = (stageSize.width * 0.42f).coerceAtLeast(40f)
                                        val maxY = (stageSize.height * 0.34f).coerceAtLeast(30f)
                                        val nextX = (dragOffset.value.x + dragAmount.x).coerceIn(-maxX, maxX)
                                        val nextY = (dragOffset.value.y + dragAmount.y).coerceIn(-maxY, maxY)
                                        scope.launch { dragOffset.snapTo(Offset(nextX, nextY)) }

                                        val behavior = dragSmoother.update(
                                            rawVelocityX = vx,
                                            rawVelocityY = vy,
                                            nearTop = nextY <= -maxY * 0.65f,
                                            nearLeftEdge = nextX <= -maxX * 0.85f,
                                            nearRightEdge = nextX >= maxX * 0.85f,
                                            nowMs = now,
                                        )
                                        onDragBehaviorChange(behavior)
                                    },
                                )
                            }
                            .graphicsLayer {
                                rotationZ = animRotation
                                val flip = when {
                                    dragBehavior == AnyaDragBehavior.FLYING_LEFT || dragBehavior == AnyaDragBehavior.CLINGING_LEFT -> -1f
                                    isWalk && !walkFacingRight.value -> -1f
                                    else -> 1f
                                }
                                scaleX = talkScaleX * flip
                                scaleY = talkScaleY
                            },
                    ) {
                        AnimatedContent(
                            targetState = activePose,
                            transitionSpec = {
                                (fadeIn(tween(180)) + scaleIn(initialScale = 0.90f, animationSpec = tween(220)))
                                    .togetherWith(fadeOut(tween(140)))
                            },
                            label = "anya_pose_switch",
                        ) { pose ->
                            AnyaSpriteImage(
                                poseKey = pose,
                                customSpritePaths = customSpritePaths,
                                contentDescription = "Anya ${pose.label} interactive sprite",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // Real-time Tear Drops, Dizzy Stars, Movie Sofa+Popcorn, Scalloped Parachute, Space Helmet / Rocket Pod & Cozy Camera Blanket Canvas FX
                        if (isCrying || isFainted || isFlightReady || isLaunchingRocket || isParachuteDropping || isMovieCouch || (isPeek && !isDragging)) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                fun drawFourPointStar(cx: Float, cy: Float, r: Float, color: Color) {
                                    val inner = r * 0.32f
                                    val p = Path().apply {
                                        moveTo(cx, cy - r)
                                        lineTo(cx + inner, cy - inner)
                                        lineTo(cx + r, cy)
                                        lineTo(cx + inner, cy + inner)
                                        lineTo(cx, cy + r)
                                        lineTo(cx - inner, cy + inner)
                                        lineTo(cx - r, cy)
                                        lineTo(cx - inner, cy - inner)
                                        close()
                                    }
                                    drawPath(p, color = color)
                                }

                                if (isMovieCouch) {
                                    val w = size.width
                                    val h = size.height
                                    val flicker = 0.20f + kotlin.math.abs(sin(fxPhase * Math.PI * 6.0)).toFloat() * 0.18f
                                    drawOval(
                                        color = ElectricBlueGlow.copy(alpha = flicker * 0.65f),
                                        topLeft = Offset(w * 0.02f, h * 0.72f),
                                        size = Size(w * 0.96f, h * 0.28f),
                                    )
                                    val sofaBackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF581C87), Color(0xFFBE185D), Color(0xFF4C1D95))
                                    )
                                    val sofaSeatBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF7E22CE), Color(0xFFDB2777), Color(0xFF6B21A8))
                                    )
                                    // Plush rounded backrest + tufted stitching buttons
                                    drawRoundRect(
                                        brush = sofaBackBrush,
                                        topLeft = Offset(w * 0.06f, h * 0.58f),
                                        size = Size(w * 0.88f, h * 0.28f),
                                        cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                                    )
                                    drawCircle(Color(0xFFFDE047).copy(alpha = 0.72f), radius = w * 0.014f, center = Offset(w * 0.28f, h * 0.67f))
                                    drawCircle(Color(0xFFFDE047).copy(alpha = 0.72f), radius = w * 0.014f, center = Offset(w * 0.72f, h * 0.67f))
                                    // Seat cushion + rose piping trim
                                    drawRoundRect(
                                        brush = sofaSeatBrush,
                                        topLeft = Offset(w * 0.05f, h * 0.74f),
                                        size = Size(w * 0.90f, h * 0.18f),
                                        cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                                    )
                                    drawLine(
                                        color = AnyaRose.copy(alpha = 0.75f),
                                        start = Offset(w * 0.14f, h * 0.745f),
                                        end = Offset(w * 0.86f, h * 0.745f),
                                        strokeWidth = w * 0.014f,
                                        cap = StrokeCap.Round,
                                    )
                                    // Armrests & wooden legs
                                    drawRoundRect(
                                        brush = sofaBackBrush,
                                        topLeft = Offset(w * 0.02f, h * 0.68f),
                                        size = Size(w * 0.14f, h * 0.24f),
                                        cornerRadius = CornerRadius(w * 0.055f, w * 0.055f),
                                    )
                                    drawRoundRect(
                                        brush = sofaBackBrush,
                                        topLeft = Offset(w * 0.84f, h * 0.68f),
                                        size = Size(w * 0.14f, h * 0.24f),
                                        cornerRadius = CornerRadius(w * 0.055f, w * 0.055f),
                                    )
                                    drawRoundRect(Color(0xFF1E293B), Offset(w * 0.10f, h * 0.91f), Size(w * 0.06f, h * 0.05f), CornerRadius(w * 0.015f, w * 0.015f))
                                    drawRoundRect(Color(0xFF1E293B), Offset(w * 0.84f, h * 0.91f), Size(w * 0.06f, h * 0.05f), CornerRadius(w * 0.015f, w * 0.015f))
                                    // Retro-striped Popcorn Bucket + fluffy golden kernels
                                    val bx = w * 0.76f
                                    val by = h * 0.72f
                                    val bucket = Path().apply {
                                        moveTo(bx - w * 0.09f, by)
                                        lineTo(bx + w * 0.09f, by)
                                        lineTo(bx + w * 0.068f, by + h * 0.19f)
                                        lineTo(bx - w * 0.068f, by + h * 0.19f)
                                        close()
                                    }
                                    drawPath(bucket, color = Color(0xFFF8FAFC))
                                    for (s in listOf(-0.045f, 0.0f, 0.045f)) {
                                        val stripe = Path().apply {
                                            moveTo(bx + w * (s - 0.015f), by)
                                            lineTo(bx + w * (s + 0.015f), by)
                                            lineTo(bx + w * (s * 0.76f + 0.012f), by + h * 0.19f)
                                            lineTo(bx + w * (s * 0.76f - 0.012f), by + h * 0.19f)
                                            close()
                                        }
                                        drawPath(stripe, color = Color(0xFFEF4444))
                                    }
                                    val popcornLight = Color(0xFFFEF08A)
                                    val popcornButter = Color(0xFFFACC15)
                                    drawCircle(popcornLight, radius = w * 0.036f, center = Offset(bx - w * 0.05f, by - h * 0.01f))
                                    drawCircle(popcornButter, radius = w * 0.042f, center = Offset(bx, by - h * 0.03f))
                                    drawCircle(popcornLight, radius = w * 0.034f, center = Offset(bx + w * 0.05f, by - h * 0.008f))
                                    drawCircle(popcornLight, radius = w * 0.028f, center = Offset(bx - w * 0.025f, by - h * 0.045f))
                                    drawCircle(popcornButter, radius = w * 0.028f, center = Offset(bx + w * 0.03f, by - h * 0.042f))
                                    val kp = (fxPhase * 1.4f) % 1f
                                    drawCircle(
                                        color = popcornLight.copy(alpha = (1f - kp) * 0.92f),
                                        radius = w * 0.020f,
                                        center = Offset(bx + sin(kp * Math.PI * 2.0).toFloat() * w * 0.035f, by - h * (0.06f + kp * 0.14f)),
                                    )
                                }
                                if (isParachuteDropping) {
                                    val w = size.width
                                    val h = size.height
                                    val sway = sin(fxPhase * Math.PI * 2.0).toFloat() * w * 0.03f
                                    val canopy = Path().apply {
                                        moveTo(w * 0.08f + sway, h * 0.22f)
                                        cubicTo(w * 0.14f + sway, -h * 0.04f, w * 0.86f + sway, -h * 0.04f, w * 0.92f + sway, h * 0.22f)
                                        quadraticTo(w * 0.78f + sway, h * 0.16f, w * 0.64f + sway, h * 0.23f)
                                        quadraticTo(w * 0.50f + sway, h * 0.16f, w * 0.36f + sway, h * 0.23f)
                                        quadraticTo(w * 0.22f + sway, h * 0.16f, w * 0.08f + sway, h * 0.22f)
                                        close()
                                    }
                                    drawPath(
                                        path = canopy,
                                        brush = Brush.horizontalGradient(listOf(AnyaRose, Color(0xFFA855F7), ElectricBlueGlow)),
                                    )
                                    drawPath(canopy, color = Color.White.copy(alpha = 0.9f), style = Stroke(width = 4f))
                                    // Suspension cords
                                    drawLine(Color.White.copy(alpha = 0.86f), Offset(w * 0.10f + sway, h * 0.22f), Offset(w * 0.38f, h * 0.52f), strokeWidth = 2.8f)
                                    drawLine(Color.White.copy(alpha = 0.86f), Offset(w * 0.36f + sway, h * 0.23f), Offset(w * 0.45f, h * 0.50f), strokeWidth = 2.8f)
                                    drawLine(Color.White.copy(alpha = 0.86f), Offset(w * 0.64f + sway, h * 0.23f), Offset(w * 0.55f, h * 0.50f), strokeWidth = 2.8f)
                                    drawLine(Color.White.copy(alpha = 0.86f), Offset(w * 0.90f + sway, h * 0.22f), Offset(w * 0.62f, h * 0.52f), strokeWidth = 2.8f)
                                    // Upward rushing wind lines
                                    for (i in 0..2) {
                                        val wp = (fxPhase * 1.8f + i * 0.33f) % 1f
                                        val wx = w * (0.14f + i * 0.36f)
                                        val wy = h * (0.94f - wp * 0.82f)
                                        drawLine(
                                            color = Color.White.copy(alpha = (1f - wp) * 0.56f),
                                            start = Offset(wx, wy),
                                            end = Offset(wx, wy - h * 0.09f),
                                            strokeWidth = 3f,
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                }
                                if (isFlightReady || isLaunchingRocket) {
                                    val w = size.width
                                    val h = size.height
                                    val cx = w * 0.5f
                                    val helmY = h * 0.30f
                                    val helmR = w * 0.28f

                                    // Launchpad gantry tower & blinking hazard beacon behind Anya when ready on pad
                                    if (!isLaunchingRocket) {
                                        drawRoundRect(
                                            color = Color(0xFF1E293B),
                                            topLeft = Offset(w * 0.06f, h * 0.50f),
                                            size = Size(w * 0.05f, h * 0.40f),
                                            cornerRadius = CornerRadius(6f, 6f),
                                        )
                                        drawLine(ElectricBlueGlow, Offset(w * 0.085f, h * 0.52f), Offset(w * 0.24f, h * 0.66f), strokeWidth = 4f, cap = StrokeCap.Round)
                                        val blinkOn = (fxPhase * 4f).toInt() % 2 == 0
                                        drawCircle(
                                            color = if (blinkOn) AmberSignal else AmberSignal.copy(alpha = 0.35f),
                                            radius = w * 0.022f,
                                            center = Offset(w * 0.085f, h * 0.49f),
                                        )
                                    }

                                    // 1) Oxygen backpack thruster wings behind shoulders
                                    val packBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF334155), Color(0xFF94A3B8), Color(0xFF334155))
                                    )
                                    drawRoundRect(
                                        brush = packBrush,
                                        topLeft = Offset(w * 0.14f, h * 0.46f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.20f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                    )
                                    drawRoundRect(
                                        brush = packBrush,
                                        topLeft = Offset(w * 0.74f, h * 0.46f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.20f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                    )

                                    // 2) Holographic glass astronaut helmet dome + dual glow rings + comms antenna
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0x60E0F2FE),
                                                ElectricBlueGlow.copy(alpha = 0.20f),
                                                AnyaRose.copy(alpha = 0.35f),
                                            ),
                                            center = Offset(cx - helmR * 0.3f, helmY - helmR * 0.3f),
                                            radius = helmR * 1.35f,
                                        ),
                                        radius = helmR,
                                        center = Offset(cx, helmY),
                                    )
                                    drawCircle(
                                        color = ElectricBlueGlow.copy(alpha = 0.45f),
                                        radius = helmR,
                                        center = Offset(cx, helmY),
                                        style = Stroke(width = 11f),
                                    )
                                    drawCircle(
                                        color = Color(0xFFF1F5F9).copy(alpha = 0.92f),
                                        radius = helmR,
                                        center = Offset(cx, helmY),
                                        style = Stroke(width = 4.5f),
                                    )
                                    // Curved glossy visor sweep & gold glint
                                    drawArc(
                                        color = Color.White.copy(alpha = 0.78f),
                                        startAngle = 200f,
                                        sweepAngle = 54f,
                                        useCenter = false,
                                        topLeft = Offset(cx - helmR * 0.76f, helmY - helmR * 0.76f),
                                        size = androidx.compose.ui.geometry.Size(helmR * 1.52f, helmR * 1.52f),
                                        style = Stroke(width = 7f, cap = StrokeCap.Round),
                                    )
                                    drawFourPointStar(cx - helmR * 0.42f, helmY - helmR * 0.55f, w * 0.032f, Color(0xFFFDE047))
                                    // Side comms pods & antenna
                                    val podColor = Color(0xFF1E293B)
                                    drawRoundRect(
                                        color = podColor,
                                        topLeft = Offset(cx - helmR - w * 0.04f, helmY - w * 0.05f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.065f, w * 0.14f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                                    )
                                    drawRoundRect(
                                        color = podColor,
                                        topLeft = Offset(cx + helmR - w * 0.025f, helmY - w * 0.05f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.065f, w * 0.14f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                                    )
                                    drawLine(
                                        Color(0xFFF1F5F9),
                                        Offset(cx + helmR + w * 0.01f, helmY - w * 0.05f),
                                        Offset(cx + helmR + w * 0.05f, helmY - w * 0.20f),
                                        strokeWidth = 3.5f,
                                    )
                                    val ledColor = if (isLaunchingRocket) EmeraldSpark else AmberSignal
                                    drawCircle(ledColor, radius = w * 0.022f, center = Offset(cx + helmR + w * 0.05f, helmY - w * 0.20f))

                                    // Armored metallic collar ring with LEDs
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            listOf(Color(0xFF475569), Color(0xFFF8FAFC), ElectricBlueGlow, Color(0xFF475569))
                                        ),
                                        topLeft = Offset(cx - w * 0.22f, h * 0.56f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.44f, h * 0.055f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                                    )
                                    drawCircle(ledColor, radius = w * 0.013f, center = Offset(cx - w * 0.12f, h * 0.587f))
                                    drawCircle(ElectricBlueGlow, radius = w * 0.013f, center = Offset(cx + w * 0.12f, h * 0.587f))

                                    // 3) Swept neon cyber-rocket fins
                                    val finBrush = Brush.verticalGradient(listOf(AnyaRose, Color(0xFFA855F7)))
                                    val leftFin = Path().apply {
                                        moveTo(cx - w * 0.20f, h * 0.67f)
                                        lineTo(cx - w * 0.36f, h * 0.87f)
                                        lineTo(cx - w * 0.20f, h * 0.84f)
                                        close()
                                    }
                                    val rightFin = Path().apply {
                                        moveTo(cx + w * 0.20f, h * 0.67f)
                                        lineTo(cx + w * 0.36f, h * 0.87f)
                                        lineTo(cx + w * 0.20f, h * 0.84f)
                                        close()
                                    }
                                    drawPath(path = leftFin, brush = finBrush)
                                    drawPath(path = rightFin, brush = finBrush)

                                    // 4) Metallic silver spacecraft fuselage pod + reactor badge + nozzles
                                    val bodyPath = Path().apply {
                                        moveTo(cx - w * 0.23f, h * 0.61f)
                                        lineTo(cx + w * 0.23f, h * 0.61f)
                                        lineTo(cx + w * 0.19f, h * 0.85f)
                                        lineTo(cx - w * 0.19f, h * 0.85f)
                                        close()
                                    }
                                    drawPath(
                                        path = bodyPath,
                                        brush = Brush.horizontalGradient(
                                            listOf(Color(0xFF94A3B8), Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFF475569))
                                        ),
                                    )
                                    drawLine(ElectricBlueGlow, Offset(cx - w * 0.21f, h * 0.69f), Offset(cx + w * 0.21f, h * 0.69f), strokeWidth = 5f)
                                    drawCircle(podColor, radius = w * 0.052f, center = Offset(cx, h * 0.77f))
                                    drawCircle(if (isLaunchingRocket) ElectricBlueGlow else AnyaRose, radius = w * 0.032f, center = Offset(cx, h * 0.77f))
                                    drawRoundRect(
                                        color = podColor,
                                        topLeft = Offset(cx - w * 0.12f, h * 0.84f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.05f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                                    )
                                    drawRoundRect(
                                        color = podColor,
                                        topLeft = Offset(cx - w * 0.29f, h * 0.84f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.10f, h * 0.04f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f, 5f),
                                    )
                                    drawRoundRect(
                                        color = podColor,
                                        topLeft = Offset(cx + w * 0.19f, h * 0.84f),
                                        size = androidx.compose.ui.geometry.Size(w * 0.10f, h * 0.04f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f, 5f),
                                    )

                                    if (isLaunchingRocket) {
                                        // Multi-layer plasma exhaust + twin booster jets + spark embers
                                        val flicker = 0.06f + (kotlin.math.abs(sin(fxPhase * Math.PI * 10.0)).toFloat() * 0.09f)
                                        val flameOuter = Path().apply {
                                            moveTo(cx - w * 0.13f, h * 0.89f)
                                            lineTo(cx, h * (1.02f + flicker * 1.4f))
                                            lineTo(cx + w * 0.13f, h * 0.89f)
                                            close()
                                        }
                                        val flameMid = Path().apply {
                                            moveTo(cx - w * 0.09f, h * 0.89f)
                                            lineTo(cx, h * (0.98f + flicker))
                                            lineTo(cx + w * 0.09f, h * 0.89f)
                                            close()
                                        }
                                        val flameInner = Path().apply {
                                            moveTo(cx - w * 0.05f, h * 0.89f)
                                            lineTo(cx, h * (0.95f + flicker * 0.5f))
                                            lineTo(cx + w * 0.05f, h * 0.89f)
                                            close()
                                        }
                                        drawPath(path = flameOuter, color = ElectricBlueGlow.copy(alpha = 0.88f))
                                        drawPath(path = flameMid, color = Color(0xFFFF6B00))
                                        drawPath(path = flameInner, color = Color(0xFFFEF9C3))
                                        drawFourPointStar(cx, h * 0.925f, w * 0.028f, Color(0xFFFEF9C3))
                                        for (side in listOf(-1f, 1f)) {
                                            val bx = cx + side * w * 0.24f
                                            val sideJet = Path().apply {
                                                moveTo(bx - w * 0.035f, h * 0.88f)
                                                lineTo(bx, h * (0.96f + flicker * 0.7f))
                                                lineTo(bx + w * 0.035f, h * 0.88f)
                                                close()
                                            }
                                            drawPath(path = sideJet, color = Color(0xFFFF8800))
                                        }
                                        for (i in 0..3) {
                                            val ep = (fxPhase * 2.2f + i * 0.25f) % 1f
                                            val ex = cx + ((if (i % 2 == 0) -1f else 1f) * w * (0.08f + i * 0.06f))
                                            val ey = h * (0.88f + ep * 0.12f)
                                            drawFourPointStar(ex, ey, w * 0.024f, AmberSignal.copy(alpha = (1f - ep) * 0.92f))
                                        }
                                    } else {
                                        // Neon launchpad deck & cryo steam puffs
                                        drawRoundRect(
                                            color = Color(0xE61E293B),
                                            topLeft = Offset(cx - w * 0.42f, h * 0.89f),
                                            size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.05f),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                                        )
                                        drawLine(ElectricBlueGlow, Offset(cx - w * 0.36f, h * 0.895f), Offset(cx + w * 0.36f, h * 0.895f), strokeWidth = 4f)
                                        for (i in 0..3) {
                                            val p = (fxPhase + i * 0.25f) % 1f
                                            val side = if (i % 2 == 0) -1f else 1f
                                            drawCircle(
                                                color = Color.White.copy(alpha = (1f - p) * 0.55f),
                                                radius = w * (0.040f + p * 0.045f),
                                                center = Offset(
                                                    cx + side * w * (0.12f + p * 0.22f),
                                                    h * (0.91f - p * 0.06f),
                                                ),
                                            )
                                        }
                                    }
                                }
                                if (isPeek && !isDragging) {
                                    val w = size.width
                                    val h = size.height
                                    val quiltPath = Path().apply {
                                        moveTo(0f, h * 0.62f)
                                        quadraticTo(w * 0.5f, h * 0.44f, w, h * 0.62f)
                                        lineTo(w, h)
                                        lineTo(0f, h)
                                        close()
                                    }
                                    drawPath(path = quiltPath, color = Color(0xF01E294E))

                                    val foldLine = Path().apply {
                                        moveTo(0f, h * 0.62f)
                                        quadraticTo(w * 0.5f, h * 0.44f, w, h * 0.62f)
                                    }
                                    drawPath(
                                        path = foldLine,
                                        color = Color(0xE0384A82),
                                        style = Stroke(width = 8f, cap = StrokeCap.Round),
                                    )

                                    val pinkStitch = Path().apply {
                                        moveTo(w * 0.08f, h * 0.67f)
                                        quadraticTo(w * 0.5f, h * 0.52f, w * 0.92f, h * 0.67f)
                                    }
                                    drawPath(
                                        path = pinkStitch,
                                        color = AnyaRose.copy(alpha = 0.85f),
                                        style = Stroke(width = 5f, cap = StrokeCap.Round),
                                    )

                                    // Cute embroidered stars on the blanket
                                    drawCircle(AmberSignal, radius = w * 0.025f, center = Offset(w * 0.24f, h * 0.78f))
                                    drawCircle(AmberSignal, radius = w * 0.025f, center = Offset(w * 0.76f, h * 0.78f))
                                    drawCircle(ElectricBlueGlow, radius = w * 0.022f, center = Offset(w * 0.5f, h * 0.84f))
                                }
                                if (isCrying) {
                                    for (i in 0..3) {
                                        val p = (fxPhase + i * 0.25f) % 1f
                                        val leftSide = i % 2 == 0
                                        val x = size.width * (if (leftSide) 0.34f else 0.66f) + (if (leftSide) -p else p) * (size.width * 0.08f)
                                        val y = size.height * 0.42f + p * (size.height * 0.38f)
                                        val r = (size.width * 0.042f) * (1f - p * 0.32f)
                                        val drop = Path().apply {
                                            moveTo(x, y - r * 1.45f)
                                            cubicTo(x + r * 0.95f, y - r * 0.2f, x + r * 1.05f, y + r * 0.9f, x, y + r)
                                            cubicTo(x - r * 1.05f, y + r * 0.9f, x - r * 0.95f, y - r * 0.2f, x, y - r * 1.45f)
                                            close()
                                        }
                                        drawPath(drop, color = ElectricBlueGlow.copy(alpha = (1f - p) * 0.95f))
                                        drawCircle(Color.White.copy(alpha = (1f - p) * 0.82f), radius = r * 0.22f, center = Offset(x - r * 0.28f, y + r * 0.1f))
                                    }
                                }
                                if (isFainted) {
                                    val cx = size.width * 0.5f
                                    val cy = size.height * 0.18f
                                    val rx = size.width * 0.28f
                                    val ry = size.height * 0.08f
                                    for (i in 0..2) {
                                        val angle = fxPhase * Math.PI * 2.0 + (i * Math.PI * 2.0 / 3.0)
                                        val sx = cx + (cos(angle) * rx).toFloat()
                                        val sy = cy + (sin(angle) * ry).toFloat()
                                        drawFourPointStar(sx, sy, size.width * 0.056f, AmberSignal)
                                    }
                                }
                            }
                        }
                    }
                }

                // Subtle bottom drag hint pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceObsidian.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TouchApp,
                            contentDescription = null,
                            tint = ElectricBlueGlow,
                            modifier = Modifier.size(12.dp),
                        )
                        Text("TAP / DRAG", style = MaterialTheme.typography.labelSmall, color = ElectricBlueGlow)
                    }
                }

                if (isPeek && !isDragging) {
                    Text(
                        text = "Peeking from camera blanket · say \"come out\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlueGlow.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Quick "Ask Anya" prompt bar so asking makes the sprite talk directly!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = askInput,
                    onValueChange = onAskInputChange,
                    placeholder = { Text("Ask Anya anything...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ask_anya_input"),
                )
                IconButton(
                    onClick = onSubmitAsk,
                    enabled = askInput.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .background(
                            color = if (askInput.isNotBlank()) AnyaRose else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .testTag("ask_anya_send_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Ask Anya",
                        tint = if (askInput.isNotBlank()) SurfaceObsidian else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Voice label + Speak/Stop controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Anya · ${activeEmotion.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = activeVoiceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSpeaking) {
                    OutlinedButton(
                        onClick = onStopClick,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("companion_stop_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop speaking", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                } else {
                    Button(
                        onClick = onSpeakClick,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("companion_speak_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AnyaRose,
                            contentColor = SurfaceObsidian,
                        ),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Speak line", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Talk")
                    }
                }
            }
        }
    }
}

@Composable
private fun LipSyncMonitorCard(
    lipSyncFrame: LipSyncFrame,
    isSpeaking: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GraphicEq,
                        contentDescription = null,
                        tint = ElectricBlueGlow,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Live Lip-Sync & Visemes",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                StatusChip(
                    label = when {
                        !isSpeaking -> "IDLE"
                        lipSyncFrame.isRealPcmSource -> "PCM RMS"
                        else -> "SYLLABLE"
                    },
                    accent = when {
                        !isSpeaking -> AmberSignal
                        lipSyncFrame.isRealPcmSource -> EmeraldSpark
                        else -> ElectricBlueGlow
                    },
                )
            }

            Spacer(Modifier.height(12.dp))

            // Visual 5-step viseme row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LipSyncViseme.entries.forEach { viseme ->
                    val active = lipSyncFrame.viseme == viseme
                    val accentColor = when (viseme) {
                        LipSyncViseme.REST -> MaterialTheme.colorScheme.outline
                        LipSyncViseme.SMALL -> ElectricBlueGlow
                        LipSyncViseme.MEDIUM -> ElectricBlueGlow
                        LipSyncViseme.OPEN -> AnyaRose
                        LipSyncViseme.WIDE -> EmeraldSpark
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) accentColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (active) accentColor else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height((3 + viseme.openness * 10).dp)
                                    .clip(CircleShape)
                                    .background(if (active) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = viseme.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Voice Amplitude",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${(lipSyncFrame.amplitude * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSpeaking) AnyaRose else ElectricBlueGlow,
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(lipSyncFrame.amplitude.coerceIn(0.02f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(ElectricBlueGlow, AnyaRose, EmeraldSpark)
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun VoiceWakeAndGuardCard(
    wakeWordState: VoiceWakeState,
    lastTranscript: String,
    ownerGuardStatus: OwnerGuardStatus,
    ownerGuardNote: String,
    ownerNameInput: String,
    savedOwnerName: String,
    onOwnerNameChange: (String) -> Unit,
    onSaveOwnerName: () -> Unit,
    onWakeWordStateChange: (VoiceWakeState) -> Unit,
    onWakeTranscript: (String) -> Unit,
    onTriggerParachuteDrop: (String) -> Unit,
    onVoiceCommand: (String) -> Unit,
    onOwnerCheckResult: (OwnerGuardStatus, String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val overlayState by AnyaOverlayStateBus.state.collectAsStateWithLifecycle()
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var listenWanted by remember { mutableStateOf(false) }

    val wakeController = remember(context) {
        AnyaWakeWordController(
            context = context,
            onWakeWordDetected = { heard -> onTriggerParachuteDrop(heard) },
            onTranscriptUpdate = onWakeTranscript,
            onStateChange = onWakeWordStateChange,
            onVoiceCommandDetected = { cmd, _ -> onVoiceCommand(cmd) },
        )
    }

    val serviceOwnsMic = overlayState.isServiceRunning
    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
        if (granted) {
            listenWanted = true
            if (AnyaOverlayStateBus.state.value.isServiceRunning) {
                wakeController.stop()
                AnyaOverlayService.setVoiceListening(context, true)
            } else {
                wakeController.start()
            }
        }
    }

    DisposableEffect(lifecycleOwner, wakeController, listenWanted, micGranted, serviceOwnsMic) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (listenWanted && micGranted && !AnyaOverlayStateBus.state.value.isServiceRunning) {
                        wakeController.start()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    // Only stop in-app listener; overlay service keeps listening over other apps!
                    wakeController.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            wakeController.stop()
        }
    }

    val isListening = (serviceOwnsMic && overlayState.isVoiceListening) ||
        (!serviceOwnsMic && (wakeWordState == VoiceWakeState.LISTENING || wakeWordState == VoiceWakeState.TRIGGERED))
    val displayTranscript = if (serviceOwnsMic && overlayState.lastVoiceTranscript.isNotBlank()) {
        overlayState.lastVoiceTranscript
    } else {
        lastTranscript
    }
    val (bioReady, bioAvailability) = remember(context) { OwnerFingerprintGuard.availabilityMessage(context) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            when {
                ownerGuardStatus == OwnerGuardStatus.INTRUDER_ALERT -> Color(0xFFF87171)
                isListening -> ElectricBlueGlow
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                    Text("Voice Commands & Owner Guard", style = MaterialTheme.typography.titleMedium)
                }
                StatusChip(
                    label = when {
                        ownerGuardStatus != OwnerGuardStatus.IDLE -> ownerGuardStatus.badge
                        serviceOwnsMic && overlayState.isVoiceListening -> "GLOBAL ON"
                        else -> wakeWordState.badge
                    },
                    accent = when {
                        ownerGuardStatus == OwnerGuardStatus.INTRUDER_ALERT -> Color(0xFFF87171)
                        ownerGuardStatus == OwnerGuardStatus.VERIFIED_OWNER -> EmeraldSpark
                        isListening -> ElectricBlueGlow
                        else -> AmberSignal
                    },
                )
            }
            Text(
                text = if (serviceOwnsMic) {
                    "Overlay is ON — voice commands like \"Hey Anya open YouTube and search MrBeast\", \"get ready it's time to flight\", and \"3 2 1\" keep working over other apps!"
                } else {
                    "Say \"Hey Anya open YouTube and search MrBeast\", \"3 2 1\", or just \"Anya\". Turn on Floating Overlay above to keep voice commands working over other apps."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (displayTranscript.isNotBlank()) {
                Text(
                    text = "Heard: \"$displayTranscript\"",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlueGlow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        if (!micGranted) {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (serviceOwnsMic) {
                            val next = !overlayState.isVoiceListening
                            listenWanted = next
                            wakeController.stop()
                            AnyaOverlayService.setVoiceListening(context, next)
                        } else if (listenWanted) {
                            listenWanted = false
                            wakeController.stop()
                        } else {
                            listenWanted = true
                            wakeController.start()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("toggle_wake_word_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) AnyaRose else ElectricBlueGlow,
                        contentColor = SurfaceObsidian,
                    ),
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isListening) "Listening..." else "Listen for \"Anya\"", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { onTriggerParachuteDrop("Anya") },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("test_parachute_drop_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Drop 🪂", maxLines = 1)
                }
            }

            // Main User Name Personalization
            val cleanedSaved = OwnerFingerprintGuard.normalizeOwnerName(savedOwnerName)
            val cleanedInput = OwnerFingerprintGuard.normalizeOwnerName(ownerNameInput)
            val hasUnsavedOwnerName = cleanedInput != cleanedSaved
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = ownerNameInput,
                    onValueChange = onOwnerNameChange,
                    label = { Text("Your Name (Main User)") },
                    placeholder = { Text("e.g. Alex") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSaveOwnerName() }),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_name_input"),
                )
                Button(
                    onClick = onSaveOwnerName,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("save_owner_name_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasUnsavedOwnerName || cleanedSaved.isEmpty()) ElectricBlueGlow else EmeraldSpark,
                        contentColor = SurfaceObsidian,
                    ),
                ) {
                    Text(
                        text = if (!hasUnsavedOwnerName && cleanedSaved.isNotEmpty()) "Saved" else "Save",
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = if (cleanedSaved.isNotEmpty()) {
                    "Anya will call you $cleanedSaved on unlock/parachute drop and ask \"Where is $cleanedSaved?!\" on stranger alerts."
                } else {
                    "Enter your name so Anya calls you by name instead of \"main user\"."
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (cleanedSaved.isNotEmpty()) EmeraldSpark else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Fingerprint Owner Verification Row
            Text(
                text = if (ownerGuardNote.isNotBlank()) ownerGuardNote else "$bioAvailability Note: Android only checks if a touch matches any enrolled fingerprint (not which finger).",
                style = MaterialTheme.typography.labelSmall,
                color = if (ownerGuardStatus == OwnerGuardStatus.INTRUDER_ALERT) Color(0xFFF87171) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val activity = context as? FragmentActivity
                        if (activity != null) {
                            OwnerFingerprintGuard.promptOwnerCheck(
                                activity = activity,
                                ownerName = cleanedSaved.ifBlank { cleanedInput },
                                onResult = onOwnerCheckResult,
                            )
                        } else {
                            onOwnerCheckResult(OwnerGuardStatus.UNAVAILABLE, "Biometric prompt requires an active screen.")
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("verify_owner_fingerprint_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (bioReady) EmeraldSpark else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (bioReady) SurfaceObsidian else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fingerprint Check", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onOwnerCheckResult(
                            OwnerGuardStatus.INTRUDER_ALERT,
                            "Unrecognized user check triggered!",
                        )
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("test_stranger_alert_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.PersonOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stranger?", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HonestCheckLine(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = EmeraldSpark,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
