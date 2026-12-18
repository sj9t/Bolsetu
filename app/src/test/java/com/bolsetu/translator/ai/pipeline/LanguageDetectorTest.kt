package com.bolsetu.translator.ai.pipeline

import com.bolsetu.translator.domain.model.DetectedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageDetectorTest {

    @Test
    fun detectsHinglishSentences() {
        val samples = listOf(
            "Mujhe tumse baat karni hai",
            "Aaj mood nahi hai",
            "Bhai kya kar raha hai?",
            "Mereko samajh nahi aaya",
            "Kal milte hain"
        )
        for (s in samples) {
            val res = LanguageDetector.detect(s)
            assertEquals("Expected HINGLISH for '$s'", DetectedLanguage.HINGLISH, res.language)
            assertTrue(res.romanHindiMarkerCount >= 1)
        }
    }

    @Test
    fun detectsDevanagariHindi() {
        val res = LanguageDetector.detect("मुझे तुमसे बात करनी है")
        assertEquals(DetectedLanguage.HINDI_DEVANAGARI, res.language)
        assertTrue(res.devanagariRatio > 0.8f)
    }

    @Test
    fun detectsMixedHindiAndEnglish() {
        val res1 = LanguageDetector.detect("Kal office mein important meeting hai and client is coming")
        assertEquals(DetectedLanguage.MIXED_HI_EN, res1.language)

        val res2 = LanguageDetector.detect("आज का weather बहुत अच्छा है")
        assertEquals(DetectedLanguage.MIXED_HI_EN, res2.language)
    }

    @Test
    fun detectsPlainEnglish() {
        val res = LanguageDetector.detect("Where is the meeting tomorrow morning?")
        assertEquals(DetectedLanguage.ENGLISH, res.language)
    }
}
