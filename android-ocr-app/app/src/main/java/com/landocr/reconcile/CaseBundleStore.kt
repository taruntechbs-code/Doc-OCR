package com.landocr.reconcile

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Thread-safe atomic JSON persistence for case bundles and reconciliation reports
 * under `context.filesDir/bundles/`.
 */
class CaseBundleStore(private val bundlesRootDir: File) {

    private val lock = Any()
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    init {
        bundlesRootDir.mkdirs()
    }

    fun listBundles(): List<CaseBundle> = synchronized(lock) {
        if (!bundlesRootDir.exists()) return emptyList()
        bundlesRootDir.listFiles { f -> f.isFile && f.name.endsWith(".bundle.json") }
            ?.mapNotNull { f ->
                runCatching { json.decodeFromString<CaseBundle>(f.readText(Charsets.UTF_8)) }.getOrNull()
            }
            ?.sortedByDescending { it.createdAtEpochMs }
            ?: emptyList()
    }

    fun loadBundle(bundleId: String): CaseBundle? = synchronized(lock) {
        val file = bundleFile(bundleId)
        if (!file.exists()) return null
        runCatching { json.decodeFromString<CaseBundle>(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun saveBundle(bundle: CaseBundle): CaseBundle = synchronized(lock) {
        bundlesRootDir.mkdirs()
        writeAtomicText(bundleFile(bundle.bundleId), json.encodeToString(bundle))
        bundle
    }

    fun addDocumentEntry(bundleId: String, entry: BundleDocumentEntry): CaseBundle = synchronized(lock) {
        val existing = loadBundle(bundleId) ?: CaseBundle(bundleId = bundleId)
        val updatedDocs = existing.documents.filterNot {
            it.sourceFile == entry.sourceFile && it.extraction.documentType == entry.extraction.documentType
        } + entry
        saveBundle(existing.copy(documents = updatedDocs))
    }

    fun removeBundle(bundleId: String): Boolean = synchronized(lock) {
        val bFile = bundleFile(bundleId)
        val rFile = reportFile(bundleId)
        val tFile = temenosFile(bundleId)
        var deleted = false
        if (bFile.exists()) deleted = bFile.delete() || deleted
        if (rFile.exists()) deleted = rFile.delete() || deleted
        if (tFile.exists()) deleted = tFile.delete() || deleted
        deleted
    }

    fun saveReport(report: BundleReconciliationReport): File = synchronized(lock) {
        bundlesRootDir.mkdirs()
        val rFile = reportFile(report.bundleId)
        val tFile = temenosFile(report.bundleId)
        writeAtomicText(rFile, json.encodeToString(report))
        writeAtomicText(tFile, json.encodeToString(report.temenosCollateralBridge))
        rFile
    }

    fun exportReportJson(report: BundleReconciliationReport): String = json.encodeToString(report)

    fun exportTemenosJson(bridge: TemenosCollateralBridge): String = json.encodeToString(bridge)

    private fun bundleFile(bundleId: String): File = File(bundlesRootDir, "${sanitizeId(bundleId)}.bundle.json")
    private fun reportFile(bundleId: String): File = File(bundlesRootDir, "${sanitizeId(bundleId)}.report.json")
    private fun temenosFile(bundleId: String): File = File(bundlesRootDir, "${sanitizeId(bundleId)}.temenos.json")

    private fun sanitizeId(id: String): String = id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")

    private fun writeAtomicText(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        fun forContext(context: Context): CaseBundleStore =
            CaseBundleStore(File(context.filesDir, "bundles"))
    }
}
