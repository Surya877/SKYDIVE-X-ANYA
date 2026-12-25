package com.example

import com.example.anya_companion.AnyaTravelMode
import com.example.anya_companion.AnyaTravelPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnyaTravelEngineTest {

    @Test
    fun horizontalTravelAlwaysWalksAndCanTripOnRock() {
        val tripped = AnyaTravelPlanner.planJourney(
            id = 1L,
            fromX = 120f,
            fromY = 1200f,
            targetX = 920f,
            targetY = 1220f,
            screenHeightPx = 2400f,
            targetLabel = "Search",
            modeRoll = 0.05f,
            hiccupRoll = 0.10f, // triggers rock trip
        )
        assertEquals(AnyaTravelMode.WALKING, tripped.mode)
        assertTrue(tripped.willTripOnRock)
        assertFalse(tripped.willRocketCrash)

        val retried = AnyaTravelPlanner.planJourney(
            id = 1L,
            fromX = 520f,
            fromY = 1210f,
            targetX = 920f,
            targetY = 1220f,
            screenHeightPx = 2400f,
            targetLabel = "Search",
            modeRoll = 0.05f,
            hiccupRoll = 0.01f, // even low roll never trips on retry!
            retryAfterPat = true,
        )
        assertFalse(retried.willTripOnRock)
        assertFalse(retried.willRocketCrash)
    }

    @Test
    fun upwardTravelCanUseSpaceSuitRocketAndCrashRarely() {
        val rocket = AnyaTravelPlanner.planJourney(
            id = 2L,
            fromX = 500f,
            fromY = 1900f,
            targetX = 520f,
            targetY = 400f,
            screenHeightPx = 2400f,
            targetLabel = "Top Menu",
            modeRoll = 0.20f, // < 0.48 -> rocket
            hiccupRoll = 0.10f, // < 0.26 -> rare crash
        )
        assertEquals(AnyaTravelMode.ROCKET_ASCENT, rocket.mode)
        assertTrue(rocket.willRocketCrash)

        val retryRocket = AnyaTravelPlanner.planJourney(
            id = 2L,
            fromX = 510f,
            fromY = 1000f,
            targetX = 520f,
            targetY = 400f,
            screenHeightPx = 2400f,
            targetLabel = "Top Menu",
            modeRoll = 0.20f,
            hiccupRoll = 0.01f,
            retryAfterPat = true,
            forcedMode = AnyaTravelMode.ROCKET_ASCENT,
        )
        assertEquals(AnyaTravelMode.ROCKET_ASCENT, retryRocket.mode)
        assertFalse(retryRocket.willRocketCrash)
    }

    @Test
    fun downwardTravelPicksParachuteSlideOrWalking() {
        val chute = AnyaTravelPlanner.planJourney(
            id = 3L,
            fromX = 500f,
            fromY = 300f,
            targetX = 500f,
            targetY = 1900f,
            screenHeightPx = 2400f,
            targetLabel = "Bottom Nav",
            modeRoll = 0.15f,
            hiccupRoll = 0.90f,
        )
        assertEquals(AnyaTravelMode.PARACHUTE_DESCENT, chute.mode)

        val slide = AnyaTravelPlanner.planJourney(
            id = 4L,
            fromX = 200f,
            fromY = 300f,
            targetX = 800f,
            targetY = 1900f,
            screenHeightPx = 2400f,
            targetLabel = "Send",
            modeRoll = 0.50f,
            hiccupRoll = 0.90f,
        )
        assertEquals(AnyaTravelMode.SLIDE_DESCENT, slide.mode)

        val walk = AnyaTravelPlanner.planJourney(
            id = 5L,
            fromX = 200f,
            fromY = 300f,
            targetX = 800f,
            targetY = 1900f,
            screenHeightPx = 2400f,
            targetLabel = "Send",
            modeRoll = 0.85f,
            hiccupRoll = 0.90f,
        )
        assertEquals(AnyaTravelMode.WALKING, walk.mode)
    }

    @Test
    fun parseTapCommandMatchesWalkAndTapAndIgnoresYoutubeOrdinals() {
        assertEquals("search", AnyaTravelPlanner.parseTapCommand("tap search"))
        assertEquals("battery", AnyaTravelPlanner.parseTapCommand("walk to battery and tap"))
        assertEquals("subscribe", AnyaTravelPlanner.parseTapCommand("click on subscribe"))
        assertNull(AnyaTravelPlanner.parseTapCommand("click the second video"))
        assertNull(AnyaTravelPlanner.parseTapCommand("open chrome"))
    }

    @Test
    fun parseFlightCommandDetectsReadyAndCountdown() {
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.PREPARE_FLIGHT,
            AnyaTravelPlanner.parseFlightCommand("anya get ready it's time to flight"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.PREPARE_FLIGHT,
            AnyaTravelPlanner.parseFlightCommand("suit up and get in the rocket"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("3 2 1"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("3, 2, 1!"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("three two one blast off"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("1 2 3"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("321"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("123"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN,
            AnyaTravelPlanner.parseFlightCommand("one two three"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.NONE,
            AnyaTravelPlanner.parseFlightCommand("what time is it"),
        )
    }

    @Test
    fun parseMovieCouchCommandsDetectsEnterAndExitPhrases() {
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.ENTER_MOVIE_COUCH,
            AnyaTravelPlanner.parseFlightCommand("let's watch a movie"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.ENTER_MOVIE_COUCH,
            AnyaTravelPlanner.parseFlightCommand("watch reels with me"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.ENTER_MOVIE_COUCH,
            AnyaTravelPlanner.parseFlightCommand("bring sofa and popcorn"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.EXIT_MOVIE_COUCH,
            AnyaTravelPlanner.parseFlightCommand("done watching"),
        )
        assertEquals(
            com.example.anya_companion.AnyaFlightCommand.EXIT_MOVIE_COUCH,
            AnyaTravelPlanner.parseFlightCommand("put away the sofa"),
        )
    }
}
