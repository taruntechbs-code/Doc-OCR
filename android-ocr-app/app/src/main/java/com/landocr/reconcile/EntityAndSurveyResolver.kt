package com.landocr.reconcile

import com.landocr.model.GeminiDocumentExtraction
import kotlin.math.min

data class SurveyResolutionResult(
    val oldSurveys: List<String>,
    val resurveys: List<String>,
    val primarySurveys: List<String>,
    val lineageEdges: List<SurveyLineageEdge>,
    val ocrConfusionCandidates: List<OcrConfusionCandidate>,
    val canonicalMap: Map<String, String>
)

/**
 * Pure-JVM bilingual Tamil <-> English phonetic entity clusterer and
 * Old <-> Resurvey + OCR-homoglyph survey resolver.
 */
object EntityAndSurveyResolver {

    private val HOMOGLYPH_PAIRS = mapOf(
        '8' to 'B', 'B' to '8',
        '0' to 'O', 'O' to '0',
        '1' to 'I', 'I' to '1',
        '5' to 'S', 'S' to '5',
        '&' to 'A'
    )

    private val TAMIL_CONSONANTS = mapOf(
        '\u0B95' to 'k', // க
        '\u0B99' to 'n', // ங
        '\u0B9A' to 's', // ச
        '\u0B9C' to 'j', // ஜ
        '\u0B9E' to 'n', // ஞ
        '\u0B9F' to 't', // ட
        '\u0BA3' to 'n', // ண
        '\u0BA4' to 't', // த
        '\u0BA8' to 'n', // ந
        '\u0BA9' to 'n', // ன
        '\u0BAA' to 'p', // ப
        '\u0BAE' to 'm', // ம
        '\u0BAF' to 'y', // ய
        '\u0BB0' to 'r', // ர
        '\u0BB1' to 'r', // ற
        '\u0BB2' to 'l', // ல
        '\u0BB3' to 'l', // ள
        '\u0BB4' to 'z', // ழ
        '\u0BB5' to 'v', // வ
        '\u0BB7' to 's', // ஷ
        '\u0BB8' to 's', // ஸ
        '\u0BB9' to 'h'  // ஹ
    )

    private val TAMIL_INITIAL_MAP = mapOf(
        "பி" to 'P',
        "வி" to 'V',
        "கே" to 'K',
        "எஸ்" to 'S',
        "ஆர்" to 'R',
        "டி" to 'D',
        "எம்" to 'M',
        "என்" to 'N',
        "ஜி" to 'G'
    )

    fun isHomoglyphPair(a: String, b: String): Boolean {
        val ua = a.uppercase()
        val ub = b.uppercase()
        if (ua == ub || ua.length != ub.length) return false
        var diffs = 0
        for (i in ua.indices) {
            val ca = ua[i]
            val cb = ub[i]
            if (ca != cb) {
                if (HOMOGLYPH_PAIRS[ca] == cb || HOMOGLYPH_PAIRS[cb] == ca) {
                    diffs++
                } else {
                    return false
                }
            }
        }
        return diffs >= 1
    }

    /**
     * Converts either English or Tamil personal names into `(initialChar, consonantSkeleton)`.
     */
    fun nameSkeleton(name: String): Pair<String, String> {
        val hasTamil = name.any { it.code in 0x0B80..0x0BFF }
        if (hasTamil) {
            val tokens = name.split(Regex("[\\s.]+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return "" to ""
            var initial = ""
            var mainToken = tokens.last()
            if (tokens.size >= 2) {
                val first = tokens.first()
                val last = tokens.last()
                if (TAMIL_INITIAL_MAP.containsKey(first)) {
                    initial = TAMIL_INITIAL_MAP.getValue(first).toString()
                    mainToken = last
                } else if (TAMIL_INITIAL_MAP.containsKey(last)) {
                    initial = TAMIL_INITIAL_MAP.getValue(last).toString()
                    mainToken = first
                } else if (first.length <= 2) {
                    initial = first.first().uppercase()
                    mainToken = last
                }
            }
            val skel = buildString {
                for (ch in mainToken) {
                    val mapped = TAMIL_CONSONANTS[ch]
                    if (mapped != null) {
                        val norm = if (mapped == 'b') 'p' else mapped
                        if (isEmpty() || last() != norm) append(norm)
                    }
                }
            }
            return initial to skel
        }

        val cleaned = name.replace(Regex("[^A-Za-z.\\s]"), "").trim()
        val parts = cleaned.split(Regex("[\\s.]+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return "" to ""

        val initial = if (parts.size > 1 && parts[0].length <= 2) {
            val c = parts[0][0].uppercaseChar()
            when (c) {
                '5' -> "S"
                else -> c.toString()
            }
        } else {
            ""
        }

        val main = parts.last().lowercase()
            .replace("th", "t")
            .replace("dh", "t")
            .replace("bh", "p")
            .replace('b', 'p')
            .replace('d', 't')
            .replace('g', 'k')
            .replace('y', 'i')
            .replace(Regex("[aeiou]+"), "")
        val collapsed = buildString {
            for (ch in main) {
                if (isEmpty() || last() != ch) append(ch)
            }
        }
        return initial to collapsed
    }

    fun levenshtein(a: String, b: String): Int {
        if (a.length < b.length) return levenshtein(b, a)
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val curr = IntArray(b.length + 1)
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(prev[j + 1] + 1, curr[j] + 1), prev[j] + cost)
            }
            prev = curr
        }
        return prev[b.length]
    }

    fun namesMatchPhonetically(a: String, b: String): Boolean {
        val (ia, sa) = nameSkeleton(a)
        val (ib, sb) = nameSkeleton(b)
        if (sa.isEmpty() || sb.isEmpty()) return false
        if (ia.isNotEmpty() && ib.isNotEmpty() && ia != ib) return false
        return sa == sb || (sa.length >= 4 && sb.length >= 4 && levenshtein(sa, sb) <= 1)
    }

    fun clusterEntities(extractions: List<GeminiDocumentExtraction>): List<EntityCluster> {
        data class MutableCluster(
            val initial: String,
            val skeleton: String,
            val canonical: String,
            val variants: MutableSet<String> = linkedSetOf(),
            val roles: MutableSet<String> = linkedSetOf(),
            val sources: MutableSet<String> = linkedSetOf(),
            val notes: MutableSet<String> = linkedSetOf()
        )

        val clusters = mutableListOf<MutableCluster>()
        for (ex in extractions) {
            for (party in ex.extractedFields.parties) {
                val (init, skel) = nameSkeleton(party.name)
                if (skel.isEmpty()) continue
                val existing = clusters.firstOrNull { cl ->
                    (init.isEmpty() || cl.initial.isEmpty() || init == cl.initial) &&
                        (skel == cl.skeleton || (skel.length >= 4 && cl.skeleton.length >= 4 && levenshtein(skel, cl.skeleton) <= 1))
                }
                if (existing != null) {
                    existing.variants.add(party.name)
                    existing.roles.add(party.role)
                    existing.sources.add(ex.sourceFile)
                    party.statusNote?.let { existing.notes.add(it) }
                } else {
                    clusters.add(
                        MutableCluster(
                            initial = init,
                            skeleton = skel,
                            canonical = party.name,
                            variants = linkedSetOf(party.name),
                            roles = linkedSetOf(party.role),
                            sources = linkedSetOf(ex.sourceFile),
                            notes = party.statusNote?.let { linkedSetOf(it) } ?: linkedSetOf()
                        )
                    )
                }
            }
        }

        return clusters.map {
            EntityCluster(
                canonicalName = it.canonical,
                variants = it.variants.sorted(),
                roles = it.roles.sorted(),
                sources = it.sources.sorted(),
                notes = it.notes.sorted()
            )
        }
    }

    fun resolveSurveys(extractions: List<GeminiDocumentExtraction>): SurveyResolutionResult {
        data class Occ(val survey: String, val source: String, val kind: String)

        val occs = mutableListOf<Occ>()
        for (ex in extractions) {
            val f = ex.extractedFields
            val oldUpper = f.oldSurveyNumbers.map { it.uppercase() }.toSet()
            f.oldSurveyNumbers.forEach { occs.add(Occ(it.uppercase(), ex.sourceFile, "OLD")) }
            f.resurveyNumbers.forEach { occs.add(Occ(it.uppercase(), ex.sourceFile, "RESURVEY")) }
            f.surveyNumbers.forEach { s ->
                val su = s.uppercase()
                if (su !in oldUpper) occs.add(Occ(su, ex.sourceFile, "PRIMARY"))
            }
        }

        val freq = occs.groupingBy { it.survey }.eachCount()
        val uniqueSurveys = freq.keys.sorted()
        val canonicalMap = mutableMapOf<String, String>()
        val candidates = mutableListOf<OcrConfusionCandidate>()

        for (s in uniqueSurveys) {
            for (other in uniqueSurveys) {
                if (s != other && isHomoglyphPair(s, other) && (freq[other] ?: 0) >= (freq[s] ?: 0)) {
                    val otherAlpha = other.any { it.isLetter() }
                    val sAlpha = s.any { it.isLetter() }
                    if (otherAlpha && !sAlpha) {
                        canonicalMap[s] = other
                        val sources = occs.filter { it.survey == s }.map { it.source }.distinct().sorted()
                        candidates.add(
                            OcrConfusionCandidate(
                                rawValue = s,
                                canonicalCandidate = other,
                                sourceFiles = sources,
                                reason = "OCR homoglyph candidate ($s <-> $other)"
                            )
                        )
                    } else if (!sAlpha && !otherAlpha && (freq[other] ?: 0) > (freq[s] ?: 0)) {
                        canonicalMap[s] = other
                    }
                }
            }
        }

        val oldSurveys = occs.filter { it.kind == "OLD" }.map { canonicalMap[it.survey] ?: it.survey }.distinct().sorted()
        val resurveys = occs.filter { it.kind == "RESURVEY" }.map { canonicalMap[it.survey] ?: it.survey }.distinct().sorted()
        val primarySurveys = occs.filter { it.kind == "PRIMARY" || it.kind == "RESURVEY" }
            .map { canonicalMap[it.survey] ?: it.survey }
            .distinct()
            .sorted()

        val edges = mutableListOf<SurveyLineageEdge>()
        if (oldSurveys.isNotEmpty() && resurveys.isNotEmpty()) {
            for (oldNo in oldSurveys) {
                for (resNo in resurveys) {
                    val evidence = occs
                        .filter { (canonicalMap[it.survey] ?: it.survey) in setOf(oldNo, resNo) }
                        .map { it.source }
                        .distinct()
                        .sorted()
                    edges.add(
                        SurveyLineageEdge(
                            fromOldSurvey = oldNo,
                            toResurvey = resNo,
                            officialCorrelationPresent = false,
                            evidenceSources = evidence
                        )
                    )
                }
            }
        }

        return SurveyResolutionResult(
            oldSurveys = oldSurveys,
            resurveys = resurveys,
            primarySurveys = primarySurveys,
            lineageEdges = edges,
            ocrConfusionCandidates = candidates,
            canonicalMap = canonicalMap
        )
    }
}
