package com.landocr.preprocess

enum class DocumentHint(val label: String) {
    PRINTED_FORM_OR_DEED("Printed Form / Deed"),
    HANDWRITTEN_NOTE("Handwritten Note"),
    FMB_SKETCH("FMB Sketch")
}

enum class PreprocessMode {
    ADAPTIVE_BINARIZED,
    GRAYSCALE_CONTRAST_PRESERVED
}

/**
 * Pure-JVM RGB pixel buffer (packed 0x00RRGGBB or 0xAARRGGBB ints, row-major).
 */
class RawRgbImage(
    val width: Int,
    val height: Int,
    val pixelsRgb: IntArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive ($width x $height)" }
        require(pixelsRgb.size == width * height) {
            "Expected ${width * height} pixels, got ${pixelsRgb.size}"
        }
    }

    fun toGrayscale(): RawGrayscaleImage {
        val out = ByteArray(width * height)
        for (i in pixelsRgb.indices) {
            val c = pixelsRgb[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = ((299 * r + 587 * g + 114 * b + 500) / 1000).coerceIn(0, 255)
            out[i] = luma.toByte()
        }
        return RawGrayscaleImage(width, height, out)
    }
}

/**
 * Pure-JVM 8-bit grayscale image (row-major unsigned bytes 0..255).
 */
class RawGrayscaleImage(
    val width: Int,
    val height: Int,
    val data: ByteArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive ($width x $height)" }
        require(data.size == width * height) {
            "Expected ${width * height} bytes, got ${data.size}"
        }
    }

    fun getPixel(x: Int, y: Int): Int = data[y * width + x].toInt() and 0xFF

    fun setPixel(x: Int, y: Int, value: Int) {
        data[y * width + x] = value.coerceIn(0, 255).toByte()
    }

    fun copyOf(): RawGrayscaleImage = RawGrayscaleImage(width, height, data.copyOf())

    fun toIntArray(): IntArray = IntArray(data.size) { data[it].toInt() and 0xFF }

    fun toArgbIntArray(): IntArray {
        return IntArray(data.size) { idx ->
            val v = data[idx].toInt() and 0xFF
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    companion object {
        fun fromIntArray(width: Int, height: Int, values: IntArray): RawGrayscaleImage {
            require(values.size == width * height) {
                "Expected ${width * height} values, got ${values.size}"
            }
            val bytes = ByteArray(values.size) { values[it].coerceIn(0, 255).toByte() }
            return RawGrayscaleImage(width, height, bytes)
        }
    }
}

data class ImageQualityReport(
    val laplacianVariance: Double,
    val luminanceP5: Int,
    val luminanceP50: Int,
    val luminanceP95: Int,
    val contrastSpread: Int,
    val meanLuminance: Double,
    val estimatedSkewDegrees: Double,
    val isBlurry: Boolean,
    val isDark: Boolean,
    val isOverexposed: Boolean,
    val isLowContrast: Boolean,
    val needsDeskew: Boolean,
    val warnings: List<String>
)

data class PreprocessConfig(
    val maxSidePx: Int = 2400,
    val enableShadowFlattening: Boolean = true,
    val enableDeskew: Boolean = true,
    val blurThreshold: Double = 110.0,
    val darkMedianThreshold: Int = 75,
    val lowContrastSpreadThreshold: Int = 45,
    val deskewMinAngleDeg: Double = 0.75
)

data class PreprocessResult(
    val image: RawGrayscaleImage,
    val qualityReport: ImageQualityReport,
    val appliedMode: PreprocessMode,
    val wasResized: Boolean,
    val originalWidth: Int,
    val originalHeight: Int,
    val latencyMs: Long
)
