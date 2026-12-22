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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.voice_engine.AnyaLanguage

@Composable
fun CompactLanguageSwitcherRow(
    selectedLanguage: AnyaLanguage,
    installedCounts: Map<AnyaLanguage, Int>,
    onSelectLanguage: (AnyaLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnyaLanguage.entries.forEach { lang ->
            val selected = lang == selectedLanguage
            val localCount = installedCounts[lang] ?: 0
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable { onSelectLanguage(lang) }
                    .testTag("lang_chip_${lang.isoCode}"),
                shape = RoundedCornerShape(14.dp),
                color = if (selected) ElectricBlueGlow.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "${lang.shortBadge} · ${lang.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (localCount > 0 && lang != AnyaLanguage.ENGLISH) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "●",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSpark,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LanguageEvaluationCard(
    selectedLanguage: AnyaLanguage,
    installedCounts: Map<AnyaLanguage, Int>,
    onSelectAndPreview: (AnyaLanguage) -> Unit,
    onInstallSystemVoices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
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
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = null,
                        tint = AnyaRose,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Multilingual Evaluation (EN / JA / TE)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                StatusChip(label = "PHASE 4", accent = AnyaRose)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Japanese and Telugu are evaluated separately against real installed device voices and official sherpa-onnx release assets—zero unverified offline promises.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnyaLanguage.entries.forEach { lang ->
                    val localCount = installedCounts[lang] ?: 0
                    val selected = lang == selectedLanguage
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectAndPreview(lang) }
                            .testTag("eval_lang_${lang.isoCode}"),
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) ElectricBlueGlow.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${lang.displayName} (${lang.bcp47Tag})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = lang.sampleLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AnyaRose,
                                    )
                                    if (lang.sampleRomanized.isNotBlank()) {
                                        Text(
                                            text = lang.sampleRomanized,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onSelectAndPreview(lang) },
                                    modifier = Modifier.testTag("preview_lang_${lang.isoCode}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayCircle,
                                        contentDescription = "Preview ${lang.displayName}",
                                        tint = ElectricBlueGlow,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusChip(label = "GEMINI: OK", accent = EmeraldSpark)
                                StatusChip(
                                    label = if (lang.sherpaOfflineAvailable) "SHERPA: READY" else "SHERPA: NONE",
                                    accent = if (lang.sherpaOfflineAvailable) EmeraldSpark else AmberSignal,
                                )
                                StatusChip(
                                    label = "LOCAL: $localCount",
                                    accent = if (localCount > 0) ElectricBlueGlow else AmberSignal,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Offline model check: ${lang.sherpaAuditNote}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onInstallSystemVoices,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("install_multilingual_device_voices_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Install Japanese / Telugu Device Voices")
            }
        }
    }
}
