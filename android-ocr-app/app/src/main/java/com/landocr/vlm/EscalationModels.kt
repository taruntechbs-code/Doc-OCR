package com.landocr.vlm

import com.landocr.model.GeminiDocumentExtraction
import kotlinx.serialization.Serializable

@Serializable
enum class VlmEscalationStatus {
    PENDING,
    UPLOADING,
    COMPLETED,
    FAILED
}

@Serializable
data class VlmEscalationJob(
    val id: String,
    val sourceFile: String,
    val pageIndex: Int = 0,
    val imagePath: String? = null,
    val rawOcrText: String,
    val draftExtraction: GeminiDocumentExtraction? = null,
    val fallbackReasons: List<String> = emptyList(),
    val docTypeHint: String,
    val status: VlmEscalationStatus = VlmEscalationStatus.PENDING,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtEpochMs: Long,
    val vlmExtraction: GeminiDocumentExtraction? = null
)

@Serializable
data class EscalationQueueManifest(
    val exportedAtEpochMs: Long,
    val totalJobs: Int,
    val pendingCount: Int,
    val jobs: List<VlmEscalationJob>
)
