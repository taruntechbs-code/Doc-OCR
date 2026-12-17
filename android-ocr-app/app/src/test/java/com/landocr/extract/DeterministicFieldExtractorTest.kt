package com.landocr.extract

import com.landocr.model.DocumentType
import com.landocr.model.GeminiDocumentExtraction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicFieldExtractorTest {

    private val json = Json { encodeDefaults = true }

    @Test
    fun `extracts mutated Patta with TN 0_85_0 hectare notation and bilingual pattadar`() {
        val pattaText = """
            பட்டா / சிட்டா விவரங்கள் (PATTA / CHITTA EXTRACT)
            Form 10(1) | Date: 14-12-2025 | Ref: TN-PAT-2025-2407-2051A2
            Survey & Sub-div 205/1A2 (கணினிமயமாக்கப்பட்ட பட்டா)
            REGISTERED PATTADAR DETAILS
            எஸ். அனிதா / S. Anitha வி. கார்த்திகேயன் / V. Karthikeyan
            SURVEY NUMBER & EXTENT SCHEDULE
            புஞ்சை / Punja (Dry) 0.85.0 ஹெக்டேர் 2.10 ஏக்கர்
        """.trimIndent()

        val ex = DeterministicFieldExtractor.extractSingle(
            sourceFile = "02_mutated_patta_2025.pdf",
            docType = DocumentType.PATTA_CHITTA,
            rawOrNormalizedText = pattaText,
            ocrConfidence = 0.87f
        )

        assertEquals("TN-PAT-2025-2407-2051A2", ex.extractedFields.documentNumber)
        assertEquals("14-12-2025", ex.extractedFields.registrationDate)
        assertEquals("2407", ex.extractedFields.pattaNumber)
        assertTrue(ex.extractedFields.surveyNumbers.contains("205/1A2"))
        assertEquals(2.1, ex.extractedFields.extent?.acres ?: 0.0, 0.01)
        assertEquals(0.85, ex.extractedFields.extent?.hectares ?: 0.0, 0.01)
        assertEquals("S. Anitha", ex.extractedFields.parties.firstOrNull()?.name)
        assertEquals("V. Karthikeyan", ex.extractedFields.parties.firstOrNull()?.fatherOrSpouseName)

        // Schema JSON round-trip check
        val roundTrip = json.decodeFromString<GeminiDocumentExtraction>(json.encodeToString(ex))
        assertEquals(ex, roundTrip)
    }

    @Test
    fun `extracts 1983 Sale Deed fields, parties, old survey, and NSEW boundaries`() {
        val deedText = """
            கிரயப் பத்திரம் / DEED OF ABSOLUTE SALE
            ஆவண எண் (0௦ No.): 742/1983 | SRO Kundrathur | Dated: 11-03-1983
            Old S.No. 64/2 | 2.25 Acres (225 சனெட் / 0.911 ஹெக்டேர்)
            by K. Thiruvengadam, S/o Kuppusamy Mudaliar, aged 55 years
            IN FAVOUR OF P. Velayutham, S/o Periyasamy Gounder, aged 42 years
            acquired vide Registered Partition Deed Doc No. 312/1964
            North: S.No. 64/1 (A. Gopalakrishnan)
            South: Panchayat Cart Track
            இழக்கு: S.No. 65/3 (M. Rangasamy)
            West: S.No. 64/3 Odai / Stream
        """.trimIndent()

        val ex = DeterministicFieldExtractor.extractSingle(
            sourceFile = "01_sro_sale_deed_1983_faded_scan.pdf",
            docType = DocumentType.SALE_DEED,
            rawOrNormalizedText = deedText,
            ocrConfidence = 0.85f
        )

        assertEquals("742/1983", ex.extractedFields.documentNumber)
        assertEquals("11-03-1983", ex.extractedFields.registrationDate)
        assertEquals("SRO Kundrathur", ex.extractedFields.sroName)
        assertTrue(ex.extractedFields.oldSurveyNumbers.contains("64/2"))
        assertEquals(2.25, ex.extractedFields.extent?.acres ?: 0.0, 0.01)
        assertEquals(0.911, ex.extractedFields.extent?.hectares ?: 0.0, 0.005)
        assertEquals(2, ex.extractedFields.parties.size)
        assertNotNull(ex.extractedFields.boundariesNsew?.north)
        assertNotNull(ex.extractedFields.boundariesNsew?.east)
    }

    @Test
    fun `extracts EC entries with INR amounts, discharge flags, and anomalies`() {
        val ecText = """
            ENCUMBRANCE CERTIFICATE — FORM NO. 15
            SRO Kundrathur | Cert No): EC/KDR/2026/009142 | நாள்: 14-04-2026
            Old S.No. 64/2 / Resurvey No. 108/3A | 2.25 Acres
            Doc 742/1983 11-03-1983 Rs. 48,000 1. K. Thiruvengadam 1. P. Velayutham Sale
            Doc 1105/1998 14-09-1998 Rs. 1,20,000 1. P. Velayutham 1. Poonamallee Co-op Society Simple Mortgage ACTIVE - NO DISCHARGE
            Doc 2219/2014 07-05-2014 N/A 1. V. Murugan 2. V. Kumar 1. S. Gunasekaran General Power of Attorney NO REVOCATION REGISTERED
        """.trimIndent()

        val ex = DeterministicFieldExtractor.extractSingle(
            sourceFile = "04_subregistrar_ec_1980_2026.pdf",
            docType = DocumentType.ENCUMBRANCE_CERTIFICATE,
            rawOrNormalizedText = ecText,
            ocrConfidence = 0.90f
        )

        assertEquals("EC/KDR/2026/009142", ex.extractedFields.documentNumber)
        assertEquals("SRO Kundrathur", ex.extractedFields.sroName)
        assertEquals(3, ex.extractedFields.encumbranceEntries.size)

        val sale = ex.extractedFields.encumbranceEntries[0]
        assertEquals("742/1983", sale.docNoYear)
        assertEquals(48000.0, sale.amountInr ?: 0.0, 0.1)
        assertTrue(sale.dischargeRecorded)

        val mortgage = ex.extractedFields.encumbranceEntries[1]
        assertEquals("1105/1998", mortgage.docNoYear)
        assertEquals(120000.0, mortgage.amountInr ?: 0.0, 0.1)
        assertFalse(mortgage.dischargeRecorded)

        val gpa = ex.extractedFields.encumbranceEntries[2]
        assertEquals("2219/2014", gpa.docNoYear)
        assertEquals("S. Gunasekaran", gpa.claimant)
        assertFalse(gpa.dischargeRecorded)

        assertTrue(ex.anomaliesObserved.any { it.contains("Undischarged mortgage") })
        assertTrue(ex.anomaliesObserved.any { it.contains("Power of Attorney") })
    }

    @Test
    fun `joins multi-line wrapped EC executant and claimant names cleanly`() {
        val wrappedEc = """
            ENCUMBRANCE CERTIFICATE — FORM NO. 15
            SRO Kundrathur | Cert No): EC/KDR/2026/009142 | Date: 14-04-2026
            Doc 1105/1998 14-09-1998 Rs. 1,20,000
            1. P. Velayutham 1. Poonamallee Agricultural
            Co-op Society
            S.No. 64/2 / 108/3A | 2.14 Acres
            ACTIVE - NO DISCHARGE
            Simple Mortgage

            Doc 2219/2014 07-05-2014 N/A (GPA)
            1. V. Murugan
            2. V. Kumar
            1. S. Gunasekaran (Broker /
            Agent)
            Resurvey 108/3A | 2.14 Acres
            ACTIVE - NO REVOCATION REGISTERED
            General Power of Attorney
        """.trimIndent()

        val ex = DeterministicFieldExtractor.extractSingle(
            sourceFile = "04_subregistrar_ec_1980_2026.pdf",
            docType = DocumentType.ENCUMBRANCE_CERTIFICATE,
            rawOrNormalizedText = wrappedEc,
            ocrConfidence = 0.90f
        )

        assertEquals(2, ex.extractedFields.encumbranceEntries.size)
        val mortgage = ex.extractedFields.encumbranceEntries[0]
        assertEquals("P. Velayutham", mortgage.executant)
        assertEquals("Poonamallee Agricultural Co-op Society", mortgage.claimant)

        val gpa = ex.extractedFields.encumbranceEntries[1]
        assertEquals("V. Murugan; V. Kumar", gpa.executant)
        assertEquals("S. Gunasekaran (Broker / Agent)", gpa.claimant)
    }

    @Test
    fun `extracts VAO Adangal deceased anomaly and converts cents to acres and hectares`() {
        val adangalText = """
            கிராமக் கணக்கு எண். 2 — அடங்கல் பதிவேடு
            108/3A 412 வேலாயுதம் பி. (காலஞ்சென்றவர் - 2007)
            2007-ல் பட்டாதாரர் பி. வேலாயுதம் இறந்தார்; வாரிசு மாற்றம் இல்லை.
            140 சென்ட் நிலம்
        """.trimIndent()

        val ex = DeterministicFieldExtractor.extractSingle(
            sourceFile = "03_vao_adangal_tamil_only_2025.png",
            docType = DocumentType.VAO_ADANGAL,
            rawOrNormalizedText = adangalText,
            ocrConfidence = 0.83f
        )

        assertEquals("412", ex.extractedFields.pattaNumber)
        assertEquals(1.40, ex.extractedFields.extent?.acres ?: 0.0, 0.01)
        assertEquals(0.567, ex.extractedFields.extent?.hectares ?: 0.0, 0.01)
        assertTrue(ex.anomaliesObserved.any { it.contains("deceased", ignoreCase = true) })
        assertTrue(ex.anomaliesObserved.any { it.contains("unmutated", ignoreCase = true) })
    }
}
