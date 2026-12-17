package com.landocr.reconcile

import com.landocr.fmb.FmbSpatialReport
import com.landocr.model.BoundariesNsew
import com.landocr.model.DocumentType
import com.landocr.model.EncumbranceEntry
import com.landocr.model.ExtentInfo
import com.landocr.model.ExtractedFields
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.model.PartyInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossDocReconcilerTest {

    private fun entry(
        file: String,
        type: DocumentType,
        fields: ExtractedFields,
        anomalies: List<String> = emptyList(),
        fmb: FmbSpatialReport? = null
    ) = BundleDocumentEntry(
        sourceFile = file,
        extraction = GeminiDocumentExtraction(
            sourceFile = file,
            documentType = type,
            languageDetected = listOf("ta", "en"),
            extractedFields = fields,
            anomaliesObserved = anomalies
        ),
        fmbReport = fmb
    )

    @Test
    fun `reconciles all four case archetypes with accurate status, score ordering, and consent packet`() {
        // 1. Clean Control -> COLLATERAL_ELIGIBLE (96)
        val cleanBundle = CaseBundle(
            bundleId = "clean_case",
            documents = listOf(
                entry(
                    "deed.pdf", DocumentType.SALE_DEED,
                    ExtractedFields(
                        surveyNumbers = listOf("205/1A2"),
                        extent = ExtentInfo(acres = 2.10, hectares = 0.85),
                        parties = listOf(PartyInfo("VENDEE", "S. Anitha")),
                        boundariesNsew = BoundariesNsew(north = "205/1A1", south = "205/1B")
                    )
                ),
                entry(
                    "patta.pdf", DocumentType.PATTA_CHITTA,
                    ExtractedFields(
                        pattaNumber = "2407",
                        surveyNumbers = listOf("205/1A2"),
                        extent = ExtentInfo(acres = 2.10, hectares = 0.85),
                        parties = listOf(PartyInfo("PATTADAR", "S. Anitha"))
                    )
                ),
                entry(
                    "fmb.png", DocumentType.FMB_SKETCH,
                    ExtractedFields(
                        surveyNumbers = listOf("205/1A2"),
                        extent = ExtentInfo(acres = 2.10, hectares = 0.85),
                        boundariesNsew = BoundariesNsew(north = "205/1A1", south = "205/18") // OCR B->8 homoglyph
                    )
                )
            )
        )

        // 2. Boundary Drift -> COLLATERAL_HOLD
        val driftBundle = CaseBundle(
            bundleId = "drift_case",
            documents = listOf(
                entry(
                    "deed.pdf", DocumentType.SALE_DEED,
                    ExtractedFields(
                        oldSurveyNumbers = listOf("88/2"),
                        surveyNumbers = listOf("88/2"),
                        extent = ExtentInfo(acres = 0.85),
                        boundariesNsew = BoundariesNsew(north = "Old S.No. 88/1 (Muthusamy)")
                    )
                ),
                entry(
                    "patta.pdf", DocumentType.PATTA_CHITTA,
                    ExtractedFields(resurveyNumbers = listOf("119/4A"), surveyNumbers = listOf("119/4A"), extent = ExtentInfo(acres = 0.853))
                ),
                entry(
                    "fmb.png", DocumentType.FMB_SKETCH,
                    ExtractedFields(
                        resurveyNumbers = listOf("119/4A"),
                        surveyNumbers = listOf("119/4A"),
                        boundariesNsew = BoundariesNsew(north = "120/2 (Poramboke Canal)")
                    )
                )
            )
        )

        // 3. Unpartitioned Estate -> COLLATERAL_HOLD
        val unpartitionedBundle = CaseBundle(
            bundleId = "unpartitioned_case",
            documents = listOf(
                entry(
                    "deed.pdf", DocumentType.SALE_DEED,
                    ExtractedFields(
                        surveyNumbers = listOf("142/3B"),
                        extent = ExtentInfo(acres = 1.40),
                        parties = listOf(PartyInfo("VENDEE", "K. Subramanian"))
                    )
                ),
                entry(
                    "patta.pdf", DocumentType.PATTA_CHITTA,
                    ExtractedFields(
                        pattaNumber = "814",
                        surveyNumbers = listOf("142/3B"),
                        extent = ExtentInfo(acres = 1.33),
                        parties = listOf(PartyInfo("PATTADAR", "K. Subramaniyan"))
                    )
                ),
                entry(
                    "adangal.png", DocumentType.VAO_ADANGAL,
                    ExtractedFields(pattaNumber = "814"),
                    anomalies = listOf("Recorded owner / pattadar reported deceased", "Oral / unregistered family partition noted")
                ),
                entry(
                    "ec.pdf", DocumentType.ENCUMBRANCE_CERTIFICATE,
                    ExtractedFields(
                        encumbranceEntries = listOf(
                            EncumbranceEntry("3915/2008", "Simple Mortgage", "K. Subramanian", "Tambaram PACCS", 350000.0, false)
                        )
                    )
                )
            )
        )

        // 4. Heavily Entangled -> COLLATERAL_REJECT
        val entangledBundle = CaseBundle(
            bundleId = "entangled_case",
            documents = unpartitionedBundle.documents + listOf(
                entry("memo.png", DocumentType.PRIVATE_SALE_MEMO, ExtractedFields(extent = ExtentInfo(acres = 0.45))),
                entry("lender.pdf", DocumentType.MONEYLENDER_NOTICE, ExtractedFields(documentNumber = "KTF/1")),
                entry(
                    "suit.pdf", DocumentType.CIVIL_SUIT_SUMMONS,
                    ExtractedFields(documentNumber = "184/2025", parties = listOf(PartyInfo("RIVAL_CLAIMANT", "R. Karthikeyan")))
                )
            )
        )

        val cleanRep = CrossDocReconciler.reconcile(cleanBundle)
        val driftRep = CrossDocReconciler.reconcile(driftBundle)
        val unpartRep = CrossDocReconciler.reconcile(unpartitionedBundle)
        val entRep = CrossDocReconciler.reconcile(entangledBundle)

        assertEquals(CollateralStatus.COLLATERAL_ELIGIBLE, cleanRep.readinessAssessment.collateralStatus)
        assertEquals(96, cleanRep.readinessAssessment.bankabilityScore)
        assertEquals(1, cleanRep.ocrConfusionCandidates.size)

        assertEquals(CollateralStatus.COLLATERAL_HOLD, driftRep.readinessAssessment.collateralStatus)
        assertEquals(CollateralStatus.COLLATERAL_HOLD, unpartRep.readinessAssessment.collateralStatus)
        assertEquals(CollateralStatus.COLLATERAL_REJECT, entRep.readinessAssessment.collateralStatus)

        assertTrue(cleanRep.readinessAssessment.bankabilityScore > driftRep.readinessAssessment.bankabilityScore)
        assertTrue(driftRep.readinessAssessment.bankabilityScore > unpartRep.readinessAssessment.bankabilityScore)
        assertTrue(unpartRep.readinessAssessment.bankabilityScore > entRep.readinessAssessment.bankabilityScore)

        assertTrue(entRep.coHeirConsentPacket.detectedPartiesOrHeirs.isNotEmpty())
        assertTrue(entRep.coHeirConsentPacket.bilingualConsentPromptTa.contains("சர்வே எண்"))
    }
}
