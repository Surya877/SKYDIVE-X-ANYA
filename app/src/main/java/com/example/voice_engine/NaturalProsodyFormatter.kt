package com.example.voice_engine

/**
 * Prepares English text for natural spoken playback without mangling laughter
 * into robotic syllables ("heh-heh" / "hey hey") and without chopping short
 * greetings into staccato gaps. Always strips internal metadata tags.
 */
data class SpokenPhrase(
    val text: String,
    val pauseAfterMs: Long,
)

object NaturalProsodyFormatter {
    private val metadataTagRegex = Regex("\\{[^}]*\\}|<[^>]*>")
    private val repeatedPunctuationRegex = Regex("([!?]){2,}")
    private val ellipsisRegex = Regex("\\.{2,}|…")
    private val writtenLaughRegex = Regex("\\b[Hh]e+h+e+\\b|\\b[Hh]a+h+a+\\b")
    private val whitespaceRegex = Regex("\\s+")

    // Split only at full sentence ends so short greetings stay warm and flowing.
    private val sentenceBoundaryRegex = Regex("(?<=[.!?])\\s+")

    fun format(
        rawText: String,
        naturalPausingEnabled: Boolean,
        softenPunctuationEnabled: Boolean,
        pauseScale: Float,
    ): List<SpokenPhrase> {
        var cleaned = rawText
            .replace(metadataTagRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

        if (cleaned.isEmpty()) return emptyList()

        if (softenPunctuationEnabled) {
            cleaned = cleaned
                .replace(repeatedPunctuationRegex) { it.groupValues[1] }
                .replace(ellipsisRegex, ", ")
                // Classic Android TTS pronounces "hehe" / "heh-heh" as robotic "hey hey".
                .replace(writtenLaughRegex, "")
                .replace(Regex("\\s+([,!?.])"), "$1")
                .replace(Regex("([,!?])\\s*([,!?])"), "$1")
                .replace(whitespaceRegex, " ")
                .trim()
        }

        if (cleaned.isEmpty()) return emptyList()

        if (!naturalPausingEnabled) {
            return listOf(SpokenPhrase(text = cleaned, pauseAfterMs = 0L))
        }

        val scale = pauseScale.coerceIn(0.6f, 1.4f)
        val rawSegments = cleaned.split(sentenceBoundaryRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // Merge very short opening words (e.g. "Hi!" or "Oh!") with the next sentence
        // so Android TTS doesn't insert an awkward mechanical silence right after "Hi!".
        val merged = mutableListOf<String>()
        for (segment in rawSegments) {
            if (merged.isNotEmpty() && merged.last().length <= 12) {
                merged[merged.lastIndex] = "${merged.last()} $segment"
            } else {
                merged.add(segment)
            }
        }

        if (merged.isEmpty()) {
            return listOf(SpokenPhrase(text = cleaned, pauseAfterMs = 0L))
        }

        return merged.mapIndexed { index, segment ->
            val isLast = index == merged.lastIndex
            val pauseMs = when {
                isLast -> 0L
                segment.endsWith("?") -> (140L * scale).toLong()
                segment.endsWith("!") -> (120L * scale).toLong()
                segment.endsWith(".") -> (160L * scale).toLong()
                else -> (100L * scale).toLong()
            }
            SpokenPhrase(text = segment, pauseAfterMs = pauseMs)
        }
    }

    /** Clean text without dropping playful words when feeding neural expressive TTS. */
    fun cleanForNeuralTts(rawText: String): String = rawText
        .replace(metadataTagRegex, " ")
        .replace(whitespaceRegex, " ")
        .trim()
}
