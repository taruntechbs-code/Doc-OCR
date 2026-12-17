package com.landocr.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 1:1 Kotlin representation of `gemini_document_extraction.schema.json`.
 */
@Serializable
data class GeminiDocumentExtraction(
    @SerialName("source_file")
    val sourceFile: String,
    @SerialName("document_type")
    val documentType: DocumentType,
    @SerialName("language_detected")
    val languageDetected: List<String>,
    @SerialName("extracted_fields")
    val extractedFields: ExtractedFields,
    @SerialName("anomalies_observed")
    val anomaliesObserved: List<String>,
    @SerialName("extraction_confidence")
    val extractionConfidence: Double? = null
)

@Serializable
enum class DocumentType {
    @SerialName("SALE_DEED")
    SALE_DEED,

    @SerialName("PATTA_CHITTA")
    PATTA_CHITTA,

    @SerialName("VAO_ADANGAL")
    VAO_ADANGAL,

    @SerialName("ENCUMBRANCE_CERTIFICATE")
    ENCUMBRANCE_CERTIFICATE,

    @SerialName("FMB_SKETCH")
    FMB_SKETCH,

    @SerialName("LEGAL_HEIR_CERT")
    LEGAL_HEIR_CERT,

    @SerialName("FAMILY_KOORCHIT")
    FAMILY_KOORCHIT,

    @SerialName("PRIVATE_SALE_MEMO")
    PRIVATE_SALE_MEMO,

    @SerialName("DEATH_CERTIFICATE")
    DEATH_CERTIFICATE,

    @SerialName("MONEYLENDER_NOTICE")
    MONEYLENDER_NOTICE,

    @SerialName("LAWYER_NOTICE")
    LAWYER_NOTICE,

    @SerialName("CIVIL_SUIT_SUMMONS")
    CIVIL_SUIT_SUMMONS
}

@Serializable
data class ExtractedFields(
    @SerialName("document_number")
    val documentNumber: String? = null,
    @SerialName("registration_date")
    val registrationDate: String? = null,
    @SerialName("sro_name")
    val sroName: String? = null,
    @SerialName("patta_number")
    val pattaNumber: String? = null,
    @SerialName("survey_numbers")
    val surveyNumbers: List<String> = emptyList(),
    @SerialName("old_survey_numbers")
    val oldSurveyNumbers: List<String> = emptyList(),
    @SerialName("resurvey_numbers")
    val resurveyNumbers: List<String> = emptyList(),
    @SerialName("extent")
    val extent: ExtentInfo? = null,
    @SerialName("parties")
    val parties: List<PartyInfo> = emptyList(),
    @SerialName("boundaries_nsew")
    val boundariesNsew: BoundariesNsew? = null,
    @SerialName("encumbrance_entries")
    val encumbranceEntries: List<EncumbranceEntry> = emptyList(),
    @SerialName("handwritten_margin_notes")
    val handwrittenMarginNotes: List<String> = emptyList()
)

@Serializable
data class ExtentInfo(
    @SerialName("raw_text")
    val rawText: String? = null,
    @SerialName("acres")
    val acres: Double? = null,
    @SerialName("hectares")
    val hectares: Double? = null
)

@Serializable
data class PartyInfo(
    @SerialName("role")
    val role: String,
    @SerialName("name")
    val name: String,
    @SerialName("father_or_spouse_name")
    val fatherOrSpouseName: String? = null,
    @SerialName("status_note")
    val statusNote: String? = null
)

@Serializable
data class BoundariesNsew(
    @SerialName("north")
    val north: String? = null,
    @SerialName("south")
    val south: String? = null,
    @SerialName("east")
    val east: String? = null,
    @SerialName("west")
    val west: String? = null
)

@Serializable
data class EncumbranceEntry(
    @SerialName("doc_no_year")
    val docNoYear: String,
    @SerialName("nature")
    val nature: String,
    @SerialName("executant")
    val executant: String,
    @SerialName("claimant")
    val claimant: String,
    @SerialName("amount_inr")
    val amountInr: Double? = null,
    @SerialName("discharge_recorded")
    val dischargeRecorded: Boolean = false
)
