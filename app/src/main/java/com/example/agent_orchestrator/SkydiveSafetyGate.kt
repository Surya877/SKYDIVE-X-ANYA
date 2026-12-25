package com.example.agent_orchestrator

import java.net.URI
import java.util.Locale

enum class VoiceConfirmDecision {
    NONE,
    APPROVE,
    CANCEL,
}

/**
 * Deterministic safety classifier guaranteeing SKYDIVE never silently performs
 * destructive, financial, credential, or irreversible actions without explicit user approval.
 */
object SkydiveSafetyGate {

    private val blockedKeywords = listOf(
        "factory reset",
        "wipe data",
        "disable play protect",
        "remove lock screen",
        "change pin",
        "format sd",
        "bootloader",
    )

    private val confirmKeywords = listOf(
        "pay",
        "payment",
        "upi",
        "bank",
        "transfer",
        "send money",
        "purchase",
        "buy now",
        "place order",
        "checkout",
        "delete",
        "uninstall",
        "remove account",
        "sign out",
        "logout",
        "send email",
        "send message",
        "post ",
        "publish",
        "password",
        "otp",
        "call ",
        "dial ",
    )

    fun classifyStep(step: SkydiveActionStep): SkydiveActionStep {
        val combined = "${step.description} ${step.target} ${step.value}".lowercase(Locale.US)

        val blockedMatch = blockedKeywords.firstOrNull { it in combined }
        if (blockedMatch != null) {
            return step.copy(
                risk = SkydiveRiskLevel.BLOCKED,
                riskReason = "Blocked sensitive system action (\"$blockedMatch\").",
            )
        }

        val isDraftOnly = step.type == SkydiveActionType.INPUT_TEXT &&
            step.description.trim().lowercase(Locale.US).startsWith("draft message")

        val confirmMatch = confirmKeywords.firstOrNull { it in combined }
        if (confirmMatch != null && !isDraftOnly) {
            return step.copy(
                risk = SkydiveRiskLevel.CONFIRM_REQUIRED,
                riskReason = "Requires explicit confirmation (\"$confirmMatch\").",
            )
        }

        // Pressing Send buttons always requires explicit user approval
        if (step.type == SkydiveActionType.TAP_TEXT &&
            (step.target.trim().equals("send", ignoreCase = true) || combined.contains("send message"))
        ) {
            return step.copy(
                risk = SkydiveRiskLevel.CONFIRM_REQUIRED,
                riskReason = "Sending a message requires your permission.",
            )
        }

        // Submitting text always asks for confirmation when targeting non-draft message fields
        if (step.type == SkydiveActionType.INPUT_TEXT && !isDraftOnly &&
            (combined.contains("send") || combined.contains("message") || combined.contains("reply"))
        ) {
            return step.copy(
                risk = SkydiveRiskLevel.CONFIRM_REQUIRED,
                riskReason = "Typing into a messaging action requires your approval.",
            )
        }

        return step.copy(risk = SkydiveRiskLevel.SAFE, riskReason = "")
    }

    /**
     * Parses spoken confirmation answers while a sensitive step (like WhatsApp Send) awaits approval.
     * Checks cancel/negative phrases first so "no, don't send it" can never trigger APPROVE.
     */
    fun parseVoiceConfirmation(rawText: String): VoiceConfirmDecision {
        val q = rawText.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9'\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (q.isEmpty()) return VoiceConfirmDecision.NONE

        val cancelRegex = Regex("\\b(no|nope|nah|cancel|stop|abort|skip|never\\s*mind|dont\\s+send|don't\\s+send|do\\s+not\\s+send|not\\s+now|wait)\\b")
        if (cancelRegex.containsMatchIn(q)) return VoiceConfirmDecision.CANCEL

        val approveRegex = Regex("\\b(yes|yeah|yep|yup|sure|confirm|approve|proceed|go\\s+ahead|do\\s+it|ok\\s+send|okay\\s+send|send\\s+it|send\\s+now|send\\s+message|please\\s+send|send)\\b")
        if (approveRegex.containsMatchIn(q)) return VoiceConfirmDecision.APPROVE

        return VoiceConfirmDecision.NONE
    }

    fun classifyPlan(plan: SkydivePlan): SkydivePlan =
        plan.copy(steps = plan.steps.map(::classifyStep))

    /**
     * Enforces HTTPS for public hosts while allowing HTTP strictly for local/private LAN Ollama servers.
     */
    fun validateEndpointUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Endpoint URL cannot be empty."))
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL format."))
        }
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("URL must include a valid host or IP address."))
        }
        if (scheme == "https") return Result.success(trimmed)
        if (scheme == "http" && isPrivateLanHost(host)) return Result.success(trimmed)
        return Result.failure(
            IllegalArgumentException("Use http:// only for local LAN IPs (e.g. 192.168.x.x / localhost). Public hosts require https://.")
        )
    }

    fun isPrivateLanHost(host: String): Boolean {
        val h = host.lowercase(Locale.US)
        if (h == "localhost" || h == "127.0.0.1" || h.endsWith(".local")) return true
        if (h.startsWith("192.168.") || h.startsWith("10.")) return true
        val match172 = Regex("^172\\.(\\d{1,2})\\.").find(h)
        if (match172 != null) {
            val second = match172.groupValues[1].toIntOrNull() ?: return false
            if (second in 16..31) return true
        }
        return false
    }
}
