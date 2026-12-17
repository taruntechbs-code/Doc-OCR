package com.landocr.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TamilOcrNormalizerTest {

    @Test
    fun `strips invisible zero-width joiners while preserving raw text provenance`() {
        val raw = "வருவாய்த்\u200C துறை\u200D — இறப்புச்\u200C சான்றிதழ்\uFEFF"
        val res = TamilOcrNormalizer.normalizeWithProvenance(raw)

        assertEquals(raw, res.rawText)
        assertFalse(res.normalizedText.contains("\u200C"))
        assertFalse(res.normalizedText.contains("\u200D"))
        assertFalse(res.normalizedText.contains("\uFEFF"))
        assertTrue(res.normalizedText.contains("வருவாய்த் துறை - இறப்புச் சான்றிதழ்"))
    }

    @Test
    fun `canonicalizes common Tamil and English Tesseract OCR confusions`() {
        val noisy = """
            புலப்படச் சுவடி (81/18 SKETCH) — இருவள்ளூர் மாவட்டம்
            ஆவண எண் (0௦ No.): 742/1983 | விஸ்தீரணம்: 1.40 Actes (140 சனெட்)
            இரயப் பத்இரம் — இழக்கு / East: ச.எண் 108/3&
            Plaintiff has instituted 0.5. No. 184/2025
        """.trimIndent()

        val norm = TamilOcrNormalizer.normalize(noisy)
        assertTrue(norm.contains("FMB SKETCH"))
        assertTrue(norm.contains("திருவள்ளூர்"))
        assertTrue(norm.contains("Doc No."))
        assertTrue(norm.contains("Acres"))
        assertTrue(norm.contains("சென்ட்"))
        assertTrue(norm.contains("பத்திரம்"))
        assertTrue(norm.contains("கிழக்கு"))
        assertTrue(norm.contains("108/3A"))
        assertTrue(norm.contains("O.S. No. 184/2025"))
    }
}
