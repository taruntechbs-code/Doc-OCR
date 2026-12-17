package com.landocr.ocr

data class ScriptAnalysis(
    val classification: ScriptClassification,
    val ratios: ScriptRatios
)

/**
 * Pure-JVM Unicode script and symbol-noise analyzer for Tamil (U+0B80..U+0BFF) + Latin OCR output.
 */
object ScriptDetector {

    private val COMMON_PUNCTUATION = setOf(
        '.', ',', '-', '/', ':', ';', '(', ')', '\'', '"', '%', '&',
        '@', '#', '+', '=', '*', '[', ']', '{', '}', '!', '?', '_', '\\', '|'
    )

    fun analyze(text: String): ScriptAnalysis {
        var tamil = 0
        var latin = 0
        var digits = 0
        var punct = 0
        var noise = 0

        for (ch in text) {
            if (ch.isWhitespace()) continue
            val code = ch.code
            when {
                code in 0x0B80..0x0BFF -> tamil++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latin++
                ch in '0'..'9' -> digits++
                ch in COMMON_PUNCTUATION -> punct++
                else -> noise++
            }
        }

        val nonWs = tamil + latin + digits + punct + noise
        val denom = nonWs.coerceAtLeast(1).toDouble()
        val alphaTotal = tamil + latin

        val classification = if (alphaTotal == 0) {
            ScriptClassification.UNKNOWN
        } else {
            val taAlpha = tamil.toDouble() / alphaTotal.toDouble()
            val laAlpha = latin.toDouble() / alphaTotal.toDouble()
            when {
                taAlpha >= 0.75 -> ScriptClassification.TAMIL
                laAlpha >= 0.75 -> ScriptClassification.LATIN
                taAlpha >= 0.10 && laAlpha >= 0.10 -> ScriptClassification.MIXED_TAMIL_LATIN
                taAlpha > laAlpha -> ScriptClassification.TAMIL
                else -> ScriptClassification.LATIN
            }
        }

        return ScriptAnalysis(
            classification = classification,
            ratios = ScriptRatios(
                tamilRatio = tamil.toDouble() / denom,
                latinRatio = latin.toDouble() / denom,
                digitRatio = digits.toDouble() / denom,
                noiseRatio = noise.toDouble() / denom,
                nonWhitespaceChars = nonWs
            )
        )
    }
}
