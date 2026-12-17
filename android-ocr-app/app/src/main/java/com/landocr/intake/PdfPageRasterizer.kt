package com.landocr.intake

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class RasterizedPdfPage(
    val bitmap: Bitmap,
    val pageIndex: Int,
    val pageCount: Int,
    val pdfWidthPt: Int,
    val pdfHeightPt: Int,
    val effectiveDpi: Int
)

/**
 * Renders PDF pages to bitmaps via [PdfRenderer] with up to 300 DPI fidelity,
 * bounded by max-dimension and max-pixel memory guards.
 */
object PdfPageRasterizer {

    private const val PDF_POINTS_PER_INCH = 72.0
    const val DEFAULT_TARGET_DPI = 300
    const val DEFAULT_MAX_SIDE_PX = 2400
    const val DEFAULT_MAX_TOTAL_PIXELS = 5_800_000

    fun getPageCount(context: Context, uri: Uri): Int {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Unable to open PDF descriptor for $uri")
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.pageCount
            }
        }
    }

    fun renderPage(
        context: Context,
        uri: Uri,
        pageIndex: Int = 0,
        targetDpi: Int = DEFAULT_TARGET_DPI,
        maxSidePx: Int = DEFAULT_MAX_SIDE_PX,
        maxTotalPixels: Int = DEFAULT_MAX_TOTAL_PIXELS
    ): RasterizedPdfPage {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Unable to open PDF descriptor for $uri")

        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount
                require(count > 0) { "PDF has zero pages" }
                val safeIndex = pageIndex.coerceIn(0, count - 1)

                renderer.openPage(safeIndex).use { page ->
                    val ptW = page.width.coerceAtLeast(1)
                    val ptH = page.height.coerceAtLeast(1)

                    var scale = targetDpi.toDouble() / PDF_POINTS_PER_INCH
                    val desiredMaxSide = maxOf(ptW, ptH) * scale
                    if (desiredMaxSide > maxSidePx) {
                        scale = min(scale, maxSidePx.toDouble() / maxOf(ptW, ptH))
                    }

                    val desiredPixels = (ptW * scale) * (ptH * scale)
                    if (desiredPixels > maxTotalPixels) {
                        val areaFactor = sqrt(maxTotalPixels.toDouble() / desiredPixels)
                        scale *= areaFactor
                    }

                    val outW = (ptW * scale).roundToInt().coerceAtLeast(1)
                    val outH = (ptH * scale).roundToInt().coerceAtLeast(1)
                    val effectiveDpi = (scale * PDF_POINTS_PER_INCH).roundToInt()

                    val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    RasterizedPdfPage(
                        bitmap = bitmap,
                        pageIndex = safeIndex,
                        pageCount = count,
                        pdfWidthPt = ptW,
                        pdfHeightPt = ptH,
                        effectiveDpi = effectiveDpi
                    )
                }
            }
        }
    }
}
