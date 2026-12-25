package com.example.ui.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.voice_engine.AnyaEmotion
import com.example.voice_engine.EmotionMetadataParser
import com.example.voice_engine.QueuedUtterance
import com.example.voice_engine.SmoothEmotionTransition
import com.example.voice_engine.SpeechPriorityTier
import java.util.Locale

private fun accentForEmotion(emotion: AnyaEmotion): Color = when (emotion) {
    AnyaEmotion.HAPPY, AnyaEmotion.EXCITED, AnyaEmotion.PROUD -> AnyaRose
    AnyaEmotion.PLAYFUL, AnyaEmotion.CURIOUS, AnyaEmotion.SURPRISED -> ElectricBlueGlow
    AnyaEmotion.SHY, AnyaEmotion.SLEEPY -> EmeraldSpark
    AnyaEmotion.CONFUSED, AnyaEmotion.WORRIED, AnyaEmotion.SAD -> AmberSignal
    AnyaEmotion.NEUTRAL -> ElectricBlue
}

@Composable
fun EmotionsTab(
    uiState: EnglishVoiceUiState,
    viewModel: EnglishVoiceViewModel,
) {
    val snapshot = uiState.emotionSnapshot
    val activeEmotion = snapshot.currentEmotion
    val accent = accentForEmotion(activeEmotion)
    val animatedProgress by animateFloatAsState(
        targetValue = snapshot.transitionProgress,
        animationSpec = tween(durationMillis = 360),
        label = "emotion_transition_progress",
    )
    val effectiveProsody = SmoothEmotionTransition.blend(
        baseProfile = uiState.draftProfile,
        from = snapshot.previousEmotion,
        to = activeEmotion,
        intensity = snapshot.intensity,
        progress = 1f,
    )
    val parsedMetadata = EmotionMetadataParser.parse(uiState.metadataTestInput, activeEmotion)
    var showManualEmotionGrid by remember { mutableStateOf(false) }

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

        // Active Emotion Hero & Intensity Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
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
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Active Emotion: ${activeEmotion.label}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        StatusChip(label = if (uiState.autoLiveMoodEnabled) "AUTO · LIVE" else "LIVE", accent = accent)
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Why: ${snapshot.reason}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = accent,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Anya shifts emotions automatically from your voice commands, tasks, touch, shake, and time of day (${(snapshot.intensity * 100).toInt()}% intensity).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusChip(
                            label = "P ${String.format(Locale.US, "%.2f", effectiveProsody.pitch)}×",
                            accent = ElectricBlueGlow,
                        )
                        StatusChip(
                            label = "R ${String.format(Locale.US, "%.2f", effectiveProsody.speechRate)}×",
                            accent = AnyaRose,
                        )
                        StatusChip(
                            label = "PAUSE ${String.format(Locale.US, "%.2f", effectiveProsody.pauseScale)}×",
                            accent = EmeraldSpark,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Emotion Intensity",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${(snapshot.intensity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
                    }
                    Slider(
                        value = snapshot.intensity,
                        onValueChange = viewModel::updateEmotionIntensity,
                        valueRange = 0.15f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emotion_intensity_slider"),
                    )

                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { viewModel.previewEmotion(activeEmotion) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("preview_active_emotion_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = SurfaceObsidian,
                        ),
                    ) {
                        Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Speak \"${activeEmotion.label}\" Sample")
                    }
                }
            }
        }

        // Manual Test Triggers (collapsed by default — emotions run autonomously!)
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
                            .clickable { showManualEmotionGrid = !showManualEmotionGrid }
                            .padding(vertical = 4.dp)
                            .testTag("toggle_manual_emotion_grid"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                            Text("Manual Preview (Optional)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        StatusChip(
                            label = if (showManualEmotionGrid) "HIDE" else "SHOW 12",
                            accent = ElectricBlueGlow,
                        )
                    }
                    AnimatedVisibility(visible = showManualEmotionGrid) {
                        Column {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Emotions trigger automatically during real use. Use these only to preview a specific voice tone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            AnyaEmotion.entries.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { emotion ->
                                        val selected = emotion == activeEmotion
                                        val tileAccent = accentForEmotion(emotion)
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(62.dp)
                                                .clickable { viewModel.previewEmotion(emotion) }
                                                .testTag("emotion_tile_${emotion.name.lowercase()}"),
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) tileAccent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) tileAccent else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Text(
                                                    text = emotion.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = if (selected) tileAccent else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    text = emotion.sampleLine,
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
                    }
                }
            }
        }

        // Structured JSON Metadata & Smart Silence Tester
        item {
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
                        Icon(Icons.Outlined.Code, contentDescription = null, tint = AnyaRose, modifier = Modifier.size(18.dp))
                        Text("Metadata & Smart Silence Tester", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Verifies JSON and [emotion:...] tags are parsed for tone and NEVER spoken aloud.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = uiState.metadataTestInput,
                        onValueChange = viewModel::updateMetadataTestInput,
                        label = { Text("Structured response input") },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("metadata_test_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Parsed emotion: ${parsedMetadata.emotion?.label ?: "None"} · Silent: ${if (parsedMetadata.silent) "Yes (suppressed)" else "No"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (parsedMetadata.silent) AmberSignal else EmeraldSpark,
                            )
                            Text(
                                text = "Spoken output: \"${parsedMetadata.spokenText.ifBlank { "(nothing spoken)" }}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = viewModel::runMetadataDirectiveTest,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("run_metadata_test_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Test Directive")
                        }
                        OutlinedButton(
                            onClick = viewModel::loadSilentDirectiveExample,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("load_silent_example_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Try Silent")
                        }
                    }
                }
            }
        }

        // 5-Tier Speech Priority Queue Card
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
                            Icon(Icons.Outlined.Layers, contentDescription = null, tint = EmeraldSpark, modifier = Modifier.size(18.dp))
                            Text("5-Tier Priority Queue", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        StatusChip(label = "${uiState.pendingQueue.size} QUEUED", accent = ElectricBlueGlow)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Quiet Mode (drop P1 ambient)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text("Keeps direct answers & safety stops active", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = uiState.quietModeSuppressAmbient,
                            onCheckedChange = viewModel::toggleQuietModeSuppressAmbient,
                            modifier = Modifier.testTag("quiet_mode_switch"),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.enqueueDemoPriority(SpeechPriorityTier.AMBIENT_IDLE) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("queue_p1_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("P1 Idle", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.enqueueDemoPriority(SpeechPriorityTier.TASK_STATUS) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("queue_p3_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("P3 Task", maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.enqueueDemoPriority(SpeechPriorityTier.USER_DIRECT) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("queue_p4_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("P4 Direct", maxLines = 1)
                        }
                        Button(
                            onClick = { viewModel.enqueueDemoPriority(SpeechPriorityTier.SAFETY_CRITICAL) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("queue_p5_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("P5 Stop", maxLines = 1)
                        }
                    }
                    if (uiState.lastQueueEvent.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = uiState.lastQueueEvent,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlueGlow,
                        )
                    }
                    if (uiState.pendingQueue.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        uiState.pendingQueue.take(4).forEach { item: QueuedUtterance ->
                            Text(
                                text = "• [${item.priority.shortTag}] ${item.emotion.label}: ${item.text}",
                                style = MaterialTheme.typography.bodySmall,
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
}
