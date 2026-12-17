package com.landocr.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.landocr.extract.DeterministicFieldExtractor
import com.landocr.fmb.FmbSketchAnalyzer
import com.landocr.fmb.FmbSpatialReport
import com.landocr.intake.ImageDecoderHelper
import com.landocr.intake.PdfPageRasterizer
import com.landocr.model.DocumentType
import com.landocr.ocr.MultiPageOcrPipeline
import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.DocumentPreprocessor
import com.landocr.preprocess.PreprocessConfig
import com.landocr.reconcile.BundleDocumentEntry
import com.landocr.reconcile.BundleReconciliationReport
import com.landocr.reconcile.CaseBundle
import com.landocr.reconcile.CaseBundleStore
import com.landocr.reconcile.CrossDocReconciler
import com.landocr.vlm.OfflineEscalationQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class BatchProgressState(
    val isRunning: Boolean = false,
    val currentIndex: Int = 0,
    val totalFiles: Int = 0,
    val currentFileName: String = "",
    val completedFiles: List<String> = emptyList(),
    val failedFiles: Map<String, String> = emptyMap()
)

data class BatchRunResult(
    val bundle: CaseBundle,
    val report: BundleReconciliationReport,
    val summary: BilingualFamilySummary,
    val progress: BatchProgressState
)

/**
 * Coordinates sequential multi-URI batch intake with per-file error isolation,
 * automatic hint inference, FMB spatial analysis, VLM queue routing, and final reconciliation.
 */
object BatchBundleCoordinator {

    fun suggestDocumentHint(fileName: String, mimeType: String? = null): DocumentHint {
        val low = fileName.lowercase()
        return when {
            "fmb" in low || "sketch" in low || "pulapadam" in low -> DocumentHint.FMB_SKETCH
            "adangal" in low || "koorchit" in low || "memo" in low || "handwritten" in low ->
                DocumentHint.HANDWRITTEN_NOTE
            mimeType?.contains("pdf", ignoreCase = true) == true -> DocumentHint.PRINTED_FORM_OR_DEED
            else -> DocumentHint.PRINTED_FORM_OR_DEED
        }
    }

    suspend fun processBatchUris(
        context: Context,
        uris: List<Uri>,
        bundleId: String,
        pipeline: MultiPageOcrPipeline,
        bundleStore: CaseBundleStore,
        escalationQueue: OfflineEscalationQueue,
        preprocessConfig: PreprocessConfig = PreprocessConfig(),
        onProgress: (BatchProgressState) -> Unit
    ): BatchRunResult = withContext(Dispatchers.Default) {
        val completed = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()
        var currentBundle = bundleStore.loadBundle(bundleId) ?: CaseBundle(bundleId = bundleId)

        uris.forEachIndexed { idx, uri ->
            coroutineContext.ensureActive()
            val displayName = resolveDisplayName(context, uri) ?: "document_${idx + 1}"
            val mime = context.contentResolver.getType(uri)
            val isPdf = (mime?.contains("pdf", ignoreCase = true) == true) ||
                displayName.lowercase().endsWith(".pdf")
            val hint = suggestDocumentHint(displayName, mime)

            onProgress(
                BatchProgressState(
                    isRunning = true,
                    currentIndex = idx + 1,
                    totalFiles = uris.size,
                    currentFileName = displayName,
                    completedFiles = completed.toList(),
                    failedFiles = failed.toMap()
                )
            )

            runCatching {
                val docOcr = if (isPdf) {
                    pipeline.runOnPdfUri(uri, displayName, hint, preprocessConfig)
                } else {
                    pipeline.runOnImageUri(uri, displayName, hint, preprocessConfig)
                }

                val extractedBundle = DeterministicFieldExtractor.extractBundle(docOcr, displayName)

                // Compute optional FMB spatial report cleanly if any extracted segment is FMB_SKETCH
                var fmbSpatial: FmbSpatialReport? = null
                val fmbEx = extractedBundle.extractions.firstOrNull { it.documentType == DocumentType.FMB_SKETCH }
                if (fmbEx != null && !isPdf) {
                    val bmp = withContext(Dispatchers.IO) { ImageDecoderHelper.decodeBitmapFromUri(context, uri) }
                    try {
                        val prep = DocumentPreprocessor.prepareForOcr(bmp, DocumentHint.FMB_SKETCH, preprocessConfig)
                        try {
                            fmbSpatial = FmbSketchAnalyzer.analyze(
                                image = prep.rawGrayscale,
                                sourceFile = displayName,
                                ocrResult = docOcr.pages.firstOrNull(),
                                extraction = fmbEx
                            )
                        } finally {
                            if (!prep.enhancedBitmap.isRecycled) prep.enhancedBitmap.recycle()
                        }
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }

                extractedBundle.extractions.forEach { ex ->
                    currentBundle = bundleStore.addDocumentEntry(
                        bundleId = bundleId,
                        entry = BundleDocumentEntry(
                            sourceFile = displayName,
                            extraction = ex,
                            fmbReport = if (ex.documentType == DocumentType.FMB_SKETCH) fmbSpatial else null,
                            needsVlmFallback = docOcr.needsVlmFallback
                        )
                    )
                }

                if (docOcr.needsVlmFallback) {
                    val cropBmp = withContext(Dispatchers.IO) {
                        if (isPdf) PdfPageRasterizer.renderPage(context, uri, 0).bitmap
                        else ImageDecoderHelper.decodeBitmapFromUri(context, uri)
                    }
                    try {
                        escalationQueue.enqueueWithBitmap(
                            sourceFile = displayName,
                            pageIndex = 0,
                            rawOcrText = docOcr.combinedText,
                            draftExtraction = extractedBundle.extractions.firstOrNull(),
                            fallbackReasons = docOcr.fallbackReasons,
                            docTypeHint = hint.name,
                            bitmap = cropBmp
                        )
                    } finally {
                        if (!cropBmp.isRecycled) cropBmp.recycle()
                    }
                }
            }.onSuccess {
                completed.add(displayName)
            }.onFailure { err ->
                failed[displayName] = err.message ?: "Processing error"
            }
        }

        val finalReport = CrossDocReconciler.reconcile(currentBundle).also {
            bundleStore.saveReport(it)
        }
        val summary = BilingualSummaryFormatter.format(finalReport)
        val finalProgress = BatchProgressState(
            isRunning = false,
            currentIndex = uris.size,
            totalFiles = uris.size,
            currentFileName = "",
            completedFiles = completed.toList(),
            failedFiles = failed.toMap()
        )
        onProgress(finalProgress)
        BatchRunResult(
            bundle = currentBundle,
            report = finalReport,
            summary = summary,
            progress = finalProgress
        )
    }

    fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
