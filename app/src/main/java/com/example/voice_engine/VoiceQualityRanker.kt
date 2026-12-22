package com.example.voice_engine

import android.speech.tts.Voice
import java.util.Locale

/**
 * Inspects installed Android TTS English voices honestly, strongly preferring
 * bright female/youthful voices and penalizing known male voices (e.g. iom, tpd).
 */
object VoiceQualityRanker {

    // Verified Google TTS female US/GB voice family tokens.
    private val femaleVoiceHints = listOf(
        "sfg", "tpf", "tpc", "iob", "iol", "gba", "sfi", "fis",
        "female", "aria", "jenny", "samantha", "karen", "moira", "serena", "ava", "emma",
    )

    // Verified Google TTS male voice family tokens to push below female voices.
    private val maleVoicePenalties = listOf(
        "iom", "tpd", "iog", "rjs", "male", "guy", "daniel", "alex", "tom", "david", "mark",
    )

    fun rankEnglishVoices(
        rawVoices: Set<Voice>?,
        enginePackage: String,
    ): List<VoiceCandidate> {
        if (rawVoices.isNullOrEmpty()) return emptyList()

        return rawVoices
            .filter { voice -> voice.locale?.language.equals("en", ignoreCase = true) }
            .map { voice -> toCandidate(voice, enginePackage) }
            .sortedWith(
                compareByDescending<VoiceCandidate> { it.recommendationScore }
                    .thenByDescending { it.qualityScore }
                    .thenByDescending { it.isOfflineCapable }
                    .thenBy { it.displayName }
            )
    }

    private fun toCandidate(voice: Voice, enginePackage: String): VoiceCandidate {
        val idLower = voice.name.lowercase(Locale.ROOT)
        val tier = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> QualityTier.VERY_HIGH
            voice.quality >= Voice.QUALITY_HIGH -> QualityTier.HIGH
            voice.quality >= Voice.QUALITY_NORMAL -> QualityTier.NORMAL
            else -> QualityTier.LOW
        }
        val isOffline = !voice.isNetworkConnectionRequired
        val regionLabel = when (voice.locale.country.uppercase(Locale.ROOT)) {
            "US" -> "US English"
            "GB" -> "UK English"
            "IN" -> "Indian English"
            "AU" -> "Australian English"
            "CA" -> "Canadian English"
            "IE" -> "Irish English"
            else -> voice.locale.displayName.ifBlank { "English" }
        }
        val latencyLabel = when {
            voice.latency <= Voice.LATENCY_VERY_LOW -> "Very Low"
            voice.latency <= Voice.LATENCY_LOW -> "Low"
            voice.latency <= Voice.LATENCY_NORMAL -> "Normal"
            else -> "Higher"
        }

        val isKnownFemale = femaleVoiceHints.any { hint -> idLower.contains(hint) } && !idLower.contains("male") || idLower.contains("female")
        val isKnownMale = !idLower.contains("female") && maleVoicePenalties.any { hint -> idLower.contains(hint) }

        var score = when (tier) {
            QualityTier.VERY_HIGH -> 42
            QualityTier.HIGH -> 34
            QualityTier.NORMAL -> 20
            QualityTier.LOW -> 6
        }
        if (isKnownFemale) score += 35
        if (isKnownMale) score -= 45
        if (isOffline) score += 14
        if (voice.latency <= Voice.LATENCY_LOW) score += 8
        if (idLower.contains("local")) score += 6
        if (voice.locale.country.equals("US", true)) score += 6

        val genderNote = when {
            isKnownFemale -> "Female"
            isKnownMale -> "Male"
            else -> "Voice"
        }

        val reason = buildString {
            append("$genderNote · ${tier.label}")
            append(if (isOffline) " · Offline" else " · Cloud")
        }

        return VoiceCandidate(
            id = voice.name,
            displayName = formatFriendlyName(voice.name, regionLabel, genderNote, isOffline),
            localeTag = voice.locale.toLanguageTag(),
            regionLabel = regionLabel,
            qualityTier = tier,
            qualityScore = voice.quality,
            isOfflineCapable = isOffline,
            latencyLabel = latencyLabel,
            recommendationScore = score.coerceIn(0, 100),
            recommendationReason = reason,
            enginePackage = enginePackage,
        )
    }

    private fun formatFriendlyName(
        rawName: String,
        regionLabel: String,
        genderNote: String,
        isOffline: Boolean,
    ): String {
        val cleanedToken = rawName
            .substringAfter("-x-", rawName)
            .replace("-local", "", ignoreCase = true)
            .replace("-network", "", ignoreCase = true)
            .replace("#female_1", "", ignoreCase = true)
            .replace("#male_1", "", ignoreCase = true)
            .replace("en-us-", "", ignoreCase = true)
            .replace("en-gb-", "", ignoreCase = true)
            .replace("en-in-", "", ignoreCase = true)
            .replace("_", " ")
            .replace("-", " ")
            .trim()
            .uppercase(Locale.ROOT)
            .ifBlank { "VOICE" }

        val shortCode = if (cleanedToken.length > 8) cleanedToken.take(8) else cleanedToken
        val modeSuffix = if (isOffline) "Local" else "Cloud"
        return "$regionLabel · $shortCode ($genderNote, $modeSuffix)"
    }
}
