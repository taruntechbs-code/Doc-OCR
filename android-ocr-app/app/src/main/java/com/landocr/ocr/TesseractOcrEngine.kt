package com.landocr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.ImageQualityReport
import com.landocr.preprocess.RawGrayscaleImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Offline Tamil + English OCR engine backed by Tesseract4Android (`tam+eng` LSTM `tessdata_fast`).
 */
class TesseractOcrEngine(
    private val context: Context,
    private val language: String = "tam+eng"
) : OcrEngine {

    override val engineName: String = "Tesseract4Android ($language LSTM)"
    override val supportedScripts: Set<String> = setOf("ta", "en")

    override suspend fun recognize(
        image: RawGrayscaleImage,
        hint: DocumentHint
    ): OcrResult = recognize(image, hint, qualityReport = null, pageIndex = 0)

    override suspend fun recognize(
        image: RawGrayscaleImage,
        hint: DocumentHint,
        qualityReport: ImageQualityReport?,
        pageIndex: Int
    ): OcrResult = withContext(Dispatchers.Default) {
        val dataPath = TessDataManager.ensureTessDataReady(context.applicationContext)
        val startNs = System.nanoTime()

        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(image.toArgbIntArray(), 0, image.width, 0, 0, image.width, image.height)

        val api = TessBaseAPI()
        var rawText = ""
        val blocks = mutableListOf<OcrBlock>()
        var meanConf = 0f
        var initMs = 0L
        var setImageMs = 0L
        var utf8TextMs = 0L
        var iteratorMs = 0L
        var psmMode = TessBaseAPI.PageSegMode.PSM_AUTO

        try {
            val tInit = System.nanoTime()
            val initialized = api.init(dataPath, language, TessBaseAPI.OEM_LSTM_ONLY)
            initMs = (System.nanoTime() - tInit) / 1_000_000L
            if (!initialized) {
                throw IllegalStateException("TessBaseAPI.init failed for lang=$language at $dataPath")
            }

            psmMode = when (hint) {
                DocumentHint.FMB_SKETCH -> TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                DocumentHint.HANDWRITTEN_NOTE -> TessBaseAPI.PageSegMode.PSM_AUTO
                DocumentHint.PRINTED_FORM_OR_DEED -> TessBaseAPI.PageSegMode.PSM_AUTO
            }
            api.pageSegMode = psmMode

            val tImg = System.nanoTime()
            api.setImage(bitmap)
            setImageMs = (System.nanoTime() - tImg) / 1_000_000L

            val tText = System.nanoTime()
            rawText = api.utF8Text.orEmpty().trim()
            utf8TextMs = (System.nanoTime() - tText) / 1_000_000L

            val tIter = System.nanoTime()
            val iterator = api.resultIterator
            if (iterator != null) {
                try {
                    iterator.begin()
                    val w = image.width.coerceAtLeast(1).toFloat()
                    val h = image.height.coerceAtLeast(1).toFloat()
                    var confSum = 0.0
                    var confCount = 0

                    do {
                        val word = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim()
                        val confPct = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        val box = iterator.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD)

                        if (!word.isNullOrEmpty()) {
                            val normConf = (confPct / 100f).coerceIn(0f, 1f)
                            confSum += normConf
                            confCount++

                            val pixelBox = if (box != null && box.size >= 4) {
                                OcrBoundingBox(box[0], box[1], box[2], box[3])
                            } else {
                                null
                            }
                            val normBox = pixelBox?.let {
                                NormalizedBoundingBox(
                                    left = (it.left / w).coerceIn(0f, 1f),
                                    top = (it.top / h).coerceIn(0f, 1f),
                                    right = (it.right / w).coerceIn(0f, 1f),
                                    bottom = (it.bottom / h).coerceIn(0f, 1f)
                                )
                            }
                            val wordScript = ScriptDetector.analyze(word).classification.name
                            blocks.add(
                                OcrBlock(
                                    text = word,
                                    confidence = normConf,
                                    boundingBox = pixelBox,
                                    normalizedBox = normBox,
                                    script = wordScript
                                )
                            )
                        }
                    } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))

                    meanConf = if (confCount > 0) {
                        (confSum / confCount).toFloat().coerceIn(0f, 1f)
                    } else {
                        (api.meanConfidence() / 100f).coerceIn(0f, 1f)
                    }
                } finally {
                    iterator.delete()
                }
            } else {
                meanConf = (api.meanConfidence() / 100f).coerceIn(0f, 1f)
            }
            iteratorMs = (System.nanoTime() - tIter) / 1_000_000L
        } finally {
            runCatching { api.stop() }
            runCatching { api.clear() }
            runCatching { api.recycle() }
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        Log.d(
            "LandOcrTiming",
            "page=$pageIndex|hint=$hint|psm=$psmMode|size=${image.width}x${image.height}|" +
                "initMs=$initMs|setImageMs=$setImageMs|utf8TextMs=$utf8TextMs|iteratorMs=$iteratorMs|" +
                "blocks=${blocks.size}|totalMs=$elapsedMs"
        )
        val scriptAnalysis = ScriptDetector.analyze(rawText)
        val routing = VlmFallbackRouter.evaluate(
            hint = hint,
            avgConfidence = meanConf,
            scriptAnalysis = scriptAnalysis,
            qualityReport = qualityReport
        )

        OcrResult(
            rawText = rawText,
            blocks = blocks,
            avgConfidence = meanConf,
            scriptDetected = scriptAnalysis.classification.name,
            latencyMs = elapsedMs,
            needsVlmFallback = routing.needsVlmFallback,
            fallbackReasons = routing.fallbackReasons,
            scriptRatios = scriptAnalysis.ratios,
            pageIndex = pageIndex
        )
    }
}
