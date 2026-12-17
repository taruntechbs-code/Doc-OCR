package com.landocr.extract

import com.landocr.model.DocumentType
import com.landocr.ocr.DocumentOcrResult
import kotlinx.serialization.Serializable

@Serializable
data class ClassifiedSegment(
    val pageIndices: List<Int>,
    val primaryType: DocumentType,
    val confidence: Float,
    val secondaryTypes: List<DocumentType> = emptyList(),
    val matchedSignals: List<String> = emptyList(),
    val normalizedText: String,
    val rawText: String
)

/**
 * Pure-JVM bilingual document-type classifier supporting the 12-value [DocumentType] enum,
 * multi-page single-document merging, and compound multi-document scan splitting.
 * Relies strictly on OCR text signals (never filenames).
 */
object DocumentTypeClassifier {

    private data class WeightedSignal(val pattern: Regex, val weight: Double, val label: String)

    private val RULES: Map<DocumentType, List<WeightedSignal>> = mapOf(
        DocumentType.SALE_DEED to listOf(
            WeightedSignal(Regex("deed of absolute sale", RegexOption.IGNORE_CASE), 5.0, "deed_of_absolute_sale"),
            WeightedSignal(Regex("கிரயப்\\s*பத்திரம்|இரயப்\\s*பத்திரம்"), 5.0, "tamil_sale_deed"),
            WeightedSignal(Regex("india non judicial|முத்திரைத்\\s*தாள்", RegexOption.IGNORE_CASE), 3.0, "stamp_paper"),
            WeightedSignal(Regex("hereinafter called the vendor", RegexOption.IGNORE_CASE), 4.0, "vendor_recital"),
            WeightedSignal(Regex("schedule of property|சொத்து விவரம்", RegexOption.IGNORE_CASE), 3.0, "property_schedule"),
            WeightedSignal(Regex("sub-registrar|சார்பதிவாளர்", RegexOption.IGNORE_CASE), 1.5, "sro_ref")
        ),
        DocumentType.PATTA_CHITTA to listOf(
            WeightedSignal(Regex("patta\\s*/.*extract|பட்டா\\s*/.*விவரங்கள்", RegexOption.IGNORE_CASE), 5.0, "patta_extract_header"),
            WeightedSignal(Regex("\\btn-pat-\\d{4}-", RegexOption.IGNORE_CASE), 5.0, "tn_pat_ref"),
            WeightedSignal(Regex("form\\s*10\\(1\\)|படிவம்\\s*10\\(1\\)", RegexOption.IGNORE_CASE), 4.0, "form_10_1"),
            WeightedSignal(Regex("registered pattadar|பட்டாதாரர்\\s*பெயர்", RegexOption.IGNORE_CASE), 3.0, "pattadar_header"),
            WeightedSignal(Regex("mutation status|மாற்ற\\s*நிலை", RegexOption.IGNORE_CASE), 3.0, "mutation_status"),
            WeightedSignal(Regex("zonal dy\\.?\\s*tahsildar", RegexOption.IGNORE_CASE), 3.0, "zonal_tahsildar")
        ),
        DocumentType.VAO_ADANGAL to listOf(
            WeightedSignal(Regex("adangal|அடங்கல்", RegexOption.IGNORE_CASE), 5.0, "adangal_header"),
            WeightedSignal(Regex("village account no\\.?\\s*2|கிராமக்\\s*கணக்கு எண்\\.?\\s*2", RegexOption.IGNORE_CASE), 5.0, "village_account_2"),
            WeightedSignal(Regex("fasli year|பசலி ஆண்டு", RegexOption.IGNORE_CASE), 3.0, "fasli_year"),
            WeightedSignal(Regex("vao\\s*(?:குறிப்பு|ஆய்வு|ledger)", RegexOption.IGNORE_CASE), 3.0, "vao_note"),
            WeightedSignal(Regex("kist demand|கிஸ்து", RegexOption.IGNORE_CASE), 2.0, "kist_demand")
        ),
        DocumentType.ENCUMBRANCE_CERTIFICATE to listOf(
            WeightedSignal(Regex("encumbrance certificate|வில்லங்கச்\\s*சான்று", RegexOption.IGNORE_CASE), 5.0, "ec_header"),
            WeightedSignal(Regex("form no\\.?\\s*15", RegexOption.IGNORE_CASE), 4.0, "form_15"),
            WeightedSignal(Regex("of registered transactions|பதிவு செய்யப்பட்ட பரிவர்த்தனைகள்", RegexOption.IGNORE_CASE), 4.0, "registered_transactions"),
            WeightedSignal(Regex("search period|தேடல்\\s*காலம்", RegexOption.IGNORE_CASE), 3.0, "search_period"),
            WeightedSignal(Regex("எழுதிக்\\s*கொடுத்தவர்|executant", RegexOption.IGNORE_CASE), 2.5, "executant"),
            WeightedSignal(Regex("எழுதி வாங்கியவர்|claimant", RegexOption.IGNORE_CASE), 2.5, "claimant")
        ),
        DocumentType.FMB_SKETCH to listOf(
            WeightedSignal(Regex("fmb sketch|புலப்படச்\\s*சுவடி", RegexOption.IGNORE_CASE), 6.0, "fmb_header"),
            WeightedSignal(Regex("\\blinks\\b", RegexOption.IGNORE_CASE), 3.5, "survey_links"),
            WeightedSignal(Regex("அளவு:\\s*1:\\d+"), 3.0, "scale_ratio"),
            WeightedSignal(Regex("மறு அளவை எண்"), 2.0, "resurvey_label")
        ),
        DocumentType.LEGAL_HEIR_CERT to listOf(
            WeightedSignal(Regex("legal heirship certificate\\s*(?:\\(|$)", RegexOption.IGNORE_CASE), 5.0, "legal_heir_header"),
            WeightedSignal(Regex("வாரிசு சான்றிதழ்\\s*(?:\\(|$)"), 3.0, "varisu_header")
        ),
        DocumentType.FAMILY_KOORCHIT to listOf(
            WeightedSignal(Regex("family arrangement|குடும்ப கூறு(?:சீட்டு|€ட்டு)", RegexOption.IGNORE_CASE), 6.0, "family_arrangement"),
            WeightedSignal(Regex("koorchit|கூறுசீட்டு", RegexOption.IGNORE_CASE), 5.0, "koorchit"),
            WeightedSignal(Regex("வாய்மொழியாகப்?\\s*பிரித்து"), 4.0, "oral_partition_ta"),
            WeightedSignal(Regex("family.*note", RegexOption.IGNORE_CASE), 2.5, "family_note")
        ),
        DocumentType.PRIVATE_SALE_MEMO to listOf(
            WeightedSignal(Regex("private sale agreement|தனியார்\\s*விற்பனை ஒப்பந்தம்", RegexOption.IGNORE_CASE), 6.0, "private_sale_agreement"),
            WeightedSignal(Regex("cash receipt|ரொக்கம்\\s*பெற்றுக்", RegexOption.IGNORE_CASE), 4.0, "cash_receipt"),
            WeightedSignal(Regex("sale agreement\\s*&\\s*cash receipt", RegexOption.IGNORE_CASE), 5.0, "agreement_receipt")
        ),
        DocumentType.DEATH_CERTIFICATE to listOf(
            WeightedSignal(Regex("death certificate|இறப்புச்\\s*சான்றிதழ்", RegexOption.IGNORE_CASE), 6.0, "death_cert_header"),
            WeightedSignal(Regex("registration of births\\s*&\\s*deaths", RegexOption.IGNORE_CASE), 5.0, "births_deaths_act"),
            WeightedSignal(Regex("date of death|இறந்த தேதி", RegexOption.IGNORE_CASE), 4.0, "date_of_death"),
            WeightedSignal(Regex("registrar\\s*\\(birth\\s*&\\s*death\\)", RegexOption.IGNORE_CASE), 4.0, "birth_death_registrar")
        ),
        DocumentType.MONEYLENDER_NOTICE to listOf(
            WeightedSignal(Regex("private lending|தனிநபர்\\s*கடன்", RegexOption.IGNORE_CASE), 6.0, "private_lending"),
            WeightedSignal(Regex("loan default.*recovery demand notice", RegexOption.IGNORE_CASE), 6.0, "recovery_demand"),
            WeightedSignal(Regex("hand-loan", RegexOption.IGNORE_CASE), 4.0, "hand_loan"),
            WeightedSignal(Regex("custody of sale deed", RegexOption.IGNORE_CASE), 3.5, "deed_custody"),
            WeightedSignal(Regex("per annum|36%\\s*p\\.?a\\.?", RegexOption.IGNORE_CASE), 3.0, "interest_rate")
        ),
        DocumentType.LAWYER_NOTICE to listOf(
            WeightedSignal(Regex("advocate|scrutiny counsel", RegexOption.IGNORE_CASE), 5.0, "advocate_header"),
            WeightedSignal(Regex("preliminary document scrutiny", RegexOption.IGNORE_CASE), 5.0, "scrutiny_slip"),
            WeightedSignal(Regex("draft legal notice|draft family partition", RegexOption.IGNORE_CASE), 5.0, "draft_legal_notice"),
            WeightedSignal(Regex("bar association|bar chamber", RegexOption.IGNORE_CASE), 4.0, "bar_association"),
            WeightedSignal(Regex("documents required before issuing", RegexOption.IGNORE_CASE), 3.0, "docs_required_checklist")
        ),
        DocumentType.CIVIL_SUIT_SUMMONS to listOf(
            WeightedSignal(Regex("court of the subordinate judge", RegexOption.IGNORE_CASE), 6.0, "sub_judge_court"),
            WeightedSignal(Regex("pending civil suit|rival claim objection", RegexOption.IGNORE_CASE), 5.0, "civil_suit_heading"),
            WeightedSignal(Regex("suit schedule property", RegexOption.IGNORE_CASE), 5.0, "suit_schedule"),
            WeightedSignal(Regex("o\\.s\\.\\s*(?:no\\.?)?\\s*\\d+/\\d{4}", RegexOption.IGNORE_CASE), 4.5, "os_suit_number"),
            WeightedSignal(Regex("plaintiff|defendants|permanent injunction", RegexOption.IGNORE_CASE), 3.5, "litigant_terms")
        )
    )

    private val CHECKLIST_PENALTY_RE = Regex("documents required|title scrutiny", RegexOption.IGNORE_CASE)
    private val SUBDOC_SPLIT_RE = Regex(
        "(?m)(?=^(?:1\\.|2\\.)\\s+(?:குடும்ப|தனியார்|FAMILY|PRIVATE|DEATH|URGENT|IN THE COURT))"
    )

    data class ScoredType(
        val type: DocumentType,
        val score: Double,
        val signals: List<String>
    )

    fun scoreText(normalizedText: String): List<ScoredType> {
        val results = mutableListOf<ScoredType>()
        for ((type, signals) in RULES) {
            var score = 0.0
            val matched = mutableListOf<String>()
            for (sig in signals) {
                if (sig.pattern.containsMatchIn(normalizedText)) {
                    score += sig.weight
                    matched.add(sig.label)
                }
            }
            if (type == DocumentType.LEGAL_HEIR_CERT && CHECKLIST_PENALTY_RE.containsMatchIn(normalizedText)) {
                score -= 5.0
            }
            if (score > 0.0) {
                results.add(ScoredType(type, score, matched))
            }
        }
        return results.sortedByDescending { it.score }
    }

    fun classifyDocument(ocrResult: DocumentOcrResult): List<ClassifiedSegment> {
        val pagePairs = if (ocrResult.pages.isNotEmpty()) {
            ocrResult.pages.map { it.pageIndex to it.rawText }
        } else {
            listOf(0 to ocrResult.combinedText)
        }
        return classifyPages(pagePairs)
    }

    fun classifyPages(pages: List<Pair<Int, String>>): List<ClassifiedSegment> {
        val segments = mutableListOf<ClassifiedSegment>()

        for ((pageIndex, rawPageText) in pages) {
            val normPage = TamilOcrNormalizer.normalize(rawPageText)
            if (normPage.isBlank()) continue

            val subChunks = normPage.split(SUBDOC_SPLIT_RE).map { it.trim() }.filter { it.length > 40 }
            if (subChunks.size >= 2) {
                val subScores = subChunks.map { scoreText(it) }
                val distinctTop = subScores.mapNotNull { it.firstOrNull()?.type }.toSet()
                if (subScores.all { (it.firstOrNull()?.score ?: 0.0) >= 5.0 } && distinctTop.size >= 2) {
                    subChunks.zip(subScores).forEach { (chunk, scored) ->
                        val top = scored.first()
                        segments.add(
                            ClassifiedSegment(
                                pageIndices = listOf(pageIndex),
                                primaryType = top.type,
                                confidence = (top.score / 12.0).coerceIn(0.0, 0.99).toFloat(),
                                secondaryTypes = scored.drop(1).filter { it.score >= 5.0 }.map { it.type },
                                matchedSignals = top.signals,
                                normalizedText = chunk,
                                rawText = rawPageText
                            )
                        )
                    }
                    continue
                }
            }

            val scored = scoreText(normPage)
            val top = scored.firstOrNull()
            if (top == null) {
                segments.add(
                    ClassifiedSegment(
                        pageIndices = listOf(pageIndex),
                        primaryType = DocumentType.SALE_DEED,
                        confidence = 0.2f,
                        secondaryTypes = emptyList(),
                        matchedSignals = emptyList(),
                        normalizedText = normPage,
                        rawText = rawPageText
                    )
                )
                continue
            }

            val secondary = scored.drop(1).filter { it.score >= 5.0 }.map { it.type }
            val conf = (top.score / 12.0).coerceIn(0.0, 0.99).toFloat()

            val prev = segments.lastOrNull()
            val shouldMerge = prev != null &&
                prev.primaryType == top.type &&
                top.type in setOf(
                    DocumentType.SALE_DEED,
                    DocumentType.ENCUMBRANCE_CERTIFICATE,
                    DocumentType.PATTA_CHITTA
                )

            if (shouldMerge) {
                segments[segments.lastIndex] = prev.copy(
                    pageIndices = prev.pageIndices + pageIndex,
                    confidence = maxOf(prev.confidence, conf),
                    secondaryTypes = (prev.secondaryTypes + secondary).distinct(),
                    matchedSignals = (prev.matchedSignals + top.signals).distinct(),
                    normalizedText = prev.normalizedText + "\n\n" + normPage,
                    rawText = prev.rawText + "\n\n" + rawPageText
                )
            } else {
                segments.add(
                    ClassifiedSegment(
                        pageIndices = listOf(pageIndex),
                        primaryType = top.type,
                        confidence = conf,
                        secondaryTypes = secondary,
                        matchedSignals = top.signals,
                        normalizedText = normPage,
                        rawText = rawPageText
                    )
                )
            }
        }
        return segments
    }
}
