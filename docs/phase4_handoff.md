# Phase 4 Handoff: FMB Spatial Analyzer, Cross-Document Reconciliation & Temenos Collateral Bridge

## 1. Phase 3 EC Hotfix Summary (`04_subregistrar_ec_1980_2026.pdf`)

Updated multi-line EC row joining in [eval_phase3_extraction.py](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/scripts/eval_phase3_extraction.py) and [DeterministicFieldExtractor.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/DeterministicFieldExtractor.kt) (joining continuation lines ending in `/`, `Agri.`, `Agricultural`, `Primary`, `Co-op`, or starting with `Co-op`, `Credit`, `Society`, `Agent)`, `(PACCS)` onto their numbered party row while preserving raw `survey_numbers` untouched):

| Entry | Before Hotfix | After Hotfix |
|---|---|---|
| `Doc 742/1983` | `executant="K. Thiruvengadam"`, `claimant="P. Velayutham"` | `executant="K. Thiruvengadam"`, `claimant="P. Velayutham"` |
| `Doc 1105/1998` | `executant="P. Velayutham"`, `claimant="Poonamallee Agricultural"` (truncated) | `executant="P. Velayutham"`, `claimant="Poonamallee Agricultural Co-op Society"` |
| `Doc 2219/2014` | `executant="V. Murugan"`, `claimant=""` (dropped `2. V. Kumar` & wrapped `(Broker / Agent)`) | `executant="V. Murugan; V. Kumar"`, `claimant="S. Gunasekaran (Broker / Agent)"` |

*(Honest note: `04_subregistrar_ec_1990_2026.pdf` still has column-interleaved OCR reading order in `Doc 1482/1994` / `3915/2008`, though `3915/2008` mortgage `amount_inr=350000.0` and `discharge_recorded=false` extract cleanly.)*

---

## 2. Full 4-Bundle Reconciliation Evaluation vs. `ground_truth.json`

Source: [phase4_reconciliation_eval.json](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/docs/phase4_reconciliation_eval.json) via [eval_phase4_reconciliation.py](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/scripts/eval_phase4_reconciliation.py). Per-bundle outputs saved in [phase4_bundle_outputs](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/docs/phase4_bundle_outputs).

- **Status Accuracy**: **`4 / 4` (`100%`)**
- **Score Ranking Preserved**: **`True`** (`bundle_c` `96` > `bundle_b` `63` > `bundle_a` `24` > `bundle_d` `12`, matching oracle `96 > 52 > 28 > 16`)
- **Discrepancy Recall / Precision**: **`17 / 18` (`94.4%`)** recall, **`17 / 18` (`94.4%`)** precision
- **Phase 3 Timing Carryover Note**: On `CPH2585`, `03_vao_adangal_tamil_only_2025.png` resolved to **`1,733 ms`** OCR (`initMs=88 | setImageMs=13 | utf8TextMs=1568 | iteratorMs=7 | blocks=162`) + `836 ms` preprocess (`12.845 s` total across all 4 staged docs).

| Bundle | Pred Status | GT Status | Pred Score | GT Score | Recall | `OCR_CONFUSION_CANDIDATE` | Missed GT Discrepancies & VLM Explanation |
|---|---|---|---:|---:|---:|---|---|
| `bundle_a_unpartitioned_estate` | `COLLATERAL_HOLD` | `COLLATERAL_HOLD` | 24 | 28 | 5/5 | `142/38` <-> `142/3B` (`02_taluk_patta_chitta_2025.pdf`, `04_subregistrar_ec_1990_2026.pdf`) | None (`5/5` matched) |
| `bundle_b_boundary_drift` | `COLLATERAL_HOLD` | `COLLATERAL_HOLD` | 63 | 52 | 2/2 | — | None (`2/2` matched) |
| `bundle_c_clean_control` | `COLLATERAL_ELIGIBLE` | `COLLATERAL_ELIGIBLE` | 96 | 96 | 0/0 | `205/18` <-> `205/1B` (`01_sale_deed_2018.pdf`, `04_fmb_aligned_sketch.png`) | None (`0/0` — zero false positives) |
| `bundle_d_heavily_entangled_estate` | `COLLATERAL_REJECT` | `COLLATERAL_REJECT` | 12 | 16 | 10/11 | — | `MISSING_HEIR_BRANCH` (omitted granddaughter `S. Divya` is not named in any scanned artifact; `03_vao_adangal` and `06_koorchit` are escalated to VLM/Varisu check; reconciler emitted `ABSENT_CO_HEIR_UNPARTITIONED` for the unpartitioned oral split instead) |

---

## 3. FMB Spatial Analysis Summary (All 4 FMB PNGs)

| Bundle | File | Solid Segs | Interior Hough | Thin Dashed Rows | Worn Cells | `p5` / `LapVar` | Dashed Partition? | Worn? | Parsed Surveys / Extent / NSEW | `needsVlmGeometryReview` |
|---|---|---:|---:|---:|---:|---|---|---|---|---|
| `bundle_a` | `05_fmb_boundary_sketch.png` | 48 | 94 | 23 | 4 | 202.0 / 1243.9 | **True** | False | `142/3B`, `1.33 ac / 0.538 ha`, N=`142/3A`, S=`142/4` | **True** |
| `bundle_b` | `03_fmb_boundary_conflict_sketch.png` | 62 | 86 | 8 | 6 | 205.0 / 1284.5 | False | False | `119/4A`, `0.85 ac / 0.345 ha`, N=`120/2 Poramboke Canal`, S=`119/48` | **True** |
| `bundle_c` | `04_fmb_aligned_sketch.png` | 49 | 92 | 12 | 8 | 211.0 / 1241.6 | False | False | `205/1A2`, `2.10 ac / 0.85 ha`, N=`205/1A1`, S=`205/18` (`B->8`) | **True** |
| `bundle_d` | `05_fmb_boundary_sketch_worn.png` | 54 | 135 | 9 | 4 | 189.0 / 1271.8 | **True** | **True** | `108/3A`, `2.14 ac / 0.866 ha`, N=`109/1 Irrigation Canal`, S=`Panchayat Cart Track` | **True** |

---

## 4. Android Files Added/Modified, APK Size & Gradle Verification

- **Added (`com.landocr.fmb`, `com.landocr.reconcile`)**:
  - [FmbSketchAnalyzer.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/fmb/FmbSketchAnalyzer.kt)
  - [ReconciliationModels.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/reconcile/ReconciliationModels.kt)
  - [EntityAndSurveyResolver.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/reconcile/EntityAndSurveyResolver.kt)
  - [CrossDocReconciler.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/reconcile/CrossDocReconciler.kt)
  - [CaseBundleStore.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/reconcile/CaseBundleStore.kt)
- **Modified**:
  - [DeterministicFieldExtractor.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/DeterministicFieldExtractor.kt) (EC row joining)
  - [DocumentTypeClassifier.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/extract/DocumentTypeClassifier.kt) (warning cleanup)
  - [LandOcrHomeScreen.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/main/java/com/landocr/ui/LandOcrHomeScreen.kt) (added Case Bundle & Reconciliation UI + Copy Report/Temenos JSON)
- **New/Updated JVM Unit Tests**:
  - [FmbSketchAnalyzerTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/fmb/FmbSketchAnalyzerTest.kt) (`2` passed)
  - [EntityAndSurveyResolverTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/reconcile/EntityAndSurveyResolverTest.kt) (`4` passed)
  - [CrossDocReconcilerTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/reconcile/CrossDocReconcilerTest.kt) (`1` passed)
  - [TemenosBridgeSerializationTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/reconcile/TemenosBridgeSerializationTest.kt) (`1` passed)
  - [DeterministicFieldExtractorTest.kt](file:///C:/Users/tarun/Documents/My%20Projects/Doc-OCR/android-ocr-app/app/src/test/java/com/landocr/extract/DeterministicFieldExtractorTest.kt) (`5` passed)
- **Gradle Verification**:
  - `.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"`: **`BUILD SUCCESSFUL in 43s`**, **38 / 38 passed** (`0` skipped, `0` failed) across all 13 test classes.
  - `.\gradlew.bat assembleDebug ...`: **`BUILD SUCCESSFUL in 31s`**.
  - **Final `app-debug.apk` Size**: **`58,282,090` bytes (`55.58 MB`)**.
  - **Device Install (`CPH2585`, `1a19f4d9`)**: `adb install -r` succeeded (`Success`).
