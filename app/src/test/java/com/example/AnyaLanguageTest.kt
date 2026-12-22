package com.example

import com.example.voice_engine.AnyaLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnyaLanguageTest {

    @Test
    fun languagesHaveDistinctBcp47TagsAndHonestOfflineFlags() {
        val all = AnyaLanguage.entries
        assertEquals(3, all.size)
        assertEquals(3, all.map { it.bcp47Tag }.toSet().size)

        assertTrue(AnyaLanguage.ENGLISH.sherpaOfflineAvailable)
        assertFalse(AnyaLanguage.JAPANESE.sherpaOfflineAvailable)
        assertFalse(AnyaLanguage.TELUGU.sherpaOfflineAvailable)
    }

    @Test
    fun fromTagFallsBackCleanlyToEnglish() {
        assertEquals(AnyaLanguage.JAPANESE, AnyaLanguage.fromTagOrDefault("ja-JP"))
        assertEquals(AnyaLanguage.TELUGU, AnyaLanguage.fromTagOrDefault("te-IN"))
        assertEquals(AnyaLanguage.ENGLISH, AnyaLanguage.fromTagOrDefault("unknown-tag"))
        assertEquals(AnyaLanguage.ENGLISH, AnyaLanguage.fromTagOrDefault(null))
    }

    @Test
    fun allLanguagesHaveNonEmptyNativeSampleLines() {
        AnyaLanguage.entries.forEach { lang ->
            assertTrue("Sample line missing for ${lang.name}", lang.sampleLine.isNotBlank())
            assertTrue("Audit note missing for ${lang.name}", lang.sherpaAuditNote.isNotBlank())
        }
    }
}
