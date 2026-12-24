package com.example.core

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class OwnerGuardStatus(val badge: String) {
    IDLE("LOCKED"),
    VERIFIED_OWNER("OWNER OK"),
    INTRUDER_ALERT("STRANGER!"),
    UNAVAILABLE("NO SENSOR"),
}

/**
 * Real Android BiometricPrompt guard.
 * Honest platform limit: Android exposes only pass/fail for enrolled fingerprints (never which finger),
 * so repeated failed touches or selecting "Not the Main User" triggers Anya's playful intruder check.
 */
object OwnerFingerprintGuard {
    private const val ALLOWED_AUTHENTICATORS = BIOMETRIC_STRONG or BIOMETRIC_WEAK

    fun availabilityMessage(context: Context): Pair<Boolean, String> {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(ALLOWED_AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> true to "Fingerprint sensor ready."
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                false to "No fingerprint enrolled yet in Android Settings → Security."
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                false to "No fingerprint hardware detected on this device."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                false to "Fingerprint sensor is currently busy or unavailable."
            else -> false to "Biometric verification is unavailable right now."
        }
    }

    fun normalizeOwnerName(rawName: String): String =
        rawName.trim().replace(Regex("\\s+"), " ").take(32)

    fun verifiedBubble(ownerName: String): String {
        val name = normalizeOwnerName(ownerName)
        return if (name.isNotEmpty()) {
            "Welcome back, $name! Fingerprint verified! ✨"
        } else {
            "Welcome back! Fingerprint verified! ✨"
        }
    }

    fun verifiedSpoken(ownerName: String): String {
        val name = normalizeOwnerName(ownerName)
        return if (name.isNotEmpty()) {
            "Yay! Fingerprint matched! Welcome back, $name!"
        } else {
            "Yay! Fingerprint matched! Welcome back!"
        }
    }

    fun strangerBubble(ownerName: String): String {
        val name = normalizeOwnerName(ownerName)
        return if (name.isNotEmpty()) {
            "Hey!! Who are you?! Where is $name?!"
        } else {
            "Hey!! Who are you?! Where is the main user?!"
        }
    }

    fun strangerSpoken(ownerName: String): String {
        val name = normalizeOwnerName(ownerName)
        return if (name.isNotEmpty()) {
            "Hold on! Who are you? Where is $name? Please verify $name's fingerprint!"
        } else {
            "Hold on! Who are you? Where is the main user? Please verify the owner's fingerprint!"
        }
    }

    fun promptOwnerCheck(
        activity: FragmentActivity,
        ownerName: String = "",
        onResult: (OwnerGuardStatus, String) -> Unit,
    ) {
        val (ready, message) = availabilityMessage(activity)
        if (!ready) {
            onResult(OwnerGuardStatus.UNAVAILABLE, message)
            return
        }

        val cleanedName = normalizeOwnerName(ownerName)
        val executor = ContextCompat.getMainExecutor(activity)
        var failCount = 0
        var finished = false

        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (finished) return
                    finished = true
                    onResult(
                        OwnerGuardStatus.VERIFIED_OWNER,
                        if (cleanedName.isNotEmpty()) {
                            "Fingerprint matched! Welcome back, $cleanedName!"
                        } else {
                            "Fingerprint matched! Welcome back!"
                        },
                    )
                }

                override fun onAuthenticationFailed() {
                    failCount++
                    if (failCount >= 2 && !finished) {
                        finished = true
                        onResult(
                            OwnerGuardStatus.INTRUDER_ALERT,
                            "Unrecognized fingerprint ($failCount tries)!",
                        )
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (finished) return
                    finished = true
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> onResult(
                            OwnerGuardStatus.INTRUDER_ALERT,
                            if (cleanedName.isNotEmpty()) {
                                "Could not verify $cleanedName ($errString)."
                            } else {
                                "Could not confirm main user ($errString)."
                            },
                        )
                        else -> onResult(OwnerGuardStatus.UNAVAILABLE, errString.toString())
                    }
                }
            },
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ANYADIVE Owner Check")
            .setSubtitle(
                if (cleanedName.isNotEmpty()) {
                    "Verify your fingerprint so Anya knows it's $cleanedName!"
                } else {
                    "Verify your fingerprint so Anya knows it's you!"
                }
            )
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .setNegativeButtonText(
                if (cleanedName.isNotEmpty()) "I'm Not $cleanedName" else "Not the Main User"
            )
            .build()

        prompt.authenticate(info)
    }
}
