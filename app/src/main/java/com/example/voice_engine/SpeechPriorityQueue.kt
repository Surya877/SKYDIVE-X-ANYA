package com.example.voice_engine

import java.util.UUID

/**
 * 5-tier speech priority ladder so urgent safety stops and direct user prompts
 * always preempt casual chatter or idle remarks cleanly.
 */
enum class SpeechPriorityTier(
    val level: Int,
    val label: String,
    val shortTag: String,
) {
    AMBIENT_IDLE(level = 1, label = "Ambient Idle", shortTag = "P1"),
    COMPANION_CHAT(level = 2, label = "Companion Chat", shortTag = "P2"),
    TASK_STATUS(level = 3, label = "Task Status", shortTag = "P3"),
    USER_DIRECT(level = 4, label = "User Direct", shortTag = "P4"),
    SAFETY_CRITICAL(level = 5, label = "Safety Stop", shortTag = "P5"),
}

data class QueuedUtterance(
    val id: String = UUID.randomUUID().toString().take(8),
    val text: String,
    val sampleId: String,
    val emotion: AnyaEmotion,
    val intensity: Float,
    val priority: SpeechPriorityTier,
    val enqueuedAtMs: Long,
)

data class EnqueueOutcome(
    val item: QueuedUtterance,
    val preemptedActive: Boolean,
    val droppedLowPriorityCount: Int,
)

/**
 * Deterministic, JVM-testable priority queue for Anya's speech pipeline.
 * Higher tier runs first; ties preserve FIFO arrival order.
 */
class SpeechPriorityQueue(
    private val maxPending: Int = 8,
) {
    private val pending = mutableListOf<QueuedUtterance>()

    var activeUtterance: QueuedUtterance? = null
        private set

    fun shouldInterrupt(activeTier: SpeechPriorityTier?, incomingTier: SpeechPriorityTier): Boolean {
        if (activeTier == null) return false
        return incomingTier == SpeechPriorityTier.SAFETY_CRITICAL ||
            incomingTier.level > activeTier.level
    }

    fun enqueue(
        utterance: QueuedUtterance,
        quietModeSuppressAmbient: Boolean = false,
    ): EnqueueOutcome? {
        if (quietModeSuppressAmbient && utterance.priority == SpeechPriorityTier.AMBIENT_IDLE) {
            return null
        }

        val currentActive = activeUtterance
        val shouldPreempt = shouldInterrupt(currentActive?.priority, utterance.priority)
        var dropped = 0

        if (utterance.priority == SpeechPriorityTier.SAFETY_CRITICAL) {
            // Emergency safety stops clear lower-priority queued chatter immediately.
            val before = pending.size
            pending.removeAll { it.priority.level < SpeechPriorityTier.USER_DIRECT.level }
            dropped += (before - pending.size)
        }

        if (shouldPreempt) {
            activeUtterance = null
        }

        pending.add(utterance)
        pending.sortWith(
            compareByDescending<QueuedUtterance> { it.priority.level }
                .thenBy { it.enqueuedAtMs }
        )

        while (pending.size > maxPending) {
            pending.removeAt(pending.lastIndex)
            dropped++
        }

        return EnqueueOutcome(
            item = utterance,
            preemptedActive = shouldPreempt,
            droppedLowPriorityCount = dropped,
        )
    }

    fun startNext(): QueuedUtterance? {
        if (pending.isEmpty()) {
            activeUtterance = null
            return null
        }
        val next = pending.removeAt(0)
        activeUtterance = next
        return next
    }

    fun markActiveFinished() {
        activeUtterance = null
    }

    fun clearAll() {
        activeUtterance = null
        pending.clear()
    }

    fun snapshot(): List<QueuedUtterance> = pending.toList()
}
