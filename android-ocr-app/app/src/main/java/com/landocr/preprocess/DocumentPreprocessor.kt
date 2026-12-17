package com.landocr.preprocess

import android.graphics.Bitmap

data class AndroidPreprocessResult(
    val enhancedBitmap: Bitmap,
    val rawGrayscale: RawGrayscaleImage,
    val qualityReport: ImageQualityReport,
    val appliedMode: PreprocessMode,
    val wasResized: Boolean,
    val originalWidth: Int,
    val originalHeight: Int,
    val latencyMs: Long
)

/**
 * Thin Android [Bitmap] wrapper around the pure-JVM [ImagePreprocessorCore].
 */
object DocumentPreprocessor {

    fun enhance(
        bitmap: Bitmap,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): AndroidPreprocessResult {
        return runPipeline(bitmap, docHint, config, ocrGrayscaleOnly = false)
    }

    /**
     * Prepares a background-normalized 8-bit grayscale result tuned for Tesseract 5 LSTM OCR.
     */
    fun prepareForOcr(
        bitmap: Bitmap,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): AndroidPreprocessResult {
        return runPipeline(bitmap, docHint, config, ocrGrayscaleOnly = true)
    }

    private fun runPipeline(
        bitmap: Bitmap,
        docHint: DocumentHint,
        config: PreprocessConfig,
        ocrGrayscaleOnly: Boolean
    ): AndroidPreprocessResult {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val rgb = RawRgbImage(width, height, pixels)
        val coreResult = if (ocrGrayscaleOnly) {
            ImagePreprocessorCore.preprocessForOcr(rgb = rgb, docHint = docHint, config = config)
        } else {
            ImagePreprocessorCore.preprocess(rgb = rgb, docHint = docHint, config = config)
        }

        val outPixels = coreResult.image.toArgbIntArray()
        val outBitmap = Bitmap.createBitmap(
            coreResult.image.width,
            coreResult.image.height,
            Bitmap.Config.ARGB_8888
        )
        outBitmap.setPixels(
            outPixels,
            0,
            coreResult.image.width,
            0,
            0,
            coreResult.image.width,
            coreResult.image.height
        )

        return AndroidPreprocessResult(
            enhancedBitmap = outBitmap,
            rawGrayscale = coreResult.image,
            qualityReport = coreResult.qualityReport,
            appliedMode = coreResult.appliedMode,
            wasResized = coreResult.wasResized,
            originalWidth = coreResult.originalWidth,
            originalHeight = coreResult.originalHeight,
            latencyMs = coreResult.latencyMs
        )
    }
}
