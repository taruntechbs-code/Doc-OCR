# Phase 1 Handoff: Workspace Audit & Android OCR Intake Scaffold

## 1. Schema Summary (`gemini_document_extraction.schema.json`)

- **Schema Title / ID**: `GeminiLandDocumentExtraction` (`https://tangled-land-records.local/schemas/gemini_document_extraction.schema.json`)
- **Required Top-Level Fields**: `source_file`, `document_type`, `language_detected`, `extracted_fields`, `anomalies_observed`

| Path | JSON Type | Required | Nullable | Enum / Constraints / Notes |
|---|---|---|---|---|
| `source_file` | `string` | Yes | No | Artifact filename (e.g., `01_sale_deed_1994.pdf`) |
| `document_type` | `string` | Yes | No | Enum of 12 values: `SALE_DEED`, `PATTA_CHITTA`, `VAO_ADANGAL`, `ENCUMBRANCE_CERTIFICATE`, `FMB_SKETCH`, `LEGAL_HEIR_CERT`, `FAMILY_KOORCHIT`, `PRIVATE_SALE_MEMO`, `DEATH_CERTIFICATE`, `MONEYLENDER_NOTICE`, `LAWYER_NOTICE`, `CIVIL_SUIT_SUMMONS` |
| `language_detected` | `array<string>` | Yes | No | Language tags such as `"ta"`, `"en"` |
| `extracted_fields` | `object` | Yes | No | Nested structured extraction object |
| `extracted_fields.document_number` | `string \| null` | No | Yes | Registered doc number / reference |
| `extracted_fields.registration_date` | `string \| null` | No | Yes | Registration/issue date string |
| `extracted_fields.sro_name` | `string \| null` | No | Yes | Sub-Registrar Office name |
| `extracted_fields.patta_number` | `string \| null` | No | Yes | Taluk Patta number |
| `extracted_fields.survey_numbers` | `array<string>` | No | No | Current/primary survey numbers |
| `extracted_fields.old_survey_numbers` | `array<string>` | No | No | Pre-resurvey survey numbers |
| `extracted_fields.resurvey_numbers` | `array<string>` | No | No | Post-resurvey survey numbers |
| `extracted_fields.extent` | `object` | No | No | Land extent block |
| `extracted_fields.extent.raw_text` | `string \| null` | No | Yes | Verbatim extent text |
| `extracted_fields.extent.acres` | `number \| null` | No | Yes | Numeric extent in acres |
| `extracted_fields.extent.hectares` | `number \| null` | No | Yes | Numeric extent in hectares |
| `extracted_fields.parties` | `array<object>` | No | No | Executant/claimant/vendee/heir party entries |
| `extracted_fields.parties[].role` | `string` | No | No | Party role |
| `extracted_fields.parties[].name` | `string` | No | No | Party name |
| `extracted_fields.parties[].father_or_spouse_name` | `string \| null` | No | Yes | Parent/spouse identifier |
| `extracted_fields.parties[].status_note` | `string \| null` | No | Yes | Additional status note |
| `extracted_fields.boundaries_nsew` | `object` | No | No | Four-direction boundary recitals |
| `extracted_fields.boundaries_nsew.north` | `string \| null` | No | Yes | Northern boundary |
| `extracted_fields.boundaries_nsew.south` | `string \| null` | No | Yes | Southern boundary |
| `extracted_fields.boundaries_nsew.east` | `string \| null` | No | Yes | Eastern boundary |
| `extracted_fields.boundaries_nsew.west` | `string \| null` | No | Yes | Western boundary |
| `extracted_fields.encumbrance_entries` | `array<object>` | No | No | EC transaction rows |
| `extracted_fields.encumbrance_entries[].doc_no_year` | `string` | No | No | Document number/year |
| `extracted_fields.encumbrance_entries[].nature` | `string` | No | No | Transaction nature (mortgage, sale, GPA, etc.) |
| `extracted_fields.encumbrance_entries[].executant` | `string` | No | No | Executant party |
| `extracted_fields.encumbrance_entries[].claimant` | `string` | No | No | Claimant party |
| `extracted_fields.encumbrance_entries[].amount_inr` | `number \| null` | No | Yes | Consideration/mortgage value in INR |
| `extracted_fields.encumbrance_entries[].discharge_recorded` | `boolean` | No | No | Whether discharge receipt is recorded |
| `extracted_fields.handwritten_margin_notes` | `array<string>` | No | No | Margin/handwritten annotations |
| `anomalies_observed` | `array<string>` | Yes | No | Per-document anomalies |
| `extraction_confidence` | `number` | No | No | Range `[0.0, 1.0]` |

### Related Bundle & Bridge Schemas
- `bundle_ground_truth.schema.json` (`LandRecordBundleGroundTruth`): Case-level multi-document schema requiring `bundle_id`, `case_name`, `jurisdiction` (`state`, `district`, `taluk`, `village`, `sro`), `loan_application_context`, `canonical_property`, `documents` (with `holder_silo` enum), `discrepancies` (12 discrepancy categories, `CRITICAL/HIGH/MEDIUM/LOW`, 3 `resolution_track` values), and `expected_outcome` (with `temenos_collateral_bridge`). Optional: `case_type`, `language_detected`, `legal_heirs`, `readiness_assessment`.
- `temenos_collateral_bridge.example.json`: Downstream Temenos Transact / LOS collateral payload (`bridgeVersion`, `targetSystem`, `caseReference`, `loanApplicationId`, `collateralAssessment`, `detectedDiscrepancyFlags`, `collateralCureChecklist`).

---

## 2. Dataset Audit Summary

Machine-readable audit saved to [phase1_dataset_audit.json](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/docs/phase1_dataset_audit.json) via [audit_dataset.py](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/scripts/audit_dataset.py).

### PDFs (All 15 PDFs / 22 Pages are `SCANNED_RASTER_ONLY`, A4 `595.28x841.89` pt, 0 Selectable Text Chars)

| Bundle | File | Pages | Size (MB) | Dims (pt) | Text Chars | Embedded Imgs | Content Kind |
|---|---|---:|---:|---|---:|---:|---|
| `bundle_a_unpartitioned_estate` | `01_sale_deed_1994.pdf` | 2 | 2.2373 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |
| `bundle_a_unpartitioned_estate` | `02_taluk_patta_chitta_2025.pdf` | 1 | 0.9617 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_a_unpartitioned_estate` | `04_subregistrar_ec_1990_2026.pdf` | 1 | 0.9473 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_a_unpartitioned_estate` | `07_lawyer_preliminary_note_2025.pdf` | 1 | 0.7136 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_b_boundary_drift` | `01_pre_resurvey_sale_deed_1989.pdf` | 2 | 2.2360 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |
| `bundle_b_boundary_drift` | `02_current_patta_resurvey_2025.pdf` | 1 | 0.9659 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_b_boundary_drift` | `04_subregistrar_ec_1988_2026.pdf` | 1 | 0.9167 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_c_clean_control` | `01_sale_deed_2018.pdf` | 2 | 1.9677 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |
| `bundle_c_clean_control` | `02_mutated_patta_2025.pdf` | 1 | 0.8604 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_c_clean_control` | `03_subregistrar_ec_2015_2026.pdf` | 1 | 0.8220 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_d_heavily_entangled_estate` | `01_sro_sale_deed_1983_faded_scan.pdf` | 2 | 1.7785 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |
| `bundle_d_heavily_entangled_estate` | `02_taluk_patta_chitta_2025_unmutated.pdf` | 1 | 0.9595 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_d_heavily_entangled_estate` | `04_subregistrar_ec_1980_2026.pdf` | 1 | 0.9657 | 595.28x841.89 | 0 | 1 | `SCANNED_RASTER_ONLY` |
| `bundle_d_heavily_entangled_estate` | `07_death_cert_and_moneylender_notice.pdf` | 2 | 1.8234 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |
| `bundle_d_heavily_entangled_estate` | `08_lawyer_notice_and_rival_claim_suit.pdf` | 2 | 1.5835 | 595.28x841.89 | 0 | 2 | `SCANNED_RASTER_ONLY` |

### PNGs (All 8 PNGs are 3-Channel RGB)

| Bundle | File | Resolution | Mode (Ch) | Size (MB) | LapVar | Luma p5 / p50 / p95 | Spread (p95-p5) |
|---|---|---|---|---:|---:|---|---:|
| `bundle_a_unpartitioned_estate` | `03_vao_adangal_handwritten_note.png` | 1400x1980 | RGB (3) | 4.6326 | 2664.89 | 156.0 / 221.0 / 239.0 | 83.0 |
| `bundle_a_unpartitioned_estate` | `05_fmb_boundary_sketch.png` | 1785x1462 | RGB (3) | 3.1943 | 1226.62 | 203.0 / 232.0 / 239.0 | 36.0 |
| `bundle_a_unpartitioned_estate` | `06_unregistered_koorchit_2012.png` | 1400x1980 | RGB (3) | 4.3931 | 1515.71 | 139.0 / 213.0 / 238.0 | 99.0 |
| `bundle_b_boundary_drift` | `03_fmb_boundary_conflict_sketch.png` | 1785x1462 | RGB (3) | 3.2044 | 1267.29 | 205.0 / 232.0 / 239.0 | 34.0 |
| `bundle_c_clean_control` | `04_fmb_aligned_sketch.png` | 1785x1462 | RGB (3) | 1.9027 | 1241.47 | 212.0 / 232.0 / 237.0 | 25.0 |
| `bundle_d_heavily_entangled_estate` | `03_vao_adangal_tamil_only_2025.png` | 1400x1980 | RGB (3) | 4.6235 | 2577.07 | 160.0 / 221.0 / 239.0 | 79.0 |
| `bundle_d_heavily_entangled_estate` | `05_fmb_boundary_sketch_worn.png` | 1785x1462 | RGB (3) | 3.2315 | 1255.07 | 190.0 / 231.0 / 239.0 | 49.0 |
| `bundle_d_heavily_entangled_estate` | `06_unregistered_chain_koorchit_and_sale_memo.png` | 1400x2240 | RGB (3) | 4.7755 | 1395.29 | 103.0 / 210.0 / 237.0 | 134.0 |

### `ground_truth.json` Coverage

| Bundle | Exists | Case Type | Docs | Heirs | Discrepancies | Blocking Conds | Expected Status | Score |
|---|---|---|---:|---:|---:|---:|---|---:|
| `bundle_a_unpartitioned_estate` | Yes | `UNPARTITIONED_ESTATE` | 7 | 4 | 5 | 4 | `COLLATERAL_HOLD` | 28 |
| `bundle_b_boundary_drift` | Yes | `BOUNDARY_DRIFT` | 4 | 1 | 2 | 2 | `COLLATERAL_HOLD` | 52 |
| `bundle_c_clean_control` | Yes | `CLEAN_CONTROL` | 4 | 1 | 0 | 0 | `COLLATERAL_ELIGIBLE` | 96 |
| `bundle_d_heavily_entangled_estate` | Yes | `HEAVILY_ENTANGLED_DISPUTED` | 8 | 5 | 11 | 6 | `COLLATERAL_REJECT` | 16 |

---

## 3. `./android-ocr-app/` Directory Tree & Version Catalog

```text
android-ocr-app/
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── settings.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/landocr/
        │   │   ├── MainActivity.kt
        │   │   ├── intake/
        │   │   │   ├── CameraCaptureSheet.kt
        │   │   │   ├── ImageDecoderHelper.kt
        │   │   │   └── PdfPageRasterizer.kt
        │   │   ├── model/
        │   │   │   └── GeminiDocumentExtraction.kt
        │   │   ├── ocr/
        │   │   │   ├── OcrEngine.kt
        │   │   │   └── OcrModels.kt
        │   │   ├── preprocess/
        │   │   │   ├── DocumentPreprocessor.kt
        │   │   │   ├── ImagePreprocessorCore.kt
        │   │   │   └── PreprocessModels.kt
        │   │   └── ui/
        │   │       ├── LandOcrHomeScreen.kt
        │   │       └── Theme.kt
        │   └── res/values/
        │       ├── strings.xml
        │       └── themes.xml
        └── test/java/com/landocr/
            ├── model/
            │   └── GeminiDocumentExtractionSerializationTest.kt
            └── preprocess/
                └── ImagePreprocessorCoreTest.kt
```

### Version Catalog (`gradle/libs.versions.toml`)
- **Gradle Wrapper**: `9.6.0`
- **AGP**: `9.5.3` (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`)
- **Kotlin / Compose / Serialization Plugins**: `2.2.10` (built-in AGP 9 Kotlin + `kotlin-compose` + `kotlin-serialization`)
- **Compose BOM**: `2026.02.01`
- **AndroidX**: `core-ktx:1.16.0`, `lifecycle-runtime-ktx:2.9.4`, `activity-compose:1.10.1`, `camerax:1.4.1`, `exifinterface:1.4.0`
- **Serialization**: `kotlinx-serialization-json:1.8.1`
- **Tests**: `junit:4.13.2`
- **Phase 2 Extension Point**: Commented `onnxruntime-android` (`1.20.0`) placeholder; **Google ML Kit Text Recognition omitted** (no Tamil script support).

---

## 4. Environment, SDK & Verification Notes

- **Android SDK**: `C:\Users\tarun\AppData\Local\Android\Sdk` with `platforms\android-35` and `build-tools\34.0.0` / `36.0.0` already present.
- **JDK Note**: System default `java` on `PATH` is JDK `1.8.0_401`, which cannot run Gradle 9 / AGP 9. Builds must run with Android Studio's JBR (`JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`, OpenJDK `25.0.4.1`).
- **Gradle Wrapper Note**: `gradle wrapper` URL validation against `services.gradle.org` failed initially, so wrapper generation used `--no-validate-url` against the locally cached `gradle-9.6.0-bin`.
- **Verification Command**:
  `./gradlew.bat testDebugUnitTest assembleDebug --no-daemon` (with `JAVA_HOME` set to Android Studio JBR)
  - **Result**: `BUILD SUCCESSFUL in 18s` (exit code 0)
  - **Unit Tests**: 7/7 passed (`GeminiDocumentExtractionSerializationTest`: 3 passed; `ImagePreprocessorCoreTest`: 4 passed; 0 skipped, 0 failed)
  - **Debug APK**: `android-ocr-app/app/build/outputs/apk/debug/app-debug.apk` built successfully.
