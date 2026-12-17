package com.landocr.export

import com.landocr.reconcile.CoHeirConsentEntry
import com.landocr.reconcile.CoHeirConsentPacket
import com.landocr.reconcile.CollateralAssessment
import com.landocr.reconcile.CollateralStatus
import com.landocr.reconcile.DetectedDiscrepancy
import com.landocr.reconcile.DiscrepancyCategory
import com.landocr.reconcile.DiscrepancySeverity
import com.landocr.reconcile.ReadinessAssessment
import com.landocr.reconcile.ResolutionTrack
import com.landocr.reconcile.TemenosCollateralBridge
import com.landocr.reconcile.TemenosDiscrepancyFlag
import com.landocr.reconcile.BundleReconciliationReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BilingualSummaryFormatterTest {

    private fun buildReport(
        status: CollateralStatus,
        score: Int,
        discrepancies: List<DetectedDiscrepancy>
    ): BundleReconciliationReport {
        val bridge = TemenosCollateralBridge(
            caseReference = "TEST_CASE",
            loanApplicationId = "TEM-LOS-2026-10001",
            collateralAssessment = CollateralAssessment(
                collateralId = "COL-TN-142-3B",
                collateralType = "AGRICULTURAL_SEMI_URBAN_LAND",
                collateralStatus = status,
                bankabilityScore = score,
                riskTier = "TEST",
                eligibleLtvPercent = if (status == CollateralStatus.COLLATERAL_ELIGIBLE) 75 else 0,
                evaluatedExtentAcres = 1.33,
                deedExtentAcres = 1.40,
                valuationHoldReason = "Test"
            ),
            detectedDiscrepancyFlags = discrepancies.map {
                TemenosDiscrepancyFlag(it.category.name, it.severity, it.summary)
            },
            collateralCureChecklist = discrepancies.map { it.remediationAction }
        )

        val packet = CoHeirConsentPacket(
            bundleId = "test_bundle",
            primarySurvey = "142/3B",
            detectedPartiesOrHeirs = listOf(
                CoHeirConsentEntry("S. Raghavan", "APPLICANT", "INITIATING", listOf("01_deed.pdf")),
                CoHeirConsentEntry("D. Meenakshi", "HEIR", "CONSENT_REQUIRED", listOf("03_adangal.png"))
            ),
            disputedItemsSummary = discrepancies.map { it.summary },
            bilingualConsentPromptEn = "Confirm co-heir consent for Survey No. 142/3B.",
            bilingualConsentPromptTa = "சர்வே எண் 142/3B நிலத்திற்கான வாரிசு சம்மதத்தை உறுதிப்படுத்தவும்."
        )

        return BundleReconciliationReport(
            bundleId = "test_bundle",
            documentCount = 4,
            vlmEscalatedFiles = emptyList(),
            oldSurveys = emptyList(),
            resurveys = emptyList(),
            primarySurveys = listOf("142/3B"),
            surveyLineageEdges = emptyList(),
            ocrConfusionCandidates = emptyList(),
            entityClusters = emptyList(),
            discrepancies = discrepancies,
            readinessAssessment = ReadinessAssessment(status, score, discrepancies.size, "Test"),
            temenosCollateralBridge = bridge,
            coHeirConsentPacket = packet
        )
    }

    @Test
    fun `formats ELIGIBLE HOLD and REJECT summaries with Tamil Unicode and legal disclaimer`() {
        val eligible = BilingualSummaryFormatter.format(buildReport(CollateralStatus.COLLATERAL_ELIGIBLE, 96, emptyList()))
        assertTrue(eligible.headlineTa.any { it.code in 0x0B80..0x0BFF })
        assertTrue(eligible.statusExplanationEn.contains("142/3B"))
        assertTrue(eligible.legalDisclaimerEn.contains("not legal advice", ignoreCase = true))
        assertTrue(eligible.legalDisclaimerTa.any { it.code in 0x0B80..0x0BFF })

        val holdDiscs = listOf(
            DetectedDiscrepancy(
                discrepancyId = "DISC-01",
                category = DiscrepancyCategory.UNMUTATED_DECEASED_PATTADAR,
                severity = DiscrepancySeverity.CRITICAL,
                resolutionTrack = ResolutionTrack.ADMINISTRATIVE_OR_CONSENSUAL,
                summary = "Patta stands in deceased owner's name.",
                conflictingSources = listOf("patta.pdf"),
                remediationAction = "Obtain Legal Heirship Certificate and mutate Patta."
            )
        )
        val hold = BilingualSummaryFormatter.format(buildReport(CollateralStatus.COLLATERAL_HOLD, 52, holdDiscs))
        assertEquals(CollateralStatus.COLLATERAL_HOLD, hold.collateralStatus)
        assertTrue(hold.actionStepsTa.first().contains("பட்டா"))
        assertTrue(hold.coHeirShareText.contains("D. Meenakshi"))
        assertTrue(hold.coHeirShareText.contains("சர்வே எண்"))

        val rejectDiscs = holdDiscs + DetectedDiscrepancy(
            discrepancyId = "DISC-02",
            category = DiscrepancyCategory.RIVAL_OWNERSHIP_CLAIM_COURT,
            severity = DiscrepancySeverity.CRITICAL,
            resolutionTrack = ResolutionTrack.CIVIL_COURT_MATTER,
            summary = "Pending civil suit O.S. 184/2025.",
            conflictingSources = listOf("suit.pdf"),
            remediationAction = "Await final civil court decree."
        )
        val reject = BilingualSummaryFormatter.format(buildReport(CollateralStatus.COLLATERAL_REJECT, 12, rejectDiscs))
        assertEquals(CollateralStatus.COLLATERAL_REJECT, reject.collateralStatus)
        assertTrue(reject.headlineTa.contains("தடை"))
        assertEquals(2, reject.actionStepsEn.size)
        assertEquals(2, reject.actionStepsTa.size)
    }
}
