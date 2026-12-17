package com.landocr.ocr

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import com.landocr.preprocess.DocumentHint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class OnDeviceOcrSmokeTest {

    private data class SampleSpec(
        val fileName: String,
        val isPdf: Boolean,
        val hint: DocumentHint
    )

    @Test
    fun benchmarkFourStagedLandRecordsOnPhysicalArm64Device() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testContext = instrumentation.context
        val targetContext = instrumentation.targetContext.applicationContext

        // Force a true cold start of TessDataManager asset extraction + native TessBaseAPI load.
        val tessDir = File(targetContext.filesDir, "tessdata")
        if (tessDir.exists()) {
            tessDir.deleteRecursively()
        }

        val copyStartNs = System.nanoTime()
        val dataPath = TessDataManager.ensureTessDataReady(targetContext)
        val copyMs = (System.nanoTime() - copyStartNs) / 1_000_000L

        val initStartNs = System.nanoTime()
        val probeApi = TessBaseAPI()
        val initOk = try {
            probeApi.init(dataPath, "tam+eng", TessBaseAPI.OEM_LSTM_ONLY)
        } finally {
            runCatching { probeApi.stop() }
            runCatching { probeApi.clear() }
            runCatching { probeApi.recycle() }
        }
        val engineInitMs = (System.nanoTime() - initStartNs) / 1_000_000L
        val coldInitMs = copyMs + engineInitMs

        assertTrue("TessBaseAPI.init failed for tam+eng at $dataPath", initOk)
        Log.i(
            TAG,
            "COLD_INIT|copyMs=$copyMs|engineInitMs=$engineInitMs|coldInitMs=$coldInitMs|dataPath=$dataPath"
        )

        val engine = TesseractOcrEngine(targetContext)
        val pipeline = MultiPageOcrPipeline(targetContext, engine)

        val samples = listOf(
            SampleSpec("02_mutated_patta_2025.pdf", isPdf = true, hint = DocumentHint.PRINTED_FORM_OR_DEED),
            SampleSpec("01_sro_sale_deed_1983_faded_scan.pdf", isPdf = true, hint = DocumentHint.PRINTED_FORM_OR_DEED),
            SampleSpec("03_vao_adangal_tamil_only_2025.png", isPdf = false, hint = DocumentHint.HANDWRITTEN_NOTE),
            SampleSpec("05_fmb_boundary_sketch_worn.png", isPdf = false, hint = DocumentHint.FMB_SKETCH)
        )

        val resultsByName = mutableMapOf<String, DocumentOcrResult>()
        val stagedDir = File(targetContext.cacheDir, "bench_samples").apply { mkdirs() }

        for (spec in samples) {
            val localFile = resolveSampleFile(testContext, targetContext, stagedDir, spec.fileName)
            val uri = Uri.fromFile(localFile)

            val wallStartNs = System.nanoTime()
            val result = if (spec.isPdf) {
                pipeline.runOnPdfUri(uri, spec.fileName, spec.hint)
            } else {
                pipeline.runOnImageUri(uri, spec.fileName, spec.hint)
            }
            val wallMs = ((System.nanoTime() - wallStartNs) / 1_000_000L).coerceAtLeast(0L)
            val ocrMs = result.totalLatencyMs
            val preprocessMs = (wallMs - ocrMs).coerceAtLeast(0L)

            resultsByName[spec.fileName] = result

            val snippet = result.combinedText
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(120)
            val reasons = if (result.fallbackReasons.isEmpty()) {
                "NONE"
            } else {
                result.fallbackReasons.joinToString("; ")
            }

            Log.i(
                TAG,
                "DOC|file=${spec.fileName}|pages=${result.pageCount}|coldInitMs=$coldInitMs|" +
                    "preprocessMs=$preprocessMs|ocrMs=$ocrMs|avgConfidence=${"%.4f".format(result.avgConfidence)}|" +
                    "scriptDetected=${result.scriptDetected}|needsVlmFallback=${result.needsVlmFallback}|" +
                    "fallbackReasons=$reasons|snippet=$snippet"
            )
        }

        // Assertions from Phase 2 Part B verification plan
        val patta = resultsByName.getValue("02_mutated_patta_2025.pdf")
        assertTrue("Patta text should not be empty", patta.combinedText.isNotBlank())
        assertTrue(
            "Patta should contain Tamil Unicode characters, got: ${patta.combinedText.take(120)}",
            patta.combinedText.any { it.code in 0x0B80..0x0BFF }
        )
        assertTrue(
            "Patta should contain Latin characters, got: ${patta.combinedText.take(120)}",
            patta.combinedText.any { it in 'A'..'Z' || it in 'a'..'z' }
        )
        assertEquals(
            "Patta scriptDetected should be MIXED_TAMIL_LATIN",
            ScriptClassification.MIXED_TAMIL_LATIN.name,
            patta.scriptDetected
        )
        assertTrue(
            "Patta avgConfidence (${patta.avgConfidence}) should be >= 0.70f",
            patta.avgConfidence >= 0.70f
        )
        assertFalse(
            "Patta should not trigger VLM fallback, reasons=${patta.fallbackReasons}",
            patta.needsVlmFallback
        )

        val saleDeed1983 = resultsByName.getValue("01_sro_sale_deed_1983_faded_scan.pdf")
        assertTrue("1983 sale deed text should not be empty", saleDeed1983.combinedText.isNotBlank())
        assertTrue("1983 sale deed should process >= 1 page", saleDeed1983.pageCount >= 1)

        val adangal = resultsByName.getValue("03_vao_adangal_tamil_only_2025.png")
        assertTrue(
            "VAO Adangal should detect Tamil Unicode characters",
            adangal.combinedText.any { it.code in 0x0B80..0x0BFF }
        )
        assertTrue("VAO Adangal should trigger VLM fallback", adangal.needsVlmFallback)

        val fmb = resultsByName.getValue("05_fmb_boundary_sketch_worn.png")
        assertTrue("FMB sketch should trigger VLM fallback", fmb.needsVlmFallback)
    }

    private fun resolveSampleFile(
        testContext: Context,
        targetContext: Context,
        cacheSamplesDir: File,
        fileName: String
    ): File {
        val extFile = File(targetContext.getExternalFilesDir("samples"), fileName)
        if (extFile.exists() && extFile.length() > 0L) {
            return extFile
        }
        val outFile = File(cacheSamplesDir, fileName)
        if (!outFile.exists() || outFile.length() == 0L) {
            testContext.assets.open("samples/$fileName").use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return outFile
    }

    companion object {
        private const val TAG = "LandOcrBench"
    }
}
