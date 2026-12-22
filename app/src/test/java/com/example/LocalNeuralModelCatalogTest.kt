package com.example

import com.example.voice_engine.LocalNeuralModelCatalog
import com.example.voice_engine.SherpaModelArchitecture
import com.example.voice_engine.VoiceEngineMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNeuralModelCatalogTest {

    @Test
    fun allModelsHaveHttpsUrlsPositiveSizesAndUniqueIds() {
        val models = LocalNeuralModelCatalog.allModels
        assertTrue(models.isNotEmpty())
        assertEquals(models.size, models.map { it.id }.toSet().size)

        models.forEach { spec ->
            assertTrue("Expected HTTPS URL for ${spec.id}", spec.downloadUrl.startsWith("https://"))
            assertTrue("Expected .tar.bz2 archive for ${spec.id}", spec.downloadUrl.endsWith(".tar.bz2"))
            assertTrue("Expected positive size for ${spec.id}", spec.expectedArchiveBytes > 10_000_000L)
            assertTrue("Expected at least one speaker for ${spec.id}", spec.speakers.isNotEmpty())
            assertEquals(
                "Duplicate speaker sids in ${spec.id}",
                spec.speakers.size,
                spec.speakers.map { it.sid }.toSet().size,
            )
        }
    }

    @Test
    fun kokoroDefaultIncludesSweetHeartSpeakerAtSid3() {
        val kokoro = LocalNeuralModelCatalog.byId(LocalNeuralModelCatalog.KOKORO_MULTI_LANG_INT8.id)
        assertEquals(SherpaModelArchitecture.KOKORO, kokoro.architecture)
        val heart = kokoro.speakers.firstOrNull { it.id == "af_heart" }
        assertEquals(3, heart?.sid)
        assertTrue(kokoro.isRecommended)
    }

    @Test
    fun engineModeIncludesOnDeviceNeuralBetweenCloudAndAndroid() {
        val modes = VoiceEngineMode.entries
        assertEquals(3, modes.size)
        assertEquals(VoiceEngineMode.ON_DEVICE_NEURAL, modes[1])
    }
}
