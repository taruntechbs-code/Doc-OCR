package com.landocr.fmb

import com.landocr.model.BoundariesNsew
import com.landocr.model.DocumentType
import com.landocr.model.ExtractedFields
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.ocr.OcrResult
import com.landocr.preprocess.RawGrayscaleImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmbSketchAnalyzerTest {

    @Test
    fun `detects solid outer boundary, dashed internal partition line, and link area cross-check`() {
        val w = 300
        val h = 240
        val img = RawGrayscaleImage(w, h, ByteArray(w * h) { 232.toByte() })

        // Draw solid outer rectangle inside ROI [x: 60..240, y: 60..180]
        for (x in 60..240) {
            img.setPixel(x, 60, 20)
            img.setPixel(x, 180, 20)
        }
        for (y in 60..180) {
            img.setPixel(60, y, 20)
            img.setPixel(240, y, 20)
        }
        // Draw 3 thin horizontal dashed partition rows inside parcel
        for (y in listOf(118, 120, 122)) {
            for (x in 68..232) {
                if (((x - 68) / 8) % 2 == 0) {
                    img.setPixel(x, y, 25)
                }
            }
        }

        val ocr = OcrResult(
            rawText = "North (N): 106.2 m (531 Links)\nSouth (S): 106.2 m (531 Links)\n531x400 links = 0.85.0 Ha (2.10 Ac)",
            blocks = emptyList(),
            avgConfidence = 0.82f,
            scriptDetected = "MIXED_TAMIL_LATIN",
            latencyMs = 400L,
            needsVlmFallback = true
        )
        val ex = GeminiDocumentExtraction(
            sourceFile = "05_fmb_boundary_sketch.png",
            documentType = DocumentType.FMB_SKETCH,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(
                surveyNumbers = listOf("142/3B"),
                boundariesNsew = BoundariesNsew(north = "142/3A", south = "142/4")
            ),
            anomaliesObserved = emptyList()
        )

        val report = FmbSketchAnalyzer.analyze(img, "05_fmb_boundary_sketch.png", ocr, ex)
        assertTrue("Expected solid boundary lines >= 4, got ${report.solidBoundaryLines}", report.solidBoundaryLines >= 4)
        assertTrue("Expected dashed partition lines >= 3, got ${report.dashedPartitionLines}", report.dashedPartitionLines >= 3)
        assertTrue(report.dashedPartitionDetected)
        assertTrue(report.needsVlmGeometryReview)
        assertFalse(report.wornOrBlankDetected)
        assertTrue(report.dimensions.isNotEmpty())
        assertNotNull(report.linkAreaCrossCheckAcres)
        assertEquals(2.124, report.linkAreaCrossCheckAcres ?: 0.0, 0.01)
    }

    @Test
    fun `flags blank or heavily worn FMB image as wornOrBlankDetected`() {
        val w = 200
        val h = 160
        val blank = RawGrayscaleImage(w, h, ByteArray(w * h) { 180.toByte() })
        val report = FmbSketchAnalyzer.analyze(blank, "worn_blank.png")
        assertTrue(report.wornOrBlankDetected)
        assertTrue(report.needsVlmGeometryReview)
        assertEquals(16, report.wornZoneCount)
    }
}
