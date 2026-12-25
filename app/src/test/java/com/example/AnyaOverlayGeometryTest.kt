package com.example

import com.example.anya_companion.AnyaPoseKey
import com.example.overlay_engine.AnyaOverlayStateBus
import com.example.overlay_engine.OverlayDisplayMode
import com.example.overlay_engine.OverlayGeometryMath
import com.example.voice_engine.AnyaEmotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnyaOverlayGeometryTest {

    @Test
    fun bubbleSizeClampsScaleAndShrinksInCompactMode() {
        val base = 240
        assertEquals(168, OverlayGeometryMath.computeBubbleSizePx(base, 0.2f, OverlayDisplayMode.FLOATING))
        assertEquals(336, OverlayGeometryMath.computeBubbleSizePx(base, 2.5f, OverlayDisplayMode.FLOATING))
        val compact = OverlayGeometryMath.computeBubbleSizePx(base, 1.0f, OverlayDisplayMode.COMPACT)
        assertTrue(compact < base)
    }

    @Test
    fun clampYRespectsTopAndBottomSafeInsets() {
        assertEquals(80, OverlayGeometryMath.clampY(-20, screenHeightPx = 2400, bubbleHeightPx = 240, topInsetPx = 80, bottomInsetPx = 120))
        assertEquals(2040, OverlayGeometryMath.clampY(3000, screenHeightPx = 2400, bubbleHeightPx = 240, topInsetPx = 80, bottomInsetPx = 120))
        assertEquals(900, OverlayGeometryMath.clampY(900, screenHeightPx = 2400, bubbleHeightPx = 240, topInsetPx = 80, bottomInsetPx = 120))
    }

    @Test
    fun computeSnappedXSnapsToNearestBezelAndTucksForPeekModes() {
        val screenW = 1080
        val bubbleW = 240
        val margin = 24

        val (leftX, isLeft) = OverlayGeometryMath.computeSnappedX(120, screenW, bubbleW, margin, peekMode = null)
        assertEquals(24, leftX)
        assertTrue(isLeft)

        val (rightX, isLeftRight) = OverlayGeometryMath.computeSnappedX(760, screenW, bubbleW, margin, peekMode = null)
        assertEquals(1080 - 240 - 24, rightX)
        assertFalse(isLeftRight)

        val (peekLeftX, peekLeftFlag) = OverlayGeometryMath.computeSnappedX(500, screenW, bubbleW, margin, peekMode = OverlayDisplayMode.PEEK_LEFT)
        assertTrue(peekLeftX < 0)
        assertTrue(peekLeftFlag)

        val (peekRightX, peekRightFlag) = OverlayGeometryMath.computeSnappedX(100, screenW, bubbleW, margin, peekMode = OverlayDisplayMode.PEEK_RIGHT)
        assertTrue(peekRightX + bubbleW > screenW)
        assertFalse(peekRightFlag)
    }

    @Test
    fun shouldAutoPeekTriggersOnlyBeyondBezelThreshold() {
        assertEquals(
            OverlayDisplayMode.PEEK_LEFT,
            OverlayGeometryMath.shouldAutoPeekOnRelease(-50, screenWidthPx = 1080, bubbleWidthPx = 240, thresholdPx = 40),
        )
        assertEquals(
            OverlayDisplayMode.PEEK_RIGHT,
            OverlayGeometryMath.shouldAutoPeekOnRelease(890, screenWidthPx = 1080, bubbleWidthPx = 240, thresholdPx = 40),
        )
        assertNull(
            OverlayGeometryMath.shouldAutoPeekOnRelease(20, screenWidthPx = 1080, bubbleWidthPx = 240, thresholdPx = 40),
        )
    }

    @Test
    fun stateBusTransitionsRunningModeAndEmergencyStopCleanly() {
        AnyaOverlayStateBus.setServiceRunning(true, OverlayDisplayMode.PEEK_RIGHT)
        assertTrue(AnyaOverlayStateBus.state.value.isServiceRunning)
        assertEquals(OverlayDisplayMode.PEEK_RIGHT, AnyaOverlayStateBus.state.value.mode)

        AnyaOverlayStateBus.updateCompanion(AnyaEmotion.EXCITED, AnyaPoseKey.EXCITED)
        assertEquals(AnyaEmotion.EXCITED, AnyaOverlayStateBus.state.value.emotion)
        assertEquals(AnyaPoseKey.EXCITED, AnyaOverlayStateBus.state.value.pose)

        AnyaOverlayStateBus.setEmergencyStopped(true)
        assertTrue(AnyaOverlayStateBus.state.value.isEmergencyStopped)

        AnyaOverlayStateBus.setEmergencyStopped(false)
        AnyaOverlayStateBus.setServiceRunning(false)
        assertFalse(AnyaOverlayStateBus.state.value.isServiceRunning)
        assertEquals(OverlayDisplayMode.HIDDEN, AnyaOverlayStateBus.state.value.mode)
    }

    @Test
    fun cameraPeekCentersAtTopNearCutout() {
        val (x, y) = OverlayGeometryMath.computeCameraPeekPosition(
            screenWidthPx = 1080,
            bubbleWidthPx = 240,
            topCutoutInsetPx = 110,
        )
        assertEquals(420, x)
        assertTrue(y in 0..110)
    }

    @Test
    fun cameraPeekForRoundCutoutCentersWindowAroundCutoutRect() {
        // Simulated 1080x2400 screen with round center camera cutout at x=[506..574] (center 540), bottom=96
        // Speech bubble widens overlay container to 420px while sprite height is 240px
        val (x, y) = OverlayGeometryMath.computeCameraPeekPositionForCutout(
            screenWidthPx = 1080,
            windowWidthPx = 420,
            bubbleHeightPx = 240,
            cutoutCenterXPx = 540,
            cutoutBottomPx = 96,
        )
        // Window left = 540 - 210 = 330 so horizontal center is dead-on 540!
        assertEquals(330, x)
        // Slightly tucked under cutout bottom (96 - 34 = 62)
        assertEquals(62, y)
    }

    @Test
    fun defaultPreferencesDisableEdgeSnapForFreePlacement() {
        assertFalse(com.example.overlay_engine.OverlayPreferences().edgeSnapEnabled)
        assertFalse(com.example.overlay_engine.OverlaySnapshot().edgeSnapEnabled)
    }

    @Test
    fun uiAttachedFlagTogglesCleanlyForHeadlessFallback() {
        AnyaOverlayStateBus.setUiAttached(true)
        assertTrue(AnyaOverlayStateBus.isUiAttached)
        AnyaOverlayStateBus.setUiAttached(false)
        assertFalse(AnyaOverlayStateBus.isUiAttached)
    }
}
