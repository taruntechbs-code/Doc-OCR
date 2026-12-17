package com.landocr.reconcile

import com.landocr.model.DocumentType
import com.landocr.model.ExtractedFields
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.model.PartyInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntityAndSurveyResolverTest {

    @Test
    fun `links Tamil and English party names via phonetic consonant skeleton`() {
        assertTrue(EntityAndSurveyResolver.namesMatchPhonetically("P. Velayutham", "பி. வேலாயுதம்"))
        assertTrue(EntityAndSurveyResolver.namesMatchPhonetically("P. Velayudam", "வேலாயுதம் பி."))
        assertTrue(EntityAndSurveyResolver.namesMatchPhonetically("K. Subramanian", "K. Subramaniyan"))
        assertTrue(EntityAndSurveyResolver.namesMatchPhonetically("V. Murugan", "வி. முருகன்"))
        assertFalse(EntityAndSurveyResolver.namesMatchPhonetically("S. Anitha", "R. Karthikeyan"))
    }

    @Test
    fun `flags 142_3B vs 142_38 as OCR_CONFUSION_CANDIDATE rather than legal survey mismatch`() {
        val deed = GeminiDocumentExtraction(
            sourceFile = "01_sale_deed_1994.pdf",
            documentType = DocumentType.SALE_DEED,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(surveyNumbers = listOf("142/3B")),
            anomaliesObserved = emptyList()
        )
        val patta = GeminiDocumentExtraction(
            sourceFile = "02_taluk_patta_chitta_2025.pdf",
            documentType = DocumentType.PATTA_CHITTA,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(surveyNumbers = listOf("142/38")),
            anomaliesObserved = emptyList()
        )

        val res = EntityAndSurveyResolver.resolveSurveys(listOf(deed, patta))
        assertEquals(1, res.ocrConfusionCandidates.size)
        assertEquals("142/38", res.ocrConfusionCandidates.first().rawValue)
        assertEquals("142/3B", res.ocrConfusionCandidates.first().canonicalCandidate)
        assertEquals(listOf("142/3B"), res.primarySurveys)
        assertTrue(res.lineageEdges.isEmpty())
    }

    @Test
    fun `builds genuine Old-to-Resurvey lineage edge for 88_2 vs 119_4A`() {
        val oldDeed = GeminiDocumentExtraction(
            sourceFile = "01_pre_resurvey_sale_deed_1989.pdf",
            documentType = DocumentType.SALE_DEED,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(oldSurveyNumbers = listOf("88/2"), surveyNumbers = listOf("88/2")),
            anomaliesObserved = emptyList()
        )
        val newPatta = GeminiDocumentExtraction(
            sourceFile = "02_current_patta_resurvey_2025.pdf",
            documentType = DocumentType.PATTA_CHITTA,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(resurveyNumbers = listOf("119/4A"), surveyNumbers = listOf("119/4A")),
            anomaliesObserved = emptyList()
        )

        val res = EntityAndSurveyResolver.resolveSurveys(listOf(oldDeed, newPatta))
        assertTrue(res.ocrConfusionCandidates.isEmpty())
        assertEquals(1, res.lineageEdges.size)
        assertEquals("88/2", res.lineageEdges.first().fromOldSurvey)
        assertEquals("119/4A", res.lineageEdges.first().toResurvey)
    }

    @Test
    fun `clusters spelling variants while preserving original names`() {
        val d1 = GeminiDocumentExtraction(
            sourceFile = "deed.pdf",
            documentType = DocumentType.SALE_DEED,
            languageDetected = listOf("en"),
            extractedFields = ExtractedFields(parties = listOf(PartyInfo("VENDEE", "K. Subramanian"))),
            anomaliesObserved = emptyList()
        )
        val d2 = GeminiDocumentExtraction(
            sourceFile = "patta.pdf",
            documentType = DocumentType.PATTA_CHITTA,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(parties = listOf(PartyInfo("PATTADAR", "K. Subramaniyan"))),
            anomaliesObserved = emptyList()
        )
        val clusters = EntityAndSurveyResolver.clusterEntities(listOf(d1, d2))
        assertEquals(1, clusters.size)
        assertEquals(listOf("K. Subramanian", "K. Subramaniyan"), clusters.first().variants)
    }
}
