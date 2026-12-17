package com.landocr.ocr

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrModelsSerializationTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    @Test
    fun `round-trip OcrResult preserves Tamil Unicode and normalized bounding boxes`() {
        val tamilText = "தமிழ்நாடு அரசு — பட்டா எண்: 2407 / Survey No: 205/1A2 (எஸ். அனிதா)"
        val original = OcrResult(
            rawText = tamilText,
            blocks = listOf(
                OcrBlock(
                    text = "பட்டா",
                    confidence = 0.94f,
                    boundingBox = OcrBoundingBox(120, 40, 260, 88),
                    normalizedBox = NormalizedBoundingBox(0.10f, 0.02f, 0.22f, 0.05f),
                    script = ScriptClassification.TAMIL.name
                ),
                OcrBlock(
                    text = "205/1A2",
                    confidence = 0.91f,
                    boundingBox = OcrBoundingBox(300, 40, 460, 88),
                    normalizedBox = NormalizedBoundingBox(0.25f, 0.02f, 0.38f, 0.05f),
                    script = ScriptClassification.LATIN.name
                )
            ),
            avgConfidence = 0.925f,
            scriptDetected = ScriptClassification.MIXED_TAMIL_LATIN.name,
            latencyMs = 412L,
            needsVlmFallback = false,
            fallbackReasons = emptyList(),
            scriptRatios = ScriptRatios(
                tamilRatio = 0.42,
                latinRatio = 0.38,
                digitRatio = 0.12,
                noiseRatio = 0.01,
                nonWhitespaceChars = 54
            ),
            pageIndex = 0
        )

        val encoded = json.encodeToString(original)
        assertTrue(encoded.contains("தமிழ்நாடு"))
        assertTrue(encoded.contains("பட்டா"))
        assertTrue(encoded.contains("MIXED_TAMIL_LATIN"))

        val decoded = json.decodeFromString<OcrResult>(encoded)
        assertEquals(original, decoded)
    }
}
