package com.example

import com.example.core.DeviceReadinessAdvisor
import com.example.core.DeviceReadinessSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceReadinessAdvisorTest {

    @Test
    fun detectsVivoAndIqooManufacturers() {
        assertTrue(DeviceReadinessAdvisor.isVivoOrIqoo("vivo"))
        assertTrue(DeviceReadinessAdvisor.isVivoOrIqoo("Vivo"))
        assertTrue(DeviceReadinessAdvisor.isVivoOrIqoo("iQOO"))
        assertFalse(DeviceReadinessAdvisor.isVivoOrIqoo("Google"))
        assertFalse(DeviceReadinessAdvisor.isVivoOrIqoo("Samsung"))
    }

    @Test
    fun buildsVivoSpecificAndAndroid16Tips() {
        val tips = DeviceReadinessAdvisor.buildTips(manufacturer = "vivo", sdkInt = 36)
        assertTrue(tips.any { it.title.contains("Vivo") })
        assertTrue(tips.any { it.title.contains("Autostart") })
        assertTrue(tips.any { it.title.contains("16") && it.title.contains("Restricted") })
    }

    @Test
    fun readinessSnapshotComputesCoreCheckScoreAccurately() {
        val partial = DeviceReadinessSnapshot(
            overlayGranted = true,
            accessibilityConnected = false,
            notificationsGranted = true,
            batteryUnrestricted = false,
            isOnline = true,
            installedSherpaModels = 1,
            cachedNeuralClips = 5,
            manufacturer = "vivo",
            model = "V2502",
            androidRelease = "16",
            sdkInt = 36,
        )
        assertEquals(2, partial.passedCoreChecks)
        assertEquals(4, partial.totalCoreChecks)
        assertFalse(partial.isReadyForFullExperience)

        val full = partial.copy(accessibilityConnected = true, batteryUnrestricted = true)
        assertEquals(4, full.passedCoreChecks)
        assertTrue(full.isReadyForFullExperience)
    }

    @Test
    fun acceptanceChecklistCoversKeyPhaseJourneys() {
        val items = DeviceReadinessAdvisor.buildAcceptanceChecklist()
        assertTrue(items.size >= 8)
        assertTrue(items.any { it.contains("Rocket Countdown") })
        assertTrue(items.any { it.contains("Camera Blanket Peek") })
        assertTrue(items.any { it.contains("Emergency STOP") })
    }
}
