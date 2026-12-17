package com.landocr.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiDocumentExtractionSerializationTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
        prettyPrint = false
    }

    @Test
    fun `round-trip full extraction payload preserves exact schema keys and nested objects`() {
        val original = GeminiDocumentExtraction(
            sourceFile = "01_sro_sale_deed_1983_faded_scan.pdf",
            documentType = DocumentType.SALE_DEED,
            languageDetected = listOf("ta", "en"),
            extractedFields = ExtractedFields(
                documentNumber = "742/1983",
                registrationDate = "1983-03-11",
                sroName = "SRO Kundrathur",
                pattaNumber = "412",
                surveyNumbers = listOf("108/3A"),
                oldSurveyNumbers = listOf("64/2"),
                resurveyNumbers = listOf("108/3A"),
                extent = ExtentInfo(
                    rawText = "2 Acres 25 Cents",
                    acres = 2.25,
                    hectares = 0.911
                ),
                parties = listOf(
                    PartyInfo(
                        role = "VENDEE",
                        name = "P. Velayutham",
                        fatherOrSpouseName = "Ponnusamy",
                        statusNote = "Deceased in 2007 per VAO Adangal"
                    )
                ),
                boundariesNsew = BoundariesNsew(
                    north = "S.No. 64/1 (A. Gopalakrishnan)",
                    south = "Panchayat Cart Track",
                    east = "S.No. 65/3 (M. Rangasamy)",
                    west = "S.No. 64/3 Odai / Stream"
                ),
                encumbranceEntries = listOf(
                    EncumbranceEntry(
                        docNoYear = "1105/1998",
                        nature = "Simple Mortgage",
                        executant = "P. Velayutham",
                        claimant = "Kundrathur PACCS",
                        amountInr = 150000.0,
                        dischargeRecorded = false
                    )
                ),
                handwrittenMarginNotes = listOf("Old survey correlated in 1995 UDR")
            ),
            anomaliesObserved = listOf("Faded 1983 scan", "Extent drift vs Patta 412"),
            extractionConfidence = 0.87
        )

        val encoded = json.encodeToString(original)
        val rootObj = Json.parseToJsonElement(encoded).jsonObject

        assertTrue(rootObj.containsKey("source_file"))
        assertTrue(rootObj.containsKey("document_type"))
        assertTrue(rootObj.containsKey("language_detected"))
        assertTrue(rootObj.containsKey("extracted_fields"))
        assertTrue(rootObj.containsKey("anomalies_observed"))
        assertTrue(rootObj.containsKey("extraction_confidence"))
        assertEquals("SALE_DEED", rootObj["document_type"]?.jsonPrimitive?.content)

        val fieldsObj = rootObj["extracted_fields"]!!.jsonObject
        assertTrue(fieldsObj.containsKey("boundaries_nsew"))
        assertTrue(fieldsObj.containsKey("encumbrance_entries"))
        assertTrue(fieldsObj.containsKey("handwritten_margin_notes"))

        val decoded = json.decodeFromString<GeminiDocumentExtraction>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `deserializes minimal schema payload with nullable fields omitted or null`() {
        val rawJson = """
            {
              "source_file": "05_fmb_boundary_sketch_worn.png",
              "document_type": "FMB_SKETCH",
              "language_detected": ["ta"],
              "extracted_fields": {
                "document_number": null,
                "survey_numbers": ["108/3A"]
              },
              "anomalies_observed": ["Worn eastern boundary line"]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<GeminiDocumentExtraction>(rawJson)
        assertEquals("05_fmb_boundary_sketch_worn.png", parsed.sourceFile)
        assertEquals(DocumentType.FMB_SKETCH, parsed.documentType)
        assertEquals(listOf("ta"), parsed.languageDetected)
        assertNull(parsed.extractedFields.documentNumber)
        assertEquals(listOf("108/3A"), parsed.extractedFields.surveyNumbers)
        assertNull(parsed.extractedFields.extent)
        assertTrue(parsed.extractedFields.parties.isEmpty())
        assertNull(parsed.extractionConfidence)
    }

    @Test
    fun `all 12 DocumentType enum values round-trip cleanly`() {
        val expectedNames = listOf(
            "SALE_DEED",
            "PATTA_CHITTA",
            "VAO_ADANGAL",
            "ENCUMBRANCE_CERTIFICATE",
            "FMB_SKETCH",
            "LEGAL_HEIR_CERT",
            "FAMILY_KOORCHIT",
            "PRIVATE_SALE_MEMO",
            "DEATH_CERTIFICATE",
            "MONEYLENDER_NOTICE",
            "LAWYER_NOTICE",
            "CIVIL_SUIT_SUMMONS"
        )
        assertEquals(expectedNames.size, DocumentType.entries.size)
        for (name in expectedNames) {
            val payload = """
                {
                  "source_file": "sample.png",
                  "document_type": "$name",
                  "language_detected": ["en"],
                  "extracted_fields": {},
                  "anomalies_observed": []
                }
            """.trimIndent()
            val decoded = json.decodeFromString<GeminiDocumentExtraction>(payload)
            assertEquals(name, decoded.documentType.name)
            val reencoded = json.encodeToString(decoded)
            assertFalse(reencoded.isBlank())
        }
    }
}
