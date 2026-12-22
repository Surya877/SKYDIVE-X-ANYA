package com.example.ui.voice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.voice_engine.LocalNeuralModelCatalog
import com.example.voice_engine.LocalNeuralModelSpec
import com.example.voice_engine.ModelInstallProgress
import com.example.voice_engine.SherpaSpeakerPreset
import java.util.Locale

@Composable
fun LocalNeuralModelsCard(
    selectedModelId: String,
    selectedSpeakerId: Int,
    isOnDeviceModeActive: Boolean,
    installedModelIds: Set<String>,
    installProgress: ModelInstallProgress?,
    onDownloadModel: (LocalNeuralModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (String) -> Unit,
    onSelectSpeaker: (LocalNeuralModelSpec, SherpaSpeakerPreset) -> Unit,
    onPreviewSpeaker: (LocalNeuralModelSpec, SherpaSpeakerPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.45f)),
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
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = ElectricBlueGlow,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "On-Device Neural Models",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusChip(
                    label = "SHERPA-ONNX 2.0.4",
                    accent = ElectricBlueGlow,
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Runs open-weight Kokoro-82M or Piper VITS completely offline on your phone CPU for ANY brand-new sentence—zero internet needed once downloaded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LocalNeuralModelCatalog.allModels.forEach { spec ->
                    val installed = spec.id in installedModelIds
                    val isActiveModel = isOnDeviceModeActive && spec.id == selectedModelId
                    val activeProgress = when (installProgress) {
                        is ModelInstallProgress.Downloading -> if (installProgress.modelId == spec.id) installProgress else null
                        is ModelInstallProgress.Extracting -> if (installProgress.modelId == spec.id) installProgress else null
                        else -> null
                    }
                    val busyOther = installProgress != null &&
                        activeProgress == null &&
                        (installProgress is ModelInstallProgress.Downloading || installProgress is ModelInstallProgress.Extracting)

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isActiveModel) ElectricBlueGlow.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(
                            width = if (isActiveModel) 1.5.dp else 1.dp,
                            color = if (isActiveModel) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = spec.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(6.dp))
                                if (installed) {
                                    StatusChip(label = "OFFLINE READY", accent = EmeraldSpark)
                                } else if (spec.isRecommended) {
                                    StatusChip(label = "RECOMMENDED", accent = AnyaRose)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "${spec.sizeLabelMb} download · ${spec.license} · ${spec.summary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (activeProgress is ModelInstallProgress.Downloading) {
                                Spacer(Modifier.height(8.dp))
                                val frac = (activeProgress.bytesRead.toFloat() / activeProgress.totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                                val readMb = activeProgress.bytesRead / (1024f * 1024f)
                                val totalMb = activeProgress.totalBytes / (1024f * 1024f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = ElectricBlueGlow,
                                    trackColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = String.format(Locale.US, "Downloading %.1f / %.1f MB (%.0f%%)", readMb, totalMb, frac * 100f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlueGlow,
                                )
                            } else if (activeProgress is ModelInstallProgress.Extracting) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    color = AnyaRose,
                                    trackColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Extracting archive (${activeProgress.filesExtracted} files)...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AnyaRose,
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            if (!installed) {
                                if (activeProgress != null) {
                                    OutlinedButton(
                                        onClick = onCancelDownload,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("cancel_sherpa_${spec.id}"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text("Cancel Download")
                                    }
                                } else {
                                    Button(
                                        onClick = { onDownloadModel(spec) },
                                        enabled = !busyOther,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("download_sherpa_${spec.id}"),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (spec.isRecommended) ElectricBlueGlow else MaterialTheme.colorScheme.primary,
                                            contentColor = SurfaceObsidian,
                                        ),
                                    ) {
                                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Download (${spec.sizeLabelMb})")
                                    }
                                }
                            } else {
                                // Show speaker picker rows for this installed model
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    spec.speakers.forEach { speaker ->
                                        val isSpeakerActive = isActiveModel && speaker.sid == selectedSpeakerId
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectSpeaker(spec, speaker) }
                                                .testTag("sherpa_speaker_${spec.id}_${speaker.sid}"),
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSpeakerActive) EmeraldSpark.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSpeakerActive) EmeraldSpark else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Text(
                                                            text = speaker.displayName,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = if (isSpeakerActive) EmeraldSpark else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                        if (isSpeakerActive) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.CheckCircle,
                                                                contentDescription = "Active offline voice",
                                                                tint = EmeraldSpark,
                                                                modifier = Modifier.size(15.dp),
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = speaker.vibe,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                FilledTonalIconButton(
                                                    onClick = { onPreviewSpeaker(spec, speaker) },
                                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        contentColor = EmeraldSpark,
                                                    ),
                                                    modifier = Modifier.testTag("preview_sherpa_${spec.id}_${speaker.sid}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.VolumeUp,
                                                        contentDescription = "Preview ${speaker.displayName}",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        OutlinedButton(
                                            onClick = { onDeleteModel(spec.id) },
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("delete_sherpa_${spec.id}"),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, AmberSignal.copy(alpha = 0.55f)),
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = AmberSignal, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Remove Model", color = AmberSignal, style = MaterialTheme.typography.labelMedium)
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
