package com.landocr.ocr

import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.ImageQualityReport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VlmFallbackRouterTest {

    private fun sharpQualityReport() = ImageQualityReport(
        laplacianVariance = 480.0,
        luminanceP5 = 120,
        luminanceP50 = 230,
        luminanceP95 = 242,
        contrastSpread = 122,
        meanLuminance = 215.0,
        estimatedSkewDegrees = 0.0,
        isBlurry = false,
        isDark = false,
        isOverexposed = false,
        isLowContrast = false,
        needsDeskew = false,
        warnings = emptyList()
    )

    @Test
    fun `clean printed bilingual result stays on-device`() {
        val text = "தமிழ்நாடு அரசு / GOVERNMENT OF TAMIL NADU | Patta No. 2407 | Survey No. 205/1A2 | S. Anitha"
        val script = ScriptDetector.analyze(text)
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.PRINTED_FORM_OR_DEED,
            avgConfidence = 0.89f,
            scriptAnalysis = script,
            qualityReport = sharpQualityReport()
        )
        assertFalse(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.isEmpty())
    }

    @Test
    fun `faded low-confidence printed deed escalates to VLM`() {
        val text = "DEED OF ABSOLUTE SALE 742/1983 Old S.No. 64/2 Kuthambakkam Village"
        val script = ScriptDetector.analyze(text)
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.PRINTED_FORM_OR_DEED,
            avgConfidence = 0.65f,
            scriptAnalysis = script,
            qualityReport = sharpQualityReport()
        )
        assertTrue(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.any { it.startsWith("LOW_AVG_CONFIDENCE") })
    }

    @Test
    fun `handwritten note always escalates to VLM`() {
        val text = "கிராமக் கணக்கு எண் 2 அடங்கல் பதிவேடு 108/3A வேலாயுதம்"
        val script = ScriptDetector.analyze(text)
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.HANDWRITTEN_NOTE,
            avgConfidence = 0.86f,
            scriptAnalysis = script,
            qualityReport = sharpQualityReport()
        )
        assertTrue(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.contains("HINT_HANDWRITTEN_NOTE"))
    }

    @Test
    fun `FMB sketch always escalates to VLM`() {
        val text = "FMB SKETCH Survey No. 108/3A North 109/1 Canal 118.4 m"
        val script = ScriptDetector.analyze(text)
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.FMB_SKETCH,
            avgConfidence = 0.83f,
            scriptAnalysis = script,
            qualityReport = sharpQualityReport()
        )
        assertTrue(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.contains("HINT_FMB_SKETCH"))
    }

    @Test
    fun `empty or garbled page escalates to VLM`() {
        val garbled = "§¶†‡°±×÷≈≠≤≥∞√∑"
        val script = ScriptDetector.analyze(garbled)
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.PRINTED_FORM_OR_DEED,
            avgConfidence = 0.85f,
            scriptAnalysis = script,
            qualityReport = sharpQualityReport()
        )
        assertTrue(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.any { it.startsWith("SPARSE_OCR_TEXT") })
        assertTrue(decision.fallbackReasons.any { it.startsWith("HIGH_SYMBOL_NOISE") })
    }

    @Test
    fun `blurry input flag escalates even when text confidence looks nominal`() {
        val text = "DEED OF SALE executed on 14-07-1994 at SRO Tambaram Survey 142/3B"
        val script = ScriptDetector.analyze(text)
        val blurryQuality = sharpQualityReport().copy(
            laplacianVariance = 48.0,
            isBlurry = true
        )
        val decision = VlmFallbackRouter.evaluate(
            hint = DocumentHint.PRINTED_FORM_OR_DEED,
            avgConfidence = 0.82f,
            scriptAnalysis = script,
            qualityReport = blurryQuality
        )
        assertTrue(decision.needsVlmFallback)
        assertTrue(decision.fallbackReasons.any { it.startsWith("BLURRY_INPUT") })
    }
}
