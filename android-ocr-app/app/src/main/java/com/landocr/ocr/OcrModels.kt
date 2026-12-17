package com.landocr.ocr

import kotlinx.serialization.Serializable

@Serializable
enum class ScriptClassification {
    TAMIL,
    LATIN,
    MIXED_TAMIL_LATIN,
    UNKNOWN
}

@Serializable
data class ScriptRatios(
    val tamilRatio: Double,
    val latinRatio: Double,
    val digitRatio: Double,
    val noiseRatio: Double,
    val nonWhitespaceChars: Int
)

/**
 * Axis-aligned bounding box in pixel coordinates of the preprocessed image.
 */
@Serializable
data class OcrBoundingBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

/**
 * Normalized bounding box with coordinates in [0.0, 1.0].
 */
@Serializable
data class NormalizedBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

/**
 * Single detected text region returned by an [OcrEngine].
 */
@Serializable
data class OcrBlock(
    val text: String,
    val confidence: Float,
    val boundingBox: OcrBoundingBox? = null,
    val normalizedBox: NormalizedBoundingBox? = null,
    val script: String? = null
)

/**
 * Unified OCR result contract shared across engines and serialization exports.
 */
@Serializable
data class OcrResult(
    val rawText: String,
    val blocks: List<OcrBlock>,
    val avgConfidence: Float,
    val scriptDetected: String,
    val latencyMs: Long,
    val needsVlmFallback: Boolean,
    val fallbackReasons: List<String> = emptyList(),
    val scriptRatios: ScriptRatios? = null,
    val pageIndex: Int = 0
)

/**
 * Document-level aggregation across 1 or more rasterized pages.
 */
@Serializable
data class DocumentOcrResult(
    val sourceLabel: String,
    val pageCount: Int,
    val pages: List<OcrResult>,
    val combinedText: String,
    val avgConfidence: Float,
    val scriptDetected: String,
    val scriptRatios: ScriptRatios,
    val totalLatencyMs: Long,
    val needsVlmFallback: Boolean,
    val fallbackReasons: List<String>
)
