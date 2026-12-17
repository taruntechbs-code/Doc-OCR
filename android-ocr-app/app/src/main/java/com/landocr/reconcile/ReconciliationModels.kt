package com.landocr.reconcile

import com.landocr.fmb.FmbSpatialReport
import com.landocr.model.GeminiDocumentExtraction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class DiscrepancyCategory {
    UNMUTATED_DECEASED_PATTADAR,
    AREA_EXTENT_DRIFT,
    NAME_SPELLING_MISMATCH,
    ABSENT_CO_HEIR_UNPARTITIONED,
    UNRELEASED_MORTGAGE_ENCUMBRANCE,
    SURVEY_RESURVEY_CORRELATION_GAP,
    BOUNDARY_NEIGHBOR_CONFLICT,
    UNREGISTERED_CHAIN_TRANSFER,
    UNAUTHORIZED_GPA_OR_PARTIAL_SALE,
    INFORMAL_CREDIT_PRESSURE,
    RIVAL_OWNERSHIP_CLAIM_COURT,
    MISSING_HEIR_BRANCH
}

@Serializable
enum class DiscrepancySeverity {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW
}

@Serializable
enum class ResolutionTrack {
    ADMINISTRATIVE_OR_CONSENSUAL,
    REVENUE_AUTHORITY_DECISION,
    CIVIL_COURT_MATTER
}

@Serializable
enum class CollateralStatus {
    COLLATERAL_ELIGIBLE,
    COLLATERAL_HOLD,
    COLLATERAL_REJECT
}

@Serializable
enum class TemenosDecision {
    ELIGIBLE,
    HOLD,
    REJECT
}

@Serializable
data class BundleDocumentEntry(
    val sourceFile: String,
    val extraction: GeminiDocumentExtraction,
    val fmbReport: FmbSpatialReport? = null,
    val needsVlmFallback: Boolean = false
)

@Serializable
data class CaseBundle(
    val bundleId: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val documents: List<BundleDocumentEntry> = emptyList()
)

@Serializable
data class SurveyLineageEdge(
    val fromOldSurvey: String,
    val toResurvey: String,
    val officialCorrelationPresent: Boolean = false,
    val evidenceSources: List<String> = emptyList()
)

@Serializable
data class EntityCluster(
    val canonicalName: String,
    val variants: List<String>,
    val roles: List<String>,
    val sources: List<String>,
    val notes: List<String> = emptyList()
)

@Serializable
data class OcrConfusionCandidate(
    val rawValue: String,
    val canonicalCandidate: String,
    val sourceFiles: List<String>,
    val reason: String
)

@Serializable
data class DetectedDiscrepancy(
    @SerialName("discrepancy_id")
    val discrepancyId: String,
    @SerialName("category")
    val category: DiscrepancyCategory,
    @SerialName("severity")
    val severity: DiscrepancySeverity,
    @SerialName("resolution_track")
    val resolutionTrack: ResolutionTrack,
    @SerialName("summary")
    val summary: String,
    @SerialName("conflicting_sources")
    val conflictingSources: List<String>,
    @SerialName("remediation_action")
    val remediationAction: String,
    @SerialName("court_pattern_ref")
    val courtPatternRef: String? = null
)

@Serializable
data class ReadinessAssessment(
    val collateralStatus: CollateralStatus,
    val bankabilityScore: Int,
    val discrepancyCount: Int,
    val rationale: String
)

@Serializable
data class CollateralAssessment(
    val collateralId: String,
    val collateralType: String,
    val collateralStatus: CollateralStatus,
    val bankabilityScore: Int,
    val riskTier: String,
    val eligibleLtvPercent: Int,
    val evaluatedExtentAcres: Double? = null,
    val deedExtentAcres: Double? = null,
    val valuationHoldReason: String
)

@Serializable
data class TemenosDiscrepancyFlag(
    val code: String,
    val severity: DiscrepancySeverity,
    val detail: String
)

/**
 * 1:1 Kotlin model matching `temenos_collateral_bridge.example.json`.
 */
@Serializable
data class TemenosCollateralBridge(
    val bridgeVersion: String = "1.0.0",
    val targetSystem: String = "Temenos Transact / Origination Collateral Management",
    val caseReference: String,
    val loanApplicationId: String,
    val collateralAssessment: CollateralAssessment,
    val detectedDiscrepancyFlags: List<TemenosDiscrepancyFlag>,
    val collateralCureChecklist: List<String>
)

@Serializable
data class CoHeirConsentEntry(
    val name: String,
    val roleHint: String,
    val consentStatus: String,
    val evidenceSources: List<String>
)

@Serializable
data class CoHeirConsentPacket(
    val bundleId: String,
    val primarySurvey: String,
    val detectedPartiesOrHeirs: List<CoHeirConsentEntry>,
    val disputedItemsSummary: List<String>,
    val bilingualConsentPromptEn: String,
    val bilingualConsentPromptTa: String
)

@Serializable
data class BundleReconciliationReport(
    val bundleId: String,
    val documentCount: Int,
    val vlmEscalatedFiles: List<String>,
    val oldSurveys: List<String>,
    val resurveys: List<String>,
    val primarySurveys: List<String>,
    val surveyLineageEdges: List<SurveyLineageEdge>,
    val ocrConfusionCandidates: List<OcrConfusionCandidate>,
    val entityClusters: List<EntityCluster>,
    val discrepancies: List<DetectedDiscrepancy>,
    val readinessAssessment: ReadinessAssessment,
    val temenosCollateralBridge: TemenosCollateralBridge,
    val coHeirConsentPacket: CoHeirConsentPacket
)
