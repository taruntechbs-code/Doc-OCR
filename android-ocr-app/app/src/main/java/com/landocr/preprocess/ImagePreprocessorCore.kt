package com.landocr.preprocess

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-JVM document image preprocessing pipeline (zero Android framework dependencies).
 *
 * Stages:
 * 1. Aspect-preserving resize cap (default max side 2400 px).
 * 2. Capture quality scoring (Laplacian blur variance, exposure/contrast percentiles, skew estimate).
 * 3. Optional shadow / uneven illumination flattening.
 * 4. Optional skew correction when |skew| >= threshold.
 * 5. Adaptive CLAHE local contrast normalization + mode-specific finish:
 *    - [DocumentHint.PRINTED_FORM_OR_DEED] -> adaptive local binarization
 *    - [DocumentHint.HANDWRITTEN_NOTE] / [DocumentHint.FMB_SKETCH] -> grayscale contrast-preserved path
 */
object ImagePreprocessorCore {

    fun preprocess(
        rgb: RawRgbImage,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): PreprocessResult {
        return preprocess(rgb.toGrayscale(), docHint, config)
    }

    fun preprocess(
        input: RawGrayscaleImage,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): PreprocessResult {
        val startNs = System.nanoTime()
        val origW = input.width
        val origH = input.height

        val resized = capMaxDimension(input, config.maxSidePx)
        val wasResized = resized.width != origW || resized.height != origH

        val quality = analyzeQuality(resized, config)

        var working = resized
        if (config.enableShadowFlattening) {
            working = flattenShadows(working)
        }
        if (config.enableDeskew && quality.needsDeskew) {
            working = rotateGrayscale(
                src = working,
                angleDegrees = -quality.estimatedSkewDegrees,
                fillValue = quality.luminanceP50.coerceAtLeast(220)
            )
        }

        val (finalImage, mode) = when (docHint) {
            DocumentHint.PRINTED_FORM_OR_DEED -> {
                val clahe = applyClahe(working, tilesX = 8, tilesY = 8, clipFactor = 2.6)
                val binary = adaptiveThresholdIntegral(clahe)
                binary to PreprocessMode.ADAPTIVE_BINARIZED
            }

            DocumentHint.HANDWRITTEN_NOTE -> {
                val clahe = applyClahe(working, tilesX = 8, tilesY = 8, clipFactor = 1.9)
                val stretched = stretchPercentiles(clahe, lowPct = 0.01, highPct = 0.97)
                stretched to PreprocessMode.GRAYSCALE_CONTRAST_PRESERVED
            }

            DocumentHint.FMB_SKETCH -> {
                // Preserve thin 1-2 px boundary lines and dashed survey subdivisions without binarizing.
                val clahe = applyClahe(working, tilesX = 8, tilesY = 8, clipFactor = 2.1)
                val stretched = stretchPercentiles(clahe, lowPct = 0.005, highPct = 0.96)
                stretched to PreprocessMode.GRAYSCALE_CONTRAST_PRESERVED
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        return PreprocessResult(
            image = finalImage,
            qualityReport = quality,
            appliedMode = mode,
            wasResized = wasResized,
            originalWidth = origW,
            originalHeight = origH,
            latencyMs = elapsedMs
        )
    }

    /**
     * OCR-tuned preprocessing preserving 8-bit grayscale anti-aliased Tamil diacritics.
     * Calibrated in Phase 2 benchmark: Tesseract 5 LSTM runs Leptonica adaptive thresholding
     * internally and loses recall on pre-binarized faded deeds/pattas.
     */
    fun preprocessForOcr(
        rgb: RawRgbImage,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): PreprocessResult {
        return preprocessForOcr(rgb.toGrayscale(), docHint, config)
    }

    fun preprocessForOcr(
        input: RawGrayscaleImage,
        docHint: DocumentHint,
        config: PreprocessConfig = PreprocessConfig()
    ): PreprocessResult {
        val startNs = System.nanoTime()
        val origW = input.width
        val origH = input.height

        val resized = capMaxDimension(input, config.maxSidePx)
        val wasResized = resized.width != origW || resized.height != origH
        val quality = analyzeQuality(resized, config)

        var working = resized
        if (config.enableShadowFlattening) {
            working = flattenShadows(working)
        }
        if (config.enableDeskew && quality.needsDeskew) {
            working = rotateGrayscale(
                src = working,
                angleDegrees = -quality.estimatedSkewDegrees,
                fillValue = quality.luminanceP50.coerceAtLeast(220)
            )
        }

        val finalImage = when (docHint) {
            DocumentHint.PRINTED_FORM_OR_DEED -> {
                if (quality.contrastSpread < 65) {
                    stretchPercentiles(working, lowPct = 0.01, highPct = 0.97)
                } else {
                    working
                }
            }
            DocumentHint.HANDWRITTEN_NOTE -> {
                val clahe = applyClahe(working, tilesX = 8, tilesY = 8, clipFactor = 1.6)
                stretchPercentiles(clahe, lowPct = 0.01, highPct = 0.97)
            }
            DocumentHint.FMB_SKETCH -> {
                val clahe = applyClahe(working, tilesX = 8, tilesY = 8, clipFactor = 1.8)
                stretchPercentiles(clahe, lowPct = 0.005, highPct = 0.96)
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        return PreprocessResult(
            image = finalImage,
            qualityReport = quality,
            appliedMode = PreprocessMode.GRAYSCALE_CONTRAST_PRESERVED,
            wasResized = wasResized,
            originalWidth = origW,
            originalHeight = origH,
            latencyMs = elapsedMs
        )
    }

    /**
     * Resizes [image] preserving aspect ratio so `max(width, height) <= maxSidePx`.
     * Uses area averaging when downscaling below 0.75x so thin lines are not dropped, and bilinear otherwise.
     */
    fun capMaxDimension(image: RawGrayscaleImage, maxSidePx: Int = 2400): RawGrayscaleImage {
        require(maxSidePx > 0) { "maxSidePx must be positive" }
        val maxDim = max(image.width, image.height)
        if (maxDim <= maxSidePx) return image

        val scale = maxSidePx.toDouble() / maxDim.toDouble()
        val dstW = (image.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (image.height * scale).roundToInt().coerceAtLeast(1)
        return if (scale < 0.75) {
            downscaleAreaAverage(image, dstW, dstH)
        } else {
            resizeBilinear(image, dstW, dstH)
        }
    }

    private fun downscaleAreaAverage(
        src: RawGrayscaleImage,
        dstW: Int,
        dstH: Int
    ): RawGrayscaleImage {
        val out = ByteArray(dstW * dstH)
        val scaleX = src.width.toDouble() / dstW
        val scaleY = src.height.toDouble() / dstH

        for (y in 0 until dstH) {
            val sy0 = (y * scaleY).toInt().coerceIn(0, src.height - 1)
            val sy1 = (((y + 1) * scaleY).toInt()).coerceIn(sy0 + 1, src.height)
            for (x in 0 until dstW) {
                val sx0 = (x * scaleX).toInt().coerceIn(0, src.width - 1)
                val sx1 = (((x + 1) * scaleX).toInt()).coerceIn(sx0 + 1, src.width)
                var sum = 0
                var count = 0
                for (sy in sy0 until sy1) {
                    val rowOff = sy * src.width
                    for (sx in sx0 until sx1) {
                        sum += src.data[rowOff + sx].toInt() and 0xFF
                        count++
                    }
                }
                out[y * dstW + x] = (sum / max(1, count)).coerceIn(0, 255).toByte()
            }
        }
        return RawGrayscaleImage(dstW, dstH, out)
    }

    private fun resizeBilinear(
        src: RawGrayscaleImage,
        dstW: Int,
        dstH: Int
    ): RawGrayscaleImage {
        val out = ByteArray(dstW * dstH)
        val xRatio = if (dstW > 1) (src.width - 1).toDouble() / (dstW - 1) else 0.0
        val yRatio = if (dstH > 1) (src.height - 1).toDouble() / (dstH - 1) else 0.0

        for (y in 0 until dstH) {
            val gy = y * yRatio
            val y0 = gy.toInt().coerceIn(0, src.height - 1)
            val y1 = min(y0 + 1, src.height - 1)
            val wy = gy - y0
            val row0 = y0 * src.width
            val row1 = y1 * src.width

            for (x in 0 until dstW) {
                val gx = x * xRatio
                val x0 = gx.toInt().coerceIn(0, src.width - 1)
                val x1 = min(x0 + 1, src.width - 1)
                val wx = gx - x0

                val p00 = src.data[row0 + x0].toInt() and 0xFF
                val p10 = src.data[row0 + x1].toInt() and 0xFF
                val p01 = src.data[row1 + x0].toInt() and 0xFF
                val p11 = src.data[row1 + x1].toInt() and 0xFF

                val top = p00 + wx * (p10 - p00)
                val bot = p01 + wx * (p11 - p01)
                val value = (top + wy * (bot - top)).roundToInt().coerceIn(0, 255)
                out[y * dstW + x] = value.toByte()
            }
        }
        return RawGrayscaleImage(dstW, dstH, out)
    }

    /**
     * Computes blur variance, exposure percentiles, contrast spread, and skew estimate.
     */
    fun analyzeQuality(
        image: RawGrayscaleImage,
        config: PreprocessConfig = PreprocessConfig()
    ): ImageQualityReport {
        val lapVar = computeLaplacianVariance(image)

        val hist = IntArray(256)
        var sum = 0L
        val total = image.data.size
        for (i in 0 until total) {
            val v = image.data[i].toInt() and 0xFF
            hist[v]++
            sum += v
        }

        val p5 = percentileFromHistogram(hist, total, 0.05)
        val p50 = percentileFromHistogram(hist, total, 0.50)
        val p95 = percentileFromHistogram(hist, total, 0.95)
        val spread = p95 - p5
        val mean = sum.toDouble() / total.toDouble()

        var nearWhiteCount = 0
        for (v in 248..255) nearWhiteCount += hist[v]
        val nearWhiteFraction = nearWhiteCount.toDouble() / total.toDouble()

        val skewDeg = estimateSkewDegrees(image)

        val isBlurry = lapVar < config.blurThreshold
        val isDark = p50 < config.darkMedianThreshold || p95 < 120
        val isOverexposed = (p50 > 242 && spread < 28) || (nearWhiteFraction > 0.85 && p5 > 225)
        val isLowContrast = spread < config.lowContrastSpreadThreshold
        val needsDeskew = abs(skewDeg) >= config.deskewMinAngleDeg

        val warnings = buildList {
            if (isBlurry) add("BLURRY_CAPTURE (LapVar=${"%.1f".format(lapVar)})")
            if (isDark) add("LOW_EXPOSURE_DARK (p50=$p50)")
            if (isOverexposed) add("OVEREXPOSED_WASHED_OUT (p50=$p50, spread=$spread)")
            if (isLowContrast) add("LOW_CONTRAST_FADED (p95-p5=$spread)")
            if (needsDeskew) add("SKEW_DETECTED (${"%.2f".format(skewDeg)} deg)")
        }

        return ImageQualityReport(
            laplacianVariance = lapVar,
            luminanceP5 = p5,
            luminanceP50 = p50,
            luminanceP95 = p95,
            contrastSpread = spread,
            meanLuminance = mean,
            estimatedSkewDegrees = skewDeg,
            isBlurry = isBlurry,
            isDark = isDark,
            isOverexposed = isOverexposed,
            isLowContrast = isLowContrast,
            needsDeskew = needsDeskew,
            warnings = warnings
        )
    }

    /**
     * 3x3 discrete Laplacian variance: higher values indicate sharper edges/text.
     */
    fun computeLaplacianVariance(image: RawGrayscaleImage): Double {
        val w = image.width
        val h = image.height
        if (w < 3 || h < 3) return 0.0

        var count = 0L
        var sum = 0.0
        var sumSq = 0.0
        val d = image.data

        for (y in 1 until h - 1) {
            val rowPrev = (y - 1) * w
            val rowCurr = y * w
            val rowNext = (y + 1) * w
            for (x in 1 until w - 1) {
                val center = d[rowCurr + x].toInt() and 0xFF
                val top = d[rowPrev + x].toInt() and 0xFF
                val bottom = d[rowNext + x].toInt() and 0xFF
                val left = d[rowCurr + x - 1].toInt() and 0xFF
                val right = d[rowCurr + x + 1].toInt() and 0xFF
                val lap = (top + bottom + left + right - 4 * center).toDouble()
                sum += lap
                sumSq += lap * lap
                count++
            }
        }
        if (count == 0L) return 0.0
        val mean = sum / count
        return (sumSq / count) - (mean * mean)
    }

    /**
     * Estimates document skew angle in degrees (-10..+10) via horizontal edge projection variance.
     */
    fun estimateSkewDegrees(image: RawGrayscaleImage): Double {
        val proxy = capMaxDimension(image, maxSidePx = 360)
        val w = proxy.width
        val h = proxy.height
        if (w < 16 || h < 16) return 0.0

        // Compute inverted darkness / vertical gradient energy so text lines peak strongly.
        val energy = FloatArray(w * h)
        var maxEnergy = 0f
        for (y in 1 until h - 1) {
            val row = y * w
            val rowUp = (y - 1) * w
            for (x in 1 until w - 1) {
                val cur = proxy.data[row + x].toInt() and 0xFF
                val up = proxy.data[rowUp + x].toInt() and 0xFF
                val left = proxy.data[row + x - 1].toInt() and 0xFF
                val grad = abs(cur - up) + abs(cur - left)
                if (grad > 12) {
                    val e = grad.toFloat()
                    energy[row + x] = e
                    if (e > maxEnergy) maxEnergy = e
                }
            }
        }
        if (maxEnergy == 0f) return 0.0

        fun projectionVariance(angleDeg: Double): Double {
            val rad = angleDeg * PI / 180.0
            val cosA = cos(rad)
            val sinA = sin(rad)
            val cx = w / 2.0
            val cy = h / 2.0
            val bins = DoubleArray(h)
            for (y in 0 until h) {
                val dy = y - cy
                val row = y * w
                for (x in 0 until w) {
                    val e = energy[row + x]
                    if (e == 0f) continue
                    val ry = ((x - cx) * sinA + dy * cosA + cy).roundToInt()
                    if (ry in 0 until h) {
                        bins[ry] += e
                    }
                }
            }
            var sum = 0.0
            var sumSq = 0.0
            for (b in bins) {
                sum += b
                sumSq += b * b
            }
            val mean = sum / h
            return (sumSq / h) - (mean * mean)
        }

        var bestAngle = 0.0
        var bestScore = -1.0
        var minScore = Double.MAX_VALUE
        var step = -10.0
        while (step <= 10.001) {
            val score = projectionVariance(step)
            if (score > bestScore) {
                bestScore = score
                bestAngle = step
            }
            if (score < minScore) minScore = score
            step += 1.0
        }

        if (bestScore <= 0.0 || (bestScore - minScore) / bestScore < 0.02) {
            return 0.0
        }

        // Fine refinement around best coarse angle
        var fineBestAngle = bestAngle
        var fineBestScore = bestScore
        var delta = -0.75
        while (delta <= 0.751) {
            val cand = (bestAngle + delta).coerceIn(-10.0, 10.0)
            val score = projectionVariance(cand)
            if (score > fineBestScore) {
                fineBestScore = score
                fineBestAngle = cand
            }
            delta += 0.25
        }
        return fineBestAngle
    }

    /**
     * Estimates smooth paper illumination via block 90th-percentile background and normalizes shadows.
     */
    fun flattenShadows(image: RawGrayscaleImage, gridCells: Int = 16): RawGrayscaleImage {
        val w = image.width
        val h = image.height
        val gx = min(gridCells, max(2, w / 8))
        val gy = min(gridCells, max(2, h / 8))

        val bgGrid = DoubleArray(gx * gy)
        val hist = IntArray(256)

        for (cy in 0 until gy) {
            val y0 = cy * h / gy
            val y1 = max(y0 + 1, (cy + 1) * h / gy)
            for (cx in 0 until gx) {
                val x0 = cx * w / gx
                val x1 = max(x0 + 1, (cx + 1) * w / gx)
                hist.fill(0)
                var count = 0
                for (y in y0 until y1) {
                    val row = y * w
                    for (x in x0 until x1) {
                        hist[image.data[row + x].toInt() and 0xFF]++
                        count++
                    }
                }
                bgGrid[cy * gx + cx] = percentileFromHistogram(hist, count, 0.90).toDouble().coerceAtLeast(32.0)
            }
        }

        // Smooth grid with 3x3 average so tile boundaries never introduce steps
        val smoothGrid = DoubleArray(gx * gy)
        for (cy in 0 until gy) {
            for (cx in 0 until gx) {
                var sum = 0.0
                var cnt = 0
                for (dy in -1..1) {
                    val ny = (cy + dy).coerceIn(0, gy - 1)
                    for (dx in -1..1) {
                        val nx = (cx + dx).coerceIn(0, gx - 1)
                        sum += bgGrid[ny * gx + nx]
                        cnt++
                    }
                }
                smoothGrid[cy * gx + cx] = sum / cnt
            }
        }

        val out = ByteArray(w * h)
        val targetBg = 235.0
        for (y in 0 until h) {
            val fy = ((y + 0.5) * gy / h - 0.5).coerceIn(0.0, (gy - 1).toDouble())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, gy - 1)
            val wy = fy - y0
            val row = y * w

            for (x in 0 until w) {
                val fx = ((x + 0.5) * gx / w - 0.5).coerceIn(0.0, (gx - 1).toDouble())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, gx - 1)
                val wx = fx - x0

                val b00 = smoothGrid[y0 * gx + x0]
                val b10 = smoothGrid[y0 * gx + x1]
                val b01 = smoothGrid[y1 * gx + x0]
                val b11 = smoothGrid[y1 * gx + x1]
                val bg = (b00 + wx * (b10 - b00)) * (1.0 - wy) + (b01 + wx * (b11 - b01)) * wy

                val px = image.data[row + x].toInt() and 0xFF
                val normalized = (px * targetBg / bg.coerceAtLeast(32.0)).roundToInt().coerceIn(0, 255)
                out[row + x] = normalized.toByte()
            }
        }
        return RawGrayscaleImage(w, h, out)
    }

    /**
     * Tiled Contrast Limited Adaptive Histogram Equalization (CLAHE) with bilinear LUT interpolation.
     */
    fun applyClahe(
        image: RawGrayscaleImage,
        tilesX: Int = 8,
        tilesY: Int = 8,
        clipFactor: Double = 2.4
    ): RawGrayscaleImage {
        val w = image.width
        val h = image.height
        val tx = min(tilesX, max(1, w / 16))
        val ty = min(tilesY, max(1, h / 16))

        val luts = Array(ty) { Array(tx) { IntArray(256) } }
        val hist = IntArray(256)

        for (j in 0 until ty) {
            val y0 = j * h / ty
            val y1 = max(y0 + 1, (j + 1) * h / ty)
            for (i in 0 until tx) {
                val x0 = i * w / tx
                val x1 = max(x0 + 1, (i + 1) * w / tx)
                hist.fill(0)
                var count = 0
                for (y in y0 until y1) {
                    val row = y * w
                    for (x in x0 until x1) {
                        hist[image.data[row + x].toInt() and 0xFF]++
                        count++
                    }
                }
                val clipLimit = max(1, ((count.toDouble() / 256.0) * clipFactor).roundToInt())
                var excess = 0
                for (b in 0 until 256) {
                    if (hist[b] > clipLimit) {
                        excess += hist[b] - clipLimit
                        hist[b] = clipLimit
                    }
                }
                val redist = excess / 256
                val rem = excess % 256
                for (b in 0 until 256) {
                    hist[b] += redist + if (b < rem) 1 else 0
                }

                var cdf = 0
                var cdfMin = -1
                val lut = luts[j][i]
                for (b in 0 until 256) {
                    cdf += hist[b]
                    if (cdfMin < 0 && hist[b] > 0) cdfMin = cdf
                    val denom = max(1, count - max(0, cdfMin))
                    lut[b] = (((cdf - max(0, cdfMin)).toDouble() / denom) * 255.0)
                        .roundToInt()
                        .coerceIn(0, 255)
                }
            }
        }

        if (tx == 1 && ty == 1) {
            val lut = luts[0][0]
            val out = ByteArray(w * h) { idx ->
                lut[image.data[idx].toInt() and 0xFF].toByte()
            }
            return RawGrayscaleImage(w, h, out)
        }

        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5) * ty / h - 0.5).coerceIn(0.0, (ty - 1).toDouble())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, ty - 1)
            val wy = fy - y0
            val row = y * w

            for (x in 0 until w) {
                val fx = ((x + 0.5) * tx / w - 0.5).coerceIn(0.0, (tx - 1).toDouble())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, tx - 1)
                val wx = fx - x0

                val v = image.data[row + x].toInt() and 0xFF
                val v00 = luts[y0][x0][v]
                val v10 = luts[y0][x1][v]
                val v01 = luts[y1][x0][v]
                val v11 = luts[y1][x1][v]

                val top = v00 + wx * (v10 - v00)
                val bot = v01 + wx * (v11 - v01)
                out[row + x] = (top + wy * (bot - top)).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return RawGrayscaleImage(w, h, out)
    }

    /**
     * Integral-image adaptive thresholding (Bradley-Roth with flat-paper noise guard).
     */
    fun adaptiveThresholdIntegral(
        image: RawGrayscaleImage,
        sensitivityT: Double = 0.12,
        minDelta: Int = 6
    ): RawGrayscaleImage {
        val w = image.width
        val h = image.height
        val radius = max(6, min(24, min(w, h) / 24))

        val integral = LongArray((w + 1) * (h + 1))
        val stride = w + 1
        for (y in 0 until h) {
            var rowSum = 0L
            val srcRow = y * w
            val prevIntRow = y * stride
            val currIntRow = (y + 1) * stride
            for (x in 0 until w) {
                rowSum += image.data[srcRow + x].toInt() and 0xFF
                integral[currIntRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val out = ByteArray(w * h)
        val factor = 1.0 - sensitivityT
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            val row = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                val count = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integral[(y1 + 1) * stride + (x1 + 1)] -
                    integral[y0 * stride + (x1 + 1)] -
                    integral[(y1 + 1) * stride + x0] +
                    integral[y0 * stride + x0]

                val localMean = sum.toDouble() / count.toDouble()
                val px = image.data[row + x].toInt() and 0xFF
                val isInk = (px < localMean * factor) && ((localMean - px) > minDelta)
                out[row + x] = if (isInk) 0.toByte() else 255.toByte()
            }
        }
        return RawGrayscaleImage(w, h, out)
    }

    /**
     * Gentle grayscale percentile contrast stretch preserving anti-aliased thin strokes.
     */
    fun stretchPercentiles(
        image: RawGrayscaleImage,
        lowPct: Double = 0.01,
        highPct: Double = 0.97
    ): RawGrayscaleImage {
        val hist = IntArray(256)
        val total = image.data.size
        for (i in 0 until total) {
            hist[image.data[i].toInt() and 0xFF]++
        }
        val low = percentileFromHistogram(hist, total, lowPct)
        val high = percentileFromHistogram(hist, total, highPct)
        val range = high - low
        if (range <= 4) return image.copyOf()

        val out = ByteArray(total)
        val scale = 255.0 / range.toDouble()
        for (i in 0 until total) {
            val v = image.data[i].toInt() and 0xFF
            out[i] = ((v - low) * scale).roundToInt().coerceIn(0, 255).toByte()
        }
        return RawGrayscaleImage(image.width, image.height, out)
    }

    fun rotateGrayscale(
        src: RawGrayscaleImage,
        angleDegrees: Double,
        fillValue: Int = 255
    ): RawGrayscaleImage {
        if (abs(angleDegrees) < 0.05) return src.copyOf()
        val w = src.width
        val h = src.height
        val rad = angleDegrees * PI / 180.0
        val cosA = cos(rad)
        val sinA = sin(rad)
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val out = ByteArray(w * h)
        val fillByte = fillValue.coerceIn(0, 255).toByte()

        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val sx = dx * cosA + dy * sinA + cx
                val sy = -dx * sinA + dy * cosA + cy
                if (sx < 0.0 || sx >= w - 1 || sy < 0.0 || sy >= h - 1) {
                    out[row + x] = fillByte
                    continue
                }
                val x0 = sx.toInt()
                val y0 = sy.toInt()
                val wx = sx - x0
                val wy = sy - y0
                val r0 = y0 * w
                val r1 = (y0 + 1) * w
                val p00 = src.data[r0 + x0].toInt() and 0xFF
                val p10 = src.data[r0 + x0 + 1].toInt() and 0xFF
                val p01 = src.data[r1 + x0].toInt() and 0xFF
                val p11 = src.data[r1 + x0 + 1].toInt() and 0xFF
                val top = p00 + wx * (p10 - p00)
                val bot = p01 + wx * (p11 - p01)
                out[row + x] = (top + wy * (bot - top)).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return RawGrayscaleImage(w, h, out)
    }

    private fun percentileFromHistogram(hist: IntArray, total: Int, fraction: Double): Int {
        val target = (total * fraction).roundToInt().coerceIn(1, max(1, total))
        var cumulative = 0
        for (i in 0 until 256) {
            cumulative += hist[i]
            if (cumulative >= target) return i
        }
        return 255
    }
}
