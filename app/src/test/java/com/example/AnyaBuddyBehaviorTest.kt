package com.example

import com.example.anya_companion.AnyaBuddyBrain
import com.example.anya_companion.AnyaDragBehavior
import com.example.anya_companion.AnyaHitZone
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.ShakeDetectorMath
import com.example.voice_engine.AnyaEmotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnyaBuddyBehaviorTest {

    @Test
    fun timeBasedMoodChangesNaturallyAcrossDayAndNight() {
        assertEquals(AnyaEmotion.SLEEPY, AnyaBuddyBrain.timeBasedMood(2).first)
        assertEquals(AnyaEmotion.HAPPY, AnyaBuddyBrain.timeBasedMood(9).first)
        assertEquals(AnyaEmotion.NEUTRAL, AnyaBuddyBrain.timeBasedMood(14).first)
        assertEquals(AnyaEmotion.SLEEPY, AnyaBuddyBrain.timeBasedMood(23).first)
        assertEquals("Morning", AnyaBuddyBrain.timePeriodLabel(10))
        assertEquals("Late Night", AnyaBuddyBrain.timePeriodLabel(1))
    }

    @Test
    fun hitZonesMapTopToBottomProperly() {
        assertEquals(AnyaHitZone.HEAD, AnyaBuddyBrain.classifyHitZone(0.5f, 0.15f))
        assertEquals(AnyaHitZone.CHEEK, AnyaBuddyBrain.classifyHitZone(0.5f, 0.45f))
        assertEquals(AnyaHitZone.BODY, AnyaBuddyBrain.classifyHitZone(0.5f, 0.70f))
        assertEquals(AnyaHitZone.FEET, AnyaBuddyBrain.classifyHitZone(0.5f, 0.92f))
    }

    @Test
    fun repeatedHitsTriggerCryingAndDistinctZoneReactions() {
        val softHead = AnyaBuddyBrain.reactToHit(AnyaHitZone.HEAD, recentHitCount = 1)
        assertFalse(softHead.isCrying)
        assertEquals(AnyaEmotion.HAPPY, softHead.emotion)

        val bonkedHead = AnyaBuddyBrain.reactToHit(AnyaHitZone.HEAD, recentHitCount = 2)
        assertTrue(bonkedHead.isCrying)
        assertEquals(AnyaPoseKey.SAD, bonkedHead.pose)

        val softCheek = AnyaBuddyBrain.reactToHit(AnyaHitZone.CHEEK, recentHitCount = 1)
        assertEquals(AnyaEmotion.SHY, softCheek.emotion)

        val softFeet = AnyaBuddyBrain.reactToHit(AnyaHitZone.FEET, recentHitCount = 1)
        assertEquals(AnyaEmotion.SURPRISED, softFeet.emotion)
    }

    @Test
    fun heavyShakeDetectorIgnoresGravityAndFiresAfterVigorousSpikes() {
        val detector = ShakeDetectorMath(gThreshold = 2.1f, requiredSpikes = 3, windowMs = 1200L, cooldownMs = 5000L, minSpikeGapMs = 150L)
        // Normal resting gravity (~1g) never triggers
        assertFalse(detector.onSample(0f, 9.81f, 0f, nowMs = 100L).first)
        assertFalse(detector.onSample(2f, 9.81f, 1f, nowMs = 400L).first)

        // Three strong shake spikes trigger once
        assertFalse(detector.onSample(22f, 10f, 0f, nowMs = 1000L).first)
        assertFalse(detector.onSample(-24f, 8f, 0f, nowMs = 1250L).first)
        assertTrue(detector.onSample(25f, 9f, 0f, nowMs = 1500L).first)

        // Cooldown prevents spamming right after fainting
        assertFalse(detector.onSample(25f, 9f, 0f, nowMs = 1800L).first)
        assertFalse(detector.onSample(-25f, 9f, 0f, nowMs = 2100L).first)
        assertFalse(detector.onSample(25f, 9f, 0f, nowMs = 2400L).first)
    }

    @Test
    fun dragPhysicsClassifiesFlyingHangingAndClinging() {
        assertEquals(
            AnyaDragBehavior.FLYING_RIGHT,
            AnyaBuddyBrain.classifyDragBehavior(velocityX = 820f, velocityY = 20f, nearTop = false, nearLeftEdge = false, nearRightEdge = false),
        )
        assertEquals(
            AnyaDragBehavior.FLYING_LEFT,
            AnyaBuddyBrain.classifyDragBehavior(velocityX = -750f, velocityY = -100f, nearTop = false, nearLeftEdge = false, nearRightEdge = false),
        )
        assertEquals(
            AnyaDragBehavior.HANGING,
            AnyaBuddyBrain.classifyDragBehavior(velocityX = 40f, velocityY = 10f, nearTop = true, nearLeftEdge = false, nearRightEdge = false),
        )
        assertEquals(
            AnyaDragBehavior.CLINGING_LEFT,
            AnyaBuddyBrain.classifyDragBehavior(velocityX = 20f, velocityY = 0f, nearTop = false, nearLeftEdge = true, nearRightEdge = false),
        )
        assertEquals(
            AnyaDragBehavior.CLINGING_RIGHT,
            AnyaBuddyBrain.classifyDragBehavior(velocityX = -20f, velocityY = 0f, nearTop = false, nearLeftEdge = false, nearRightEdge = true),
        )
    }

    @Test
    fun heavyShakeReactionSetsFaintedAndSaysStop() {
        val faint = AnyaBuddyBrain.reactToHeavyShake()
        assertTrue(faint.isFainted)
        assertTrue(faint.spokenLine.contains("Stop", ignoreCase = true))
        assertTrue(faint.bubbleText.contains("STOP", ignoreCase = true))
    }

    @Test
    fun visibilityCommandsParseHideDndAndComeOutCleanly() {
        assertEquals(
            com.example.anya_companion.AnyaVisibilityCommand.HIDE_CAMERA_PEEK,
            AnyaBuddyBrain.parseVisibilityCommand("Anya please hide"),
        )
        assertEquals(
            com.example.anya_companion.AnyaVisibilityCommand.HIDE_CAMERA_PEEK,
            AnyaBuddyBrain.parseVisibilityCommand("Don't disturb me right now"),
        )
        assertEquals(
            com.example.anya_companion.AnyaVisibilityCommand.COME_OUT,
            AnyaBuddyBrain.parseVisibilityCommand("Okay come out now"),
        )
        assertEquals(
            com.example.anya_companion.AnyaVisibilityCommand.NONE,
            AnyaBuddyBrain.parseVisibilityCommand("What time is it?"),
        )
    }

    @Test
    fun pickAutonomousIdlePoseIsDeterministicWithoutRandomSwaps() {
        val first = AnyaBuddyBrain.pickAutonomousIdlePose(hourOfDay = 10, tick = 0)
        val second = AnyaBuddyBrain.pickAutonomousIdlePose(hourOfDay = 10, tick = 5)
        val third = AnyaBuddyBrain.pickAutonomousIdlePose(hourOfDay = 10, tick = 42)
        assertEquals(first, second)
        assertEquals(second, third)
    }

    @Test
    fun dragBehaviorSmootherPreventsRapidFlickering() {
        val smoother = com.example.anya_companion.DragBehaviorSmoother(
            minHoldMs = 380L,
            emaAlpha = 0.24f,
            flyEnterSpeed = 680f,
            flyExitSpeed = 320f,
        )
        // Gentle start -> HANGING
        val b0 = smoother.update(100f, 0f, nearTop = false, nearLeftEdge = false, nearRightEdge = false, nowMs = 0L)
        assertEquals(AnyaDragBehavior.HANGING, b0)

        // Single brief spike inside hold window must NOT flicker immediately
        val b1 = smoother.update(1800f, 0f, nearTop = false, nearLeftEdge = false, nearRightEdge = false, nowMs = 40L)
        assertEquals(AnyaDragBehavior.HANGING, b1)

        // Sustained fast drag right past hold window smoothly enters FLYING_RIGHT
        var latest = b1
        for (i in 1..6) {
            latest = smoother.update(1800f, 0f, nearTop = false, nearLeftEdge = false, nearRightEdge = false, nowMs = 40L + i * 80L)
        }
        assertEquals(AnyaDragBehavior.FLYING_RIGHT, latest)

        // Sudden single opposite jitter inside cooldown must NOT snap to FLYING_LEFT
        val jitter = smoother.update(-900f, 0f, nearTop = false, nearLeftEdge = false, nearRightEdge = false, nowMs = 560L)
        assertEquals(AnyaDragBehavior.FLYING_RIGHT, jitter)
    }
}
