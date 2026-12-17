package com.landocr.preprocess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ImagePreprocessorCoreTest {

    @Test
    fun `capMaxDimension preserves aspect ratio and leaves smaller images untouched`() {
        val oversized = RawGrayscaleImage(3600, 2400, ByteArray(3600 * 2400) { 200.toByte() })
        val result = ImagePreprocessorCore.preprocess(
            input = oversized,
            docHint = DocumentHint.FMB_SKETCH,
            config = PreprocessConfig(maxSidePx = 2400, enableDeskew = false)
        )
        assertTrue(result.wasResized)
        assertEquals(3600, result.originalWidth)
        assertEquals(2400, result.originalHeight)
        assertEquals(2400, result.image.width)
        assertEquals(1600, result.image.height)

        val withinCap = RawGrayscaleImage(1400, 1980, ByteArray(1400 * 1980) { 200.toByte() })
        val untouched = ImagePreprocessorCore.capMaxDimension(withinCap, 2400)
        assertEquals(1400, untouched.width)
        assertEquals(1980, untouched.height)
    }

    @Test
    fun `blur detection scores sharp synthetic grid much higher than blurred grid`() {
        val w = 160
        val h = 160
        val sharp = RawGrayscaleImage(w, h, ByteArray(w * h) { 240.toByte() })
        for (y in 20 until 140 step 16) {
            for (x in 16 until 144) {
                sharp.setPixel(x, y, 20)
                sharp.setPixel(x, y + 1, 20)
            }
        }
        for (x in 20 until 140 step 16) {
            for (y in 16 until 144) {
                sharp.setPixel(x, y, 20)
                sharp.setPixel(x + 1, y, 20)
            }
        }

        val blurred = boxBlur(boxBlur(sharp, radius = 3), radius = 3)
        val sharpReport = ImagePreprocessorCore.analyzeQuality(sharp)
        val blurredReport = ImagePreprocessorCore.analyzeQuality(blurred)

        assertTrue(
            "Expected sharp LapVar (${sharpReport.laplacianVariance}) > 10x blurred (${blurredReport.laplacianVariance})",
            sharpReport.laplacianVariance > blurredReport.laplacianVariance * 10.0
        )
        assertFalse(sharpReport.isBlurry)
        assertTrue(blurredReport.isBlurry)
    }

    @Test
    fun `low-contrast faded document is lifted under printed and handwritten modes`() {
        val w = 240
        val h = 180
        // Simulate faded 1983 paper: background ~185 with dark shadow gradient ~140..185, faint ink 26 levels darker
        val faded = RawGrayscaleImage(w, h, ByteArray(w * h))
        for (y in 0 until h) {
            for (x in 0 until w) {
                val bg = (185 - (x * 45 / w)).coerceIn(110, 200)
                faded.setPixel(x, y, bg)
            }
        }
        // Draw synthetic horizontal text strokes (~7% ink coverage)
        val strokeCoords = mutableListOf<Pair<Int, Int>>()
        for (bandY in listOf(30, 55, 80, 105, 130, 155)) {
            for (x in 24 until 216) {
                if ((x / 5) % 2 == 0) {
                    for (dy in 0..3) {
                        val bg = faded.getPixel(x, bandY + dy)
                        faded.setPixel(x, bandY + dy, bg - 26)
                        strokeCoords.add(x to (bandY + dy))
                    }
                }
            }
        }

        val qualityBefore = ImagePreprocessorCore.analyzeQuality(faded)
        assertTrue("Faded doc should have low spread before lift", qualityBefore.contrastSpread <= 55)

        val printed = ImagePreprocessorCore.preprocess(
            input = faded,
            docHint = DocumentHint.PRINTED_FORM_OR_DEED,
            config = PreprocessConfig(enableShadowFlattening = true, enableDeskew = false)
        )
        assertEquals(PreprocessMode.ADAPTIVE_BINARIZED, printed.appliedMode)
        val printedHist = histogram(printed.image)
        assertTrue("Printed mode should produce pure black ink pixels", printedHist[0] > 300)
        assertTrue("Printed mode should produce pure white paper pixels", printedHist[255] > 1000)

        val handwritten = ImagePreprocessorCore.preprocess(
            input = faded,
            docHint = DocumentHint.HANDWRITTEN_NOTE,
            config = PreprocessConfig(enableShadowFlattening = true, enableDeskew = false)
        )
        assertEquals(PreprocessMode.GRAYSCALE_CONTRAST_PRESERVED, handwritten.appliedMode)
        val qualityAfter = ImagePreprocessorCore.analyzeQuality(handwritten.image)
        val meanStrokeAfter = strokeCoords.map { (x, y) -> handwritten.image.getPixel(x, y) }.average()
        val inkToPaperContrastAfter = qualityAfter.luminanceP50 - meanStrokeAfter

        assertTrue(
            "Expected ink-to-paper contrast after (${"%.1f".format(inkToPaperContrastAfter)}) >> before (26.0)",
            inkToPaperContrastAfter > 120.0
        )
        assertTrue(
            "Expected p95-p5 contrast spread after (${qualityAfter.contrastSpread}) > before (${qualityBefore.contrastSpread})",
            qualityAfter.contrastSpread > qualityBefore.contrastSpread
        )
    }

    @Test
    fun `FMB_SKETCH grayscale path preserves thin 1px boundary lines better than aggressive thresholding`() {
        val w = 240
        val h = 240
        val fmb = RawGrayscaleImage(w, h, ByteArray(w * h) { 232.toByte() })

        // Mild paper illumination variation matching dataset FMB stats (p5 ~195-210, p50 ~232)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val shade = 234 - ((x + y) * 18 / (w + h))
                fmb.setPixel(x, y, shade)
            }
        }

        // Track coordinates of thin 1-px parcel boundary lines drawn at subtle pencil contrast
        val linePoints = mutableListOf<Pair<Int, Int>>()
        for (t in 30..200) {
            // Diagonal parcel edge (1 px wide)
            linePoints.add(t to t)
            fmb.setPixel(t, t, fmb.getPixel(t, t) - 38)
            // Horizontal subdivision edge (1 px wide)
            if (t in 50..190) {
                linePoints.add(t to 90)
                fmb.setPixel(t, 90, fmb.getPixel(t, 90) - 38)
            }
        }

        val fmbResult = ImagePreprocessorCore.preprocess(
            input = fmb,
            docHint = DocumentHint.FMB_SKETCH,
            config = PreprocessConfig(enableShadowFlattening = true, enableDeskew = false)
        )
        assertEquals(PreprocessMode.GRAYSCALE_CONTRAST_PRESERVED, fmbResult.appliedMode)

        // Check that intermediate grayscale levels exist (not hard-binarized) and thin lines remain distinct & intact
        var nonBinaryCount = 0
        for (i in fmbResult.image.data.indices) {
            val v = fmbResult.image.data[i].toInt() and 0xFF
            if (v in 1..254) nonBinaryCount++
        }
        assertTrue("Grayscale path should preserve tonal gradation", nonBinaryCount > 500)

        val bgMedian = ImagePreprocessorCore.analyzeQuality(fmbResult.image).luminanceP50
        val retainedGrayscale = linePoints.count { (x, y) ->
            val v = fmbResult.image.getPixel(x, y)
            (bgMedian - v) >= 45
        }
        val retentionRatio = retainedGrayscale.toDouble() / linePoints.size.toDouble()
        assertTrue(
            "Expected >=95% of 1px FMB line pixels preserved with >=45 luma contrast, got ${"%.2f".format(retentionRatio * 100)}%",
            retentionRatio >= 0.95
        )

        // Compare against an aggressive global threshold (e.g., threshold=160) which wipes out faint 180-195 lines
        val aggressivelyThresholded = linePoints.count { (x, y) ->
            fmb.getPixel(x, y) < 160
        }
        assertTrue(
            "FMB grayscale path ($retainedGrayscale) must outperform aggressive thresholding ($aggressivelyThresholded)",
            retainedGrayscale > aggressivelyThresholded
        )
    }

    private fun histogram(img: RawGrayscaleImage): IntArray {
        val h = IntArray(256)
        for (b in img.data) {
            h[b.toInt() and 0xFF]++
        }
        return h
    }

    private fun boxBlur(src: RawGrayscaleImage, radius: Int): RawGrayscaleImage {
        val w = src.width
        val h = src.height
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                var cnt = 0
                for (dy in -radius..radius) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    for (dx in -radius..radius) {
                        val nx = (x + dx).coerceIn(0, w - 1)
                        sum += src.getPixel(nx, ny)
                        cnt++
                    }
                }
                out[y * w + x] = (sum / cnt).toByte()
            }
        }
        return RawGrayscaleImage(w, h, out)
    }
}
