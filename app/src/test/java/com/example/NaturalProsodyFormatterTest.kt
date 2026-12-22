package com.example

import com.example.voice_engine.NaturalProsodyFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalProsodyFormatterTest {

    @Test
    fun stripsInternalMetadataTagsBeforeSpeaking() {
        val phrases = NaturalProsodyFormatter.format(
            rawText = "{\"emotion\":\"EXCITED\"} Hi there! <pause> What are we doing today?",
            naturalPausingEnabled = true,
            softenPunctuationEnabled = true,
            pauseScale = 1.0f,
        )
        val combined = phrases.joinToString(" ") { it.text }
        assertFalse(combined.contains("emotion"))
        assertFalse(combined.contains("pause"))
        assertTrue(combined.contains("Hi there!"))
    }

    @Test
    fun stripsWrittenLaughsAndSoftensPunctuationForAndroidTts() {
        val phrases = NaturalProsodyFormatter.format(
            rawText = "Hello!!! Hehe... haha what are we doing today?",
            naturalPausingEnabled = true,
            softenPunctuationEnabled = true,
            pauseScale = 1.0f,
        )
        val combined = phrases.joinToString(" ") { it.text }
        assertFalse(combined.contains("!!!"))
        assertFalse(combined.contains("..."))
        assertFalse(combined.lowercase().contains("heh-heh"))
        assertFalse(combined.lowercase().contains("hehe"))
        assertFalse(combined.lowercase().contains("haha"))
        assertEquals(0L, phrases.last().pauseAfterMs)
    }

    @Test
    fun mergesShortGreetingToAvoidRoboticOpeningGap() {
        val phrases = NaturalProsodyFormatter.format(
            rawText = "Hi there! What are we doing today?",
            naturalPausingEnabled = true,
            softenPunctuationEnabled = true,
            pauseScale = 1.0f,
        )
        assertEquals(1, phrases.size)
        assertEquals("Hi there! What are we doing today?", phrases.first().text)
        assertEquals(0L, phrases.first().pauseAfterMs)
    }

    @Test
    fun cleanForNeuralTtsStripsMetadataOnly() {
        val cleaned = NaturalProsodyFormatter.cleanForNeuralTts(
            "{\"emotion\":\"HAPPY\"} Oh! Hehe, I'm so excited!"
        )
        assertFalse(cleaned.contains("emotion"))
        assertTrue(cleaned.contains("Hehe"))
        assertTrue(cleaned.contains("I'm so excited!"))
    }

    @Test
    fun disablesPhraseSplittingWhenRequested() {
        val phrases = NaturalProsodyFormatter.format(
            rawText = "Good morning everyone! How are you doing today?",
            naturalPausingEnabled = false,
            softenPunctuationEnabled = false,
            pauseScale = 1.0f,
        )
        assertEquals(1, phrases.size)
        assertEquals(0L, phrases.first().pauseAfterMs)
    }
}
