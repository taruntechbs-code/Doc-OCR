package com.landocr.reconcile

import com.landocr.model.DocumentType
import com.landocr.model.GeminiDocumentExtraction
import kotlin.math.abs

/**
 * Pure-JVM cross-document discrepancy engine, severity-weighted readiness scorer,
 * Temenos Collateral Bridge builder, and Co-Heir Consent Packet generator.
 */
object CrossDocReconciler {

    private val SURVEY_TOKEN_RE = Regex("\\b\\d+/\\d+[A-Za-z]?\\b")

    fun reconcile(bundle: CaseBundle): BundleReconciliationReport {
        val extractions = bundle.documents.map { it.extraction }
        val fmbReports = bundle.documents.mapNotNull { it.fmbReport }
        val vlmEscalatedFiles = bundle.documents.filter { it.needsVlmFallback }.map { it.sourceFile }.distinct()

        val surveyRes = EntityAndSurveyResolver.resolveSurveys(extractions)
        val confusionCandidates = surveyRes.ocrConfusionCandidates.toMutableList()
        val entityClusters = EntityAndSurveyResolver.clusterEntities(extractions)

        val discrepancies = mutableListOf<DetectedDiscrepancy>()
        fun addDiscrepancy(
            category: DiscrepancyCategory,
            severity: DiscrepancySeverity,
            track: ResolutionTrack,
            summary: String,
            sources: List<String>,
            remediation: String,
            patternRef: String
        ) {
            if (discrepancies.any { it.category == category }) return
            discrepancies.add(
                DetectedDiscrepancy(
                    discrepancyId = "DISC-${"%02d".format(discrepancies.size + 1)}",
                    category = category,
                    severity = severity,
                    resolutionTrack = track,
                    summary = summary,
                    conflictingSources = sources.distinct().sorted(),
                    remediationAction = remediation,
                    courtPatternRef = patternRef
                )
            )
        }

        // 1. UNMUTATED_DECEASED_PATTADAR
        val deceasedSources = extractions.filter { ex ->
            ex.documentType == DocumentType.DEATH_CERTIFICATE ||
                ex.anomaliesObserved.any { it.contains("deceased", ignoreCase = true) }
        }.map { it.sourceFile }

        val unmutatedSources = extractions.filter { ex ->
            ex.anomaliesObserved.any {
                it.contains("unmutated", ignoreCase = true) || it.contains("pending", ignoreCase = true)
            } || ex.extractedFields.parties.any {
                (it.statusNote ?: "").contains("unmutated", ignoreCase = true)
            }
        }.map { it.sourceFile }

        val pattaEx = extractions.filter { it.documentType == DocumentType.PATTA_CHITTA }
        val pattaNames = pattaEx.flatMap { it.extractedFields.parties }.map { it.name }
        val deceasedNames = extractions.filter { it.documentType == DocumentType.DEATH_CERTIFICATE }
            .flatMap { it.extractedFields.parties }
            .map { it.name }
        val pattaMatchesDeceased = pattaNames.any { pn ->
            deceasedNames.any { dn -> EntityAndSurveyResolver.namesMatchPhonetically(pn, dn) }
        }
        val adangalOrNoticeDeceased = extractions.any {
            it.documentType in setOf(DocumentType.VAO_ADANGAL, DocumentType.LAWYER_NOTICE) &&
                it.anomaliesObserved.any { a -> a.contains("deceased", ignoreCase = true) }
        }

        if (deceasedSources.isNotEmpty() && (unmutatedSources.isNotEmpty() || pattaMatchesDeceased || adangalOrNoticeDeceased)) {
            addDiscrepancy(
                category = DiscrepancyCategory.UNMUTATED_DECEASED_PATTADAR,
                severity = DiscrepancySeverity.CRITICAL,
                track = if (extractions.size > 7) ResolutionTrack.REVENUE_AUTHORITY_DECISION else ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                summary = "Revenue Patta still stands in deceased owner's name without completed legal-heir mutation.",
                sources = deceasedSources + pattaEx.map { it.sourceFile },
                remediation = "Obtain Legal Heirship (Varisu) Certificate and process Tahsildar Patta mutation.",
                patternRef = "pattern_01_oral_partition_unmutated_patta_heirs"
            )
        }

        // 2. AREA_EXTENT_DRIFT (full-parcel deeds/pattas/FMBs, ignoring partial sale memos/koorchits/ECs)
        val fullExtents = extractions.mapNotNull { ex ->
            if (ex.documentType in setOf(
                    DocumentType.PRIVATE_SALE_MEMO,
                    DocumentType.CIVIL_SUIT_SUMMONS,
                    DocumentType.FAMILY_KOORCHIT,
                    DocumentType.ENCUMBRANCE_CERTIFICATE
                )
            ) {
                null
            } else {
                ex.extractedFields.extent?.acres?.takeIf { it > 0.0 }?.let { it to ex.sourceFile }
            }
        }
        if (fullExtents.size >= 2) {
            val minPair = fullExtents.minBy { it.first }
            val maxPair = fullExtents.maxBy { it.first }
            val diff = maxPair.first - minPair.first
            if (diff > 0.02 && (diff / maxPair.first) > 0.02) {
                addDiscrepancy(
                    category = DiscrepancyCategory.AREA_EXTENT_DRIFT,
                    severity = DiscrepancySeverity.HIGH,
                    track = ResolutionTrack.REVENUE_AUTHORITY_DECISION,
                    summary = "Area drift detected across records: ${"%.2f".format(maxPair.first)} Acres (${maxPair.second}) vs ${"%.2f".format(minPair.first)} Acres (${minPair.second}).",
                    sources = listOf(maxPair.second, minPair.second),
                    remediation = "Commission Taluk Surveyor demarcation under TN Survey & Boundaries Act, 1923.",
                    patternRef = "pattern_02_fmb_resurvey_boundary_drift"
                )
            }
        }

        // 3. NAME_SPELLING_MISMATCH
        for (cl in entityClusters) {
            if (cl.variants.size >= 2) {
                addDiscrepancy(
                    category = DiscrepancyCategory.NAME_SPELLING_MISMATCH,
                    severity = DiscrepancySeverity.MEDIUM,
                    track = ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                    summary = "Pattadar/owner spelling variant across documents: ${cl.variants.joinToString(" vs ")}.",
                    sources = cl.sources,
                    remediation = "Submit one-and-the-same identity affidavit and reconcile spelling in Taluk mutation.",
                    patternRef = "pattern_01_oral_partition_unmutated_patta_heirs"
                )
            }
        }

        // 4. ABSENT_CO_HEIR_UNPARTITIONED
        val hasPartitionInEc = extractions.any { ex ->
            ex.documentType == DocumentType.ENCUMBRANCE_CERTIFICATE &&
                ex.extractedFields.encumbranceEntries.any {
                    it.nature.contains("partition", ignoreCase = true)
                }
        }
        val oralSources = extractions.filter { ex ->
            ex.documentType == DocumentType.FAMILY_KOORCHIT ||
                ex.anomaliesObserved.any {
                    it.contains("oral", ignoreCase = true) || it.contains("partition", ignoreCase = true)
                }
        }.map { it.sourceFile }
        val fmbPartitionSources = fmbReports.filter { it.dashedPartitionDetected }.map { it.sourceFile }
        if ((oralSources.isNotEmpty() || fmbPartitionSources.isNotEmpty()) && !hasPartitionInEc) {
            addDiscrepancy(
                category = DiscrepancyCategory.ABSENT_CO_HEIR_UNPARTITIONED,
                severity = DiscrepancySeverity.CRITICAL,
                track = ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                summary = "Informal/oral family split or unauthorized FMB partition lines noted without registered Partition Deed in EC.",
                sources = oralSources + fmbPartitionSources,
                remediation = "Obtain registered Partition Deed or Release Deed executed by all living legal heirs/branches.",
                patternRef = "pattern_01_oral_partition_unmutated_patta_heirs"
            )
        }

        // 5. UNRELEASED_MORTGAGE_ENCUMBRANCE
        val mortgageSources = extractions.filter { ex ->
            ex.documentType == DocumentType.ENCUMBRANCE_CERTIFICATE &&
                ex.extractedFields.encumbranceEntries.any {
                    it.nature.contains("mortgage", ignoreCase = true) && !it.dischargeRecorded
                }
        }.map { it.sourceFile }
        if (mortgageSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.UNRELEASED_MORTGAGE_ENCUMBRANCE,
                severity = DiscrepancySeverity.HIGH,
                track = ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                summary = "Active/undischarged mortgage entry reflected in Sub-Registrar Encumbrance Certificate.",
                sources = mortgageSources,
                remediation = "Repay cooperative/bank dues and register formal Discharge Receipt at SRO.",
                patternRef = "pattern_03_ec_cooperative_mortgage_subdivision"
            )
        }

        // 6. SURVEY_RESURVEY_CORRELATION_GAP
        if (surveyRes.lineageEdges.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.SURVEY_RESURVEY_CORRELATION_GAP,
                severity = DiscrepancySeverity.HIGH,
                track = ResolutionTrack.REVENUE_AUTHORITY_DECISION,
                summary = "Old Survey (${surveyRes.oldSurveys.joinToString()}) vs Resurvey (${surveyRes.resurveys.joinToString()}) without certified Taluk A-Register Survey Correlation Statement.",
                sources = surveyRes.lineageEdges.first().evidenceSources,
                remediation = "Obtain certified Old-to-New Survey Correlation Statement from Taluk Office.",
                patternRef = "pattern_02_fmb_resurvey_boundary_drift"
            )
        }

        // 7. BOUNDARY_NEIGHBOR_CONFLICT (homoglyph-aware)
        val deedBounds = extractions.filter {
            it.documentType == DocumentType.SALE_DEED && it.extractedFields.boundariesNsew != null
        }
        val fmbBounds = extractions.filter {
            it.documentType == DocumentType.FMB_SKETCH && it.extractedFields.boundariesNsew != null
        }
        val boundaryConflictSources = mutableListOf<String>()
        var boundaryDetail = ""

        outer@ for (deed in deedBounds) {
            val db = deed.extractedFields.boundariesNsew!!
            for (fmb in fmbBounds) {
                val fb = fmb.extractedFields.boundariesNsew!!
                val sides = listOf(
                    "North" to (db.north to fb.north),
                    "South" to (db.south to fb.south),
                    "East" to (db.east to fb.east),
                    "West" to (db.west to fb.west)
                )
                for ((sideName, pair) in sides) {
                    val dv = pair.first?.trim().orEmpty()
                    val fv = pair.second?.trim().orEmpty()
                    if (dv.isEmpty() || fv.isEmpty()) continue
                    val dSv = SURVEY_TOKEN_RE.findAll(dv).map { it.value.uppercase() }.toSet()
                    val fSv = SURVEY_TOKEN_RE.findAll(fv).map { it.value.uppercase() }.toSet()
                    val dLow = dv.lowercase()
                    val fLow = fv.lowercase()

                    val homoglyphOverlap = dSv.any { ds ->
                        fSv.any { fs -> EntityAndSurveyResolver.isHomoglyphPair(ds, fs) }
                    }
                    if (homoglyphOverlap) {
                        for (ds in dSv) {
                            for (fs in fSv) {
                                if (EntityAndSurveyResolver.isHomoglyphPair(ds, fs)) {
                                    confusionCandidates.add(
                                        OcrConfusionCandidate(
                                            rawValue = fs,
                                            canonicalCandidate = ds,
                                            sourceFiles = listOf(deed.sourceFile, fmb.sourceFile).distinct().sorted(),
                                            reason = "Boundary OCR homoglyph candidate ($fs <-> $ds)"
                                        )
                                    )
                                }
                            }
                        }
                    }

                    val waterOrFenceConflict = (
                        "canal" in fLow || "poramboke" in fLow || "disputed" in fLow ||
                            "fence" in fLow || "வாய்க்கால்" in fLow
                        ) && ("canal" !in dLow && "வாய்க்கால்" !in dLow && (dSv intersect fSv).isEmpty())

                    val distinctSurveyConflict = dSv.isNotEmpty() && fSv.isNotEmpty() &&
                        (dSv intersect fSv).isEmpty() && !homoglyphOverlap && surveyRes.lineageEdges.isEmpty()

                    if (waterOrFenceConflict || distinctSurveyConflict) {
                        boundaryConflictSources.add(deed.sourceFile)
                        boundaryConflictSources.add(fmb.sourceFile)
                        boundaryDetail = "$sideName boundary conflict: Deed '$dv' vs FMB '$fv'."
                        break@outer
                    }
                }
            }
        }
        if (boundaryConflictSources.isEmpty()) {
            for (fmb in fmbBounds) {
                val fb = fmb.extractedFields.boundariesNsew!!
                val joined = listOfNotNull(fb.north, fb.south, fb.east, fb.west).joinToString(" ")
                if (Regex("disputed|fence", RegexOption.IGNORE_CASE).containsMatchIn(joined)) {
                    boundaryConflictSources.add(fmb.sourceFile)
                    boundaryDetail = "FMB sketch notes disputed boundary / fence ($joined)."
                }
            }
        }
        if (boundaryConflictSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.BOUNDARY_NEIGHBOR_CONFLICT,
                severity = DiscrepancySeverity.CRITICAL,
                track = ResolutionTrack.REVENUE_AUTHORITY_DECISION,
                summary = boundaryDetail,
                sources = boundaryConflictSources,
                remediation = "Conduct joint Taluk Surveyor field verification & Rectification Deed / FMB correction.",
                patternRef = "pattern_02_fmb_resurvey_boundary_drift"
            )
        }

        // 8. UNREGISTERED_CHAIN_TRANSFER
        val memoSources = extractions.filter { it.documentType == DocumentType.PRIVATE_SALE_MEMO }.map { it.sourceFile }
        if (memoSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.UNREGISTERED_CHAIN_TRANSFER,
                severity = DiscrepancySeverity.HIGH,
                track = ResolutionTrack.CIVIL_COURT_MATTER,
                summary = "Unregistered private sale agreement / cash receipt claims partial land transfer outside SRO registration.",
                sources = memoSources,
                remediation = "Resolve/cancel unregistered sale agreement legally and record registered release/settlement.",
                patternRef = "pattern_01_oral_partition_unmutated_patta_heirs"
            )
        }

        // 9. UNAUTHORIZED_GPA_OR_PARTIAL_SALE
        val gpaSources = extractions.filter { ex ->
            ex.documentType == DocumentType.ENCUMBRANCE_CERTIFICATE &&
                ex.extractedFields.encumbranceEntries.any {
                    it.nature.contains("power of attorney", ignoreCase = true) && !it.dischargeRecorded
                }
        }.map { it.sourceFile }
        if (gpaSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.UNAUTHORIZED_GPA_OR_PARTIAL_SALE,
                severity = DiscrepancySeverity.HIGH,
                track = ResolutionTrack.CIVIL_COURT_MATTER,
                summary = "Active unrevoked General Power of Attorney registered in EC without all legal heirs.",
                sources = gpaSources,
                remediation = "Execute registered Revocation of GPA at Sub-Registrar Office.",
                patternRef = "pattern_03_ec_cooperative_mortgage_subdivision"
            )
        }

        // 10. INFORMAL_CREDIT_PRESSURE
        val lenderSources = extractions.filter { it.documentType == DocumentType.MONEYLENDER_NOTICE }.map { it.sourceFile }
        if (lenderSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.INFORMAL_CREDIT_PRESSURE,
                severity = DiscrepancySeverity.HIGH,
                track = ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                summary = "Private moneylender demand notice asserts physical custody of original Mother Sale Deed.",
                sources = lenderSources,
                remediation = "Settle verified private claim / retrieve original parent Sale Deed prior to loan sanction.",
                patternRef = "pattern_03_ec_cooperative_mortgage_subdivision"
            )
        }

        // 11. RIVAL_OWNERSHIP_CLAIM_COURT
        val suitSources = extractions.filter { it.documentType == DocumentType.CIVIL_SUIT_SUMMONS }.map { it.sourceFile }
        if (suitSources.isNotEmpty()) {
            addDiscrepancy(
                category = DiscrepancyCategory.RIVAL_OWNERSHIP_CLAIM_COURT,
                severity = DiscrepancySeverity.CRITICAL,
                track = ResolutionTrack.CIVIL_COURT_MATTER,
                summary = "Pending civil suit (O.S.) and Tahsildar demarcation stay contesting title and possession.",
                sources = suitSources,
                remediation = "Collateral ineligible until final civil court decree / compromise disposal and revenue stay vacation.",
                patternRef = "pattern_02_fmb_resurvey_boundary_drift"
            )
        }

        // Sort discrepancies by severity (CRITICAL -> HIGH -> MEDIUM -> LOW)
        val sortedDiscrepancies = discrepancies.sortedBy { it.severity.ordinal }

        val critCount = sortedDiscrepancies.count { it.severity == DiscrepancySeverity.CRITICAL }
        val highCount = sortedDiscrepancies.count { it.severity == DiscrepancySeverity.HIGH }
        val medCount = sortedDiscrepancies.count { it.severity == DiscrepancySeverity.MEDIUM }
        val lowCount = sortedDiscrepancies.count { it.severity == DiscrepancySeverity.LOW }

        val rawScore = 96 - (critCount * 20 + highCount * 13 + medCount * 6 + lowCount * 3)
        val score = if (sortedDiscrepancies.isEmpty()) 96 else rawScore.coerceIn(12, 96)

        val hasCivilSuit = sortedDiscrepancies.any { it.category == DiscrepancyCategory.RIVAL_OWNERSHIP_CLAIM_COURT }
        val (status, riskTier, ltv) = when {
            hasCivilSuit || critCount >= 3 || score < 20 ->
                Triple(CollateralStatus.COLLATERAL_REJECT, "CRITICAL_REJECT", 0)
            sortedDiscrepancies.isNotEmpty() ->
                Triple(CollateralStatus.COLLATERAL_HOLD, if (score < 40) "HIGH_RISK_HOLD" else "MODERATE_HOLD", 0)
            else ->
                Triple(CollateralStatus.COLLATERAL_ELIGIBLE, "A-CLEAR", 75)
        }

        val rationale = when (status) {
            CollateralStatus.COLLATERAL_ELIGIBLE ->
                "Clean mutated title, consistent extent, and unencumbered EC."
            CollateralStatus.COLLATERAL_HOLD ->
                "${sortedDiscrepancies.size} cureable revenue/consensual/encumbrance defects require remediation."
            CollateralStatus.COLLATERAL_REJECT ->
                "Ineligible due to active civil litigation or severe overlapping title defects."
        }

        val deedExtent = extractions.firstOrNull { it.documentType == DocumentType.SALE_DEED }
            ?.extractedFields?.extent?.acres
        val evalExtent = extractions.firstOrNull {
            it.documentType in setOf(DocumentType.PATTA_CHITTA, DocumentType.FMB_SKETCH) &&
                it.extractedFields.extent?.acres != null
        }?.extractedFields?.extent?.acres ?: deedExtent

        val primarySurvey = surveyRes.primarySurveys.firstOrNull()
            ?: surveyRes.oldSurveys.firstOrNull()
            ?: "UNKNOWN"

        val bridge = TemenosCollateralBridge(
            caseReference = bundle.bundleId.uppercase(),
            loanApplicationId = "TEM-LOS-2026-${(abs(bundle.bundleId.hashCode()) % 90000) + 10000}",
            collateralAssessment = CollateralAssessment(
                collateralId = "COL-TN-${primarySurvey.replace('/', '-')}",
                collateralType = "AGRICULTURAL_SEMI_URBAN_LAND",
                collateralStatus = status,
                bankabilityScore = score,
                riskTier = riskTier,
                eligibleLtvPercent = ltv,
                evaluatedExtentAcres = evalExtent,
                deedExtentAcres = deedExtent,
                valuationHoldReason = sortedDiscrepancies.take(3).joinToString("; ") { it.summary }
                    .ifBlank { "Clear mutated title and clean EC" }
            ),
            detectedDiscrepancyFlags = sortedDiscrepancies.map {
                TemenosDiscrepancyFlag(
                    code = it.category.name,
                    severity = it.severity,
                    detail = it.summary
                )
            },
            collateralCureChecklist = sortedDiscrepancies.map { it.remediationAction }
        )

        val consentEntries = entityClusters.map { cl ->
            val consentStatus = when {
                cl.roles.any { it.contains("DECEASED", true) } -> "DECEASED"
                cl.roles.any { it.contains("RIVAL", true) } -> "CONTESTING"
                cl.roles.any { it.contains("APPLICANT", true) || it.contains("SELLER", true) } -> "INITIATING"
                else -> "CONSENT_REQUIRED"
            }
            CoHeirConsentEntry(
                name = cl.canonicalName,
                roleHint = cl.roles.joinToString(),
                consentStatus = consentStatus,
                evidenceSources = cl.sources
            )
        }

        val consentPacket = CoHeirConsentPacket(
            bundleId = bundle.bundleId,
            primarySurvey = primarySurvey,
            detectedPartiesOrHeirs = consentEntries,
            disputedItemsSummary = sortedDiscrepancies.map { "${it.category.name}: ${it.summary}" },
            bilingualConsentPromptEn = "Confirm family/co-heir consent and boundary verification for Survey No. $primarySurvey (${sortedDiscrepancies.size} findings).",
            bilingualConsentPromptTa = "சர்வே எண் $primarySurvey நிலத்திற்கான வாரிசு சம்மதம் மற்றும் எல்லை சரிபார்ப்பை உறுதிப்படுத்தவும் (${sortedDiscrepancies.size} குறிப்புகள்)."
        )

        return BundleReconciliationReport(
            bundleId = bundle.bundleId,
            documentCount = bundle.documents.size,
            vlmEscalatedFiles = vlmEscalatedFiles,
            oldSurveys = surveyRes.oldSurveys,
            resurveys = surveyRes.resurveys,
            primarySurveys = surveyRes.primarySurveys,
            surveyLineageEdges = surveyRes.lineageEdges,
            ocrConfusionCandidates = confusionCandidates.distinctBy { it.rawValue to it.canonicalCandidate },
            entityClusters = entityClusters,
            discrepancies = sortedDiscrepancies,
            readinessAssessment = ReadinessAssessment(
                collateralStatus = status,
                bankabilityScore = score,
                discrepancyCount = sortedDiscrepancies.size,
                rationale = rationale
            ),
            temenosCollateralBridge = bridge,
            coHeirConsentPacket = consentPacket
        )
    }
}
