package com.landocr.e2e

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.landocr.export.BatchBundleCoordinator
import com.landocr.ocr.MultiPageOcrPipeline
import com.landocr.ocr.TesseractOcrEngine
import com.landocr.reconcile.CaseBundleStore
import com.landocr.reconcile.CollateralStatus
import com.landocr.vlm.OfflineEscalationQueue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class EndToEndBundlePipelineTest {

    @Test
    fun fullOfflinePipelineReconcilesStagedBundleOnDevice(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testContext = instrumentation.context
        val targetContext = instrumentation.targetContext.applicationContext

        val sampleFiles = listOf(
            "01_sro_sale_deed_1983_faded_scan.pdf",
            "02_mutated_patta_2025.pdf",
            "03_vao_adangal_tamil_only_2025.png",
            "05_fmb_boundary_sketch_worn.png"
        )

        val cacheDir = File(targetContext.cacheDir, "e2e_samples").apply { mkdirs() }
        val uris = sampleFiles.map { fileName ->
            val outFile = File(cacheDir, fileName)
            if (!outFile.exists() || outFile.length() == 0L) {
                testContext.assets.open("samples/$fileName").use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            Uri.fromFile(outFile)
        }

        val bundleId = "e2e_smoke_bundle"
        val bundleRoot = File(targetContext.filesDir, "e2e_bundles_test").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val queueRoot = File(targetContext.filesDir, "e2e_vlm_queue_test").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val bundleStore = CaseBundleStore(bundleRoot)
        val escalationQueue = OfflineEscalationQueue(queueRoot)
        val engine = TesseractOcrEngine(targetContext)
        val pipeline = MultiPageOcrPipeline(targetContext, engine)

        val startNs = System.nanoTime()
        val result = BatchBundleCoordinator.processBatchUris(
            context = targetContext,
            uris = uris,
            bundleId = bundleId,
            pipeline = pipeline,
            bundleStore = bundleStore,
            escalationQueue = escalationQueue,
            onProgress = { progress ->
                Log.i(TAG, "PROGRESS|${progress.currentIndex}/${progress.totalFiles}|${progress.currentFileName}")
            }
        )
        val totalMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals("All 4 staged files should complete", 4, result.progress.completedFiles.size)
        assertTrue("No batch files should fail: ${result.progress.failedFiles}", result.progress.failedFiles.isEmpty())

        // Verify persisted CaseBundle & Report reload
        val reloaded = bundleStore.loadBundle(bundleId)
        assertNotNull("Persisted CaseBundle should load from disk", reloaded)
        assertTrue("Bundle should contain >= 4 document entries", (reloaded?.documents?.size ?: 0) >= 4)

        // Verify non-eligible verdict on the mixed/entangled docs
        val status = result.report.readinessAssessment.collateralStatus
        assertTrue(
            "Expected HOLD or REJECT on 4-doc entangled subset, got $status",
            status == CollateralStatus.COLLATERAL_HOLD || status == CollateralStatus.COLLATERAL_REJECT
        )

        // Verify Tamil + English bilingual summary & legal disclaimer
        assertTrue("headlineEn must not be blank", result.summary.headlineEn.isNotBlank())
        assertTrue(
            "headlineTa must contain Tamil Unicode",
            result.summary.headlineTa.any { it.code in 0x0B80..0x0BFF }
        )
        assertTrue("Legal disclaimer must be present", result.summary.legalDisclaimerEn.contains("not legal advice", ignoreCase = true))
        assertTrue("coHeirShareText must not be blank", result.summary.coHeirShareText.isNotBlank())

        // Verify TemenosCollateralBridge JSON parses cleanly and contains required contract keys
        val temenosJsonStr = bundleStore.exportTemenosJson(result.report.temenosCollateralBridge)
        val parsedTemenos = Json.parseToJsonElement(temenosJsonStr).jsonObject
        assertTrue("Missing bridgeVersion", "bridgeVersion" in parsedTemenos)
        assertTrue("Missing collateralAssessment", "collateralAssessment" in parsedTemenos)
        assertTrue("Missing collateralCureChecklist", "collateralCureChecklist" in parsedTemenos)

        // Verify VLM queue captured escalated documents (e.g. VAO Adangal + worn FMB)
        val queuedJobs = escalationQueue.listJobs()
        assertTrue("Expected >= 2 VLM escalation jobs queued offline", queuedJobs.size >= 2)

        Log.i(
            TAG,
            "E2E_DONE|totalMs=$totalMs|docs=${reloaded?.documents?.size}|status=$status|score=${result.report.readinessAssessment.bankabilityScore}|discrepancies=${result.report.discrepancies.size}|vlmJobs=${queuedJobs.size}"
        )
    }

    companion object {
        private const val TAG = "LandOcrE2E"
    }
}
