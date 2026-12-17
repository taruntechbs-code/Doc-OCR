package com.landocr.vlm

import android.content.Context
import android.graphics.Bitmap
import com.landocr.model.GeminiDocumentExtraction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Thread-safe, offline-first persistent JSON queue stored under `filesDir/vlm_queue/`.
 * Uses pure-JVM `File` APIs so unit tests run directly on a temporary directory.
 */
class OfflineEscalationQueue(private val queueRootDir: File) {

    private val jobsDir = File(queueRootDir, "jobs")
    private val imagesDir = File(queueRootDir, "images")
    private val lock = Any()

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    init {
        jobsDir.mkdirs()
        imagesDir.mkdirs()
    }

    fun enqueue(
        sourceFile: String,
        pageIndex: Int,
        rawOcrText: String,
        draftExtraction: GeminiDocumentExtraction?,
        fallbackReasons: List<String>,
        docTypeHint: String,
        jpegImageBytes: ByteArray? = null,
        id: String = UUID.randomUUID().toString(),
        createdAtEpochMs: Long = System.currentTimeMillis()
    ): VlmEscalationJob = synchronized(lock) {
        jobsDir.mkdirs()
        imagesDir.mkdirs()

        var savedImagePath: String? = null
        if (jpegImageBytes != null && jpegImageBytes.isNotEmpty()) {
            val imgFile = File(imagesDir, "$id.jpg")
            writeAtomicBytes(imgFile, jpegImageBytes)
            savedImagePath = imgFile.absolutePath
        }

        val job = VlmEscalationJob(
            id = id,
            sourceFile = sourceFile,
            pageIndex = pageIndex,
            imagePath = savedImagePath,
            rawOcrText = rawOcrText,
            draftExtraction = draftExtraction,
            fallbackReasons = fallbackReasons,
            docTypeHint = docTypeHint,
            status = VlmEscalationStatus.PENDING,
            retryCount = 0,
            lastError = null,
            createdAtEpochMs = createdAtEpochMs,
            vlmExtraction = null
        )
        writeAtomicText(jobFile(id), json.encodeToString(job))
        job
    }

    fun enqueueWithBitmap(
        sourceFile: String,
        pageIndex: Int,
        rawOcrText: String,
        draftExtraction: GeminiDocumentExtraction?,
        fallbackReasons: List<String>,
        docTypeHint: String,
        bitmap: Bitmap?
    ): VlmEscalationJob {
        val jpegBytes = bitmap?.let { encodeScaledJpeg(it, maxSidePx = 1600, quality = 82) }
        return enqueue(
            sourceFile = sourceFile,
            pageIndex = pageIndex,
            rawOcrText = rawOcrText,
            draftExtraction = draftExtraction,
            fallbackReasons = fallbackReasons,
            docTypeHint = docTypeHint,
            jpegImageBytes = jpegBytes
        )
    }

    fun listJobs(): List<VlmEscalationJob> = synchronized(lock) {
        if (!jobsDir.exists()) return emptyList()
        jobsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<VlmEscalationJob>(file.readText(Charsets.UTF_8)) }
                    .getOrNull()
            }
            ?.sortedBy { it.createdAtEpochMs }
            ?: emptyList()
    }

    fun getJob(id: String): VlmEscalationJob? = synchronized(lock) {
        val file = jobFile(id)
        if (!file.exists()) return null
        runCatching { json.decodeFromString<VlmEscalationJob>(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun pendingCount(): Int = listJobs().count { it.status == VlmEscalationStatus.PENDING }

    fun markStatus(
        id: String,
        status: VlmEscalationStatus,
        lastError: String? = null,
        vlmExtraction: GeminiDocumentExtraction? = null
    ): VlmEscalationJob? = synchronized(lock) {
        val current = getJob(id) ?: return null
        val updated = current.copy(
            status = status,
            lastError = lastError,
            vlmExtraction = vlmExtraction ?: current.vlmExtraction
        )
        writeAtomicText(jobFile(id), json.encodeToString(updated))
        updated
    }

    fun markFailed(id: String, error: String): VlmEscalationJob? = synchronized(lock) {
        val current = getJob(id) ?: return null
        val updated = current.copy(
            status = VlmEscalationStatus.FAILED,
            retryCount = current.retryCount + 1,
            lastError = error
        )
        writeAtomicText(jobFile(id), json.encodeToString(updated))
        updated
    }

    fun retryJob(id: String): VlmEscalationJob? = synchronized(lock) {
        val current = getJob(id) ?: return null
        val updated = current.copy(
            status = VlmEscalationStatus.PENDING,
            lastError = null
        )
        writeAtomicText(jobFile(id), json.encodeToString(updated))
        updated
    }

    fun remove(id: String): Boolean = synchronized(lock) {
        val job = getJob(id)
        job?.imagePath?.let { path ->
            runCatching { File(path).delete() }
        }
        val file = jobFile(id)
        if (file.exists()) file.delete() else false
    }

    fun exportManifestJson(nowEpochMs: Long = System.currentTimeMillis()): String {
        val all = listJobs()
        val manifest = EscalationQueueManifest(
            exportedAtEpochMs = nowEpochMs,
            totalJobs = all.size,
            pendingCount = all.count { it.status == VlmEscalationStatus.PENDING },
            jobs = all
        )
        return json.encodeToString(manifest)
    }

    private fun jobFile(id: String): File = File(jobsDir, "$id.json")

    private fun writeAtomicText(target: File, content: String) {
        writeAtomicBytes(target, content.toByteArray(Charsets.UTF_8))
    }

    private fun writeAtomicBytes(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        fun forContext(context: Context): OfflineEscalationQueue =
            OfflineEscalationQueue(File(context.filesDir, "vlm_queue"))

        fun encodeScaledJpeg(bitmap: Bitmap, maxSidePx: Int = 1600, quality: Int = 82): ByteArray {
            val maxDim = max(bitmap.width, bitmap.height)
            val scaled = if (maxDim > maxSidePx) {
                val ratio = maxSidePx.toDouble() / maxDim.toDouble()
                val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
                val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, w, h, true)
            } else {
                bitmap
            }
            return try {
                ByteArrayOutputStream().use { baos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    baos.toByteArray()
                }
            } finally {
                if (scaled !== bitmap && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        }
    }
}
