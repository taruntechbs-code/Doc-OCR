package com.landocr.extract

import com.landocr.model.BoundariesNsew
import com.landocr.model.DocumentType
import com.landocr.model.EncumbranceEntry
import com.landocr.model.ExtentInfo
import com.landocr.model.ExtractedFields
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.model.PartyInfo
import com.landocr.ocr.DocumentOcrResult
import com.landocr.ocr.ScriptDetector
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToLong

@Serializable
enum class ExtractionSource {
    ON_DEVICE_RULE,
    HYBRID_VLM
}

@Serializable
data class DocumentExtractionBundle(
    val sourceFile: String,
    val extractionSource: ExtractionSource,
    val needsVlmEscalation: Boolean,
    val fallbackReasons: List<String>,
    val segments: List<ClassifiedSegment>,
    val extractions: List<GeminiDocumentExtraction>
) {
    fun toJson(prettyPrint: Boolean = true): String {
        val formatter = Json {
            this.prettyPrint = prettyPrint
            encodeDefaults = true
        }
        return formatter.encodeToString(this)
    }
}

/**
 * Pure-JVM deterministic rule-based extractor mapping Tamil + English OCR output
 * onto 1:1 [GeminiDocumentExtraction] payloads matching `gemini_document_extraction.schema.json`.
 */
object DeterministicFieldExtractor {

    private val NON_BOUNDARY_PREFIX_RE = Regex(
        "^(?:வடக்கு|தெற்கு|கிழக்கு|மேற்கு|North|South|East|West)\\b",
        RegexOption.IGNORE_CASE
    )

    private val DATE_PATTERNS = listOf(
        Regex("(?:Dated?|Issued|Signed On)\\s*[:\\-]?\\s*(\\d{2}[-/]\\d{2}[-/]\\d{4})", RegexOption.IGNORE_CASE),
        Regex("நாள்[^:\\n]*[:\\-]\\s*(\\d{2}[-/]\\d{2}[-/]\\d{4})"),
        Regex("Date\\s*[:\\-]?\\s*(\\d{2}[-/]\\d{2}[-/]\\d{4})", RegexOption.IGNORE_CASE)
    )

    private val ANOMALY_RULES: List<Pair<Regex, String>> = listOf(
        Regex("deceased|died on|காலஞ்சென்ற|இறந்தார்", RegexOption.IGNORE_CASE) to
            "Recorded owner / pattadar reported deceased",
        Regex("no legal heir mutation|வாரிசு மாற்றம் இல்லை|unmutated", RegexOption.IGNORE_CASE) to
            "Patta mutation to legal heirs pending / unmutated",
        Regex("oral family split|வாய்மொழிப்?\\s*பிரிவினை|வாய்மொழியாகப்?", RegexOption.IGNORE_CASE) to
            "Oral / unregistered family partition noted",
        Regex("unregistered|not registered|none produced in vao|பாகப்பிரிவினை.*இல்லை", RegexOption.IGNORE_CASE) to
            "No registered partition deed recorded",
        Regex("no discharge|தீர்வு ரசீது.*இல்லை", RegexOption.IGNORE_CASE) to
            "Undischarged mortgage encumbrance active",
        Regex("no revocation|ரத்து பதிவு இல்லை", RegexOption.IGNORE_CASE) to
            "Active unrevoked General Power of Attorney",
        Regex("o\\.s\\.\\s*(?:no\\.?)?\\s*\\d+/\\d{4}|permanent injunction|rival claim|sub-judice", RegexOption.IGNORE_CASE) to
            "Pending civil suit / rival ownership claim",
        Regex("private lending|hand-loan|deed-custody|36%", RegexOption.IGNORE_CASE) to
            "Informal private moneylender notice holding deed custody",
        Regex("photocopy only|original not yet submitted", RegexOption.IGNORE_CASE) to
            "Original parent title deed missing (photocopy only)",
        Regex("varisu.*missing|varisu certificate", RegexOption.IGNORE_CASE) to
            "Legal heirship (Varisu) certificate required"
    )

    fun extractBundle(
        ocrResult: DocumentOcrResult,
        sourceFile: String = ocrResult.sourceLabel
    ): DocumentExtractionBundle {
        val segments = DocumentTypeClassifier.classifyDocument(ocrResult)
        val extractions = segments.map { seg ->
            extractSingle(
                sourceFile = sourceFile,
                docType = seg.primaryType,
                normalizedText = seg.normalizedText,
                ocrConfidence = ocrResult.avgConfidence
            )
        }
        return DocumentExtractionBundle(
            sourceFile = sourceFile,
            extractionSource = ExtractionSource.ON_DEVICE_RULE,
            needsVlmEscalation = ocrResult.needsVlmFallback,
            fallbackReasons = ocrResult.fallbackReasons,
            segments = segments,
            extractions = extractions
        )
    }

    fun extractSingle(
        sourceFile: String,
        docType: DocumentType,
        rawOrNormalizedText: String,
        ocrConfidence: Float
    ): GeminiDocumentExtraction = extractSingle(
        sourceFile = sourceFile,
        docType = docType,
        normalizedText = TamilOcrNormalizer.normalize(rawOrNormalizedText),
        ocrConfidence = ocrConfidence,
        alreadyNormalized = true
    )

    private fun extractSingle(
        sourceFile: String,
        docType: DocumentType,
        normalizedText: String,
        ocrConfidence: Float,
        @Suppress("UNUSED_PARAMETER") alreadyNormalized: Boolean = true
    ): GeminiDocumentExtraction {
        val lines = normalizedText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val script = ScriptDetector.analyze(normalizedText)
        val languages = buildList {
            if (script.ratios.tamilRatio > 0.015) add("ta")
            if (script.ratios.latinRatio > 0.015) add("en")
            if (isEmpty()) add("en")
        }

        val documentNumber = extractDocumentNumber(docType, lines, normalizedText)
        val registrationDate = extractDate(normalizedText)
        val sroName = extractSroName(normalizedText)
        val pattaNumber = extractPattaNumber(docType, normalizedText)
        val (surveys, oldSurveys, resurveys) = extractSurveys(docType, lines)
        val extent = extractExtent(normalizedText)
        val boundaries = extractBoundaries(normalizedText)
        val parties = extractParties(docType, normalizedText)
        val encumbrances = if (docType == DocumentType.ENCUMBRANCE_CERTIFICATE) {
            extractEncumbranceEntries(normalizedText)
        } else {
            emptyList()
        }

        val anomalies = ANOMALY_RULES.mapNotNull { (pattern, message) ->
            if (pattern.containsMatchIn(normalizedText)) message else null
        }.distinct()

        val marginNotes = lines.filter { ln ->
            Regex("^(?:VAO குறிப்பு|VAO ஆய்வு|FIELD NOTE|குறிப்பு / Note|அங்க&காரமற்ற)", RegexOption.IGNORE_CASE)
                .containsMatchIn(ln)
        }

        val populatedCount = listOf(
            documentNumber != null,
            registrationDate != null,
            sroName != null,
            pattaNumber != null,
            surveys.isNotEmpty() || oldSurveys.isNotEmpty() || resurveys.isNotEmpty(),
            extent != null,
            parties.isNotEmpty(),
            boundaries != null,
            encumbrances.isNotEmpty()
        ).count { it }

        val completeness = (populatedCount / 5.0).coerceAtMost(1.0)
        val confidence = ((0.65 * ocrConfidence.toDouble() + 0.35 * completeness) * 1000.0)
            .roundToLong() / 1000.0

        return GeminiDocumentExtraction(
            sourceFile = sourceFile,
            documentType = docType,
            languageDetected = languages,
            extractedFields = ExtractedFields(
                documentNumber = documentNumber,
                registrationDate = registrationDate,
                sroName = sroName,
                pattaNumber = pattaNumber,
                surveyNumbers = surveys,
                oldSurveyNumbers = oldSurveys,
                resurveyNumbers = resurveys,
                extent = extent,
                parties = parties,
                boundariesNsew = boundaries,
                encumbranceEntries = encumbrances,
                handwrittenMarginNotes = marginNotes
            ),
            anomaliesObserved = anomalies,
            extractionConfidence = confidence.coerceIn(0.0, 1.0)
        )
    }

    private fun extractDocumentNumber(
        docType: DocumentType,
        lines: List<String>,
        normalizedText: String
    ): String? {
        if (docType == DocumentType.PATTA_CHITTA) {
            return Regex("Ref\\.?\\s*[:\\-]?\\s*(TN-PAT-[A-Z0-9\\-]+)", RegexOption.IGNORE_CASE)
                .find(normalizedText)?.groupValues?.get(1)
        }

        val headerText = lines.take(18).joinToString("\n")
        val patterns = listOf(
            Regex("ஆவண எண்[^:\\n]*:\\s*(\\d+/\\d{4})"),
            Regex("Doc(?:ument)?\\s*No\\.?\\)?\\s*[:\\-]\\s*(\\d+/\\d{4})", RegexOption.IGNORE_CASE),
            Regex("O\\.S\\.\\s*(?:No\\.?\\s*)?(\\d+/\\d{4})", RegexOption.IGNORE_CASE),
            Regex("Reg\\.?\\s*No\\.?\\s*[:\\-]?\\s*([A-Z0-9\\-/]{5,})", RegexOption.IGNORE_CASE),
            Regex("Cert\\s*No\\.?\\)?\\s*[:\\-]?\\s*([A-Z0-9/\\-]{6,})", RegexOption.IGNORE_CASE),
            Regex("Ref\\.?\\s*[:\\-]?\\s*([A-Z0-9/\\-]{6,})", RegexOption.IGNORE_CASE),
            Regex("Na\\.Ka\\.?\\s*([A-Z0-9/]+)", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            p.find(headerText)?.let { return it.groupValues[1].trim(' ', '.', ';', ',') }
        }
        for (p in patterns) {
            p.find(normalizedText)?.let { return it.groupValues[1].trim(' ', '.', ';', ',') }
        }
        return null
    }

    private fun extractDate(normalizedText: String): String? {
        for (p in DATE_PATTERNS) {
            val m = p.find(normalizedText)
            if (m != null) return m.groupValues[1].replace('/', '-')
        }
        return null
    }

    private fun extractSroName(normalizedText: String): String? {
        val m = Regex("\\bSRO\\s+([A-Z][a-zA-Z]{2,})\\b").find(normalizedText) ?: return null
        val place = m.groupValues[1]
        if (place.equals("office", ignoreCase = true) || place.equals("records", ignoreCase = true)) {
            return null
        }
        return "SRO ${place.lowercase().replaceFirstChar { it.uppercase() }}"
    }

    private fun extractPattaNumber(docType: DocumentType, normalizedText: String): String? {
        Regex("Patta\\s*No\\.?\\s*[:\\-/]?\\s*(\\d{1,6})\\b", RegexOption.IGNORE_CASE)
            .find(normalizedText)?.let { return it.groupValues[1] }

        Regex("TN-PAT-\\d{4}-(\\d{1,6})-", RegexOption.IGNORE_CASE)
            .find(normalizedText)?.let { return it.groupValues[1] }

        if (docType == DocumentType.VAO_ADANGAL) {
            Regex("\\b\\d+/\\d+[A-Za-z]?\\s+(\\d{2,5})\\b")
                .find(normalizedText)?.let { return it.groupValues[1] }
        }

        Regex("பட்டா\\s*(?:எண்)?\\s*[:\\-/]?\\s*(\\d{2,6})\\b")
            .find(normalizedText)?.let { return it.groupValues[1] }

        return null
    }

    private fun extractSurveys(
        docType: DocumentType,
        lines: List<String>
    ): Triple<List<String>, List<String>, List<String>> {
        val nonBoundaryText = lines
            .filterNot { NON_BOUNDARY_PREFIX_RE.containsMatchIn(it) }
            .joinToString("\n")

        val oldSurveys = mutableListOf<String>()
        val resurveys = mutableListOf<String>()
        val surveys = mutableListOf<String>()

        Regex("Old\\s*(?:Survey\\s*No\\.?|S\\.No\\.?)\\s*[:\\-]?\\s*(\\d+/\\d+[A-Za-z0-9]*)", RegexOption.IGNORE_CASE)
            .findAll(nonBoundaryText).forEach { m ->
                val v = m.groupValues[1].uppercase()
                if (v !in oldSurveys) oldSurveys.add(v)
            }

        Regex("(?:Resurvey|மறு அளவை)\\s*(?:No\\.?|எண்)?\\.?\\s*[:\\-]?\\s*(\\d+/\\d+[A-Za-z0-9]*)", RegexOption.IGNORE_CASE)
            .findAll(nonBoundaryText).forEach { m ->
                val v = m.groupValues[1].uppercase()
                if (v !in resurveys) resurveys.add(v)
                if (v !in surveys) surveys.add(v)
            }

        if (docType == DocumentType.PATTA_CHITTA) {
            Regex("(\\d+/\\d+[A-Za-z0-9]*)\\s*\\((?:ஊரக|மறு அளவை|மற அளவை|Resurvey|கணினி)", RegexOption.IGNORE_CASE)
                .findAll(nonBoundaryText).forEach { m ->
                    val v = m.groupValues[1].uppercase()
                    val full = m.value.lowercase()
                    if ("resurvey" in full || "அளவை" in full) {
                        if (v !in resurveys) resurveys.add(v)
                    }
                    if (v !in surveys) surveys.add(v)
                }
        }

        Regex("(?:Survey\\s*(?:No\\.?|&\\s*Sub-div)?|S\\.No\\.?|சர்வே எண்|புல எண்)[^0-9\\n]{0,20}(\\d+/\\d+[A-Za-z0-9]*)", RegexOption.IGNORE_CASE)
            .findAll(nonBoundaryText).forEach { m ->
                val v = m.groupValues[1].uppercase()
                if (v !in oldSurveys && v !in surveys) surveys.add(v)
            }

        if (surveys.isEmpty() && oldSurveys.isNotEmpty()) {
            surveys.addAll(oldSurveys)
        }
        return Triple(surveys, oldSurveys, resurveys)
    }

    private fun extractExtent(normalizedText: String): ExtentInfo? {
        var rawText: String? = null
        var acres: Double? = null
        var hectares: Double? = null

        val mAcres = Regex("(\\d+\\.\\d+)\\s*(?:Acres?|ஏக்கர்|Ac\\b)", RegexOption.IGNORE_CASE)
            .find(normalizedText)
        if (mAcres != null) {
            acres = mAcres.groupValues[1].toDoubleOrNull()
            rawText = mAcres.value
        } else {
            val mCents = Regex("(\\d+)\\s*(?:cents?|சென்ட்)", RegexOption.IGNORE_CASE)
                .find(normalizedText)
            if (mCents != null) {
                val c = mCents.groupValues[1].toDoubleOrNull()
                if (c != null) {
                    acres = round3(c / 100.0)
                    rawText = mCents.value
                }
            }
        }

        val mHaTn = Regex("(\\d+\\.\\d{2})\\.(\\d)\\s*(?:Ha\\b|Hectares?|ஹெக்டேர்|ஹெ)", RegexOption.IGNORE_CASE)
            .find(normalizedText)
        if (mHaTn != null) {
            hectares = "${mHaTn.groupValues[1]}${mHaTn.groupValues[2]}".toDoubleOrNull()
            if (rawText == null) rawText = mHaTn.value
        } else {
            val mHa = Regex("(\\d+\\.\\d+)\\s*(?:Ha\\b|Hectares?|ஹெக்டேர்)", RegexOption.IGNORE_CASE)
                .find(normalizedText)
            if (mHa != null) {
                hectares = mHa.groupValues[1].toDoubleOrNull()
                if (rawText == null) rawText = mHa.value
            }
        }

        if (acres == null && hectares != null) acres = round3(hectares * 2.47105)
        if (hectares == null && acres != null) hectares = round3(acres / 2.47105)

        return if (rawText != null || acres != null || hectares != null) {
            ExtentInfo(rawText = rawText, acres = acres, hectares = hectares)
        } else {
            null
        }
    }

    private fun extractBoundaries(normalizedText: String): BoundariesNsew? {
        fun findSide(regex: Regex): String? {
            for (m in regex.findAll(normalizedText)) {
                val cand = m.groupValues[1].trim(' ', '.', ']', '|')
                if (cand.length < 4) continue
                if (cand.lowercase().startsWith("boundary")) continue
                if (Regex("^[\\d.\\s]+m\\s*\\(\\d+\\s*Links\\)$", RegexOption.IGNORE_CASE).matches(cand)) continue
                return cand
            }
            return null
        }

        val north = findSide(Regex("(?:வடக்கு(?:\\s*/\\s*North)?|North)\\s*(?:\\([N14]+\\))?\\s*[:\\-]\\s*(.+)", RegexOption.IGNORE_CASE))
        val south = findSide(Regex("(?:தெற்கு(?:\\s*/\\s*South)?|South)\\s*(?:\\([S5]+\\))?\\s*[:\\-]\\s*(.+)", RegexOption.IGNORE_CASE))
        val east = findSide(Regex("(?:கிழக்கு(?:\\s*/\\s*East)?|East)\\s*(?:\\([E]+\\))?\\s*[:\\-]\\s*(.+)", RegexOption.IGNORE_CASE))
        val west = findSide(Regex("(?:மேற்கு(?:\\s*/\\s*West)?|West)\\s*(?:\\([W]+\\))?\\s*[:\\-]\\s*(.+)", RegexOption.IGNORE_CASE))

        return if (north != null || south != null || east != null || west != null) {
            BoundariesNsew(north = north, south = south, east = east, west = west)
        } else {
            null
        }
    }

    private fun extractParties(docType: DocumentType, normalizedText: String): List<PartyInfo> {
        val result = mutableListOf<PartyInfo>()
        val seen = mutableSetOf<Pair<String, String>>()

        fun addParty(role: String, name: String, father: String? = null, note: String? = null) {
            val clean = name.replace(Regex("\\s+"), " ").trim(' ', ',', '.', ';', ':', '-')
            if (clean.length < 3) return
            val key = role to clean.lowercase()
            if (seen.add(key)) {
                result.add(
                    PartyInfo(
                        role = role,
                        name = clean,
                        fatherOrSpouseName = father?.replace(Regex("\\s+"), " ")?.trim(' ', ',', '.', ';', ':', '-'),
                        statusNote = note
                    )
                )
            }
        }

        Regex("by\\s+([A-Z][A-Za-z.\\s]{2,40}?),\\s*[SsDdWw]/[Oo]\\s+([A-Za-z.\\s]{2,40}?)(?:,|\\s+aged)")
            .find(normalizedText)?.let {
                addParty("VENDOR", it.groupValues[1], it.groupValues[2])
            }

        Regex("IN FAVOUR OF\\s+([A-Z][A-Za-z.\\s]{2,40}?),\\s*[SsDdWw]/[Oo]\\s+([A-Za-z.\\s]{2,40}?)(?:,|\\s+aged)")
            .find(normalizedText)?.let {
                addParty("VENDEE", it.groupValues[1], it.groupValues[2])
            }

        if (docType == DocumentType.PATTA_CHITTA) {
            val secMatch = Regex(
                "REGISTERED PATTADAR DETAILS(.+?)(?:SURVEY NUMBER|REVENUE OFFICE|$)",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            ).find(normalizedText)
            val secText = secMatch?.groupValues?.get(1) ?: normalizedText
            val names = Regex("[^\\x00-\\x7F]+\\s*/\\s*([A-Z](?:\\.\\s*[A-Za-z]{2,}|[a-z]+\\s+[A-Za-z]+))")
                .findAll(secText)
                .map { it.groupValues[1].trim() }
                .filter { it.lowercase() !in setOf("spouse", "recorded landholder") }
                .toList()
            if (names.isNotEmpty()) {
                val note = if (Regex("UNMUTATED|மாற்றப்படவில்லை", RegexOption.IGNORE_CASE).containsMatchIn(normalizedText)) {
                    "Unmutated / Deceased check"
                } else {
                    null
                }
                addParty("PATTADAR", names[0], names.getOrNull(1), note)
            }
        }

        if (docType == DocumentType.DEATH_CERTIFICATE) {
            val dec = Regex("Name of Deceased[^\\n]*?/\\s*([A-Z]\\.\\s*[A-Za-z]+)").find(normalizedText)
            val fat = Regex("Father'?s Name[^\\n]*?/\\s*([A-Za-z ]+)").find(normalizedText)
            if (dec != null) {
                addParty("DECEASED", dec.groupValues[1], fat?.groupValues?.get(1))
            }
        }

        if (docType == DocumentType.MONEYLENDER_NOTICE) {
            Regex("^([A-Z][A-Z.\\s]+(?:FINANCE|LENDING|CHIT)[A-Z.\\s]*)")
                .find(normalizedText)?.let { addParty("LENDER", it.groupValues[1]) }
            Regex("(?:^|\\n)\\s*\\d+\\.\\s*([A-Z]\\.\\s*[A-Za-z]+),\\s*[SsDdWw]/[Oo]\\s+(?:Late\\s+)?([A-Z]\\.\\s*[A-Za-z]+)")
                .findAll(normalizedText).forEach {
                    addParty("BORROWER", it.groupValues[1], it.groupValues[2])
                }
        }

        Regex("Plaintiff\\s*/?\\s*Rival Claimant\\s+([A-Z]\\.\\s*[A-Za-z]+)")
            .find(normalizedText)?.let { addParty("RIVAL_CLAIMANT", it.groupValues[1]) }
        Regex("Defendants\\s+(.+)").find(normalizedText)?.let { df ->
            Regex("[A-Z]\\.\\s*[A-Z][a-z]{2,}").findAll(df.groupValues[1]).forEach {
                addParty("DEFENDANT", it.value)
            }
        }

        Regex("Seller[^:\\n]*:\\s*(?:[^\\x00-\\x7F]+\\s*\\()?([A-Z]\\.\\s*[A-Za-z]+)", RegexOption.IGNORE_CASE)
            .find(normalizedText)?.let { addParty("SELLER", it.groupValues[1]) }
        Regex("Buye[rn][^:\\n]*:\\s*([^\\n]+)", RegexOption.IGNORE_CASE)
            .find(normalizedText)?.let { m ->
                val raw = m.groupValues[1]
                val eng = Regex("([A-Z]\\.\\s*[A-Za-z]{3,})").find(raw)?.groupValues?.get(1)
                if (eng != null) {
                    addParty("BUYER", eng)
                } else {
                    Regex("([^\\x00-\\x7F]{1,8}\\.\\s*[^\\x00-\\x7F]+)").find(raw)?.let {
                        addParty("BUYER", it.groupValues[1])
                    }
                }
            }
        Regex("(?:Client|Applicant)[^:\\n]*[:\\s]+([A-Z]\\.\\s*[A-Za-z]+)")
            .find(normalizedText)?.let { addParty("APPLICANT", it.groupValues[1]) }

        return result
    }

    private fun extractEncumbranceEntries(normalizedText: String): List<EncumbranceEntry> {
        val entries = mutableListOf<EncumbranceEntry>()
        val blocks = normalizedText.split(Regex("(?m)(?=^Doc\\s+\\d+/\\d{4}\\b)"))
        for (blk in blocks) {
            val docIdMatch = Regex("^Doc\\s+(\\d+/\\d{4})").find(blk.trim()) ?: continue
            val docYear = docIdMatch.groupValues[1]

            val amount = Regex("Rs\\.?\\s*([\\d,]+)").find(blk)?.groupValues?.get(1)
                ?.replace(Regex("[^\\d.]"), "")?.toDoubleOrNull()

            val nature = when {
                Regex("Simple Mortgage|சாதா அடமானம்", RegexOption.IGNORE_CASE).containsMatchIn(blk) -> "Simple Mortgage"
                Regex("General Power of Attorney|பொது அதிகாரப்", RegexOption.IGNORE_CASE).containsMatchIn(blk) -> "General Power of Attorney"
                Regex("Mother\\s*(?:Title|Conveyance)|Sale|கிரயம்|இரயம்", RegexOption.IGNORE_CASE).containsMatchIn(blk) -> "Sale / Conveyance"
                Regex("Partition|பாகப்பிரிவினை", RegexOption.IGNORE_CASE).containsMatchIn(blk) -> "Partition Deed"
                Regex("Discharge|ரத்து|தீர்வு", RegexOption.IGNORE_CASE).containsMatchIn(blk) -> "Discharge / Release"
                else -> "Unknown"
            }

            // Collapse wrapped Co-op / Broker parenthetical lines inside the block so "1. Executant ... 1. Claimant" parses cleanly
            // Join wrapped EC party lines (e.g., "Poonamallee Agricultural\nCo-op Society", "(Broker /\nAgent)")
            val joinedLines = mutableListOf<String>()
            for (rawLn in blk.lines()) {
                val ln = rawLn.trim()
                if (ln.isEmpty()) continue
                val prev = joinedLines.lastOrNull()
                val isPartyCont = prev != null &&
                    Regex("^(?:\\d+\\.|.*\\b(?:Co-op|Bank|Society|PACCS|Agent)\\b)", RegexOption.IGNORE_CASE).containsMatchIn(prev) &&
                    (
                        prev.endsWith("/") ||
                            prev.endsWith("Agri.") ||
                            prev.endsWith("Agricultural") ||
                            prev.endsWith("Primary") ||
                            prev.endsWith("Co-op") ||
                            Regex("^(?:Co-op|Credit|Society|Agent\\)|\\(PACCS\\)|Bank|Ltd)", RegexOption.IGNORE_CASE)
                                .containsMatchIn(ln)
                        )
                if (isPartyCont) {
                    joinedLines[joinedLines.lastIndex] = "$prev $ln"
                } else {
                    joinedLines.add(ln)
                }
            }

            val flatBlk = joinedLines.joinToString(" ")
            val partyMatches = Regex(
                "(?:^|\\s)(\\d+)\\.\\s+([A-Z][A-Za-z0-9.\\s()/\\-&]{2,80}?)(?=\\s+\\d+\\.|\\s+Old\\b|\\s+S\\.No|\\s+Resurvey|\\s+Survey|\\s+சர்வே|\\s+ACTIVE\\b|\\s+NO\\s+(?:DISCHARGE|REVOCATION)|\\s+General\\s+Power|\\s+Simple\\s+Mortgage|\\s+Mother\\b|\\s+Sale\\b|\\s+Partition\\b|\\s+Discharge\\b|\\s+சாதா|\\s+பொது|\\s+மூலப்|\\s+இரயம்|\\s+கிரயம்|$)"
            ).findAll(flatBlk)

            val execList = mutableListOf<String>()
            val claimList = mutableListOf<String>()
            var inClaimantGroup = false
            for (m in partyMatches) {
                val numStr = m.groupValues[1]
                val cleanName = m.groupValues[2].replace(Regex("\\s+"), " ").trim(' ', ',', '.', ';', ':', '-')
                if (numStr == "1" && execList.isNotEmpty()) {
                    inClaimantGroup = true
                }
                if (!inClaimantGroup) {
                    execList.add(cleanName)
                } else {
                    claimList.add(cleanName)
                }
            }
            val executant = execList.joinToString("; ")
            val claimant = claimList.joinToString("; ")

            val activeUndischarged = Regex(
                "NO DISCHARGE|NO REVOCATION|ACTIVE|தீர்வு ரசீது?\\s*பதிவு\\s*இல்லை|ரத்து பதிவு இல்லை",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(blk)
            val dischargeRecorded = !activeUndischarged && ("Sale" in nature || "Discharge" in nature)

            entries.add(
                EncumbranceEntry(
                    docNoYear = docYear,
                    nature = nature,
                    executant = executant,
                    claimant = claimant,
                    amountInr = amount,
                    dischargeRecorded = dischargeRecorded
                )
            )
        }
        return entries
    }

    private fun round3(v: Double): Double = (v * 1000.0).roundToLong() / 1000.0
}
