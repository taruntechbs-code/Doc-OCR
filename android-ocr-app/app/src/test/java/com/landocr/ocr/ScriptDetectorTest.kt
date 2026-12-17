package com.landocr.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptDetectorTest {

    @Test
    fun `detects Tamil-only text accurately`() {
        val sample = "தமிழ்நாடு அரசு வருவாய்த் துறை பட்டா எண் 412 குத்தம்பாக்கம் கிராமம்"
        val res = ScriptDetector.analyze(sample)
        assertEquals(ScriptClassification.TAMIL, res.classification)
        assertTrue(res.ratios.tamilRatio > 0.80)
        assertEquals(0.0, res.ratios.latinRatio, 0.001)
    }

    @Test
    fun `detects English-only text accurately`() {
        val sample = "THIS DEED OF ABSOLUTE SALE executed on 11-03-1983 at SRO Kundrathur for Rs. 48,000/-"
        val res = ScriptDetector.analyze(sample)
        assertEquals(ScriptClassification.LATIN, res.classification)
        assertTrue(res.ratios.latinRatio > 0.70)
        assertEquals(0.0, res.ratios.tamilRatio, 0.001)
    }

    @Test
    fun `detects bilingual Tamil-English Patta Chitta snippet as MIXED_TAMIL_LATIN`() {
        val sample = "பட்டா / PATTA EXTRACT | Survey No. 205/1A2 | எஸ். அனிதா / S. Anitha | 0.85 ஹெக்டேர்"
        val res = ScriptDetector.analyze(sample)
        assertEquals(ScriptClassification.MIXED_TAMIL_LATIN, res.classification)
        assertTrue(res.ratios.tamilRatio > 0.15)
        assertTrue(res.ratios.latinRatio > 0.15)
    }

    @Test
    fun `handles empty and symbol-noise strings gracefully`() {
        val emptyRes = ScriptDetector.analyze("   \n\t  ")
        assertEquals(ScriptClassification.UNKNOWN, emptyRes.classification)
        assertEquals(0, emptyRes.ratios.nonWhitespaceChars)

        val noiseRes = ScriptDetector.analyze("§¶†‡°±×÷≈≠≤≥∞√∑∏")
        assertEquals(ScriptClassification.UNKNOWN, noiseRes.classification)
        assertTrue(noiseRes.ratios.noiseRatio > 0.90)
    }
}
