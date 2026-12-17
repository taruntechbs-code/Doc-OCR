package com.landocr.ocr

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Thread-safe one-time atomic asset copier ensuring `tam.traineddata` and `eng.traineddata`
 * are present and size-verified in `context.filesDir/tessdata/`.
 */
object TessDataManager {

    private const val TESSDATA_DIR_NAME = "tessdata"
    private val REQUIRED_MODELS = mapOf(
        "tam.traineddata" to 3_237_963L,
        "eng.traineddata" to 4_113_088L
    )

    private val copyMutex = Mutex()

    /**
     * Ensures all `tessdata` assets exist under `filesDir/tessdata/` and returns the parent
     * data path (`context.filesDir.absolutePath`) expected by `TessBaseAPI.init(datapath, lang)`.
     */
    suspend fun ensureTessDataReady(context: Context): String = withContext(Dispatchers.IO) {
        val baseDir = context.filesDir
        val tessDir = File(baseDir, TESSDATA_DIR_NAME)

        copyMutex.withLock {
            if (!tessDir.exists() && !tessDir.mkdirs()) {
                throw IllegalStateException("Failed to create tessdata directory at ${tessDir.absolutePath}")
            }

            val assetManager = context.assets
            for ((fileName, expectedBytes) in REQUIRED_MODELS) {
                val targetFile = File(tessDir, fileName)
                if (targetFile.exists() && targetFile.length() == expectedBytes) {
                    continue
                }

                val tmpFile = File(tessDir, "$fileName.tmp")
                if (tmpFile.exists()) tmpFile.delete()

                var copiedBytes = 0L
                assetManager.open("$TESSDATA_DIR_NAME/$fileName").use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copiedBytes += read
                        }
                        output.fd.sync()
                    }
                }

                if (copiedBytes != expectedBytes || tmpFile.length() != expectedBytes) {
                    tmpFile.delete()
                    throw IllegalStateException(
                        "Corrupted tessdata asset $fileName: expected $expectedBytes bytes, copied $copiedBytes"
                    )
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.delete()
                    throw IllegalStateException("Atomic rename failed for ${targetFile.absolutePath}")
                }
            }
        }
        baseDir.absolutePath
    }
}
