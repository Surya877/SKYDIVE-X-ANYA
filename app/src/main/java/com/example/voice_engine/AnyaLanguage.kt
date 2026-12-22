package com.example.voice_engine

/**
 * Supported companion languages with honest, separately evaluated offline/cloud backing.
 */
enum class AnyaLanguage(
    val bcp47Tag: String,
    val isoCode: String,
    val displayName: String,
    val shortBadge: String,
    val sampleTitle: String,
    val sampleLine: String,
    val sampleRomanized: String,
    val sherpaOfflineAvailable: Boolean,
    val sherpaAuditNote: String,
    val geminiIdentityNote: String,
) {
    ENGLISH(
        bcp47Tag = "en-US",
        isoCode = "en",
        displayName = "English",
        shortBadge = "EN",
        sampleTitle = "Sweet Greeting",
        sampleLine = "Hi there! What are we doing today?",
        sampleRomanized = "",
        sherpaOfflineAvailable = true,
        sherpaAuditNote = "Verified: Kokoro-82M INT8 (126 MB, Apache 2.0) & Piper VITS (64 MB, MIT) ready for download.",
        geminiIdentityNote = "Native Gemini TTS voice persona with permanent offline clip caching.",
    ),
    JAPANESE(
        bcp47Tag = "ja-JP",
        isoCode = "ja",
        displayName = "日本語",
        shortBadge = "JA",
        sampleTitle = "元気なあいさつ",
        sampleLine = "やっほー！今日は何をして遊ぶ？",
        sampleRomanized = "Yahhō! Kyō wa nani o shite asobu?",
        sherpaOfflineAvailable = false,
        sherpaAuditNote = "Not bundled: Checked all 652 k2-fsa/sherpa-onnx tts-models archives. Kokoro v1.0 ships EN+ZH lexicons only (no native Japanese kanji/kana G2P), and no official ja_JP Piper archive is listed.",
        geminiIdentityNote = "Uses languageCode=\"ja-JP\" with the same Gemini voice persona (online once, then cached offline). Verify naturalness on-device.",
    ),
    TELUGU(
        bcp47Tag = "te-IN",
        isoCode = "te",
        displayName = "తెలుగు",
        shortBadge = "TE",
        sampleTitle = "స్నేహపూర్వక పలకరింపు",
        sampleLine = "హాయ్! ఈరోజు మనం ఏం చేయబోతున్నాం?",
        sampleRomanized = "Hi! Eeroju manam em cheyabothunnaam?",
        sherpaOfflineAvailable = false,
        sherpaAuditNote = "Not bundled: Checked all 652 k2-fsa/sherpa-onnx tts-models archives. Hindi (hi_IN) & Malayalam (ml_IN) exist, but zero official Telugu (te_IN) Piper/VITS models are released.",
        geminiIdentityNote = "Uses languageCode=\"te-IN\" with the same Gemini voice persona (online once, then cached offline). Verify accent & identity consistency on-device.",
    ),
    ;

    companion object {
        fun fromTagOrDefault(tag: String?): AnyaLanguage =
            entries.firstOrNull { it.bcp47Tag.equals(tag, ignoreCase = true) || it.name.equals(tag, ignoreCase = true) }
                ?: ENGLISH
    }
}
