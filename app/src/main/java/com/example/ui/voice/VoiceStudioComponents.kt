package com.example.ui.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.voice_engine.NeuralVoicePersona
import com.example.voice_engine.QualityTier
import com.example.voice_engine.VoiceCandidate
import com.example.voice_engine.VoiceEngineMode
import com.example.voice_engine.VoicePlaybackState

@Composable
fun AnyaVoiceHeroCard(
    voiceName: String,
    engineName: String,
    presetLabel: String,
    isNeuralMode: Boolean,
    activeTestText: String,
    playbackState: VoicePlaybackState,
    lastLatencyMs: Long,
    onPlayClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSpeaking = playbackState is VoicePlaybackState.Speaking
    val isPreparing = playbackState is VoicePlaybackState.Preparing
    val isPaused = playbackState is VoicePlaybackState.Paused
    val servedFromCache = when (playbackState) {
        is VoicePlaybackState.Speaking -> playbackState.servedFromCache
        is VoicePlaybackState.Completed -> playbackState.servedFromCache
        else -> false
    }

    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isSpeaking) 1.07f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isSpeaking) 520 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_scale",
    )

    val ringColors = if (isSpeaking) {
        listOf(AnyaRose, ElectricBlueGlow, EmeraldSpark)
    } else if (isPreparing) {
        listOf(ElectricBlue, AmberSignal, ElectricBlueGlow)
    } else {
        listOf(ElectricBlue.copy(alpha = 0.7f), AnyaRose.copy(alpha = 0.55f))
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 2.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ElectricBlue.copy(alpha = 0.14f),
                            AnyaRose.copy(alpha = 0.06f),
                            Color.Transparent,
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Status + Latency header strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(
                        label = when {
                            isSpeaking && servedFromCache -> "SPEAKING · CACHED"
                            isSpeaking -> "SPEAKING"
                            isPreparing -> "SYNTHESIZING"
                            isPaused -> "PAUSED"
                            playbackState is VoicePlaybackState.Initializing -> "INITIALIZING"
                            isNeuralMode -> "READY · NEURAL"
                            engineName.startsWith("sherpa-onnx") -> "READY · ON-DEVICE"
                            else -> "READY · OFFLINE"
                        },
                        accent = when {
                            isSpeaking -> AnyaRose
                            isPreparing -> AmberSignal
                            isPaused -> ElectricBlueGlow
                            isNeuralMode -> ElectricBlueGlow
                            else -> EmeraldSpark
                        },
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (servedFromCache && (isSpeaking || playbackState is VoicePlaybackState.Completed)) {
                            StatusChip(
                                label = "CACHED",
                                accent = EmeraldSpark,
                            )
                        }
                        if (lastLatencyMs > 0L) {
                            StatusChip(
                                label = "${lastLatencyMs}ms",
                                accent = ElectricBlueGlow,
                            )
                        } else {
                            StatusChip(
                                label = presetLabel.uppercase(),
                                accent = AnyaRose,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Glowing Anya Voice Portrait Orb
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(134.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .border(
                                width = if (isSpeaking) 3.dp else 2.dp,
                                brush = Brush.sweepGradient(ringColors),
                                shape = CircleShape,
                            )
                    )
                    Image(
                        painter = painterResource(id = R.drawable.img_anya_voice_hero_1797944481152),
                        contentDescription = stringResource(R.string.cd_anya_portrait),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(116.dp)
                            .clip(CircleShape)
                            .background(SurfaceObsidian),
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Active Voice identity
                Text(
                    text = voiceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = engineName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))

                // Live waveform / phrase caption pill
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(
                        1.dp,
                        if (isSpeaking) AnyaRose.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (playbackState is VoicePlaybackState.Speaking) {
                            AnimatedWaveformBars(accent = AnyaRose)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "\"${playbackState.activePhrase}\"",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "PHRASE ${playbackState.phraseIndex + 1} OF ${playbackState.totalPhrases}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnyaRose,
                            )
                        } else {
                            Text(
                                text = "\"$activeTestText\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Primary Playback Controls (48dp+ touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        isSpeaking || isPreparing -> {
                            Button(
                                onClick = onPauseClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("pause_preview_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            ) {
                                Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Pause", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = onStopClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("stop_speech_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Stop", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        isPaused -> {
                            Button(
                                onClick = onResumeClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("resume_preview_button"),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Resume", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = onStopClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("stop_speech_button"),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Stop", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        else -> {
                            Button(
                                onClick = onPlayClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("play_preview_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Preview Anya's Voice", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedWaveformBars(accent: Color) {
    val transition = rememberInfiniteTransition(label = "waveform")
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(22.dp),
    ) {
        val durations = listOf(380, 290, 440, 310, 490, 330, 410)
        val minHeights = listOf(6f, 10f, 5f, 12f, 6f, 9f, 7f)
        durations.forEachIndexed { idx, dur ->
            val h by transition.animateFloat(
                initialValue = minHeights[idx],
                targetValue = 20f,
                animationSpec = infiniteRepeatable(
                    animation = tween(dur, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar_$idx",
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
        }
    }
}

@Composable
fun StatusChip(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1,
        )
    }
}

@Composable
fun VoiceCandidateCard(
    candidate: VoiceCandidate,
    isSelected: Boolean,
    isTopPick: Boolean,
    isCompareA: Boolean,
    isCompareB: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    onSetA: () -> Unit,
    onSetB: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("voice_card_${candidate.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = candidate.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Active voice",
                                tint = EmeraldSpark,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isTopPick) {
                            StatusChip(label = "BEST PICK", accent = AnyaRose)
                        }
                        Icon(
                            imageVector = if (candidate.isOfflineCapable) Icons.Outlined.OfflinePin else Icons.Outlined.CloudQueue,
                            contentDescription = if (candidate.isOfflineCapable) "Offline ready" else "Needs internet",
                            tint = if (candidate.isOfflineCapable) EmeraldSpark else AmberSignal,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = candidate.recommendationReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                FilledTonalIconButton(
                    onClick = onPreview,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = ElectricBlueGlow,
                    ),
                    modifier = Modifier.testTag("preview_voice_${candidate.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VolumeUp,
                        contentDescription = stringResource(R.string.cd_play_preview),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompareSlotChip(label = "A", active = isCompareA, accent = ElectricBlueGlow, onClick = onSetA)
                CompareSlotChip(label = "B", active = isCompareB, accent = AnyaRose, onClick = onSetB)
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (candidate.qualityTier == QualityTier.VERY_HIGH) "SCORE ${candidate.recommendationScore}" else "LAT ${candidate.latencyLabel.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CompareSlotChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (active) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (active) accent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = if (active) "SET $label ✓" else "SET $label",
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
fun RatingSliderRow(
    label: String,
    score: Int,
    onScoreChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            for (star in 1..5) {
                IconButton(onClick = { onScoreChange(star) }) {
                    Icon(
                        imageVector = if (star <= score) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "$label $star out of 5",
                        tint = if (star <= score) AmberSignal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun CapabilityBadgeRow(
    label: String,
    supported: Boolean,
    note: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusChip(
            label = if (supported) "ACTIVE" else "LATER PHASE",
            accent = if (supported) EmeraldSpark else AmberSignal,
        )
    }
}

@Composable
fun EngineModeSwitcher(
    selectedMode: VoiceEngineMode,
    onSelectMode: (VoiceEngineMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VoiceEngineMode.entries.forEach { mode ->
                val active = selectedMode == mode
                val accent = when (mode) {
                    VoiceEngineMode.NEURAL_GEMINI -> AnyaRose
                    VoiceEngineMode.ON_DEVICE_NEURAL -> ElectricBlueGlow
                    VoiceEngineMode.OFFLINE_ANDROID -> EmeraldSpark
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clickable { onSelectMode(mode) }
                        .testTag("engine_mode_${mode.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) accent.copy(alpha = 0.2f) else Color.Transparent,
                    border = if (active) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = mode.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) accent.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NeuralPersonaCard(
    persona: NeuralVoicePersona,
    isSelected: Boolean,
    isTopPick: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("neural_persona_${persona.voiceId.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) AnyaRose.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) AnyaRose else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = persona.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Active neural voice",
                            tint = AnyaRose,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isTopPick) {
                        StatusChip(label = "BEST PICK", accent = AnyaRose)
                    }
                    Text(
                        text = persona.vibe,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(
                onClick = onPreview,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = AnyaRose,
                ),
                modifier = Modifier.testTag("preview_neural_${persona.voiceId.lowercase()}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.VolumeUp,
                    contentDescription = "Preview ${persona.displayName}",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun DismissibleBanner(
    message: String?,
    isError: Boolean,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    AnimatedVisibility(visible = !message.isNullOrBlank()) {
        if (!message.isNullOrBlank()) {
            val accent = if (isError) MaterialTheme.colorScheme.error else EmeraldSpark
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismiss),
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "OK",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                    if (!actionLabel.isNullOrBlank() && onAction != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onAction,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("banner_fallback_action"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldSpark),
                        ) {
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldSpark,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OfflineNeuralPackCard(
    personaName: String,
    cachedCoreCount: Int,
    totalCorePhrases: Int,
    cachedClipCount: Int,
    cacheSizeBytes: Long,
    preferCachedNeuralOffline: Boolean,
    progressCompleted: Int?,
    progressTotal: Int?,
    progressLine: String?,
    onTogglePreferCached: (Boolean) -> Unit,
    onDownloadPack: () -> Unit,
    onCancelDownload: () -> Unit,
    onClearPack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDownloading = progressCompleted != null && progressTotal != null && progressTotal > 0
    val kb = cacheSizeBytes / 1024L
    val sizeLabel = if (kb >= 1024L) {
        String.format(java.util.Locale.US, "%.1f MB", kb / 1024f)
    } else {
        "$kb KB"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, EmeraldSpark.copy(alpha = 0.45f)),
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
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OfflinePin,
                        contentDescription = null,
                        tint = EmeraldSpark,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Offline Exact Neural Bank",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusChip(
                    label = "$cachedCoreCount/$totalCorePhrases SAVED",
                    accent = if (cachedCoreCount >= totalCorePhrases) EmeraldSpark else AnyaRose,
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Saves $personaName clips permanently on your phone ($cachedClipCount total · $sizeLabel) so Offline Local mode replays the exact same Sweet Neural voice with zero internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Use saved neural clips offline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Brand-new uncached lines offline fall back to Android TTS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                androidx.compose.material3.Switch(
                    checked = preferCachedNeuralOffline,
                    onCheckedChange = onTogglePreferCached,
                    modifier = Modifier.testTag("prefer_cached_neural_switch"),
                )
            }

            if (isDownloading) {
                Spacer(Modifier.height(10.dp))
                val fraction = (progressCompleted!!.toFloat() / progressTotal!!.toFloat()).coerceIn(0f, 1f)
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { fraction },
                    color = AnyaRose,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Saving $progressCompleted / $progressTotal: ${progressLine.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlueGlow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isDownloading) {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cancel_offline_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Pause Download")
                    }
                } else {
                    Button(
                        onClick = onDownloadPack,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_offline_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldSpark,
                            contentColor = SurfaceObsidian,
                        ),
                    ) {
                        Text(
                            text = if (cachedCoreCount >= totalCorePhrases) {
                                "Offline Pack Complete"
                            } else {
                                "Save $personaName Pack Offline"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onClearPack,
                    enabled = cachedClipCount > 0 && !isDownloading,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("clear_neural_cache_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Clear")
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Note: Google's cloud Gemini weights can't run live offline on new text. For brand-new uncached sentences completely offline, the next step is bundling an open-weight on-device neural model (Kokoro-82M / Piper VITS).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            )
        }
    }
}
