# Phase 3 Handoff: Document Classifier, Structured Extraction & Offline-First Hybrid VLM Queue

## 1. Desktop Classification & Field-Extraction Evaluation

Source: [phase3_extraction_eval.json](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/docs/phase3_extraction_eval.json) via [eval_phase3_extraction.py](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/scripts/eval_phase3_extraction.py). Per-document JSON payloads are saved under [phase3_extracted_samples](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/docs/phase3_extracted_samples).

- **Document-Type Classification (`document_type` 12-value enum)**: **`23 / 23` (`100.0%`)** across all 4 bundles, including all 3 compound multi-document scans (`06_unregistered_chain_koorchit_and_sale_memo.png` -> `FAMILY_KOORCHIT, PRIVATE_SALE_MEMO`; `07_death_cert_and_moneylender_notice.pdf` -> `DEATH_CERTIFICATE, MONEYLENDER_NOTICE`; `08_lawyer_notice_and_rival_claim_suit.pdf` -> `LAWYER_NOTICE, CIVIL_SUIT_SUMMONS`).
- **Deterministic Field Recall (`ground_truth.json` read-only oracle)**: **`44 / 46` (`95.7%`)**
- **Hybrid Split**: `15` documents handled completely via `ON_DEVICE_RULE` (`VLM = NO`), `8` documents escalated to VLM (`VLM = YES`: all handwritten notes, koorchits, and FMB sketches).

| Bundle | File | Predicted Types | Extracted Summary (`ON_DEVICE_RULE`) | Missed GT Fields | Recall | VLM |
|---|---|---|---|---|---:|---|
| `bundle_a_unpartitioned_estate` | `01_sale_deed_1994.pdf` | `SALE_DEED` | `doc=1482/1994`, `patta=412`, `sv=[142/3B]`, `1.4ac/0.565ha`, `parties=1` | — | 4/4 | NO |
| `bundle_a_unpartitioned_estate` | `02_taluk_patta_chitta_2025.pdf` | `PATTA_CHITTA` | `doc=TN-PAT-2025-814-1423B`, `patta=814`, `sv=[142/38]` (OCR B->8), `1.33ac/0.538ha`, `parties=1` | `survey_no` | 3/4 | NO |
| `bundle_a_unpartitioned_estate` | `03_vao_adangal_handwritten_note.png` | `VAO_ADANGAL` | `patta=814`, `1.329ac/0.538ha`, deceased/oral-split anomalies | — | 0/0 | YES |
| `bundle_a_unpartitioned_estate` | `04_subregistrar_ec_1990_2026.pdf` | `ENCUMBRANCE_CERTIFICATE` | `doc=EC/TBM/2026/004192`, `sv=[142/38]`, `1.4ac`, `ec=2` (`1482/1994`, `3915/2008`) | — | 1/1 | NO |
| `bundle_a_unpartitioned_estate` | `05_fmb_boundary_sketch.png` | `FMB_SKETCH` | `sv=[142/3B]`, `1.33ac/0.538ha`, NSEW N/S | — | 3/3 | YES |
| `bundle_a_unpartitioned_estate` | `06_unregistered_koorchit_2012.png` | `FAMILY_KOORCHIT` | `1.4ac/0.567ha`, unregistered/oral anomalies | — | 0/0 | YES |
| `bundle_a_unpartitioned_estate` | `07_lawyer_preliminary_note_2025.pdf` | `LAWYER_NOTICE` | `doc=D-2011-33-0412`, `sv=[142/3B]`, `parties=1` (`S. Raghavan`), photocopy/varisu anomalies | — | 0/0 | NO |
| `bundle_b_boundary_drift` | `01_pre_resurvey_sale_deed_1989.pdf` | `SALE_DEED` | `doc=742/1989`, `patta=193`, `old_sv=[88/2]`, `0.85ac/0.345ha`, `parties=2` | — | 3/3 | NO |
| `bundle_b_boundary_drift` | `02_current_patta_resurvey_2025.pdf` | `PATTA_CHITTA` | `doc=TN-PAT-2025-1192-1194A`, `patta=1192`, `resurvey=[119/4A]`, `0.853ac/0.345ha` | — | 3/3 | NO |
| `bundle_b_boundary_drift` | `03_fmb_boundary_conflict_sketch.png` | `FMB_SKETCH` | `resurvey=[119/4A]`, `0.85ac/0.345ha`, NSEW | — | 1/1 | YES |
| `bundle_b_boundary_drift` | `04_subregistrar_ec_1988_2026.pdf` | `ENCUMBRANCE_CERTIFICATE` | `doc=EC/SRP/2026/001874`, `sv=[119/4A]`, `0.85ac`, `ec=1` | — | 0/0 | NO |
| `bundle_c_clean_control` | `01_sale_deed_2018.pdf` | `SALE_DEED` | `doc=4210/2018`, `patta=1680`, `sv=[205/1A2]`, `2.1ac/0.85ha`, `parties=2` | — | 4/4 | NO |
| `bundle_c_clean_control` | `02_mutated_patta_2025.pdf` | `PATTA_CHITTA` | `doc=TN-PAT-2025-2407-2051A2`, `patta=2407`, `sv=[205/1A2]`, `2.1ac/0.85ha`, `parties=1` (`S. Anitha`) | — | 4/4 | NO |
| `bundle_c_clean_control` | `03_subregistrar_ec_2015_2026.pdf` | `ENCUMBRANCE_CERTIFICATE` | `sv=[205/1A2]`, `2.1ac/0.85ha`, `ec=1` | — | 0/0 | NO |
| `bundle_c_clean_control` | `04_fmb_aligned_sketch.png` | `FMB_SKETCH` | `sv=[205/1A2]`, `2.1ac/0.85ha`, NSEW | — | 3/3 | YES |
| `bundle_d_heavily_entangled_estate` | `01_sro_sale_deed_1983_faded_scan.pdf` | `SALE_DEED` | `doc=742/1983`, `old_sv=[64/2]`, `2.25ac/0.911ha`, `parties=2` (`K. Thiruvengadam`, `P. Velayutham`) | — | 4/4 | NO |
| `bundle_d_heavily_entangled_estate` | `02_taluk_patta_chitta_2025_unmutated.pdf` | `PATTA_CHITTA` | `doc=TN-PAT-2025-412-1083A`, `patta=412`, `resurvey=[108/3A]`, `2.14ac/0.866ha`, `parties=1` | — | 4/4 | NO |
| `bundle_d_heavily_entangled_estate` | `03_vao_adangal_tamil_only_2025.png` | `VAO_ADANGAL` | `patta=412`, `2.1ac/0.85ha`, deceased/unmutated/oral-split anomalies | — | 1/1 | YES |
| `bundle_d_heavily_entangled_estate` | `04_subregistrar_ec_1980_2026.pdf` | `ENCUMBRANCE_CERTIFICATE` | `doc=EC/KDR/2026/009142`, `old_sv=[64/2]`, `resurvey=[108/3A]`, `ec=3` (`742/1983`, `1105/1998`, `2219/2014`) | — | 2/2 | NO |
| `bundle_d_heavily_entangled_estate` | `05_fmb_boundary_sketch_worn.png` | `FMB_SKETCH` | `resurvey=[108/3A]`, `2.14ac/0.866ha`, NSEW N | — | 2/2 | YES |
| `bundle_d_heavily_entangled_estate` | `06_unregistered_chain_koorchit_and_sale_memo.png` | `FAMILY_KOORCHIT, PRIVATE_SALE_MEMO` | Segment 1: `1.07ac`; Segment 2: `0.45ac`, `V. Murugan`, Tamil `கார்த்திகேயன்` | `buyer` (Latin initial garbled) | 1/2 | YES |
| `bundle_d_heavily_entangled_estate` | `07_death_cert_and_moneylender_notice.pdf` | `DEATH_CERTIFICATE, MONEYLENDER_NOTICE` | Seg 1: `D-2007-02-0194`, `P. Velayutham`; Seg 2: `KTF/REC/2026/408`, `K. THIRUMALAI FINANCE`, `V. Murugan`, `V. Kumar` | — | 0/0 | NO |
| `bundle_d_heavily_entangled_estate` | `08_lawyer_notice_and_rival_claim_suit.pdf` | `LAWYER_NOTICE, CIVIL_SUIT_SUMMONS` | Seg 1: `DRAFT/PNM/2026/77`; Seg 2: `O.S. 184/2025`, `R. Karthikeyan`, `V. Murugan`, `V. Kumar` | — | 1/1 | NO |

---

## 2. Files Added / Modified in `./android-ocr-app/`

- **Extraction (`com.landocr.extract`)**:
  - [TamilOcrNormalizer.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/TamilOcrNormalizer.kt)
  - [DocumentTypeClassifier.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/DocumentTypeClassifier.kt)
  - [DeterministicFieldExtractor.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/DeterministicFieldExtractor.kt)
- **Offline VLM Escalation Queue & Client (`com.landocr.vlm`)**:
  - [EscalationModels.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/vlm/EscalationModels.kt)
  - [OfflineEscalationQueue.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/vlm/OfflineEscalationQueue.kt)
  - [VlmExtractorClient.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/vlm/VlmExtractorClient.kt)
- **OCR Timing & Manifest / UI Updates**:
  - [TesseractOcrEngine.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/ocr/TesseractOcrEngine.kt) (added `LandOcrTiming` log breakdown)
  - [AndroidManifest.xml](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/AndroidManifest.xml) (`INTERNET`, `ACCESS_NETWORK_STATE`)
  - [app/src/debug/AndroidManifest.xml](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/debug/AndroidManifest.xml) + [network_security_config.xml](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/debug/res/xml/network_security_config.xml) (debug-only local proxy cleartext)
  - [LandOcrHomeScreen.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/ui/LandOcrHomeScreen.kt) (added Extract Structured JSON, extraction summary card, Copy Extraction JSON, Enqueue for VLM Fallback, expandable queue panel + Export Queue JSON, VLM mode/proxy URL config)
- **New JVM Unit Tests**:
  - [TamilOcrNormalizerTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/extract/TamilOcrNormalizerTest.kt)
  - [DocumentTypeClassifierTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/extract/DocumentTypeClassifierTest.kt)
  - [DeterministicFieldExtractorTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/extract/DeterministicFieldExtractorTest.kt)
  - [OfflineEscalationQueueTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/vlm/OfflineEscalationQueueTest.kt)

---

## 3. Gradle Verification, APK Size & Physical Device `LandOcrTiming`

- **Unit Tests**: `.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"` -> **`BUILD SUCCESSFUL in 40s`**, **29 / 29 passed** (`0` skipped, `0` failed):
  - `DeterministicFieldExtractorTest`: `4` passed
  - `DocumentTypeClassifierTest`: `4` passed
  - `TamilOcrNormalizerTest`: `2` passed
  - `GeminiDocumentExtractionSerializationTest`: `3` passed
  - `OcrModelsSerializationTest`: `1` passed
  - `ScriptDetectorTest`: `4` passed
  - `VlmFallbackRouterTest`: `6` passed
  - `ImagePreprocessorCoreTest`: `4` passed
  - `OfflineEscalationQueueTest`: `1` passed
- **Debug APK**: `.\gradlew.bat assembleDebug ...` -> **`BUILD SUCCESSFUL in 30s`**, final `app-debug.apk`: **`58,282,031` bytes (`55.58 MB`)** (`+0.68 MB` over Phase 2).
- **Physical Device Verification (`CPH2585`, `1a19f4d9`)**: `OnDeviceOcrSmokeTest` passed (`OK (1 test)`, `12.845s` total across all 4 staged docs):
  - `03_vao_adangal_tamil_only_2025.png` (`1400x1980`, `HANDWRITTEN_NOTE`, `psm=3`): `initMs=88 | setImageMs=13 | utf8TextMs=1568 | iteratorMs=7 | blocks=162 | totalMs=1733` (`avgConfidence=0.8242`, `scriptDetected=TAMIL`, `needsVlmFallback=true`)
  - `02_mutated_patta_2025.pdf`: `initMs=93 | setImageMs=21 | utf8TextMs=2209 | iteratorMs=9 | blocks=221 | totalMs=2414` (`avgConfidence=0.8785`)
  - `01_sro_sale_deed_1983_faded_scan.pdf`: Page 0 `totalMs=1724` (`initMs=81 | setImageMs=19 | utf8TextMs=1568 | iteratorMs=6`), Page 1 `totalMs=1660` (`initMs=79 | setImageMs=19 | utf8TextMs=1511 | iteratorMs=5`)
  - `05_fmb_boundary_sketch_worn.png` (`psm=11`): `initMs=92 | setImageMs=11 | utf8TextMs=1162 | iteratorMs=3 | blocks=142 | totalMs=1328` (`avgConfidence=0.7256`)

---

## 4. Honest Gaps Deferred to VLM Escalation & Phase 4

1. **Character Ambiguity on Low-Contrast / Handwritten Scans**: e.g. `142/3B` -> `142/38` in `02_taluk_patta_chitta_2025.pdf`, and `R. Karthikeyan` -> `(௩. Karihikeyan)` in `06_unregistered_chain_koorchit_and_sale_memo.png` (handled by VLM escalation queue).
2. **Spatial Diagram & Multi-Column Table Geometry (Phase 4)**: `FMB_SKETCH` visual boundary lines, arrow lengths/links, and unauthorized partition dashed lines require geometric layout/vision parsing + VLM escalation; cross-document lineage graph reconciliation (Old Survey `64/2` <-> Resurvey `108/3A`, deceased pattadar vs. death date vs. EC uncancelled mortgage, Temenos Collateral Bridge scoring) belongs in Phase 4.
