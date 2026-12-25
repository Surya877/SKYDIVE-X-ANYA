package com.example

import com.example.voice_engine.AnyaEmotion
import com.example.voice_engine.EmotionMetadataParser
import com.example.voice_engine.SilenceDecision
import com.example.voice_engine.SmartSilenceFilter
import com.example.voice_engine.SmoothEmotionTransition
import com.example.voice_engine.SpeechPriorityTier
import com.example.voice_engine.VoiceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionEngineTest {

    @Test
    fun allTwelveEmotionsHaveValidSampleLinesAndBounds() {
        assertEquals(12, AnyaEmotion.entries.size)
        for (emotion in AnyaEmotion.entries) {
            assertTrue(emotion.sampleLine.isNotBlank())
            assertTrue(emotion.neuralActingDirection.isNotBlank())
            assertTrue(emotion.defaultIntensity in 0.1f..1.0f)
        }
    }

    @Test
    fun parserExtractsJsonEmotionAndStripsMarkup() {
        val parsed = EmotionMetadataParser.parse(
            "{\"emotion\":\"EXCITED\",\"intensity\":0.92,\"pause_ms\":200,\"silent\":false} Yay! We did it!"
        )
        assertEquals(AnyaEmotion.EXCITED, parsed.emotion)
        assertEquals(0.92f, parsed.intensity ?: 0f, 0.001f)
        assertEquals(200L, parsed.extraPauseMs)
        assertFalse(parsed.silent)
        assertEquals("Yay! We did it!", parsed.spokenText)
        assertFalse(parsed.spokenText.contains("emotion"))
    }

    @Test
    fun parserSupportsBracketTagsAndMalformedJsonStripping() {
        val bracket = EmotionMetadataParser.parse("[emotion:shy] Um... thank you!")
        assertEquals(AnyaEmotion.SHY, bracket.emotion)
        assertEquals("Um... thank you!", bracket.spokenText)

        val broken = EmotionMetadataParser.parse("{bad json} Hello friend!")
        assertEquals("Hello friend!", broken.spokenText)
        assertTrue(broken.hadMetadata)
    }

    @Test
    fun smartSilenceSuppressesSilentFlagEmptyAndCooldownDuplicates() {
        val filter = SmartSilenceFilter(duplicateCooldownMs = 2_500L)
        val silent = EmotionMetadataParser.parse("{\"emotion\":\"SHY\",\"silent\":true} ...")
        assertTrue(filter.evaluate(silent, SpeechPriorityTier.COMPANION_CHAT, 1_000L) is SilenceDecision.Suppress)

        val empty = EmotionMetadataParser.parse("{\"emotion\":\"HAPPY\"} !!!")
        assertTrue(filter.evaluate(empty, SpeechPriorityTier.USER_DIRECT, 1_000L) is SilenceDecision.Suppress)

        val line = EmotionMetadataParser.parse("Hello there!")
        assertTrue(filter.evaluate(line, SpeechPriorityTier.COMPANION_CHAT, 1_000L) is SilenceDecision.Speak)
        filter.recordSpoken(line.spokenText, 1_000L)
        assertTrue(filter.evaluate(line, SpeechPriorityTier.COMPANION_CHAT, 2_000L) is SilenceDecision.Suppress)
        assertTrue(filter.evaluate(line, SpeechPriorityTier.USER_DIRECT, 2_000L) is SilenceDecision.Speak)
        assertTrue(filter.evaluate(line, SpeechPriorityTier.COMPANION_CHAT, 4_000L) is SilenceDecision.Speak)
    }

    @Test
    fun smoothTransitionInterpolatesMonotonicallyBetweenEmotions() {
        val base = VoiceProfile()
        val start = SmoothEmotionTransition.blend(base, AnyaEmotion.SLEEPY, AnyaEmotion.EXCITED, intensity = 1f, progress = 0f)
        val mid = SmoothEmotionTransition.blend(base, AnyaEmotion.SLEEPY, AnyaEmotion.EXCITED, intensity = 1f, progress = 0.5f)
        val end = SmoothEmotionTransition.blend(base, AnyaEmotion.SLEEPY, AnyaEmotion.EXCITED, intensity = 1f, progress = 1f)
        assertTrue(start.pitch < mid.pitch)
        assertTrue(mid.pitch < end.pitch)
        assertTrue(start.speechRate < mid.speechRate)
        assertTrue(mid.speechRate < end.speechRate)
    }

    @Test
    fun autonomousEmotionInferenceMapsNaturalPhrasesWithoutManualSelection() {
        assertEquals(AnyaEmotion.EXCITED, com.example.voice_engine.AutonomousEmotionInference.inferFromText("3 2 1 blast off rocket!").first)
        assertEquals(AnyaEmotion.HAPPY, com.example.voice_engine.AutonomousEmotionInference.inferFromText("thank you so much, good job!").first)
        assertEquals(AnyaEmotion.SLEEPY, com.example.voice_engine.AutonomousEmotionInference.inferFromText("good night time for bed").first)
        assertEquals(AnyaEmotion.SAD, com.example.voice_engine.AutonomousEmotionInference.inferFromText("I had a really bad day, sorry").first)
        assertEquals(AnyaEmotion.WORRIED, com.example.voice_engine.AutonomousEmotionInference.inferFromText("wait stop don't delete that!").first)
        assertEquals(AnyaEmotion.CURIOUS, com.example.voice_engine.AutonomousEmotionInference.inferFromText("open youtube and search mrbeast").first)
    }
}
