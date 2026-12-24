package com.example.agent_orchestrator

import com.example.voice_engine.AnyaEmotion

enum class SkydiveActionType {
    SPEAK_ONLY,
    OPEN_APP,
    OPEN_URL,
    TAP_TEXT,
    INPUT_TEXT,
    CLICK_VIDEO_INDEX,
    READ_VIDEO_CONTENT,
    FACT_CHECK_IN_CHROME,
    SCROLL_DOWN,
    SCROLL_UP,
    PRESS_BACK,
    PRESS_HOME,
    OPEN_RECENTS,
    OPEN_NOTIFICATIONS,
    WAIT_MS,
}

enum class SkydiveRiskLevel(val label: String) {
    SAFE("SAFE"),
    CONFIRM_REQUIRED("CONFIRM"),
    BLOCKED("BLOCKED"),
}

data class SkydiveActionStep(
    val id: String,
    val type: SkydiveActionType,
    val target: String = "",
    val value: String = "",
    val description: String,
    val risk: SkydiveRiskLevel = SkydiveRiskLevel.SAFE,
    val riskReason: String = "",
)

data class SkydivePlan(
    val goal: String,
    val providerLabel: String,
    val spokenReply: String,
    val emotion: AnyaEmotion,
    val steps: List<SkydiveActionStep>,
    val latencyMs: Long = 0L,
)

enum class SkydiveLogStatus(val badge: String) {
    PLANNED("PLAN"),
    WAITING_CONFIRM("CONFIRM"),
    EXECUTED("OK"),
    SKIPPED("SKIP"),
    BLOCKED("BLOCK"),
    STOPPED("STOP"),
    ERROR("ERR"),
}

data class SkydiveLogEntry(
    val id: Long,
    val timestampLabel: String,
    val status: SkydiveLogStatus,
    val message: String,
)
