package com.example

import com.example.agent_orchestrator.SkydiveActionStep
import com.example.agent_orchestrator.SkydiveActionType
import com.example.agent_orchestrator.SkydiveRiskLevel
import com.example.agent_orchestrator.SkydiveSafetyGate
import com.example.ai_engine.SkydiveBrainClient
import com.example.voice_engine.AnyaEmotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkydiveSafetyGateTest {

    @Test
    fun classifyStepMarksNormalNavigationAsSafe() {
        val step = SkydiveActionStep(
            id = "s1",
            type = SkydiveActionType.OPEN_APP,
            target = "Settings",
            description = "Open Android Settings",
        )
        val classified = SkydiveSafetyGate.classifyStep(step)
        assertEquals(SkydiveRiskLevel.SAFE, classified.risk)
        assertTrue(classified.riskReason.isEmpty())
    }

    @Test
    fun classifyStepRequiresConfirmationForPaymentsAndDeletes() {
        val payStep = SkydiveActionStep(
            id = "s2",
            type = SkydiveActionType.TAP_TEXT,
            target = "Pay now",
            description = "Complete UPI payment",
        )
        val deleteStep = SkydiveActionStep(
            id = "s3",
            type = SkydiveActionType.TAP_TEXT,
            target = "Delete",
            description = "Delete selected photo",
        )
        val msgStep = SkydiveActionStep(
            id = "s4",
            type = SkydiveActionType.INPUT_TEXT,
            target = "Reply",
            value = "On my way",
            description = "Type reply in chat",
        )

        assertEquals(SkydiveRiskLevel.CONFIRM_REQUIRED, SkydiveSafetyGate.classifyStep(payStep).risk)
        assertEquals(SkydiveRiskLevel.CONFIRM_REQUIRED, SkydiveSafetyGate.classifyStep(deleteStep).risk)
        assertEquals(SkydiveRiskLevel.CONFIRM_REQUIRED, SkydiveSafetyGate.classifyStep(msgStep).risk)
    }

    @Test
    fun classifyStepBlocksDestructiveSystemActions() {
        val wipeStep = SkydiveActionStep(
            id = "s5",
            type = SkydiveActionType.TAP_TEXT,
            target = "Erase",
            description = "Perform factory reset on device",
        )
        assertEquals(SkydiveRiskLevel.BLOCKED, SkydiveSafetyGate.classifyStep(wipeStep).risk)
    }

    @Test
    fun validateEndpointUrlAllowsPrivateLanHttpAndPublicHttpsOnly() {
        assertTrue(SkydiveSafetyGate.validateEndpointUrl("http://192.168.1.5:11434").isSuccess)
        assertTrue(SkydiveSafetyGate.validateEndpointUrl("http://localhost:11434/").isSuccess)
        assertTrue(SkydiveSafetyGate.validateEndpointUrl("http://10.0.0.12:11434").isSuccess)
        assertTrue(SkydiveSafetyGate.validateEndpointUrl("https://ollama.example.com").isSuccess)

        assertFalse(SkydiveSafetyGate.validateEndpointUrl("http://example.com").isSuccess)
        assertFalse(SkydiveSafetyGate.validateEndpointUrl("http://172.32.0.1:11434").isSuccess)
        assertFalse(SkydiveSafetyGate.validateEndpointUrl("").isSuccess)
    }

    @Test
    fun parsePlanHandlesMarkdownFencedJsonAndAppliesFields() {
        val raw = """
            ```json
            {
              "reply": "Opening Settings for you!",
              "emotion": "EXCITED",
              "steps": [
                {
                  "type": "OPEN_APP",
                  "target": "Settings",
                  "value": "",
                  "description": "Open the Settings app"
                },
                {
                  "type": "TAP_TEXT",
                  "target": "Battery",
                  "value": "",
                  "description": "Open Battery screen"
                }
              ]
            }
            ```
        """.trimIndent()

        val plan = SkydiveBrainClient.parsePlanFromModelOutput(
            goal = "check battery",
            providerLabel = "Ollama (qwen3:8b)",
            rawText = raw,
            latencyMs = 420L,
        )

        assertEquals("Opening Settings for you!", plan.spokenReply)
        assertEquals(AnyaEmotion.EXCITED, plan.emotion)
        assertEquals(2, plan.steps.size)
        assertEquals(SkydiveActionType.OPEN_APP, plan.steps[0].type)
        assertEquals("Settings", plan.steps[0].target)
        assertEquals(SkydiveActionType.TAP_TEXT, plan.steps[1].type)
        assertEquals("Battery", plan.steps[1].target)
    }
}
