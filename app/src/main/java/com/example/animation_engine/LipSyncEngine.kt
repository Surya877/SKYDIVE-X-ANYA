package com.example.animation_engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Coarse mouth/energy viseme states derived directly from live speech audio amplitude.
 */
enum class LipSyncViseme(val label: String, val openness: Float) {
    REST("Rest", 0.0f),
    SMALL("Small", 0.25f),
    MEDIUM("Medium", 0.52f),
    OPEN("Open", 0.78f),
    WIDE("Wide", 1.0f),
}

data class LipSyncFrame(
    val amplitude: Float = 0f,
    val viseme: LipSyncViseme = LipSyncViseme.REST,
    val isSpeaking: Boolean = false,
    val isRealPcmSource: Boolean = false,
)

/**
 * Pure-Kotlin RMS amplitude analyzer for 16-bit signed PCM little-endian audio streams.
 * Used directly by GeminiTtsVoiceProvider and SherpaOnnxVoiceProvider during AudioTrack writes.
 */
object PcmAmplitudeAnalyzer {

    /**
     * Computes normalized loudness in [0f, 1f] for a slice of 16-bit signed little-endian PCM bytes.
     */
    fun computeNormalizedRms(pcmBytes: ByteArray, offset: Int, length: Int): Float {
        if (length < 2 || offset < 0 || offset >= pcmBytes.size) return 0f
        val end = (offset + length).coerceAtMost(pcmBytes.size)
        var sumSq = 0.0
        var count = 0
        var i = offset
        while (i + 1 < end) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = (high shl 8) or low
            val norm = sample / 32768.0
            sumSq += norm * norm
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count).toFloat()
        // Speech RMS typically hovers around 0.04..0.28; scale gently so normal speech reads lively.
        return ((rms - 0.015f) / 0.22f).coerceIn(0f, 1f)
    }

    /**
     * Smoothly interpolates toward the target amplitude with fast attack and softer decay
     * so mouth/bounce animation tracks syllables organically instead of jittering.
     */
    fun smooth(previous: Float, target: Float): Float {
        val alpha = if (target > previous) 0.58f else 0.30f
        return (previous + (target - previous) * alpha).coerceIn(0f, 1f)
    }

    fun classifyViseme(amplitude: Float, isSpeaking: Boolean): LipSyncViseme {
        if (!isSpeaking || amplitude < 0.06f) return LipSyncViseme.REST
        return when {
            amplitude < 0.24f -> LipSyncViseme.SMALL
            amplitude < 0.48f -> LipSyncViseme.MEDIUM
            amplitude < 0.74f -> LipSyncViseme.OPEN
            else -> LipSyncViseme.WIDE
        }
    }
}

/**
 * Shared real-time lip-sync state bus decoupled from UI so both floating overlays
 * and in-app companion canvases stay synchronized to live voice playback.
 */
object RealTimeLipSyncBus {
    private val _frame = MutableStateFlow(LipSyncFrame())
    val frame: StateFlow<LipSyncFrame> = _frame.asStateFlow()

    @Volatile private var smoothedAmp: Float = 0f

    fun pushPcmChunk(pcmBytes: ByteArray, offset: Int, length: Int) {
        val raw = PcmAmplitudeAnalyzer.computeNormalizedRms(pcmBytes, offset, length)
        smoothedAmp = PcmAmplitudeAnalyzer.smooth(smoothedAmp, raw)
        _frame.value = LipSyncFrame(
            amplitude = smoothedAmp,
            viseme = PcmAmplitudeAnalyzer.classifyViseme(smoothedAmp, isSpeaking = true),
            isSpeaking = true,
            isRealPcmSource = true,
        )
    }

    fun pushFallbackPulse(energy: Float) {
        smoothedAmp = PcmAmplitudeAnalyzer.smooth(smoothedAmp, energy.coerceIn(0f, 1f))
        _frame.value = LipSyncFrame(
            amplitude = smoothedAmp,
            viseme = PcmAmplitudeAnalyzer.classifyViseme(smoothedAmp, isSpeaking = true),
            isSpeaking = true,
            isRealPcmSource = false,
        )
    }

    fun reset() {
        smoothedAmp = 0f
        _frame.value = LipSyncFrame()
    }
}
