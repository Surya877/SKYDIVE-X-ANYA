package com.example

import com.example.animation_engine.LipSyncViseme
import com.example.animation_engine.PcmAmplitudeAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LipSyncEngineTest {

    @Test
    fun silenceReturnsZeroAmplitudeAndRestViseme() {
        val zeros = ByteArray(1024)
        val rms = PcmAmplitudeAnalyzer.computeNormalizedRms(zeros, 0, zeros.size)
        assertEquals(0f, rms, 0.001f)
        assertEquals(LipSyncViseme.REST, PcmAmplitudeAnalyzer.classifyViseme(rms, isSpeaking = true))
        assertEquals(LipSyncViseme.REST, PcmAmplitudeAnalyzer.classifyViseme(0.9f, isSpeaking = false))
    }

    @Test
    fun loudPcm16LeChunkMapsToOpenOrWideViseme() {
        val chunk = ByteArray(200)
        // Encode alternating ±14000 signed 16-bit LE samples (~0.42 full-scale -> loud speech).
        var i = 0
        while (i + 1 < chunk.size) {
            val sample = if ((i / 2) % 2 == 0) 14000 else -14000
            chunk[i] = (sample and 0xFF).toByte()
            chunk[i + 1] = ((sample shr 8) and 0xFF).toByte()
            i += 2
        }
        val rms = PcmAmplitudeAnalyzer.computeNormalizedRms(chunk, 0, chunk.size)
        assertTrue("Expected high RMS for loud speech, got $rms", rms > 0.75f)
        assertEquals(LipSyncViseme.WIDE, PcmAmplitudeAnalyzer.classifyViseme(rms, isSpeaking = true))
    }

    @Test
    fun smoothingAttacksFasterThanItDecays() {
        val attacked = PcmAmplitudeAnalyzer.smooth(previous = 0.0f, target = 1.0f)
        val decayed = PcmAmplitudeAnalyzer.smooth(previous = 1.0f, target = 0.0f)
        assertTrue("Expected attack > 0.5, got $attacked", attacked > 0.5f)
        assertTrue("Expected soft decay > 0.5, got $decayed", decayed > 0.5f)
    }
}
