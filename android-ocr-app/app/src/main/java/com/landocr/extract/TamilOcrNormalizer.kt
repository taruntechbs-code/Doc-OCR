package com.landocr.extract

/**
 * Pure-JVM normalizer for bilingual Tamil + English Tesseract OCR output.
 * Preserves the original raw text untouched for provenance and returns a
 * cleaned canonical view for deterministic classification and regex extraction.
 */
object TamilOcrNormalizer {

    private val INVISIBLE_FORMATTERS = Regex("[\u200C\u200D\uFEFF\u00AD]")
    private val DASH_CHARS = Regex("[\u2013\u2014\u2212]")
    private val SINGLE_QUOTES = Regex("[‘’]")
    private val DOUBLE_QUOTES = Regex("[“”]")
    private val HORIZONTAL_WS = Regex("[ \\t]+")

    private val CONFUSION_RULES: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        Regex("\\b81/18\\s+SKETCH\\b") to { "FMB SKETCH" },
        Regex("\\b0\\.5\\.\\s*No\\.") to { "O.S. No." },
        Regex("\\b0\\.5\\.\\s*184") to { "O.S. 184" },
        Regex("\\b(?:0௦|Do:?|00)\\s+No\\.?") to { "Doc No." },
        Regex("\\b01\\s+14௦\\b") to { "Cert No" },
        Regex("\\bSurvey\\s+14௦\\b") to { "Survey No" },
        Regex("\\b580\\s+([A-Z]{4,})") to { m -> "SRO ${m.groupValues[1]}" },
        Regex("\\bActes\\b") to { "Acres" },
        Regex("(?:சனெட்|சென்ப்|சணெட்)") to { "சென்ட்" },
        Regex("பத்இரம்") to { "பத்திரம்" },
        Regex("பஇவு") to { "பதிவு" },
        Regex("இராமம்") to { "கிராமம்" },
        Regex("இருவள்ளூர்") to { "திருவள்ளூர்" },
        Regex("இழக்கு") to { "கிழக்கு" },
        Regex("௪\\.எண்") to { "ச.எண்" },
        Regex("(?:SdJ-|54/-|54\\]|Sal-)") to { "Sd/-" },
        Regex("(?<=\\d)/&") to { "/A" },
        Regex("(?<=\\d)&(?=\\s|$|\\))") to { "A" }
    )

    data class NormalizationResult(
        val rawText: String,
        val normalizedText: String
    )

    fun normalizeWithProvenance(rawText: String): NormalizationResult =
        NormalizationResult(rawText = rawText, normalizedText = normalize(rawText))

    fun normalize(rawText: String): String {
        var text = rawText
            .replace(INVISIBLE_FORMATTERS, "")
            .replace(DASH_CHARS, "-")
            .replace(SINGLE_QUOTES, "'")
            .replace(DOUBLE_QUOTES, "\"")

        for ((pattern, replacer) in CONFUSION_RULES) {
            text = pattern.replace(text, replacer)
        }

        return text
            .lines()
            .joinToString("\n") { line ->
                line.replace(HORIZONTAL_WS, " ").trim()
            }
            .trim()
    }
}
