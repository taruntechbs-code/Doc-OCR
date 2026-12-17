package com.landocr.export

import com.landocr.reconcile.BundleReconciliationReport
import com.landocr.reconcile.CollateralStatus
import com.landocr.reconcile.DiscrepancyCategory
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BilingualFamilySummary(
    val bundleId: String,
    val collateralStatus: CollateralStatus,
    val bankabilityScore: Int,
    val headlineEn: String,
    val headlineTa: String,
    val statusExplanationEn: String,
    val statusExplanationTa: String,
    val actionStepsEn: List<String>,
    val actionStepsTa: List<String>,
    val legalDisclaimerEn: String,
    val legalDisclaimerTa: String,
    val coHeirShareText: String
)

/**
 * Pure-JVM formatter translating a technical [BundleReconciliationReport] into plain-language
 * Tamil + English guidance for families alongside a WhatsApp/SMS-ready co-heir consent message.
 */
object BilingualSummaryFormatter {

    private const val DISCLAIMER_EN =
        "Informational pre-check only — not legal advice. Final title validity, Patta mutation, and boundary determination rest strictly with Revenue Authorities and Civil Courts."
    private const val DISCLAIMER_TA =
        "இது தகவல் முன்னாய்வு மட்டுமே — சட்ட ஆலோசனை அல்ல. இறுதி உரிமை, பட்டா மாற்றம் மற்றும் எல்லை நிர்ணயம் வருவாய்த் துறை மற்றும் உரிமையியல் நீதிமன்றங்களின் அதிகாரத்திற்கு உட்பட்டது."

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun format(report: BundleReconciliationReport): BilingualFamilySummary {
        val status = report.readinessAssessment.collateralStatus
        val score = report.readinessAssessment.bankabilityScore
        val survey = report.primarySurveys.firstOrNull()
            ?: report.oldSurveys.firstOrNull()
            ?: "Unknown Survey"
        val discCount = report.discrepancies.size

        val (headlineEn, headlineTa, expEn, expTa) = when (status) {
            CollateralStatus.COLLATERAL_ELIGIBLE -> Quad(
                "Title Papers Aligned — Ready for Bank Review ($score/100)",
                "ஆவணங்கள் சீராக உள்ளன — வங்கி பரிசீலனைக்குத் தயார் ($score/100)",
                "Survey No. $survey shows consistent deed, Patta, and Encumbrance records across $discCount detected issues.",
                "சர்வே எண் $survey ஆவணங்கள் (பத்திரம், பட்டா மற்றும் வில்லங்கச் சான்று) எந்த முரண்பாடும் இன்றி ஒத்துப்போகின்றன."
            )
            CollateralStatus.COLLATERAL_HOLD -> Quad(
                "Hold: $discCount Paperwork Issues Need Fixing ($score/100)",
                "நிறுத்திவைப்பு: $discCount ஆவணக் குறைபாடுகள் சரிசெய்யப்பட வேண்டும் ($score/100)",
                "Before Survey No. $survey can be pledged or sold cleanly, $discCount revenue/registration gaps found across the submitted papers must be cured.",
                "சர்வே எண் $survey நிலத்தை அடமானம் வைக்கவோ விற்கவோ முன், ஆவணங்களில் கண்டறியப்பட்ட $discCount வருவாய் மற்றும் பதிவு குறைபாடுகளைச் சரிசெய்ய வேண்டும்."
            )
            CollateralStatus.COLLATERAL_REJECT -> Quad(
                "Blocked: Active Legal / Title Dispute Found ($score/100)",
                "தடை: நிலுவை வழக்கு அல்லது கடுமையான உரிமை முரண்பாடு உள்ளது ($score/100)",
                "Survey No. $survey cannot be accepted as collateral now due to $discCount serious defects (including active litigation or competing claims).",
                "சர்வே எண் $survey நிலத்தில் நிலுவை நீதிமன்ற வழக்கு அல்லது கடுமையான உரிமைச் சிக்கல்கள் ($discCount குறைபாடுகள்) உள்ளதால் தற்போது கடன் பிணையாக ஏற்க இயலாது."
            )
        }

        val stepsEn = mutableListOf<String>()
        val stepsTa = mutableListOf<String>()

        for (disc in report.discrepancies.take(5)) {
            stepsEn.add(disc.remediationAction)
            stepsTa.add(tamilActionFor(disc.category, disc.remediationAction))
        }
        if (stepsEn.isEmpty()) {
            stepsEn.add("Proceed with original parent deed verification and physical boundary inspection.")
            stepsTa.add("மூலப் பத்திரம் மற்றும் நேரில் நில எல்லை சரிபார்ப்புடன் அடுத்த கட்டத்திற்குச் செல்லலாம்.")
        }

        val consent = report.coHeirConsentPacket
        val shareText = buildString {
            appendLine("Land Record Co-Heir Consensus Check | நில ஆவண வாரிசு சம்மதச் சரிபார்ப்பு")
            appendLine("Survey No / சர்வே எண்: ${consent.primarySurvey}")
            appendLine("Status / நிலை: ${status.name} ($score/100)")
            if (consent.detectedPartiesOrHeirs.isNotEmpty()) {
                appendLine("Parties / நபர்கள்:")
                consent.detectedPartiesOrHeirs.take(6).forEach { entry ->
                    appendLine("- ${entry.name} (${entry.roleHint}) [${entry.consentStatus}]")
                }
            }
            if (consent.disputedItemsSummary.isNotEmpty()) {
                appendLine("Open Issues / கவனிக்க வேண்டியவை:")
                consent.disputedItemsSummary.take(4).forEachIndexed { i, item ->
                    appendLine("${i + 1}. $item")
                }
            }
            appendLine()
            appendLine(consent.bilingualConsentPromptEn)
            appendLine(consent.bilingualConsentPromptTa)
        }.trim()

        return BilingualFamilySummary(
            bundleId = report.bundleId,
            collateralStatus = status,
            bankabilityScore = score,
            headlineEn = headlineEn,
            headlineTa = headlineTa,
            statusExplanationEn = expEn,
            statusExplanationTa = expTa,
            actionStepsEn = stepsEn,
            actionStepsTa = stepsTa,
            legalDisclaimerEn = DISCLAIMER_EN,
            legalDisclaimerTa = DISCLAIMER_TA,
            coHeirShareText = shareText
        )
    }

    fun toJson(summary: BilingualFamilySummary): String = json.encodeToString(summary)

    private fun tamilActionFor(category: DiscrepancyCategory, fallbackEn: String): String = when (category) {
        DiscrepancyCategory.UNMUTATED_DECEASED_PATTADAR ->
            "வாரிசு சான்றிதழ் பெற்று வட்டாட்சியர் மூலம் பட்டா பெயர் மாற்றம் செய்யவும்."
        DiscrepancyCategory.AREA_EXTENT_DRIFT ->
            "தாலுகா நில அளவையர் மூலம் FMB அளவீடு செய்து பரப்பளவு வேறுபாட்டைச் சரிசெய்யவும்."
        DiscrepancyCategory.NAME_SPELLING_MISMATCH ->
            "பத்திரம் மற்றும் பட்டாவில் உள்ள பெயர் எழுத்துப் பிழைக்கு சான்று உறுதிமொழிப் பத்திரம் வழங்கவும்."
        DiscrepancyCategory.ABSENT_CO_HEIR_UNPARTITIONED ->
            "அனைத்து வாரிசுகளின் சம்மதத்துடன் பதிவு செய்யப்பட்ட பாகப்பிரிவினை அல்லது விடுதலைப் பத்திரம் பதிவு செய்யவும்."
        DiscrepancyCategory.UNRELEASED_MORTGAGE_ENCUMBRANCE ->
            "கூட்டுறவு / வங்கிக் கடனைத் தீர்த்து சார்பதிவாளர் அலுவலகத்தில் கடன் தீர்வு ரசீது பதிவு செய்யவும்."
        DiscrepancyCategory.SURVEY_RESURVEY_CORRELATION_GAP ->
            "பழைய சர்வே எண் மற்றும் மறு அளவை எண் இணைப்புச் சான்றிதழ் (A-Register) வட்டாட்சியரிடமிருந்து பெறவும்."
        DiscrepancyCategory.BOUNDARY_NEIGHBOR_CONFLICT ->
            "வட்டாட்சியர் மற்றும் நில அளவையர் முன்னிலையில் கூட்டு எல்லை அளவீடு செய்து திருத்தப் பத்திரம்/FMB சரிசெய்யவும்."
        DiscrepancyCategory.UNREGISTERED_CHAIN_TRANSFER ->
            "பதிவு செய்யப்படாத தனியார் விற்பனை ஒப்பந்தத்தைச் சட்டப்படி ரத்து செய்து பதிவு ஆவணம் மூலம் தீர்வு காணவும்."
        DiscrepancyCategory.UNAUTHORIZED_GPA_OR_PARTIAL_SALE ->
            "சார்பதிவாளர் அலுவலகத்தில் பொது அதிகாரப் பத்திரத்தை (GPA) முறைப்படி ரத்து செய்யவும்."
        DiscrepancyCategory.INFORMAL_CREDIT_PRESSURE ->
            "தனிநபர் கடன் கோரிக்கையைத் தீர்த்து மூலப் பத்திரத்தைத் திரும்பப் பெறவும்."
        DiscrepancyCategory.RIVAL_OWNERSHIP_CLAIM_COURT ->
            "நிலுவையில் உள்ள உரிமையியல் நீதிமன்ற வழக்கு மற்றும் வருவாய்த் துறை தடை நீங்கும் வரை காத்திருக்கவும்."
        DiscrepancyCategory.MISSING_HEIR_BRANCH ->
            "விடுபட்ட வாரிசு கிளைகளையும் சேர்த்து முழுமையான வாரிசு சான்றிதழ் பெறவும்."
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: String)
}
