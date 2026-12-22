package com.example.ui.skydive

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility_engine.SkydiveAccessibilityService
import com.example.agent_orchestrator.SkydiveActionStep
import com.example.agent_orchestrator.SkydiveActionType
import com.example.agent_orchestrator.SkydiveLogEntry
import com.example.agent_orchestrator.SkydiveLogStatus
import com.example.agent_orchestrator.SkydivePlan
import com.example.agent_orchestrator.SkydiveRiskLevel
import com.example.ai_engine.AiBackendMode
import com.example.ai_engine.AiProviderSettings
import com.example.ai_engine.AiProviderSettingsStore
import com.example.ai_engine.SkydiveBrainClient
import com.example.voice_engine.AnyaEmotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class SkydiveUiState(
    val settings: AiProviderSettings = AiProviderSettings(),
    val discoveredOllamaModels: List<String> = emptyList(),
    val isProbingOllama: Boolean = false,
    val ollamaProbeMessage: String? = null,
    val isPlanning: Boolean = false,
    val isExecuting: Boolean = false,
    val emergencyStopped: Boolean = false,
    val commandInput: String = "",
    val activePlan: SkydivePlan? = null,
    val pendingConfirmStep: SkydiveActionStep? = null,
    val remainingSteps: List<SkydiveActionStep> = emptyList(),
    val logs: List<SkydiveLogEntry> = emptyList(),
    val statusBanner: String? = null,
    val errorMessage: String? = null,
)

class SkydiveAgentViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val settingsStore = AiProviderSettingsStore(application.applicationContext)
    private val brainClient = SkydiveBrainClient()
    private val logIdSeq = AtomicLong(1L)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    val isAccessibilityConnected: StateFlow<Boolean> = SkydiveAccessibilityService.isConnected
    val activePackage: StateFlow<String> = SkydiveAccessibilityService.activePackage

    private val _uiState = MutableStateFlow(SkydiveUiState())
    val uiState: StateFlow<SkydiveUiState> = _uiState.asStateFlow()

    var speakCallback: ((text: String, emotion: AnyaEmotion) -> Unit)? = null

    init {
        viewModelScope.launch {
            val saved = settingsStore.settingsFlow.first()
            _uiState.update { it.copy(settings = saved) }
        }
    }

    fun selectBackend(mode: AiBackendMode) {
        viewModelScope.launch {
            val updated = _uiState.value.settings.copy(backend = mode)
            settingsStore.save(updated)
            _uiState.update {
                it.copy(
                    settings = updated,
                    statusBanner = "Switched SKYDIVE brain to ${mode.label}.",
                    errorMessage = null,
                )
            }
        }
    }

    fun updateOllamaUrl(url: String) {
        _uiState.update { it.copy(settings = it.settings.copy(ollamaBaseUrl = url)) }
    }

    fun updateOllamaModel(model: String) {
        _uiState.update { it.copy(settings = it.settings.copy(ollamaModelName = model)) }
    }

    fun saveOllamaConfig() {
        viewModelScope.launch {
            settingsStore.save(_uiState.value.settings)
            _uiState.update {
                it.copy(statusBanner = "Saved Ollama LAN config (${it.settings.ollamaModelName}).")
            }
        }
    }

    fun probeOllamaModels() {
        val url = _uiState.value.settings.ollamaBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isProbingOllama = true, ollamaProbeMessage = null, errorMessage = null) }
            val result = brainClient.probeOllama(url)
            if (result.isSuccess) {
                val probe = result.getOrThrow()
                val nextModel = probe.models.firstOrNull { it.contains("qwen", ignoreCase = true) }
                    ?: probe.models.firstOrNull()
                    ?: _uiState.value.settings.ollamaModelName
                val updatedSettings = _uiState.value.settings.copy(ollamaModelName = nextModel)
                settingsStore.save(updatedSettings)
                _uiState.update {
                    it.copy(
                        isProbingOllama = false,
                        settings = updatedSettings,
                        discoveredOllamaModels = probe.models,
                        ollamaProbeMessage = "Connected (${probe.latencyMs}ms) · ${probe.models.size} model${if (probe.models.size == 1) "" else "s"} found.",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isProbingOllama = false,
                        discoveredOllamaModels = emptyList(),
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Ollama unreachable.",
                    )
                }
            }
        }
    }

    fun updateCommandInput(text: String) {
        _uiState.update { it.copy(commandInput = text.take(280)) }
    }

    fun submitCommand(overrideText: String? = null) {
        val goal = (overrideText ?: _uiState.value.commandInput).trim()
        if (goal.isEmpty()) return
        SkydiveAccessibilityService.clearEmergencyStop()
        viewModelScope.launch {
            val service = SkydiveAccessibilityService.instance
            val screenSummary = service?.dumpCompactScreenSummary() ?: "AccessibilityService not enabled (planning in preview-safe mode)."
            val activePkg = activePackage.value

            _uiState.update {
                it.copy(
                    isPlanning = true,
                    emergencyStopped = false,
                    pendingConfirmStep = null,
                    remainingSteps = emptyList(),
                    errorMessage = null,
                    statusBanner = "Planning with ${it.settings.backend.label}...",
                )
            }
            val result = brainClient.planCommand(
                goal = goal,
                settings = _uiState.value.settings,
                activePackage = activePkg,
                screenSummary = screenSummary,
            )
            if (result.isFailure) {
                val msg = result.exceptionOrNull()?.localizedMessage ?: "Planning failed."
                appendLog(SkydiveLogStatus.ERROR, msg)
                _uiState.update {
                    it.copy(isPlanning = false, errorMessage = msg)
                }
                return@launch
            }
            val plan = result.getOrThrow()
            appendLog(SkydiveLogStatus.PLANNED, "${plan.providerLabel} (${plan.latencyMs}ms): ${plan.steps.size} step(s) for \"$goal\"")
            _uiState.update {
                it.copy(
                    isPlanning = false,
                    activePlan = plan,
                    commandInput = if (overrideText == null) "" else it.commandInput,
                    statusBanner = "Plan ready (${plan.steps.size} step${if (plan.steps.size == 1) "" else "s"}).",
                )
            }
            speakCallback?.invoke(plan.spokenReply, plan.emotion)
            executeStepsQueue(plan.steps)
        }
    }

    private suspend fun executeStepsQueue(steps: List<SkydiveActionStep>) {
        val queue = ArrayDeque(steps)
        _uiState.update { it.copy(isExecuting = true) }
        while (queue.isNotEmpty()) {
            if (SkydiveAccessibilityService.emergencyStopRequested) {
                appendLog(SkydiveLogStatus.STOPPED, "Emergency STOP halted remaining ${queue.size} step(s).")
                _uiState.update { it.copy(isExecuting = false, pendingConfirmStep = null, remainingSteps = emptyList()) }
                return
            }
            val step = queue.removeFirst()
            when (step.risk) {
                SkydiveRiskLevel.BLOCKED -> {
                    appendLog(SkydiveLogStatus.BLOCKED, step.riskReason.ifBlank { step.description })
                    continue
                }
                SkydiveRiskLevel.CONFIRM_REQUIRED -> {
                    appendLog(SkydiveLogStatus.WAITING_CONFIRM, "Paused for approval: ${step.description}")
                    _uiState.update {
                        it.copy(
                            isExecuting = false,
                            pendingConfirmStep = step,
                            remainingSteps = queue.toList(),
                        )
                    }
                    speakCallback?.invoke("Wait a second. Should I go ahead and ${step.description}?", AnyaEmotion.WORRIED)
                    return
                }
                SkydiveRiskLevel.SAFE -> {
                    runSingleStep(step)
                    delay(280L)
                }
            }
        }
        _uiState.update { it.copy(isExecuting = false, pendingConfirmStep = null, remainingSteps = emptyList()) }
    }

    fun approvePendingStep() {
        val step = _uiState.value.pendingConfirmStep ?: return
        val rest = _uiState.value.remainingSteps
        viewModelScope.launch {
            _uiState.update { it.copy(pendingConfirmStep = null, remainingSteps = emptyList(), isExecuting = true) }
            runSingleStep(step)
            executeStepsQueue(rest)
        }
    }

    fun cancelPendingStep() {
        val step = _uiState.value.pendingConfirmStep ?: return
        appendLog(SkydiveLogStatus.SKIPPED, "User declined: ${step.description}")
        _uiState.update {
            it.copy(
                pendingConfirmStep = null,
                remainingSteps = emptyList(),
                isExecuting = false,
                statusBanner = "Cancelled risky action safely.",
            )
        }
        speakCallback?.invoke("Okay! I skipped that step safely.", AnyaEmotion.NEUTRAL)
    }

    private fun runSingleStep(step: SkydiveActionStep) {
        if (step.type == SkydiveActionType.SPEAK_ONLY) {
            appendLog(SkydiveLogStatus.EXECUTED, "Spoke reply (no screen action needed)")
            return
        }
        val service = SkydiveAccessibilityService.instance
        if (service == null) {
            appendLog(SkydiveLogStatus.SKIPPED, "Enable AccessibilityService to run: ${step.description}")
            return
        }
        val ok = when (step.type) {
            SkydiveActionType.OPEN_APP -> service.launchAppByLabelOrPackage(step.target)
            SkydiveActionType.TAP_TEXT -> service.tapNodeByText(step.target)
            SkydiveActionType.INPUT_TEXT -> service.inputTextIntoFocusedOrFirstField(step.value, step.target)
            SkydiveActionType.SCROLL_DOWN -> service.scroll(forward = true)
            SkydiveActionType.SCROLL_UP -> service.scroll(forward = false)
            SkydiveActionType.PRESS_BACK -> service.performBack()
            SkydiveActionType.PRESS_HOME -> service.performHome()
            SkydiveActionType.OPEN_RECENTS -> service.performRecents()
            SkydiveActionType.OPEN_NOTIFICATIONS -> service.performNotifications()
            SkydiveActionType.WAIT_MS -> {
                Thread.sleep((step.value.toLongOrNull() ?: 500L).coerceIn(100L, 2500L))
                true
            }
            SkydiveActionType.SPEAK_ONLY -> true
        }
        appendLog(
            if (ok) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
            "${if (ok) "Done" else "Could not run"}: ${step.description}",
        )
    }

    fun triggerEmergencyStop() {
        SkydiveAccessibilityService.triggerEmergencyStop()
        appendLog(SkydiveLogStatus.STOPPED, "EMERGENCY STOP activated — all actions halted.")
        _uiState.update {
            it.copy(
                emergencyStopped = true,
                isExecuting = false,
                pendingConfirmStep = null,
                remainingSteps = emptyList(),
                statusBanner = "Emergency STOP active! Actions halted.",
            )
        }
        speakCallback?.invoke("Emergency stop triggered. Pausing everything right now.", AnyaEmotion.WORRIED)
    }

    fun clearEmergencyStop() {
        SkydiveAccessibilityService.clearEmergencyStop()
        _uiState.update {
            it.copy(emergencyStopped = false, statusBanner = "Emergency STOP cleared. Ready when you are.")
        }
    }

    fun openAccessibilitySettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (_: Exception) {
            _uiState.update { it.copy(errorMessage = "Could not open Android Accessibility settings.") }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }

    private fun appendLog(status: SkydiveLogStatus, message: String) {
        val entry = SkydiveLogEntry(
            id = logIdSeq.getAndIncrement(),
            timestampLabel = timeFmt.format(Date()),
            status = status,
            message = message,
        )
        _uiState.update { state ->
            state.copy(logs = (listOf(entry) + state.logs).take(30))
        }
    }
}
