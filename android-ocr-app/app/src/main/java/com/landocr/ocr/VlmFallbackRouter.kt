package com.landocr.ocr

import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.ImageQualityReport

data class VlmRoutingDecision(
    val needsVlmFallback: Boolean,
    val fallbackReasons: List<String>
)

data class VlmRouterThresholds(
    val minAvgConfidence: Float = 0.78f,
    val minPrintedNonWsChars: Int = 40,
    val maxNoiseRatio: Double = 0.12,
    val minLaplacianVariance: Double = 110.0,
    val lowContrastSpreadThreshold: Int = 25,
    val lowContrastConfidenceCeiling: Float = 0.82f
)

/**
 * Pure-JVM escalation gate deciding whether on-device OCR output is sufficient
 * or must escalate to a multimodal VLM (Phase 3) due to script/layout complexity,
 * low OCR confidence, symbol noise, or capture quality issues.
 */
object VlmFallbackRouter {

    fun evaluate(
        hint: DocumentHint,
        avgConfidence: Float,
        scriptAnalysis: ScriptAnalysis,
        qualityReport: ImageQualityReport? = null,
        thresholds: VlmRouterThresholds = VlmRouterThresholds()
    ): VlmRoutingDecision {
        val reasons = buildList {
            if (hint == DocumentHint.HANDWRITTEN_NOTE) {
                add("HINT_HANDWRITTEN_NOTE")
            }
            if (hint == DocumentHint.FMB_SKETCH) {
                add("HINT_FMB_SKETCH")
            }
            if (avgConfidence < thresholds.minAvgConfidence) {
                add("LOW_AVG_CONFIDENCE (${"%.2f".format(avgConfidence)} < ${thresholds.minAvgConfidence})")
            }
            if (scriptAnalysis.ratios.nonWhitespaceChars < thresholds.minPrintedNonWsChars) {
                add("SPARSE_OCR_TEXT (${scriptAnalysis.ratios.nonWhitespaceChars} chars < ${thresholds.minPrintedNonWsChars})")
            }
            if (scriptAnalysis.ratios.noiseRatio > thresholds.maxNoiseRatio) {
                add("HIGH_SYMBOL_NOISE (${"%.1f".format(scriptAnalysis.ratios.noiseRatio * 100)}%)")
            }
            if (qualityReport != null) {
                if (qualityReport.isBlurry || qualityReport.laplacianVariance < thresholds.minLaplacianVariance) {
                    add("BLURRY_INPUT (lapVar=${"%.1f".format(qualityReport.laplacianVariance)})")
                }
                if (hint != DocumentHint.FMB_SKETCH &&
                    qualityReport.contrastSpread < thresholds.lowContrastSpreadThreshold &&
                    avgConfidence < thresholds.lowContrastConfidenceCeiling
                ) {
                    add("LOW_CONTRAST_LOW_CONF (spread=${qualityReport.contrastSpread}, conf=${"%.2f".format(avgConfidence)})")
                }
            }
        }
        return VlmRoutingDecision(
            needsVlmFallback = reasons.isNotEmpty(),
            fallbackReasons = reasons
        )
    }
}
