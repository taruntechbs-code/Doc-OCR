package com.landocr.reconcile

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemenosBridgeSerializationTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    @Test
    fun `round-trip TemenosCollateralBridge matches example contract keys`() {
        val bridge = TemenosCollateralBridge(
            caseReference = "BUNDLE_A_UNPARTITIONED_ESTATE",
            loanApplicationId = "TEM-LOS-2026-08419",
            collateralAssessment = CollateralAssessment(
                collateralId = "COL-TN-TAMBARAM-142-3B",
                collateralType = "AGRICULTURAL_SEMI_URBAN_LAND",
                collateralStatus = CollateralStatus.COLLATERAL_HOLD,
                bankabilityScore = 24,
                riskTier = "HIGH_RISK_HOLD",
                eligibleLtvPercent = 0,
                evaluatedExtentAcres = 1.33,
                deedExtentAcres = 1.40,
                valuationHoldReason = "Unpartitioned ancestral title with deceased pattadar"
            ),
            detectedDiscrepancyFlags = listOf(
                TemenosDiscrepancyFlag(
                    code = "UNMUTATED_DECEASED_PATTADAR",
                    severity = DiscrepancySeverity.CRITICAL,
                    detail = "Patta No. 814 stands in deceased owner K. Subramaniyan."
                )
            ),
            collateralCureChecklist = listOf("Complete Patta mutation via Tahsildar.")
        )

        val raw = json.encodeToString(bridge)
        val obj = Json.parseToJsonElement(raw).jsonObject
        assertTrue(obj.containsKey("bridgeVersion"))
        assertTrue(obj.containsKey("targetSystem"))
        assertTrue(obj.containsKey("caseReference"))
        assertTrue(obj.containsKey("loanApplicationId"))
        assertTrue(obj.containsKey("collateralAssessment"))
        assertTrue(obj.containsKey("detectedDiscrepancyFlags"))
        assertTrue(obj.containsKey("collateralCureChecklist"))

        val decoded = json.decodeFromString<TemenosCollateralBridge>(raw)
        assertEquals(bridge, decoded)
    }
}
