package com.example

import com.example.core.OwnerGuardStatus
import com.example.voice_engine.AnyaWakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnyaWakeWordAndGuardTest {

    @Test
    fun matchesNaturalCallsToAnya() {
        assertTrue(AnyaWakeWordMatcher.containsWakeWord("Anya"))
        assertTrue(AnyaWakeWordMatcher.containsWakeWord("hey anya come here"))
        assertTrue(AnyaWakeWordMatcher.containsWakeWord("Hi Anya!"))
        assertTrue(AnyaWakeWordMatcher.containsWakeWord("wake up anya"))
        assertTrue(AnyaWakeWordMatcher.containsWakeWord("aniya"))
    }

    @Test
    fun ignoresUnrelatedWordsContainingSubstrings() {
        assertFalse(AnyaWakeWordMatcher.containsWakeWord(""))
        assertFalse(AnyaWakeWordMatcher.containsWakeWord("how many apples"))
        assertFalse(AnyaWakeWordMatcher.containsWakeWord("company meeting"))
        assertFalse(AnyaWakeWordMatcher.containsWakeWord("banana smoothie"))
        assertFalse(AnyaWakeWordMatcher.containsWakeWord("open chrome"))
    }

    @Test
    fun ownerGuardStatusBadgesAreClear() {
        assertEquals("OWNER OK", OwnerGuardStatus.VERIFIED_OWNER.badge)
        assertEquals("STRANGER!", OwnerGuardStatus.INTRUDER_ALERT.badge)
    }

    @Test
    fun ownerGuardPersonalizesGreetingsAndStrangerAlerts() {
        assertTrue(com.example.core.OwnerFingerprintGuard.verifiedBubble("Surya").contains("Surya"))
        assertTrue(com.example.core.OwnerFingerprintGuard.verifiedSpoken("Surya").contains("Surya"))
        assertEquals(
            "Hey!! Who are you?! Where is Surya?!",
            com.example.core.OwnerFingerprintGuard.strangerBubble("Surya"),
        )
        assertTrue(com.example.core.OwnerFingerprintGuard.strangerSpoken("Surya").contains("Where is Surya?"))
        assertEquals(
            "Hey!! Who are you?! Where is the main user?!",
            com.example.core.OwnerFingerprintGuard.strangerBubble("   "),
        )
    }

    @Test
    fun extractsTrailingCommandAndStripsWakeWordPrefix() {
        assertEquals(
            "open YouTube and search MrBeast",
            AnyaWakeWordMatcher.extractCommandAfterWakeWord("Hey Anya open YouTube and search MrBeast"),
        )
        assertEquals("", AnyaWakeWordMatcher.extractCommandAfterWakeWord("Anya"))
        assertEquals("", AnyaWakeWordMatcher.extractCommandAfterWakeWord("Hey Anya!"))
        assertEquals(
            "3 2 1 blast off",
            AnyaWakeWordMatcher.stripLeadingWakeWord("Ok Anya, 3 2 1 blast off!"),
        )
    }
}
