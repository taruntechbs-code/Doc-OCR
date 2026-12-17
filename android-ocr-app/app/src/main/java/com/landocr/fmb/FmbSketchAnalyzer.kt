package com.landocr.fmb

import com.landocr.model.BoundariesNsew
import com.landocr.model.ExtentInfo
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.ocr.OcrResult
import com.landocr.preprocess.ImagePreprocessorCore
import com.landocr.preprocess.RawGrayscaleImage
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

@Serializable
data class FmbMetricDimension(
    val side: String,
    val meters: Double? = null,
    val links: Int? = null
)

@Serializable
data class FmbSpatialReport(
    val sourceFile: String,
    val widthPx: Int,
    val heightPx: Int,
    val aspectRatio: Double,
    val solidBoundaryLines: Int,
    val dashedPartitionLines: Int,
    val wornZoneCount: Int,
    val laplacianVariance: Double,
    val dashedPartitionDetected: Boolean,
    val wornOrBlankDetected: Boolean,
    val dimensions: List<FmbMetricDimension> = emptyList(),
    val linkAreaCrossCheckAcres: Double? = null,
    val boundariesNsew: BoundariesNsew? = null,
    val conflictKeywords: List<String> = emptyList(),
    val needsVlmGeometryReview: Boolean = true
)

/**
 * Pure-JVM FMB sketch visual geometry & survey-dimension analyzer.
 * Uses directional ink projections, thin-line transition counters (for dashed partitions),
 * 4x4 grid contrast spread (for worn regions), and TN survey-link area cross-checks
 * (`100,000 sq. links = 1.00 Acre`).
 */
object FmbSketchAnalyzer {

    private val METRIC_SIDE_RE = Regex(
        "(North|South|East|West|வடக்கு|தெற்கு|கிழக்கு|மேற்கு)[^\\n]{0,20}?(\\d+(?:\\.\\d+)?)\\s*m\\s*(?:\\((\\d+)\\s*Links\\))?",
        RegexOption.IGNORE_CASE
    )
    private val LINKS_PAIR_RE = Regex("(\\d{2,4})\\s*[xX×]\\s*(\\d{2,4})\\s*links", RegexOption.IGNORE_CASE)
    private val CONFLICT_KW_RE = Regex(
        "disputed|fence|unapproved|unauthorized|oral|பிரிவினை|பிரிவு|அங்கீகாரமற்ற|poramboke|canal|வாய்க்கால்",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        image: RawGrayscaleImage,
        sourceFile: String,
        ocrResult: OcrResult? = null,
        extraction: GeminiDocumentExtraction? = null
    ): FmbSpatialReport {
        val w = image.width
        val h = image.height
        val quality = ImagePreprocessorCore.analyzeQuality(image)

        // Central plot ROI [18%..82%] x [20%..80%]
        val x0 = (w * 0.15).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.85).toInt().coerceIn(x0 + 1, w)
        val y0 = (h * 0.20).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.80).toInt().coerceIn(y0 + 1, h)
        val roiW = x1 - x0
        val roiH = y1 - y0

        val paperMedian = quality.luminanceP50.coerceAtLeast(120)
        val inkThreshold = paperMedian - 30

        var solidLines = 0
        var dashedLines = 0
        var totalInkPixels = 0

        // Horizontal scan: distinguish continuous solid boundaries vs thin dashed partition lines
        val rowInk = BooleanArray(roiW)
        val prevRowInk = BooleanArray(roiW)
        for (y in y0 until y1) {
            var count = 0
            var transitions = 0
            var thinCount = 0
            var prev = false
            for (i in 0 until roiW) {
                val isInk = image.getPixel(x0 + i, y) < inkThreshold
                rowInk[i] = isInk
                if (isInk) {
                    count++
                    totalInkPixels++
                    if (!prevRowInk[i]) thinCount++
                }
                if (i > 0 && isInk != prev) transitions++
                prev = isInk
            }
            System.arraycopy(rowInk, 0, prevRowInk, 0, roiW)
            val cov = count.toDouble() / roiW.toDouble()
            if (cov >= 0.42) {
                solidLines++
            } else if (cov in 0.10..0.72 && transitions >= 10 && thinCount >= (count * 0.45)) {
                dashedLines++
            }
        }

        // Vertical scan: detect vertical boundary edges & vertical dashed dividers
        for (x in x0 until x1) {
            var count = 0
            var transitions = 0
            var prev = false
            for (y in y0 until y1) {
                val isInk = image.getPixel(x, y) < inkThreshold
                if (isInk) count++
                if (y > y0 && isInk != prev) transitions++
                prev = isInk
            }
            val cov = count.toDouble() / roiH.toDouble()
            if (cov >= 0.42) {
                solidLines++
            } else if (cov in 0.10..0.72 && transitions >= 10) {
                dashedLines++
            }
        }

        // 4x4 grid worn-zone check
        var wornZones = 0
        for (gy in 0 until 4) {
            val cy0 = gy * h / 4
            val cy1 = max(cy0 + 1, (gy + 1) * h / 4)
            for (gx in 0 until 4) {
                val cx0 = gx * w / 4
                val cx1 = max(cx0 + 1, (gx + 1) * w / 4)
                val hist = IntArray(256)
                var cnt = 0
                for (yy in cy0 until cy1) {
                    for (xx in cx0 until cx1) {
                        hist[image.getPixel(xx, yy)]++
                        cnt++
                    }
                }
                val spread = pct(hist, cnt, 0.95) - pct(hist, cnt, 0.05)
                if (spread < 25) wornZones++
            }
        }

        val combinedText = buildString {
            ocrResult?.rawText?.let { appendLine(it) }
            extraction?.extractedFields?.handwrittenMarginNotes?.forEach { appendLine(it) }
            extraction?.extractedFields?.boundariesNsew?.let { b ->
                listOfNotNull(b.north, b.south, b.east, b.west).forEach { appendLine(it) }
            }
        }

        val dimensions = METRIC_SIDE_RE.findAll(combinedText).map { m ->
            FmbMetricDimension(
                side = normalizeSide(m.groupValues[1]),
                meters = m.groupValues[2].toDoubleOrNull(),
                links = m.groupValues[3].toIntOrNull()
            )
        }.toList()

        val linkAreaAcres = LINKS_PAIR_RE.find(combinedText)?.let { m ->
            val l1 = m.groupValues[1].toDoubleOrNull()
            val l2 = m.groupValues[2].toDoubleOrNull()
            if (l1 != null && l2 != null) {
                ((l1 * l2 / 100_000.0) * 1000.0).roundToLong() / 1000.0
            } else {
                null
            }
        }

        val conflictKws = CONFLICT_KW_RE.findAll(combinedText)
            .map { it.value.lowercase() }
            .distinct()
            .toList()

        val roiInkDensity = totalInkPixels.toDouble() / (roiW * roiH).toDouble()
        val isBlankOrWorn = roiInkDensity < 0.005 || quality.luminanceP5 < 195 || quality.isBlurry
        val dashedDetected = dashedLines >= 3 || conflictKws.any {
            it in setOf("பிரிவினை", "பிரிவு", "unapproved", "unauthorized", "oral", "fence", "disputed")
        }

        return FmbSpatialReport(
            sourceFile = sourceFile,
            widthPx = w,
            heightPx = h,
            aspectRatio = ((w.toDouble() / h.toDouble()) * 1000.0).roundToLong() / 1000.0,
            solidBoundaryLines = solidLines,
            dashedPartitionLines = dashedLines,
            wornZoneCount = wornZones,
            laplacianVariance = (quality.laplacianVariance * 10.0).roundToLong() / 10.0,
            dashedPartitionDetected = dashedDetected,
            wornOrBlankDetected = isBlankOrWorn,
            dimensions = dimensions,
            linkAreaCrossCheckAcres = linkAreaAcres,
            boundariesNsew = extraction?.extractedFields?.boundariesNsew,
            conflictKeywords = conflictKws,
            needsVlmGeometryReview = true
        )
    }

    private fun normalizeSide(raw: String): String = when {
        raw.contains("north", true) || raw.contains("வடக்கு") -> "NORTH"
        raw.contains("south", true) || raw.contains("தெற்கு") -> "SOUTH"
        raw.contains("east", true) || raw.contains("கிழக்கு") -> "EAST"
        else -> "WEST"
    }

    private fun pct(hist: IntArray, total: Int, fraction: Double): Int {
        val target = (total * fraction).toInt().coerceIn(1, max(1, total))
        var acc = 0
        for (i in 0 until 256) {
            acc += hist[i]
            if (acc >= target) return i
        }
        return 255
    }
}
