package com.landocr.ocr

import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.ImageQualityReport
import com.landocr.preprocess.RawGrayscaleImage

/**
 * Abstraction for on-device OCR inference.
 */
interface OcrEngine {
    val engineName: String
    val supportedScripts: Set<String>

    suspend fun recognize(
        image: RawGrayscaleImage,
        hint: DocumentHint = DocumentHint.PRINTED_FORM_OR_DEED
    ): OcrResult

    suspend fun recognize(
        image: RawGrayscaleImage,
        hint: DocumentHint,
        qualityReport: ImageQualityReport?,
        pageIndex: Int = 0
    ): OcrResult = recognize(image, hint).copy(pageIndex = pageIndex)
}

/**
 * Lightweight placeholder OCR engine retained for JVM tests and fallback diagnostics.
 */
class StubOcrEngine : OcrEngine {
    override val engineName: String = "StubOcrEngine (Placeholder)"
    override val supportedScripts: Set<String> = setOf("ta", "en")

    override suspend fun recognize(
        image: RawGrayscaleImage,
        hint: DocumentHint
    ): OcrResult {
        val script = ScriptDetector.analyze("")
        val routing = VlmFallbackRouter.evaluate(hint, 0f, script, null)
        return OcrResult(
            rawText = "",
            blocks = emptyList(),
            avgConfidence = 0f,
            scriptDetected = script.classification.name,
            latencyMs = 0L,
            needsVlmFallback = routing.needsVlmFallback,
            fallbackReasons = routing.fallbackReasons,
            scriptRatios = script.ratios
        )
    }
}
