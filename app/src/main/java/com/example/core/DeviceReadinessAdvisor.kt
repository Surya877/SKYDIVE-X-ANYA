package com.example.core

import java.util.Locale

data class DeviceReadinessSnapshot(
    val overlayGranted: Boolean,
    val accessibilityConnected: Boolean,
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val isOnline: Boolean,
    val installedSherpaModels: Int,
    val cachedNeuralClips: Int,
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
) {
    val passedCoreChecks: Int
        get() = listOf(
            overlayGranted,
            accessibilityConnected,
            notificationsGranted,
            batteryUnrestricted,
        ).count { it }

    val totalCoreChecks: Int = 4

    val isReadyForFullExperience: Boolean
        get() = passedCoreChecks == totalCoreChecks
}

data class DeviceOptimizationTip(
    val title: String,
    val detail: String,
)

/**
 * Pure-Kotlin readiness evaluator and OEM-aware background guide
 * (including Vivo T4 5G / FuntouchOS & Android 15/16 Restricted Settings).
 */
object DeviceReadinessAdvisor {

    fun isVivoOrIqoo(manufacturer: String): Boolean {
        val m = manufacturer.trim().lowercase(Locale.US)
        return m.contains("vivo") || m.contains("iqoo")
    }

    fun isRestrictedSettingsLikely(sdkInt: Int): Boolean = sdkInt >= 33

    fun buildTips(
        manufacturer: String,
        sdkInt: Int,
    ): List<DeviceOptimizationTip> = buildList {
        if (isVivoOrIqoo(manufacturer)) {
            add(
                DeviceOptimizationTip(
                    title = "Vivo / OriginOS Background Power",
                    detail = "Settings → Apps → ANYADIVE → Battery → Background power consumption management → choose \"High background power usage\" (or \"Don't restrict\").",
                )
            )
            add(
                DeviceOptimizationTip(
                    title = "Autostart & Recents Lock (OriginOS)",
                    detail = "Open iManager (or Settings → Apps → ANYADIVE → Permissions) to turn on Autostart / Associated startup, then pull down on ANYADIVE in Recents (or tap ⋮) to Lock it.",
                )
            )
        } else {
            add(
                DeviceOptimizationTip(
                    title = "Battery Optimization (Vivo T4 5G / OEMs)",
                    detail = "App Info → Battery → choose \"Unrestricted\" so Android does not pause the floating companion overlay or shake monitor in the background.",
                )
            )
        }
        if (isRestrictedSettingsLikely(sdkInt)) {
            add(
                DeviceOptimizationTip(
                    title = "Android ${if (sdkInt >= 36) "16" else if (sdkInt >= 35) "15" else "13+"} Restricted Settings",
                    detail = "If Accessibility is greyed out after sideloading an APK, open App Info → tap ⋮ (top right) → \"Allow restricted settings\", then enable ANYADIVE.",
                )
            )
        }
        add(
            DeviceOptimizationTip(
                title = "Camera Punch-Hole Alignment",
                detail = "Use \"Hide / DND (Blanket)\" so Anya tucks directly beneath the round front camera cutout. Tap her blanket or say \"come out\" to return.",
            )
        )
        add(
            DeviceOptimizationTip(
                title = "Local-Network AI (Optional Ollama)",
                detail = "In the ANYADIVE tab, point Ollama URL to your PC/laptop LAN IP (for example http://192.168.1.50:11434) and tap Test LAN.",
            )
        )
    }

    fun buildAcceptanceChecklist(): List<String> = listOf(
        "Voice Studio: Preview Sweet Neural (Gemini), On-Device Neural (Kokoro/Piper), and Android TTS fallback.",
        "Emotion & Lip-Sync: Tap emotions and verify sprite transitions + live PCM RMS mouth bounce.",
        "Floating Overlay: Drag Anya freely (no snap-back), tap head/cheek/body/feet, and shake phone hard for fainted \"STOP!!!\".",
        "Camera Blanket Peek: Say \"hide\" or \"don't disturb\" — Anya moves under the round center camera beneath her blanket.",
        "ANYADIVE Web & YouTube: Say \"open chrome and search youtube\" or \"open youtube and search <topic> and click the 2nd video and check in chrome if it was real\".",
        "Playful Travel & Tap: Say \"tap <label>\" — watch Anya walk (or rock-trip/cry until patted!), rocket up, crash/retry, parachute, or slide.",
        "Rocket Countdown: Say \"anya get ready it's time to flight\" to suit up on the launch pad, then \"3 2 1\" to blast off!",
        "Safety Gate & STOP: Confirm sensitive actions pause for approval and Emergency STOP halts everything immediately.",
    )
}
