package com.example.ai_engine

import android.content.Context
import com.example.accessibility_engine.SkydiveAccessibilityService
import com.example.agent_orchestrator.SkydiveActionStep
import com.example.agent_orchestrator.SkydiveActionType
import com.example.agent_orchestrator.SkydiveRiskLevel
import com.example.overlay_engine.AnyaOverlayStateBus
import com.example.voice_engine.AnyaEmotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

sealed interface HeadlessStepOutcome {
    data object Completed : HeadlessStepOutcome
    data class PausedForApproval(
        val step: SkydiveActionStep,
        val remainingSteps: List<SkydiveActionStep> = emptyList(),
    ) : HeadlessStepOutcome
    data class Stopped(val reason: String) : HeadlessStepOutcome
    data class Failed(val reason: String) : HeadlessStepOutcome
}

/**
 * Self-contained background SKYDIVE runner used by [com.example.overlay_engine.AnyaOverlayService]
 * whenever MainActivity is closed or swiped away from Recents.
 *
 * Respects [SkydiveSafetyGate] risk levels: SAFE steps run directly over any app,
 * BLOCKED steps are skipped, and CONFIRM_REQUIRED steps pause safely without executing.
 */
object SkydiveBackgroundExecutor {

    private val brainClient = SkydiveBrainClient()

    suspend fun planAndExecuteHeadless(
        context: Context,
        goal: String,
        onStatusBubble: (text: String, emotion: AnyaEmotion) -> Unit,
        onSpeak: (text: String, emotion: AnyaEmotion) -> Unit,
    ): HeadlessStepOutcome {
        val appCtx = context.applicationContext
        SkydiveAccessibilityService.clearEmergencyStop()
        val settings = runCatching {
            AiProviderSettingsStore(appCtx).settingsFlow.first()
        }.getOrDefault(AiProviderSettings())

        val service = SkydiveAccessibilityService.instance
        val screenSummary = service?.dumpCompactScreenSummary()
            ?: "AccessibilityService not enabled (running intent-only mode)."
        val activePkg = SkydiveAccessibilityService.activePackage.value

        onStatusBubble("Thinking: \"$goal\"...", AnyaEmotion.CURIOUS)
        val planResult = brainClient.planCommand(
            goal = goal,
            settings = settings,
            activePackage = activePkg,
            screenSummary = screenSummary,
        )
        if (planResult.isFailure) {
            val msg = planResult.exceptionOrNull()?.localizedMessage ?: "Couldn't plan that right now."
            onStatusBubble(msg.take(90), AnyaEmotion.WORRIED)
            onSpeak("Sorry, I couldn't plan that right now.", AnyaEmotion.WORRIED)
            return HeadlessStepOutcome.Failed(msg)
        }

        val plan = planResult.getOrThrow()
        onStatusBubble(plan.spokenReply.take(90), plan.emotion)
        onSpeak(plan.spokenReply, plan.emotion)

        return executeStepsHeadless(
            context = appCtx,
            steps = plan.steps,
            settings = settings,
            onStatusBubble = onStatusBubble,
            onSpeak = onSpeak,
        )
    }

    suspend fun executeStepsHeadless(
        context: Context,
        steps: List<SkydiveActionStep>,
        settings: AiProviderSettings = AiProviderSettings(),
        onStatusBubble: (text: String, emotion: AnyaEmotion) -> Unit,
        onSpeak: (text: String, emotion: AnyaEmotion) -> Unit,
        approveFirstStep: Boolean = false,
        isEmergencyStopped: () -> Boolean = { SkydiveAccessibilityService.emergencyStopRequested },
    ): HeadlessStepOutcome {
        var lastCapturedVideo: SkydiveAccessibilityService.CapturedVideoContext? = null
        val appCtx = context.applicationContext

        for ((index, step) in steps.withIndex()) {
            if (isEmergencyStopped()) {
                val msg = "Emergency STOP halted remaining actions."
                onStatusBubble(msg, AnyaEmotion.WORRIED)
                return HeadlessStepOutcome.Stopped(msg)
            }
            val effectiveRisk = if (approveFirstStep && index == 0 && step.risk == SkydiveRiskLevel.CONFIRM_REQUIRED) {
                SkydiveRiskLevel.SAFE
            } else {
                step.risk
            }
            when (effectiveRisk) {
                SkydiveRiskLevel.BLOCKED -> continue
                SkydiveRiskLevel.CONFIRM_REQUIRED -> {
                    val prompt = "${step.description}. Say \"yes send it\" or \"no cancel\"!"
                    onStatusBubble(prompt.take(96), AnyaEmotion.WORRIED)
                    onSpeak("${step.description}. Should I send it? Say yes send it, or no cancel.", AnyaEmotion.WORRIED)
                    return HeadlessStepOutcome.PausedForApproval(
                        step = step,
                        remainingSteps = steps.drop(index + 1),
                    )
                }
                SkydiveRiskLevel.SAFE -> {
                    val keepGoing = when (step.type) {
                        SkydiveActionType.SPEAK_ONLY -> true
                        SkydiveActionType.OPEN_APP -> {
                            val ok = SkydiveAccessibilityService.launchAppWithContext(appCtx, step.target)
                            if (!ok) {
                                onStatusBubble("Couldn't find ${step.description}.", AnyaEmotion.WORRIED)
                                onSpeak("I couldn't open that app. Please check if it's installed.", AnyaEmotion.WORRIED)
                            }
                            ok
                        }
                        SkydiveActionType.OPEN_URL -> {
                            val ok = SkydiveAccessibilityService.openUrlWithContext(appCtx, step.value, step.target)
                            if (!ok) {
                                onStatusBubble("Couldn't open link safely.", AnyaEmotion.WORRIED)
                            }
                            ok
                        }
                        SkydiveActionType.WAIT_MS -> {
                            delay((step.value.toLongOrNull() ?: 500L).coerceIn(100L, 4500L))
                            true
                        }
                        SkydiveActionType.FACT_CHECK_IN_CHROME -> {
                            val title = lastCapturedVideo?.title?.takeIf { it.isNotBlank() } ?: step.value.trim()
                            if (title.isBlank()) {
                                onStatusBubble("Turn on Accessibility to read video title.", AnyaEmotion.WORRIED)
                                onSpeak("I couldn't read the video title. Turn on Accessibility and try again!", AnyaEmotion.WORRIED)
                                false
                            } else {
                                val opened = SkydiveAccessibilityService.openUrlWithContext(
                                    appCtx,
                                    SkydiveBrainClient.buildFactCheckUrl(title),
                                    "com.android.chrome",
                                )
                                val note = brainClient.analyzeVideoCredibility(
                                    videoTitle = title,
                                    videoSnippet = lastCapturedVideo?.snippet.orEmpty(),
                                    settings = settings,
                                )
                                onStatusBubble(note.take(90), AnyaEmotion.CURIOUS)
                                onSpeak(note, AnyaEmotion.CURIOUS)
                                opened
                            }
                        }
                        else -> {
                            val a11y = SkydiveAccessibilityService.instance
                            if (a11y == null) {
                                onStatusBubble("Enable Accessibility so I can tap & read apps.", AnyaEmotion.WORRIED)
                                onSpeak("Turn on Accessibility service so I can finish that step for you.", AnyaEmotion.WORRIED)
                                false
                            } else {
                                when (step.type) {
                                    SkydiveActionType.CLICK_VIDEO_INDEX -> {
                                        val idx = step.value.toIntOrNull()?.coerceIn(1, 10) ?: 1
                                        var hit = a11y.tapNthVideoResult(idx)
                                        if (hit == null) {
                                            a11y.scroll(forward = true)
                                            delay(900L)
                                            hit = a11y.tapNthVideoResult(idx)
                                        }
                                        if (hit != null) {
                                            lastCapturedVideo = hit
                                            true
                                        } else {
                                            onStatusBubble("Couldn't find video #$idx on screen.", AnyaEmotion.CONFUSED)
                                            onSpeak("I couldn't find video number $idx on YouTube.", AnyaEmotion.CONFUSED)
                                            false
                                        }
                                    }
                                    SkydiveActionType.READ_VIDEO_CONTENT -> {
                                        val read = a11y.readCurrentVideoContext()
                                        if (read != null && read.title.isNotBlank()) {
                                            lastCapturedVideo = read
                                            true
                                        } else {
                                            lastCapturedVideo != null
                                        }
                                    }
                                    SkydiveActionType.TAP_TEXT -> {
                                        val isChatFlowStep = step.target.equals("Send", ignoreCase = true) ||
                                            step.target.equals("Search", ignoreCase = true) ||
                                            step.description.startsWith("Open chat with ", ignoreCase = true)
                                        val bounds = if (isChatFlowStep) null else a11y.findTargetBoundsByText(step.target)
                                        if (bounds != null && AnyaOverlayStateBus.state.value.isServiceRunning) {
                                            AnyaOverlayStateBus.requestTravelAndTap(
                                                targetX = bounds.centerX().toFloat(),
                                                targetY = bounds.centerY().toFloat(),
                                                targetLabel = step.target,
                                                executeRealTapOnArrival = true,
                                            )
                                            true
                                        } else {
                                            val ok = a11y.tapNodeByText(step.target)
                                            if (!ok && isChatFlowStep) {
                                                onStatusBubble("Couldn't find \"${step.target}\" — stopping safely.", AnyaEmotion.WORRIED)
                                                onSpeak("I couldn't find ${step.target} on screen, so I stopped safely.", AnyaEmotion.WORRIED)
                                            }
                                            if (isChatFlowStep) ok else true
                                        }
                                    }
                                    SkydiveActionType.INPUT_TEXT -> {
                                        val isCriticalInput = step.description.startsWith("Draft message", ignoreCase = true) ||
                                            step.description.startsWith("Search contact", ignoreCase = true)
                                        val ok = a11y.inputTextIntoFocusedOrFirstField(step.value, step.target)
                                        if (!ok && isCriticalInput) {
                                            onStatusBubble("Couldn't find text box — stopping safely.", AnyaEmotion.WORRIED)
                                            onSpeak("I couldn't find the message box, so I stopped safely.", AnyaEmotion.WORRIED)
                                        }
                                        if (isCriticalInput) ok else true
                                    }
                                    SkydiveActionType.SCROLL_DOWN -> {
                                        a11y.scroll(forward = true)
                                        true
                                    }
                                    SkydiveActionType.SCROLL_UP -> {
                                        a11y.scroll(forward = false)
                                        true
                                    }
                                    SkydiveActionType.PRESS_BACK -> {
                                        a11y.performBack()
                                        true
                                    }
                                    SkydiveActionType.PRESS_HOME -> {
                                        a11y.performHome()
                                        true
                                    }
                                    SkydiveActionType.OPEN_RECENTS -> {
                                        a11y.performRecents()
                                        true
                                    }
                                    SkydiveActionType.OPEN_NOTIFICATIONS -> {
                                        a11y.performNotifications()
                                        true
                                    }
                                    else -> true
                                }
                            }
                        }
                    }
                    if (!keepGoing) {
                        return HeadlessStepOutcome.Failed("Stopped at step: ${step.description}")
                    }
                    delay(280L)
                }
            }
        }
        return HeadlessStepOutcome.Completed
    }
}
