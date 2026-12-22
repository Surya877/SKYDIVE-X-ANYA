package com.example.ui.skydive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dangerous
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent_orchestrator.SkydiveLogStatus
import com.example.agent_orchestrator.SkydiveRiskLevel
import com.example.ai_engine.AiBackendMode
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.voice.DismissibleBanner
import com.example.ui.voice.StatusChip

@Composable
fun SkydiveAgentTab(
    viewModel: SkydiveAgentViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val activePackage by viewModel.activePackage.collectAsStateWithLifecycle()
    var showDisclosureDialog by remember { mutableStateOf(false) }

    if (showDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            title = { Text("Enable Accessibility Control") },
            text = {
                Text(
                    "SKYDIVE uses Android AccessibilityService strictly to read visible labels and execute taps, scrolls, or text entry when you issue a command. Financial, destructive, and messaging actions always pause for your approval, and Emergency STOP halts everything immediately."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclosureDialog = false
                        viewModel.openAccessibilitySettings()
                    },
                    modifier = Modifier.testTag("confirm_open_accessibility_settings"),
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosureDialog = false }) {
                    Text("Not Now")
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Prominent Emergency STOP Kill Switch
        item {
            Button(
                onClick = {
                    if (uiState.emergencyStopped) viewModel.clearEmergencyStop()
                    else viewModel.triggerEmergencyStop()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("emergency_stop_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uiState.emergencyStopped) AmberSignal else Color(0xFFDC2626),
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Outlined.Dangerous, contentDescription = "Emergency Stop", modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.emergencyStopped) "EMERGENCY STOP ACTIVE — TAP TO RESUME" else "EMERGENCY STOP",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }

        item {
            DismissibleBanner(
                message = uiState.errorMessage ?: uiState.statusBanner,
                isError = uiState.errorMessage != null,
                onDismiss = viewModel::dismissBanner,
            )
        }

        // Pending Safety Confirmation Gate (shows above everything when paused!)
        uiState.pendingConfirmStep?.let { pending ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = AmberSignal.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, AmberSignal),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Security, contentDescription = null, tint = AmberSignal, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Approval Required Before Acting",
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberSignal,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = pending.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (pending.riskReason.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pending.riskReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = viewModel::cancelPendingStep,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("deny_confirm_step"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = viewModel::approvePendingStep,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("approve_confirm_step"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberSignal,
                                    contentColor = SurfaceObsidian,
                                ),
                            ) {
                                Text("Approve & Run")
                            }
                        }
                    }
                }
            }
        }

        // Accessibility Service Status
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
                            Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                            Text("Android Control Service", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusChip(
                            label = if (isConnected) "CONNECTED" else "DISABLED",
                            accent = if (isConnected) EmeraldSpark else AmberSignal,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isConnected) {
                            "Active foreground app: ${activePackage.ifBlank { "Ready" }}"
                        } else {
                            "Not enabled yet. SKYDIVE can still plan safely, and enabling Accessibility lets it tap/scroll on your behalf."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!isConnected) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { showDisclosureDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("enable_accessibility_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Review & Enable Accessibility")
                        }
                    }
                }
            }
        }

        // AI Brain Switcher (Gemini Cloud vs Independent Laptop Ollama LAN)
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
                        Icon(Icons.Outlined.Lan, contentDescription = null, tint = AnyaRose, modifier = Modifier.size(18.dp))
                        Text("SKYDIVE Brain Backend", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiBackendMode.entries.forEach { mode ->
                            val selected = uiState.settings.backend == mode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clickable { viewModel.selectBackend(mode) }
                                    .testTag("ai_backend_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) ElectricBlueGlow.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) ElectricBlueGlow else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.settings.backend == AiBackendMode.OLLAMA_LAN) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = uiState.settings.ollamaBaseUrl,
                            onValueChange = viewModel::updateOllamaUrl,
                            label = { Text("Laptop Ollama LAN URL") },
                            placeholder = { Text("http://192.168.1.100:11434") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("ollama_url_input"),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = uiState.settings.ollamaModelName,
                            onValueChange = viewModel::updateOllamaModel,
                            label = { Text("Model Name (e.g. qwen3:8b)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("ollama_model_input"),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = viewModel::probeOllamaModels,
                                enabled = !uiState.isProbingOllama,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("probe_ollama_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                if (uiState.isProbingOllama) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Test & List Models", maxLines = 1)
                                }
                            }
                            Button(
                                onClick = viewModel::saveOllamaConfig,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("save_ollama_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Save")
                            }
                        }
                        uiState.ollamaProbeMessage?.let { msg ->
                            Spacer(Modifier.height(6.dp))
                            Text(msg, style = MaterialTheme.typography.labelSmall, color = EmeraldSpark)
                        }
                        if (uiState.discoveredOllamaModels.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(uiState.discoveredOllamaModels) { modelName ->
                                    val active = modelName == uiState.settings.ollamaModelName
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { viewModel.updateOllamaModel(modelName) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (active) EmeraldSpark.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, if (active) EmeraldSpark else MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Text(
                                            text = modelName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) EmeraldSpark else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Command Console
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
                        Icon(Icons.Outlined.Terminal, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                        Text("Command Console", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = uiState.commandInput,
                        onValueChange = viewModel::updateCommandInput,
                        label = { Text("Ask SKYDIVE X ANYA") },
                        placeholder = { Text("e.g. Open notifications or Delete my account") },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("skydive_command_input"),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.submitCommand() },
                        enabled = !uiState.isPlanning && uiState.commandInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("skydive_run_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (uiState.isPlanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SurfaceObsidian)
                            Spacer(Modifier.width(8.dp))
                            Text("Planning...")
                        } else {
                            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Plan & Run Safely")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quickCommands = listOf(
                            "Open notifications",
                            "Scroll down",
                            "Go home",
                            "Open recent apps",
                        )
                        items(quickCommands) { cmd ->
                            OutlinedButton(
                                onClick = { viewModel.submitCommand(cmd) },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(cmd, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Latest Planned Steps Preview
        uiState.activePlan?.let { plan ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Latest Plan", style = MaterialTheme.typography.titleMedium)
                            StatusChip(label = "${plan.providerLabel} · ${plan.latencyMs}ms", accent = ElectricBlueGlow)
                        }
                        Text(
                            text = "Anya: \"${plan.spokenReply}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = AnyaRose,
                        )
                        plan.steps.forEachIndexed { idx, step ->
                            val chipAccent = when (step.risk) {
                                SkydiveRiskLevel.SAFE -> EmeraldSpark
                                SkydiveRiskLevel.CONFIRM_REQUIRED -> AmberSignal
                                SkydiveRiskLevel.BLOCKED -> Color(0xFFEF4444)
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("${idx + 1}.", style = MaterialTheme.typography.labelLarge, color = ElectricBlueGlow)
                                    Text(
                                        text = step.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    StatusChip(label = step.risk.label, accent = chipAccent)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Execution Log
        if (uiState.logs.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Action Log", style = MaterialTheme.typography.titleMedium)
                        uiState.logs.take(12).forEach { entry ->
                            val color = when (entry.status) {
                                SkydiveLogStatus.EXECUTED -> EmeraldSpark
                                SkydiveLogStatus.WAITING_CONFIRM -> AmberSignal
                                SkydiveLogStatus.BLOCKED, SkydiveLogStatus.STOPPED, SkydiveLogStatus.ERROR -> Color(0xFFEF4444)
                                else -> ElectricBlueGlow
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(entry.timestampLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                StatusChip(label = entry.status.badge, accent = color)
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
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
