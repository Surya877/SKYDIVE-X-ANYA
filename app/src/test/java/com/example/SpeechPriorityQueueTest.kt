package com.example

import com.example.voice_engine.AnyaEmotion
import com.example.voice_engine.QueuedUtterance
import com.example.voice_engine.SpeechPriorityQueue
import com.example.voice_engine.SpeechPriorityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechPriorityQueueTest {

    @Test
    fun ordersByPriorityTierThenFifo() {
        val q = SpeechPriorityQueue()
        q.enqueue(QueuedUtterance(text = "idle", sampleId = "1", emotion = AnyaEmotion.NEUTRAL, intensity = 0.5f, priority = SpeechPriorityTier.AMBIENT_IDLE, enqueuedAtMs = 10L))
        q.enqueue(QueuedUtterance(text = "task1", sampleId = "2", emotion = AnyaEmotion.PROUD, intensity = 0.7f, priority = SpeechPriorityTier.TASK_STATUS, enqueuedAtMs = 20L))
        q.enqueue(QueuedUtterance(text = "direct", sampleId = "3", emotion = AnyaEmotion.HAPPY, intensity = 0.8f, priority = SpeechPriorityTier.USER_DIRECT, enqueuedAtMs = 30L))
        q.enqueue(QueuedUtterance(text = "task2", sampleId = "4", emotion = AnyaEmotion.NEUTRAL, intensity = 0.7f, priority = SpeechPriorityTier.TASK_STATUS, enqueuedAtMs = 40L))

        assertEquals("direct", q.startNext()?.text)
        assertEquals("task1", q.startNext()?.text)
        assertEquals("task2", q.startNext()?.text)
        assertEquals("idle", q.startNext()?.text)
        assertNull(q.startNext())
    }

    @Test
    fun safetyCriticalPreemptsActiveAndDropsLowPriority() {
        val q = SpeechPriorityQueue()
        q.enqueue(QueuedUtterance(text = "chat", sampleId = "c", emotion = AnyaEmotion.PLAYFUL, intensity = 0.7f, priority = SpeechPriorityTier.COMPANION_CHAT, enqueuedAtMs = 1L))
        q.enqueue(QueuedUtterance(text = "idle", sampleId = "i", emotion = AnyaEmotion.SLEEPY, intensity = 0.5f, priority = SpeechPriorityTier.AMBIENT_IDLE, enqueuedAtMs = 2L))
        q.enqueue(QueuedUtterance(text = "task", sampleId = "t", emotion = AnyaEmotion.NEUTRAL, intensity = 0.6f, priority = SpeechPriorityTier.TASK_STATUS, enqueuedAtMs = 3L))
        assertEquals("task", q.startNext()?.text)

        val outcome = q.enqueue(
            QueuedUtterance(text = "Stop!", sampleId = "s", emotion = AnyaEmotion.WORRIED, intensity = 1f, priority = SpeechPriorityTier.SAFETY_CRITICAL, enqueuedAtMs = 4L)
        )
        assertNotNull(outcome)
        assertTrue(outcome!!.preemptedActive)
        assertEquals(2, outcome.droppedLowPriorityCount)
        assertEquals("Stop!", q.startNext()?.text)
        assertTrue(q.snapshot().isEmpty())
    }

    @Test
    fun quietModeDropsAmbientIdle() {
        val q = SpeechPriorityQueue()
        val dropped = q.enqueue(
            QueuedUtterance(text = "hmm", sampleId = "a", emotion = AnyaEmotion.SLEEPY, intensity = 0.4f, priority = SpeechPriorityTier.AMBIENT_IDLE, enqueuedAtMs = 1L),
            quietModeSuppressAmbient = true,
        )
        assertNull(dropped)
        assertTrue(q.snapshot().isEmpty())
    }
}
