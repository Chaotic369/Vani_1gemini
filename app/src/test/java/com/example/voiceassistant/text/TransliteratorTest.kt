package com.example.voiceassistant.text

import org.junit.Assert.assertTrue
import org.junit.Test

class TransliteratorTest {

    @Test
    fun normalizesAndExpandsDevanagariTokens() {
        val norm = TextNormalizer.normalize("कॉल मम्मी!")
        assertTrue(norm.variants.any { it.contains("call") && it.contains("mummy") })
        assertTrue(norm.variants.any { it.contains("कॉल") })
    }
}
