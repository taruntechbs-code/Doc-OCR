package com.landocr.extract

import com.landocr.model.DocumentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTypeClassifierTest {

    @Test
    fun `classifies core Tamil and English land record documents without filename hints`() {
        val cases = listOf(
            DocumentType.SALE_DEED to "INDIA NON JUDICIAL\nகிரயப் பத்திரம் / DEED OF ABSOLUTE SALE\nhereinafter called the VENDOR\nSCHEDULE OF PROPERTY",
            DocumentType.PATTA_CHITTA to "பட்டா / சிட்டா விவரங்கள் (PATTA / CHITTA EXTRACT)\nForm 10(1) | Ref: TN-PAT-2025-2407-2051A2\nREGISTERED PATTADAR DETAILS",
            DocumentType.VAO_ADANGAL to "கிராமக் கணக்கு எண். 2 — அடங்கல் பதிவேடு\nபசலி ஆண்டு: 1434 (2024-2025)\nVAO குறிப்பு",
            DocumentType.ENCUMBRANCE_CERTIFICATE to "வில்லங்கச் சான்று (ENCUMBRANCE CERTIFICATE — FORM NO. 15)\nSearch Period: 01-01-1980 to 31-03-2026\nExecutant | Claimant",
            DocumentType.FMB_SKETCH to "புலப்படச் சுவடி (81/18 SKETCH) — மறு அளவை எண். 108/3A\nஅளவு: 1:1000\nவடக்கு (N): 118.4 m (592 Links)"
        )

        for ((expectedType, text) in cases) {
            val segments = DocumentTypeClassifier.classifyPages(listOf(0 to text))
            assertEquals("Expected $expectedType for snippet", 1, segments.size)
            assertEquals(expectedType, segments.first().primaryType)
            assertTrue(segments.first().confidence > 0.4f)
        }
    }

    @Test
    fun `splits single-page compound koorchit and private sale memo into two segments`() {
        val combinedPage = """
            1. குடும்ப கூறுசீட்டு / FAMILY ARRANGEMENT NOTE (2010)
            Date: 14-04-2010 | Survey No. 108/3A | குடும்ப நிலம் 2.14 ஏக்கரை பிரித்து அனுபவிப்பது என எழுதிக் கொண்ட குறிப்பு.
            2. தனியார் விற்பனை ஒப்பந்தம் மற்றும் ரசீது / PRIVATE SALE AGREEMENT & RECEIPT
            DATED 22-06-2017 — RS. 9,00,000/- CASH RECEIPT (KUTHAMBAKKAM)
            Seller: V. Murugan | Buyer: R. Karthikeyan
        """.trimIndent()

        val segments = DocumentTypeClassifier.classifyPages(listOf(0 to combinedPage))
        assertEquals(2, segments.size)
        assertEquals(DocumentType.FAMILY_KOORCHIT, segments[0].primaryType)
        assertEquals(DocumentType.PRIVATE_SALE_MEMO, segments[1].primaryType)
    }

    @Test
    fun `classifies two-page compound death cert plus moneylender notice and lawyer notice plus civil suit`() {
        val deathPlusMoneylender = listOf(
            0 to "GOVERNMENT OF TAMIL NADU\nஇறப்புச் சான்றிதழ் / DEATH CERTIFICATE\nDate of Death: 18-06-2007\nRegistrar (Birth & Death)",
            1 to "K. THIRUMALAI FINANCE (PRIVATE LENDING)\nURGENT LOAN DEFAULT & DEED-CUSTODY RECOVERY DEMAND NOTICE\nhand-loan Rs. 6,50,000/- at 36% per annum"
        )
        val segs1 = DocumentTypeClassifier.classifyPages(deathPlusMoneylender)
        assertEquals(listOf(DocumentType.DEATH_CERTIFICATE, DocumentType.MONEYLENDER_NOTICE), segs1.map { it.primaryType })

        val lawyerPlusSuit = listOf(
            0 to "ADVOCATE R. NATARAJAN, B.Sc., B.L.\nPoonamallee Bar Chamber\nDRAFT LEGAL NOTICE — PROPOSED CONVEYANCE OF SURVEY NO. 108/3A",
            1 to "IN THE COURT OF THE SUBORDINATE JUDGE, POONAMALLEE\nRIVAL CLAIM OBJECTION & PENDING CIVIL SUIT SUMMARY\nPlaintiff R. Karthikeyan has instituted 0.5. No. 184/2025 seeking permanent injunction\nSuit Schedule Property 0.45 Acres"
        )
        val segs2 = DocumentTypeClassifier.classifyPages(lawyerPlusSuit)
        assertEquals(listOf(DocumentType.LAWYER_NOTICE, DocumentType.CIVIL_SUIT_SUMMONS), segs2.map { it.primaryType })
    }

    @Test
    fun `merges two-page sale deed into a single SALE_DEED segment`() {
        val twoPageDeed = listOf(
            0 to "INDIA NON JUDICIAL\nகிரயப் பத்திரம் / DEED OF ABSOLUTE SALE\nDoc No.: 1482/1994\nhereinafter called the VENDOR",
            1 to "சொத்து விவரம் / SCHEDULE OF PROPERTY\nSurvey No. 142/3B\nNorth: Survey No. 142/3A"
        )
        val segments = DocumentTypeClassifier.classifyPages(twoPageDeed)
        assertEquals(1, segments.size)
        assertEquals(DocumentType.SALE_DEED, segments[0].primaryType)
        assertEquals(listOf(0, 1), segments[0].pageIndices)
    }
}
