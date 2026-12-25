package com.example.anya_companion

import com.example.voice_engine.AnyaEmotion
import kotlin.math.abs
import kotlin.math.sqrt

enum class AnyaHitZone(val label: String) {
    HEAD("Head"),
    CHEEK("Cheeks"),
    BODY("Tummy"),
    FEET("Feet"),
}

enum class AnyaVisibilityCommand {
    NONE,
    HIDE_CAMERA_PEEK,
    COME_OUT,
}

enum class AnyaDragBehavior(val label: String, val badge: String) {
    IDLE("Standing", "LIVE"),
    FLYING_LEFT("Flying Left!", "FLYING"),
    FLYING_RIGHT("Flying Right!", "FLYING"),
    HANGING("Hanging On!", "HANGING"),
    CLINGING_LEFT("Clinging Left", "CLINGING"),
    CLINGING_RIGHT("Clinging Right", "CLINGING"),
}

data class AnyaBuddyReaction(
    val emotion: AnyaEmotion,
    val pose: AnyaPoseKey,
    val spokenLine: String,
    val bubbleText: String,
    val isCrying: Boolean = false,
    val isFainted: Boolean = false,
    val durationMs: Long = 3600L,
)

/**
 * Pure-Kotlin live AI buddy brain:
 * - Maps local time of day to natural idle moods & poses
 * - Classifies exact hit/poke zones (single tap vs repeated bonk -> crying)
 * - Generates heavy-shake faint reaction ("Stop!!!")
 * - Classifies drag velocity & screen position into flying / hanging / edge-clinging physics
 */
object AnyaBuddyBrain {

    fun timePeriodLabel(hourOfDay: Int): String {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 5..8 -> "Early Morning"
            in 9..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Late Night"
        }
    }

    fun timeBasedMood(hourOfDay: Int): Pair<AnyaEmotion, AnyaPoseKey> {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 5..11 -> AnyaEmotion.HAPPY to AnyaPoseKey.HAPPY
            in 12..16 -> AnyaEmotion.NEUTRAL to AnyaPoseKey.NEUTRAL
            in 17..20 -> AnyaEmotion.HAPPY to AnyaPoseKey.HAPPY
            else -> AnyaEmotion.SLEEPY to AnyaPoseKey.SLEEPY
        }
    }

    /**
     * Kept deterministic per time-of-day so Anya never swaps sprites randomly while idle.
     */
    fun pickAutonomousIdlePose(hourOfDay: Int, tick: Int = 0): Pair<AnyaEmotion, AnyaPoseKey> =
        timeBasedMood(hourOfDay)

    fun parseVisibilityCommand(rawText: String): AnyaVisibilityCommand {
        val q = rawText.trim().lowercase()
        if (q.isEmpty()) return AnyaVisibilityCommand.NONE
        val comeOutTriggers = listOf(
            "come out",
            "come back",
            "stop hiding",
            "show yourself",
            "peekaboo",
            "wake up",
            "unhide",
            "disable dnd",
            "turn off do not disturb",
            "normal mode",
        )
        if (comeOutTriggers.any { it in q }) return AnyaVisibilityCommand.COME_OUT

        val hideTriggers = listOf(
            "hide",
            "don't disturb",
            "dont disturb",
            "do not disturb",
            "dnd",
            "go away",
            "leave me alone",
            "be quiet",
            "quiet mode",
            "shh",
            "blanket",
            "peek mode",
            "camera peek",
        )
        if (hideTriggers.any { it in q }) return AnyaVisibilityCommand.HIDE_CAMERA_PEEK

        return AnyaVisibilityCommand.NONE
    }

    fun reactToHideUnderBlanket(): AnyaBuddyReaction = AnyaBuddyReaction(
        emotion = AnyaEmotion.SHY,
        pose = AnyaPoseKey.PEEK_EDGE,
        spokenLine = "Okay! I'll stay quiet and peek from under my blanket up here.",
        bubbleText = "Shhh... peeking under my blanket!",
        durationMs = 4500L,
    )

    fun reactToComeOut(): AnyaBuddyReaction = AnyaBuddyReaction(
        emotion = AnyaEmotion.HAPPY,
        pose = AnyaPoseKey.HAPPY,
        spokenLine = "Yay! I'm back out! What should we do?",
        bubbleText = "Yay! I'm back!",
        durationMs = 3200L,
    )

    fun classifyHitZone(normX: Float, normY: Float): AnyaHitZone {
        val y = normY.coerceIn(0f, 1f)
        return when {
            y < 0.34f -> AnyaHitZone.HEAD
            y < 0.58f -> AnyaHitZone.CHEEK
            y < 0.82f -> AnyaHitZone.BODY
            else -> AnyaHitZone.FEET
        }
    }

    fun reactToHit(zone: AnyaHitZone, recentHitCount: Int): AnyaBuddyReaction {
        val isHardHit = recentHitCount >= 2
        return when (zone) {
            AnyaHitZone.HEAD -> if (isHardHit) {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.SAD,
                    pose = AnyaPoseKey.SAD,
                    spokenLine = "Ow! Stop hitting my head! Wahh, that really hurts!",
                    bubbleText = "Ow! Stop hitting my head! 😭",
                    isCrying = true,
                    durationMs = 4600L,
                )
            } else {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.HAPPY,
                    pose = AnyaPoseKey.HAPPY,
                    spokenLine = "Hehe! I love gentle headpats!",
                    bubbleText = "Hehe! Nice headpat~",
                    durationMs = 3000L,
                )
            }

            AnyaHitZone.CHEEK -> if (isHardHit) {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.SAD,
                    pose = AnyaPoseKey.SAD,
                    spokenLine = "Waah! You pinched my cheek too hard! Be nice!",
                    bubbleText = "Waah! My cheek hurts! 😢",
                    isCrying = true,
                    durationMs = 4600L,
                )
            } else {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.SHY,
                    pose = AnyaPoseKey.SHY,
                    spokenLine = "Hey! You squished my cheek!",
                    bubbleText = "Hey! My cheek!",
                    durationMs = 3000L,
                )
            }

            AnyaHitZone.BODY -> if (isHardHit) {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.WORRIED,
                    pose = AnyaPoseKey.ANNOYED,
                    spokenLine = "Hey! Stop poking me! I'm not a toy!",
                    bubbleText = "Hey! Stop poking me! 😠",
                    isCrying = recentHitCount >= 3,
                    durationMs = 4200L,
                )
            } else {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.PLAYFUL,
                    pose = AnyaPoseKey.PLAYFUL,
                    spokenLine = "Eek! That tickles!",
                    bubbleText = "Eek! That tickles!",
                    durationMs = 3000L,
                )
            }

            AnyaHitZone.FEET -> if (isHardHit) {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.SAD,
                    pose = AnyaPoseKey.SAD,
                    spokenLine = "Ouch! My toes! Why did you kick me?",
                    bubbleText = "Ouch! My toes! 😭",
                    isCrying = true,
                    durationMs = 4400L,
                )
            } else {
                AnyaBuddyReaction(
                    emotion = AnyaEmotion.SURPRISED,
                    pose = AnyaPoseKey.SURPRISED,
                    spokenLine = "Whoa! Careful, you almost tripped me!",
                    bubbleText = "Whoa! Almost tripped!",
                    durationMs = 3000L,
                )
            }
        }
    }

    fun reactToHeavyShake(): AnyaBuddyReaction = AnyaBuddyReaction(
        emotion = AnyaEmotion.WORRIED,
        pose = AnyaPoseKey.CONFUSED,
        spokenLine = "Stop! Ohh, my head is spinning! I feel dizzy!",
        bubbleText = "STOP!!! Too dizzy... 💫",
        isCrying = false,
        isFainted = true,
        durationMs = 5600L,
    )

    fun reactToFlightStart(directionRight: Boolean): AnyaBuddyReaction = AnyaBuddyReaction(
        emotion = AnyaEmotion.EXCITED,
        pose = AnyaPoseKey.EXCITED,
        spokenLine = "Wheee! I'm flying!",
        bubbleText = if (directionRight) "Wheee! Flying! →" else "← Wheee! Flying!",
        durationMs = 2000L,
    )

    fun reactToHanging(): AnyaBuddyReaction = AnyaBuddyReaction(
        emotion = AnyaEmotion.SURPRISED,
        pose = AnyaPoseKey.SURPRISED,
        spokenLine = "Whoa! Hold on, don't drop me!",
        bubbleText = "Hanging on! Don't drop me!",
        durationMs = 2200L,
    )

    fun classifyDragBehavior(
        velocityX: Float,
        velocityY: Float,
        nearTop: Boolean,
        nearLeftEdge: Boolean,
        nearRightEdge: Boolean,
    ): AnyaDragBehavior {
        if (nearLeftEdge && abs(velocityX) < 350f) return AnyaDragBehavior.CLINGING_LEFT
        if (nearRightEdge && abs(velocityX) < 350f) return AnyaDragBehavior.CLINGING_RIGHT
        if (abs(velocityX) > 420f || (velocityY < -520f && abs(velocityX) > 180f)) {
            return if (velocityX >= 0f) AnyaDragBehavior.FLYING_RIGHT else AnyaDragBehavior.FLYING_LEFT
        }
        if (nearTop || velocityY > 280f) return AnyaDragBehavior.HANGING
        return AnyaDragBehavior.HANGING
    }
}

/**
 * Eliminates rapid "Flash-like" animation flickering while dragging Anya by smoothing velocity
 * with an exponential moving average (EMA), applying enter/exit hysteresis deadzones, and
 * holding each pose/behavior for at least [minHoldMs] before allowing another flip.
 */
class DragBehaviorSmoother(
    private val minHoldMs: Long = 380L,
    private val emaAlpha: Float = 0.24f,
    private val flyEnterSpeed: Float = 680f,
    private val flyExitSpeed: Float = 320f,
) {
    private var smoothVx = 0f
    private var smoothVy = 0f
    private var currentBehavior: AnyaDragBehavior = AnyaDragBehavior.IDLE
    private var lastChangeMs: Long = Long.MIN_VALUE / 2
    private var initialized = false

    val smoothedVelocityX: Float get() = smoothVx
    val smoothedVelocityY: Float get() = smoothVy

    fun reset() {
        smoothVx = 0f
        smoothVy = 0f
        currentBehavior = AnyaDragBehavior.IDLE
        lastChangeMs = Long.MIN_VALUE / 2
        initialized = false
    }

    fun update(
        rawVelocityX: Float,
        rawVelocityY: Float,
        nearTop: Boolean,
        nearLeftEdge: Boolean,
        nearRightEdge: Boolean,
        nowMs: Long,
    ): AnyaDragBehavior {
        val clampedVx = rawVelocityX.coerceIn(-2600f, 2600f)
        val clampedVy = rawVelocityY.coerceIn(-2600f, 2600f)
        if (!initialized) {
            smoothVx = clampedVx * 0.4f
            smoothVy = clampedVy * 0.4f
            initialized = true
        } else {
            smoothVx += (clampedVx - smoothVx) * emaAlpha
            smoothVy += (clampedVy - smoothVy) * emaAlpha
        }

        val speedX = abs(smoothVx)
        val desired = when {
            nearLeftEdge && speedX < flyExitSpeed -> AnyaDragBehavior.CLINGING_LEFT
            nearRightEdge && speedX < flyExitSpeed -> AnyaDragBehavior.CLINGING_RIGHT
            currentBehavior == AnyaDragBehavior.FLYING_RIGHT && smoothVx > flyExitSpeed ->
                AnyaDragBehavior.FLYING_RIGHT
            currentBehavior == AnyaDragBehavior.FLYING_LEFT && smoothVx < -flyExitSpeed ->
                AnyaDragBehavior.FLYING_LEFT
            // Prevent flipping directly left <-> right without a deliberate strong reversal
            currentBehavior == AnyaDragBehavior.FLYING_RIGHT && smoothVx < -(flyEnterSpeed * 1.15f) ->
                AnyaDragBehavior.FLYING_LEFT
            currentBehavior == AnyaDragBehavior.FLYING_LEFT && smoothVx > (flyEnterSpeed * 1.15f) ->
                AnyaDragBehavior.FLYING_RIGHT
            speedX >= flyEnterSpeed ->
                if (smoothVx >= 0f) AnyaDragBehavior.FLYING_RIGHT else AnyaDragBehavior.FLYING_LEFT
            nearTop || speedX < flyExitSpeed -> AnyaDragBehavior.HANGING
            currentBehavior == AnyaDragBehavior.IDLE -> AnyaDragBehavior.HANGING
            else -> currentBehavior
        }

        val isInitialPick = currentBehavior == AnyaDragBehavior.IDLE
        val elapsed = nowMs - lastChangeMs
        if (desired != currentBehavior && (isInitialPick || elapsed >= minHoldMs)) {
            currentBehavior = desired
            lastChangeMs = nowMs
        }
        return currentBehavior
    }
}

/**
 * Pure-Kotlin sliding-window accelerometer spike detector so normal walking/tilt
 * never triggers a false faint, while vigorous phone shaking reliably fires once
 * per cooldown window.
 */
class ShakeDetectorMath(
    private val gThreshold: Float = 2.15f,
    private val requiredSpikes: Int = 3,
    private val windowMs: Long = 1350L,
    private val cooldownMs: Long = 5200L,
    private val minSpikeGapMs: Long = 160L,
) {
    private val spikeTimestamps = ArrayDeque<Long>()
    private var lastTriggerMs: Long = Long.MIN_VALUE / 2
    private var lastSpikeMs: Long = Long.MIN_VALUE / 2

    fun computeGForce(x: Float, y: Float, z: Float): Float {
        val norm = sqrt(x * x + y * y + z * z)
        return norm / 9.80665f
    }

    /**
     * Feeds one accelerometer reading. Returns Pair(triggeredHeavyShake, normalizedIntensity[0..1]).
     */
    fun onSample(x: Float, y: Float, z: Float, nowMs: Long): Pair<Boolean, Float> {
        val gForce = computeGForce(x, y, z)
        val intensity = ((gForce - 1.05f) / (gThreshold - 1.05f)).coerceIn(0f, 1f)

        while (spikeTimestamps.isNotEmpty() && nowMs - spikeTimestamps.first() > windowMs) {
            spikeTimestamps.removeFirst()
        }

        if (gForce >= gThreshold && nowMs - lastSpikeMs >= minSpikeGapMs) {
            lastSpikeMs = nowMs
            spikeTimestamps.addLast(nowMs)
            if (spikeTimestamps.size >= requiredSpikes && nowMs - lastTriggerMs >= cooldownMs) {
                lastTriggerMs = nowMs
                spikeTimestamps.clear()
                return true to 1f
            }
        }
        return false to intensity
    }

    fun reset() {
        spikeTimestamps.clear()
        lastSpikeMs = Long.MIN_VALUE / 2
    }
}
