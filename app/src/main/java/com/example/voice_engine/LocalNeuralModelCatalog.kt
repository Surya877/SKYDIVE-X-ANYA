package com.example.voice_engine

enum class SherpaModelArchitecture {
    KOKORO,
    VITS_PIPER,
}

data class SherpaSpeakerPreset(
    val sid: Int,
    val id: String,
    val displayName: String,
    val vibe: String,
)

/**
 * Verified open-weight neural TTS models hosted on official k2-fsa/sherpa-onnx releases.
 * Archive byte sizes were checked directly against GitHub Releases HEAD headers.
 */
data class LocalNeuralModelSpec(
    val id: String,
    val displayName: String,
    val architecture: SherpaModelArchitecture,
    val downloadUrl: String,
    val folderName: String,
    val expectedArchiveBytes: Long,
    val license: String,
    val summary: String,
    val speakers: List<SherpaSpeakerPreset>,
    val isRecommended: Boolean = false,
) {
    val sizeLabelMb: String
        get() = "${(expectedArchiveBytes / (1024L * 1024L))} MB"
}

object LocalNeuralModelCatalog {

    val KOKORO_MULTI_LANG_INT8 = LocalNeuralModelSpec(
        id = "kokoro-int8-multi-lang-v1_0",
        displayName = "Kokoro-82M INT8 (Studio Offline)",
        architecture = SherpaModelArchitecture.KOKORO,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
        folderName = "kokoro-int8-multi-lang-v1_0",
        expectedArchiveBytes = 132_353_410L,
        license = "Apache 2.0",
        summary = "Warmest, most expressive 100% offline neural voice for brand-new sentences (recommended for Vivo T4 5G).",
        isRecommended = true,
        speakers = listOf(
            SherpaSpeakerPreset(
                sid = 3,
                id = "af_heart",
                displayName = "Heart (Kokoro · Sweet Warm)",
                vibe = "Warmest, most natural & affectionate tone",
            ),
            SherpaSpeakerPreset(
                sid = 2,
                id = "af_bella",
                displayName = "Bella (Kokoro · Bright Cheerful)",
                vibe = "Lively, smiling, expressive English delivery",
            ),
            SherpaSpeakerPreset(
                sid = 1,
                id = "af_aoede",
                displayName = "Aoede (Kokoro · Soft Gentle)",
                vibe = "Calm, airy, storytelling sweetness",
            ),
            SherpaSpeakerPreset(
                sid = 10,
                id = "af_sky",
                displayName = "Sky (Kokoro · Light Youthful)",
                vibe = "Crisp, bright, playful youthful tone",
            ),
        ),
    )

    val PIPER_AMY_MEDIUM = LocalNeuralModelSpec(
        id = "vits-piper-en_US-amy-medium",
        displayName = "Piper Amy Medium (Fast Lite)",
        architecture = SherpaModelArchitecture.VITS_PIPER,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
        folderName = "vits-piper-en_US-amy-medium",
        expectedArchiveBytes = 67_223_746L,
        license = "MIT / CC0",
        summary = "Smaller, ultra-fast offline English female model with low RAM and battery usage.",
        speakers = listOf(
            SherpaSpeakerPreset(
                sid = 0,
                id = "amy",
                displayName = "Amy (Piper · Clear Friendly)",
                vibe = "Fast, lightweight offline female voice",
            ),
        ),
    )

    val PIPER_HFC_FEMALE = LocalNeuralModelSpec(
        id = "vits-piper-en_US-hfc_female-medium",
        displayName = "Piper HFC Female (Balanced)",
        architecture = SherpaModelArchitecture.VITS_PIPER,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-hfc_female-medium.tar.bz2",
        folderName = "vits-piper-en_US-hfc_female-medium",
        expectedArchiveBytes = 67_228_166L,
        license = "MIT",
        summary = "Crisp, neutral American English offline voice with rapid synthesis speed.",
        speakers = listOf(
            SherpaSpeakerPreset(
                sid = 0,
                id = "hfc_female",
                displayName = "HFC Female (Piper · Crisp)",
                vibe = "Clear articulation and quick offline pacing",
            ),
        ),
    )

    val allModels: List<LocalNeuralModelSpec> = listOf(
        KOKORO_MULTI_LANG_INT8,
        PIPER_AMY_MEDIUM,
        PIPER_HFC_FEMALE,
    )

    fun byId(id: String): LocalNeuralModelSpec =
        allModels.firstOrNull { it.id == id } ?: KOKORO_MULTI_LANG_INT8
}
