package com.landocr.vlm

import com.landocr.model.DocumentType
import com.landocr.model.ExtractedFields
import com.landocr.model.GeminiDocumentExtraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OfflineEscalationQueueTest {

    @Test
    fun `enqueue persist reload status transitions retry and remove work cleanly`() {
        val tempRoot = Files.createTempDirectory("vlm_queue_test").toFile()
        try {
            val queue = OfflineEscalationQueue(tempRoot)
            val draft = GeminiDocumentExtraction(
                sourceFile = "05_fmb_boundary_sketch_worn.png",
                documentType = DocumentType.FMB_SKETCH,
                languageDetected = listOf("ta", "en"),
                extractedFields = ExtractedFields(surveyNumbers = listOf("108/3A")),
                anomaliesObserved = listOf("Worn boundary sketch"),
                extractionConfidence = 0.69
            )

            val job = queue.enqueue(
                sourceFile = "05_fmb_boundary_sketch_worn.png",
                pageIndex = 0,
                rawOcrText = "புலப்படச் சுவடி 108/3A",
                draftExtraction = draft,
                fallbackReasons = listOf("HINT_FMB_SKETCH", "LOW_AVG_CONFIDENCE (0.69 < 0.78)"),
                docTypeHint = "FMB_SKETCH",
                jpegImageBytes = byteArrayOf(1, 2, 3, 4),
                id = "job-fmb-001",
                createdAtEpochMs = 1700000000000L
            )

            assertEquals(VlmEscalationStatus.PENDING, job.status)
            assertEquals(1, queue.pendingCount())
            assertNotNull(job.imagePath)

            // Reload fresh instance from disk to verify persistence
            val reloadedQueue = OfflineEscalationQueue(tempRoot)
            val reloaded = reloadedQueue.getJob("job-fmb-001")
            assertNotNull(reloaded)
            assertEquals(draft, reloaded!!.draftExtraction)
            assertEquals(2, reloaded.fallbackReasons.size)

            // Status transitions: PENDING -> UPLOADING -> FAILED -> PENDING (retry) -> COMPLETED
            val uploading = reloadedQueue.markStatus("job-fmb-001", VlmEscalationStatus.UPLOADING)
            assertEquals(VlmEscalationStatus.UPLOADING, uploading?.status)
            assertEquals(0, reloadedQueue.pendingCount())

            val failed = reloadedQueue.markFailed("job-fmb-001", "Offline timeout")
            assertEquals(VlmEscalationStatus.FAILED, failed?.status)
            assertEquals(1, failed?.retryCount)
            assertEquals("Offline timeout", failed?.lastError)

            val retried = reloadedQueue.retryJob("job-fmb-001")
            assertEquals(VlmEscalationStatus.PENDING, retried?.status)
            assertNull(retried?.lastError)
            assertEquals(1, retried?.retryCount)

            val completed = reloadedQueue.markStatus(
                id = "job-fmb-001",
                status = VlmEscalationStatus.COMPLETED,
                vlmExtraction = draft.copy(extractionConfidence = 0.96)
            )
            assertEquals(VlmEscalationStatus.COMPLETED, completed?.status)
            assertEquals(0.96, completed?.vlmExtraction?.extractionConfidence ?: 0.0, 0.001)

            val manifestJson = reloadedQueue.exportManifestJson(nowEpochMs = 1700000005000L)
            assertTrue(manifestJson.contains("job-fmb-001"))
            assertTrue(manifestJson.contains("COMPLETED"))

            assertTrue(reloadedQueue.remove("job-fmb-001"))
            assertNull(reloadedQueue.getJob("job-fmb-001"))
            assertFalse(reloadedQueue.remove("job-fmb-001"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
