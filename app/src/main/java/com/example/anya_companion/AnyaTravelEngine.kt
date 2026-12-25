package com.example.anya_companion

import java.util.Locale
import kotlin.math.abs

enum class AnyaTravelMode(val badge: String) {
    IDLE("LIVE"),
    WALKING("WALKING"),
    ROCK_TRIP_CRYING("TRIPPED!"),
    ROCKET_READY("READY!"),
    ROCKET_ASCENT("ROCKET"),
    ROCKET_CRASH("CRASHED!"),
    PARACHUTE_DESCENT("PARACHUTE"),
    SLIDE_DESCENT("SLIDING"),
    MOVIE_COUCH("MOVIE NIGHT"),
    TAPPING("TAP!"),
}

enum class AnyaFlightCommand {
    NONE,
    PREPARE_FLIGHT,
    LAUNCH_COUNTDOWN,
    PARACHUTE_DROP_IN,
    ENTER_MOVIE_COUCH,
    EXIT_MOVIE_COUCH,
}

data class AnyaTravelPlan(
    val id: Long,
    val fromX: Float,
    val fromY: Float,
    val targetX: Float,
    val targetY: Float,
    val targetLabel: String,
    val mode: AnyaTravelMode,
    val willTripOnRock: Boolean = false,
    val rockTripFraction: Float = 0.52f,
    val willRocketCrash: Boolean = false,
    val crashFraction: Float = 0.58f,
    val durationMs: Long = 1600L,
    val executeRealTapOnArrival: Boolean = true,
)

/**
 * Pure-Kotlin playful travel planner for Anya's floating overlay journeys:
 * - Mostly walks to tapped targets (occasionally trips on a rock, falls, and cries until patted!)
 * - Moving noticeably UP the screen can suit her up in a space helmet/rocket (rare comedic crash until patted!)
 * - Moving noticeably DOWN the screen can deploy a swaying parachute or neon slide
 * - Retrying after a pat ALWAYS succeeds with zero extra trip/crash hiccups.
 */
object AnyaTravelPlanner {

    fun planJourney(
        id: Long,
        fromX: Float,
        fromY: Float,
        targetX: Float,
        targetY: Float,
        screenHeightPx: Float,
        targetLabel: String,
        modeRoll: Float,
        hiccupRoll: Float,
        retryAfterPat: Boolean = false,
        forcedMode: AnyaTravelMode? = null,
        executeRealTapOnArrival: Boolean = true,
    ): AnyaTravelPlan {
        val safeH = screenHeightPx.coerceAtLeast(600f)
        val dy = targetY - fromY
        val dx = targetX - fromX
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)

        val chosenMode = forcedMode ?: when {
            // Noticeably going UP the screen -> often wears a space suit & hops into a rocket!
            dy < -safeH * 0.14f -> if (modeRoll < 0.48f) AnyaTravelMode.ROCKET_ASCENT else AnyaTravelMode.WALKING
            // Noticeably going DOWN the screen -> sometimes uses a parachute or glowing slide!
            dy > safeH * 0.14f -> when {
                modeRoll < 0.36f -> AnyaTravelMode.PARACHUTE_DESCENT
                modeRoll < 0.66f -> AnyaTravelMode.SLIDE_DESCENT
                else -> AnyaTravelMode.WALKING
            }
            // Default: mostly walking
            else -> AnyaTravelMode.WALKING
        }

        val willTrip = !retryAfterPat &&
            forcedMode == null &&
            chosenMode == AnyaTravelMode.WALKING &&
            dist > safeH * 0.08f &&
            hiccupRoll < 0.24f

        val willCrash = !retryAfterPat &&
            forcedMode == null &&
            chosenMode == AnyaTravelMode.ROCKET_ASCENT &&
            hiccupRoll < 0.26f

        val baseMs = when (chosenMode) {
            AnyaTravelMode.ROCKET_ASCENT -> 1350L
            AnyaTravelMode.PARACHUTE_DESCENT -> 2150L
            AnyaTravelMode.SLIDE_DESCENT -> 1250L
            else -> (1050L + (dist / safeH * 1150f).toLong()).coerceIn(1000L, 2600L)
        }

        return AnyaTravelPlan(
            id = id,
            fromX = fromX,
            fromY = fromY,
            targetX = targetX,
            targetY = targetY,
            targetLabel = targetLabel,
            mode = chosenMode,
            willTripOnRock = willTrip,
            rockTripFraction = 0.48f + (abs(modeRoll) % 0.18f),
            willRocketCrash = willCrash,
            crashFraction = 0.50f + (abs(modeRoll) % 0.18f),
            durationMs = baseMs,
            executeRealTapOnArrival = executeRealTapOnArrival,
        )
    }

    /**
     * Parses direct "tap <target>" / "walk to <target> and tap" / "click <target>" voice/text commands,
     * leaving YouTube ordinal video commands ("click the 2nd video") to the YouTube multi-step planner.
     */
    fun parseTapCommand(rawGoal: String): String? {
        val q = rawGoal.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return null
        if (Regex("\\b(?:1st|first|2nd|second|3rd|third|4th|fourth|5th|fifth|6th|sixth)\\s+video\\b").containsMatchIn(q)) {
            return null
        }
        val patterns = listOf(
            Regex("^(?:please\\s+)?(?:walk|go|move|run|fly)\\s+(?:to|over\\s+to)\\s+(.+?)\\s+(?:and\\s+)?(?:tap|click|press)(?:\\s+(?:there|it|on\\s+it))?$"),
            Regex("^(?:please\\s+)?(?:tap|click|press)(?:\\s+on)?\\s+(.+)$"),
        )
        for (p in patterns) {
            val match = p.find(q)?.groupValues?.getOrNull(1)?.trim() ?: continue
            if (match.isNotEmpty() && !match.contains(" and ") && match != "there") {
                return match
            }
        }
        return null
    }

    /**
     * Parses playful pre-launch and countdown commands:
     * - "anya get ready it's time to flight" -> PREPARE_FLIGHT
     * - "3 2 1" / "three two one" / "blast off" -> LAUNCH_COUNTDOWN
     */
    fun parseFlightCommand(rawText: String): AnyaFlightCommand {
        val q = rawText.trim().lowercase(Locale.US)
            .replace(Regex("[,!?.]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (q.isEmpty()) return AnyaFlightCommand.NONE

        val launchTriggers = listOf(
            Regex("\\b3\\s*2\\s*1\\b"),
            Regex("\\b3\\s*-\\s*2\\s*-\\s*1\\b"),
            Regex("\\b321\\b"),
            Regex("\\bthree\\s+two\\s+one\\b"),
            Regex("\\b1\\s*2\\s*3\\b"),
            Regex("\\b123\\b"),
            Regex("\\bone\\s+two\\s+three\\b"),
            Regex("\\bblast\\s*off\\b"),
            Regex("\\blift\\s*off\\b"),
            Regex("\\btake\\s*off\\b"),
            Regex("\\blaunch\\s+now\\b"),
        )
        if (launchTriggers.any { it.containsMatchIn(q) }) {
            return AnyaFlightCommand.LAUNCH_COUNTDOWN
        }

        val readyTriggers = listOf(
            "time to flight",
            "time for flight",
            "time to fly",
            "get ready for flight",
            "get ready to fly",
            "get ready it's time",
            "get ready its time",
            "ready for launch",
            "ready for takeoff",
            "wear space suit",
            "wear your space suit",
            "suit up",
            "sit in rocket",
            "get in rocket",
            "get in the rocket",
            "hop in the rocket",
            "prepare for launch",
        )
        if (readyTriggers.any { it in q }) {
            return AnyaFlightCommand.PREPARE_FLIGHT
        }

        val exitMovieTriggers = listOf(
            "done watching",
            "movie over",
            "movie is over",
            "stop watching",
            "put away the sofa",
            "put away sofa",
            "get off the sofa",
            "leave the sofa",
            "no more movie",
            "close movie mode",
            "exit movie mode",
        )
        if (exitMovieTriggers.any { it in q }) {
            return AnyaFlightCommand.EXIT_MOVIE_COUCH
        }

        val enterMovieTriggers = listOf(
            "watch movie",
            "watch a movie",
            "movie time",
            "movie night",
            "watch reels",
            "watch some reels",
            "reel time",
            "reels time",
            "bring sofa",
            "bring the sofa",
            "bring a sofa",
            "bring couch",
            "bring popcorn",
            "bring the popcorn",
            "popcorn time",
            "couch mode",
            "sofa mode",
            "netflix and chill",
            "chill with me",
            "watch with me",
        )
        if (enterMovieTriggers.any { it in q }) {
            return AnyaFlightCommand.ENTER_MOVIE_COUCH
        }
        return AnyaFlightCommand.NONE
    }
}
