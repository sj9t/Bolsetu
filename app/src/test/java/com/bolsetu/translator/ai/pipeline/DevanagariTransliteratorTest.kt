package com.bolsetu.translator.ai.pipeline

import org.junit.Assert.assertTrue
import org.junit.Test

class DevanagariTransliteratorTest {

    @Test
    fun transliteratesCommonHindiPhrase() {
        val roman = DevanagariTransliterator.toRoman("मुझे तुमसे बात करनी है।")
        assertTrue(roman.contains("mujhe"))
        assertTrue(roman.contains("tumse"))
        assertTrue(roman.contains("baat"))
        assertTrue(roman.contains("hai"))
    }
}
