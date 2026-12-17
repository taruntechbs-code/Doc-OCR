package com.landocr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.landocr.intake.ImageDecoderHelper
import com.landocr.intake.PdfPageRasterizer
import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.DocumentPreprocessor
import com.landocr.preprocess.PreprocessConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Sequential multi-page document OCR pipeline with per-page bitmap recycling to prevent OOM
 * on multi-page deeds and encumbrance certificates.
 */
class MultiPageOcrPipeline(
    private val context: Context,
    private val engine: OcrEngine = TesseractOcrEngine(context)
) {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun runOnPdfUri(
        pdfUri: Uri,
        sourceLabel: String,
        hint: DocumentHint,
        preprocessConfig: PreprocessConfig = PreprocessConfig(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): DocumentOcrResult = withContext(Dispatchers.Default) {
        val pageCount = withContext(Dispatchers.IO) {
            PdfPageRasterizer.getPageCount(context, pdfUri)
        }.coerceAtLeast(1)

        val pageResults = mutableListOf<OcrResult>()
        for (idx in 0 until pageCount) {
            onProgress(idx + 1, pageCount)
            val rasterized = withContext(Dispatchers.IO) {
                PdfPageRasterizer.renderPage(context, pdfUri, pageIndex = idx)
            }
            try {
                val prepared = DocumentPreprocessor.prepareForOcr(rasterized.bitmap, hint, preprocessConfig)
                try {
                    val pageOcr = engine.recognize(
                        image = prepared.rawGrayscale,
                        hint = hint,
                        qualityReport = prepared.qualityReport,
                        pageIndex = idx
                    )
                    pageResults.add(pageOcr)
                } finally {
                    if (!prepared.enhancedBitmap.isRecycled) {
                        prepared.enhancedBitmap.recycle()
                    }
                }
            } finally {
                if (!rasterized.bitmap.isRecycled) {
                    rasterized.bitmap.recycle()
                }
            }
        }
        aggregate(sourceLabel, pageResults)
    }

    suspend fun runOnImageUri(
        imageUri: Uri,
        sourceLabel: String,
        hint: DocumentHint,
        preprocessConfig: PreprocessConfig = PreprocessConfig(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): DocumentOcrResult = withContext(Dispatchers.Default) {
        onProgress(1, 1)
        val decoded = withContext(Dispatchers.IO) {
            ImageDecoderHelper.decodeBitmapFromUri(context, imageUri)
        }
        try {
            runOnBitmap(decoded, sourceLabel, hint, preprocessConfig)
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    suspend fun runOnBitmap(
        bitmap: Bitmap,
        sourceLabel: String,
        hint: DocumentHint,
        preprocessConfig: PreprocessConfig = PreprocessConfig()
    ): DocumentOcrResult = runOnBitmaps(listOf(bitmap), sourceLabel, hint, preprocessConfig)

    suspend fun runOnBitmaps(
        bitmaps: List<Bitmap>,
        sourceLabel: String,
        hint: DocumentHint,
        preprocessConfig: PreprocessConfig = PreprocessConfig(),
        onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): DocumentOcrResult = withContext(Dispatchers.Default) {
        val total = bitmaps.size.coerceAtLeast(1)
        val pageResults = mutableListOf<OcrResult>()
        bitmaps.forEachIndexed { idx, bmp ->
            onProgress(idx + 1, total)
            val prepared = DocumentPreprocessor.prepareForOcr(bmp, hint, preprocessConfig)
            try {
                val ocr = engine.recognize(
                    image = prepared.rawGrayscale,
                    hint = hint,
                    qualityReport = prepared.qualityReport,
                    pageIndex = idx
                )
                pageResults.add(ocr)
            } finally {
                if (!prepared.enhancedBitmap.isRecycled) {
                    prepared.enhancedBitmap.recycle()
                }
            }
        }
        aggregate(sourceLabel, pageResults)
    }

    fun toJson(result: DocumentOcrResult): String = json.encodeToString(result)

    private fun aggregate(
        sourceLabel: String,
        pages: List<OcrResult>
    ): DocumentOcrResult {
        val combinedText = buildString {
            pages.forEachIndexed { i, page ->
                if (pages.size > 1) {
                    if (i > 0) append("\n\n")
                    append("--- Page ").append(i + 1).append(" ---\n")
                }
                append(page.rawText)
            }
        }
        val avgConf = if (pages.isNotEmpty()) {
            pages.map { it.avgConfidence.toDouble() }.average().toFloat()
        } else {
            0f
        }
        val totalLatency = pages.sumOf { it.latencyMs }
        val scriptAnalysis = ScriptDetector.analyze(combinedText)
        val reasons = pages.flatMap { it.fallbackReasons }.distinct()
        val needsFallback = pages.any { it.needsVlmFallback }

        return DocumentOcrResult(
            sourceLabel = sourceLabel,
            pageCount = pages.size,
            pages = pages,
            combinedText = combinedText,
            avgConfidence = avgConf,
            scriptDetected = scriptAnalysis.classification.name,
            scriptRatios = scriptAnalysis.ratios,
            totalLatencyMs = totalLatency,
            needsVlmFallback = needsFallback,
            fallbackReasons = reasons
        )
    }
}
