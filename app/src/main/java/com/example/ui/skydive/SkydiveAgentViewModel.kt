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
import com.example.anya_companion.AnyaBuddyBrain
import com.example.anya_companion.AnyaFlightCommand
import com.example.anya_companion.AnyaTravelPlanner
import com.example.anya_companion.AnyaVisibilityCommand
import com.example.overlay_engine.AnyaOverlayStateBus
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
    private var lastCapturedVideo: SkydiveAccessibilityService.CapturedVideoContext? = null

    val isAccessibilityConnected: StateFlow<Boolean> = SkydiveAccessibilityService.isConnected
    val activePackage: StateFlow<String> = SkydiveAccessibilityService.activePackage

    private val _uiState = MutableStateFlow(SkydiveUiState())
    val uiState: StateFlow<SkydiveUiState> = _uiState.asStateFlow()

    var speakCallback: ((text: String, emotion: AnyaEmotion) -> Unit)? = null
    var visibilityCommandCallback: ((AnyaVisibilityCommand) -> Boolean)? = null
    var flightCommandCallback: ((AnyaFlightCommand) -> Boolean)? = null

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
                    statusBanner = "Switched ANYADIVE brain to ${mode.label}.",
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
        val visCmd = AnyaBuddyBrain.parseVisibilityCommand(goal)
        if (visCmd != AnyaVisibilityCommand.NONE && visibilityCommandCallback?.invoke(visCmd) == true) {
            appendLog(
                SkydiveLogStatus.EXECUTED,
                if (visCmd == AnyaVisibilityCommand.HIDE_CAMERA_PEEK) {
                    "Entered Camera Blanket Peek (Do Not Disturb)"
                } else {
                    "Exited Peek Mode — Anya came back out"
                },
            )
            _uiState.update {
                it.copy(
                    commandInput = if (overrideText == null) "" else it.commandInput,
                    statusBanner = if (visCmd == AnyaVisibilityCommand.HIDE_CAMERA_PEEK) {
                        "Shhh... Anya is hiding under her blanket near your camera."
                    } else {
                        "Anya is back out!"
                    },
                )
            }
            return
        }
        val flightCmd = AnyaTravelPlanner.parseFlightCommand(goal)
        if (flightCmd != AnyaFlightCommand.NONE && flightCommandCallback?.invoke(flightCmd) == true) {
            val (logMsg, bannerMsg) = when (flightCmd) {
                AnyaFlightCommand.PREPARE_FLIGHT ->
                    "Anya suited up & hopped into her rocket (waiting for 3 2 1!)" to
                        "Space suit ON! Sitting in rocket — say \"3 2 1\" to blast off!"
                AnyaFlightCommand.LAUNCH_COUNTDOWN ->
                    "3... 2... 1... Anya blasted off in her rocket!" to
                        "LIFTOFF!! Anya launched straight into space!"
                AnyaFlightCommand.ENTER_MOVIE_COUCH ->
                    "Anya brought her sofa & popcorn for movie/reels time!" to
                        "Movie Night ON! Sofa & popcorn ready!"
                AnyaFlightCommand.EXIT_MOVIE_COUCH ->
                    "Anya put away her sofa and popcorn." to
                        "Finished watching — back to normal mode!"
                AnyaFlightCommand.PARACHUTE_DROP_IN,
                AnyaFlightCommand.NONE,
                -> "Anya parachuted in!" to "Parachute drop!"
            }
            appendLog(SkydiveLogStatus.EXECUTED, logMsg)
            _uiState.update {
                it.copy(
                    commandInput = if (overrideText == null) "" else it.commandInput,
                    statusBanner = bannerMsg,
                )
            }
            return
        }
        SkydiveAccessibilityService.clearEmergencyStop()
        lastCapturedVideo = null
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
                    AnyaOverlayStateBus.setPendingVoiceApproval(true)
                    _uiState.update {
                        it.copy(
                            isExecuting = false,
                            pendingConfirmStep = step,
                            remainingSteps = queue.toList(),
                        )
                    }
                    speakCallback?.invoke("Ready! ${step.description}. Say yes send it, or no cancel.", AnyaEmotion.WORRIED)
                    return
                }
                SkydiveRiskLevel.SAFE -> {
                    val shouldContinue = runSingleStep(step)
                    if (!shouldContinue) {
                        AnyaOverlayStateBus.setPendingVoiceApproval(false)
                        _uiState.update { it.copy(isExecuting = false, pendingConfirmStep = null, remainingSteps = emptyList()) }
                        return
                    }
                    delay(280L)
                }
            }
        }
        _uiState.update { it.copy(isExecuting = false, pendingConfirmStep = null, remainingSteps = emptyList()) }
    }

    fun approvePendingStep() {
        val step = _uiState.value.pendingConfirmStep ?: return
        val rest = _uiState.value.remainingSteps
        AnyaOverlayStateBus.setPendingVoiceApproval(false)
        viewModelScope.launch {
            _uiState.update { it.copy(pendingConfirmStep = null, remainingSteps = emptyList(), isExecuting = true) }
            runSingleStep(step)
            if (step.target.equals("Send", ignoreCase = true)) {
                speakCallback?.invoke("Sent!", AnyaEmotion.HAPPY)
            }
            executeStepsQueue(rest)
        }
    }

    fun cancelPendingStep() {
        val step = _uiState.value.pendingConfirmStep ?: return
        AnyaOverlayStateBus.setPendingVoiceApproval(false)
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

    private suspend fun runSingleStep(step: SkydiveActionStep): Boolean {
        if (step.type == SkydiveActionType.SPEAK_ONLY) {
            appendLog(SkydiveLogStatus.EXECUTED, "Spoke reply (no screen action needed)")
            return true
        }
        val appCtx = getApplication<Application>()
        if (step.type == SkydiveActionType.OPEN_APP) {
            val ok = SkydiveAccessibilityService.launchAppWithContext(appCtx, step.target)
            appendLog(
                if (ok) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
                "${if (ok) "Done" else "Could not find app"}: ${step.description}",
            )
            if (!ok) {
                speakCallback?.invoke("I couldn't open that app. Make sure it's installed!", AnyaEmotion.WORRIED)
            }
            return ok
        }
        if (step.type == SkydiveActionType.OPEN_URL) {
            val ok = SkydiveAccessibilityService.openUrlWithContext(appCtx, step.value, step.target)
            appendLog(
                if (ok) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
                "${if (ok) "Done" else "Could not open URL"}: ${step.description}",
            )
            return true
        }
        if (step.type == SkydiveActionType.WAIT_MS) {
            delay((step.value.toLongOrNull() ?: 500L).coerceIn(100L, 4500L))
            return true
        }
        if (step.type == SkydiveActionType.FACT_CHECK_IN_CHROME) {
            val video = lastCapturedVideo
            val queryTitle = video?.title?.takeIf { it.isNotBlank() } ?: step.value.trim()
            if (queryTitle.isBlank()) {
                appendLog(SkydiveLogStatus.SKIPPED, "Could not read video title yet — enable AccessibilityService and try again.")
                speakCallback?.invoke("I couldn't read the video title from the screen yet. Make sure Accessibility is turned on!", AnyaEmotion.WORRIED)
                return false
            }
            val factCheckUrl = SkydiveBrainClient.buildFactCheckUrl(queryTitle)
            val opened = SkydiveAccessibilityService.openUrlWithContext(appCtx, factCheckUrl, "com.android.chrome")
            appendLog(
                if (opened) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
                "${if (opened) "Fact-checking in Chrome" else "Could not open Chrome"}: \"$queryTitle\"",
            )
            val note = brainClient.analyzeVideoCredibility(
                videoTitle = queryTitle,
                videoSnippet = video?.snippet.orEmpty(),
                settings = _uiState.value.settings,
            )
            _uiState.update { it.copy(statusBanner = note) }
            speakCallback?.invoke(note, AnyaEmotion.CURIOUS)
            return opened
        }
        val service = SkydiveAccessibilityService.instance
        if (service == null) {
            appendLog(SkydiveLogStatus.SKIPPED, "Enable AccessibilityService to run: ${step.description}")
            _uiState.update {
                it.copy(
                    statusBanner = "Turn on AccessibilityService in ANYADIVE tab so Anya can click videos and read their titles.",
                )
            }
            speakCallback?.invoke("I opened YouTube! Turn on Accessibility service so I can click the video and check it for you.", AnyaEmotion.CURIOUS)
            return false
        }
        if (step.type == SkydiveActionType.CLICK_VIDEO_INDEX) {
            val idx = step.value.toIntOrNull()?.coerceIn(1, 10) ?: 1
            var result = service.tapNthVideoResult(idx)
            // Retry once after scrolling down slightly in case the Nth card sits just below the fold or was still loading
            if (result == null) {
                service.scroll(forward = true)
                delay(900L)
                result = service.tapNthVideoResult(idx)
            }
            if (result != null) {
                lastCapturedVideo = result
                appendLog(SkydiveLogStatus.EXECUTED, "Clicked video #$idx: \"${result.title}\"")
                return true
            } else {
                appendLog(SkydiveLogStatus.ERROR, "Could not find video #$idx on screen yet.")
                speakCallback?.invoke("I couldn't spot video number $idx on YouTube. Scroll once and try again!", AnyaEmotion.CONFUSED)
                return false
            }
        }
        if (step.type == SkydiveActionType.READ_VIDEO_CONTENT) {
            val read = service.readCurrentVideoContext()
            if (read != null && read.title.isNotBlank()) {
                lastCapturedVideo = read
                appendLog(SkydiveLogStatus.EXECUTED, "Read video title: \"${read.title}\"")
            } else if (lastCapturedVideo != null) {
                appendLog(SkydiveLogStatus.EXECUTED, "Using search card title: \"${lastCapturedVideo!!.title}\"")
            } else {
                appendLog(SkydiveLogStatus.ERROR, "Could not read video details from active screen.")
                return false
            }
            return true
        }
        val isChatFlowStep = step.type == SkydiveActionType.TAP_TEXT && (
            step.target.equals("Send", ignoreCase = true) ||
                step.target.equals("Search", ignoreCase = true) ||
                step.description.startsWith("Open chat with ", ignoreCase = true)
            )
        val isCriticalInput = step.type == SkydiveActionType.INPUT_TEXT && (
            step.description.startsWith("Draft message", ignoreCase = true) ||
                step.description.startsWith("Search contact", ignoreCase = true)
            )
        if (step.type == SkydiveActionType.TAP_TEXT) {
            val bounds = if (isChatFlowStep) null else service.findTargetBoundsByText(step.target)
            if (bounds != null && AnyaOverlayStateBus.state.value.isServiceRunning) {
                AnyaOverlayStateBus.requestTravelAndTap(
                    targetX = bounds.centerX().toFloat(),
                    targetY = bounds.centerY().toFloat(),
                    targetLabel = step.target,
                    executeRealTapOnArrival = true,
                )
                appendLog(
                    SkydiveLogStatus.EXECUTED,
                    "Anya is traveling to \"${step.target}\" @(${bounds.centerX()},${bounds.centerY()}) to tap it!",
                )
                return true
            }
        }
        val ok = when (step.type) {
            SkydiveActionType.TAP_TEXT -> service.tapNodeByText(step.target)
            SkydiveActionType.INPUT_TEXT -> service.inputTextIntoFocusedOrFirstField(step.value, step.target)
            SkydiveActionType.SCROLL_DOWN -> service.scroll(forward = true)
            SkydiveActionType.SCROLL_UP -> service.scroll(forward = false)
            SkydiveActionType.PRESS_BACK -> service.performBack()
            SkydiveActionType.PRESS_HOME -> service.performHome()
            SkydiveActionType.OPEN_RECENTS -> service.performRecents()
            SkydiveActionType.OPEN_NOTIFICATIONS -> service.performNotifications()
            else -> true
        }
        appendLog(
            if (ok) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
            "${if (ok) "Done" else "Could not run"}: ${step.description}",
        )
        if (!ok && (isChatFlowStep || isCriticalInput)) {
            speakCallback?.invoke(
                "I couldn't find ${step.target} on screen, so I stopped safely.",
                AnyaEmotion.WORRIED,
            )
            return false
        }
        return true
    }

    fun performOverlayArrivedTap(targetX: Float, targetY: Float, label: String) {
        val service = SkydiveAccessibilityService.instance
        if (service == null) {
            appendLog(SkydiveLogStatus.SKIPPED, "Arrived at \"$label\" — enable AccessibilityService to tap.")
            return
        }
        val ok = service.dispatchTapAt(targetX, targetY)
        appendLog(
            if (ok) SkydiveLogStatus.EXECUTED else SkydiveLogStatus.ERROR,
            "${if (ok) "Tapped" else "Could not tap"} \"$label\" after traveling there!",
        )
    }

    fun triggerEmergencyStop() {
        SkydiveAccessibilityService.triggerEmergencyStop()
        AnyaOverlayStateBus.setPendingVoiceApproval(false)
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
