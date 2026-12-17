# Tangled Land Audit (`Doc-OCR`)

Offline-first Tamil + English mobile OCR, structured land-record extraction, FMB boundary geometry analysis, and cross-document collateral reconciliation (`Android / Kotlin / Jetpack Compose`).

![Tangled Land Audit 3-Tab Dark UI](docs/phase5_phone_home.png)

---

## Problem Context

Rural and semi-urban land title files are routinely scattered across four unlinked institutional silos—the **Village Administrative Officer (VAO)**, **Taluk Office**, **Sub-Registrar Office / Document Writer**, and **Lawyer / Lender**. Common defects such as deceased/unmutated Pattadars, unregistered family Koorchits, missing registered partitions, boundary drift against Field Measurement Book (FMB) sketches, uncancelled mortgages, and pending civil suits render land unbankable until reconciled across every document in the bundle.

This project processes scanned PDFs, camera captures, handwritten Tamil VAO Adangals, and worn FMB boundary sketches directly on Android without requiring live internet access.

---

## Why Hybrid On-Device OCR (Not ML Kit)

- **Google ML Kit Text Recognition omitted:** ML Kit's on-device Latin/Devanagari models do not support **Tamil script** (`U+0B80..U+0BFF`).
- **Selected Engine — `Tesseract4Android 4.9.0` (`tam+eng` LSTM `tessdata_fast`):** Ships Apache-2.0 licensed native `libtesseract.so` / `libleptonica.so` libraries across Android ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) paired with `7.01 MB` of uncompressed `tessdata_fast` assets (`tam.traineddata` `3.09 MB` + `eng.traineddata` `3.92 MB`).
- **Skipped Alternative (`monkt/paddleocr-onnx`):** Inspected upstream model artifacts (`detection/v5/det.onnx` ~`84 MiB` + `languages/tamil/rec.onnx` ~`8.6 MiB` + `352`-byte `128`-token `dict.txt` lacking complete English/punctuation coverage)—impractical for an offline APK footprint and bilingual deeds.
- **Key Preprocessing Calibration Finding:** Benchmarking raw vs. pre-binarized vs. grayscale illumination normalization (`scripts/benchmark_ocr_phase2.py`) showed that hard adaptive pre-binarization (`CLAHE + adaptiveThreshold`) **degraded** Tesseract 5 LSTM accuracy (`0.865` raw -> `0.765` binarized; anchor recall `72/89` -> `49/89`) by erasing Tamil diacritics on table shading and speckle. Switching `DocumentPreprocessor.prepareForOcr` to **background-illumination normalization preserving 8-bit grayscale** raised benchmark mean confidence to **`0.868`** and key-anchor recall to **`78/89` (`87.6%`)**.

---

## Architecture Pipeline

```text
[CameraX Multi-Page / Gallery Image / Multi-PDF Batch Intake]
                             |
                             v
[DocumentPreprocessor]  (<=2400 px cap, shadow flatten, blur/skew quality metrics,
                         grayscale contrast normalization for OCR / FMB preservation)
                             |
                             v
[TesseractOcrEngine]    (tam+eng LSTM via Tesseract4Android 4.9.0, PSM by DocumentHint)
                             |
              +--------------+--------------+
              |                             |
              v                             v
[VlmFallbackRouter]                [TamilOcrNormalizer + DocumentTypeClassifier]
(Gates handwritten notes,           (12-class schema enum + multi-doc compound split)
 FMB sketches, conf < 0.78,                 |
 blur, or sparse text)                      v
              |                    [DeterministicFieldExtractor + FmbSketchAnalyzer]
              |                    (gemini_document_extraction JSON + boundary/line metrics)
              v                             |
[OfflineEscalationQueue]                    v
(8/23 tricky docs stored         [EntityAndSurveyResolver + CrossDocReconciler]
 locally under filesDir/vlm_queue) (Old->Resurvey graph, OCR homoglyph non-dispute check,
                                    court precedents, TemenosCollateralBridge,
                                    BilingualSummaryFormatter + Co-Heir share sheet)
```

---

## App Walkthrough (3-Tab Dark-Mode UI)

1. **`Intake & OCR` ([IntakeAndOcrTab.kt](android-ocr-app/app/src/main/java/com/landocr/ui/IntakeAndOcrTab.kt)):**
   - **Multi-Page Camera Queue** (CameraX capture strip with reorder/delete + batch OCR), single **Image** / **PDF** intake, and **Batch Import Bundle** (`OpenMultipleDocuments`) with live per-file progress (`Processing X / Y`).
   - Smart filename/MIME `DocumentHint` auto-suggestion (`Printed Form / Deed`, `Handwritten Note`, `FMB Sketch`), `Shadow flatten` & `Deskew` toggles, **Enhanced vs Original** preview, OCR script split (`TAMIL` / `LATIN` / `MIXED_TAMIL_LATIN`), confidence/latency pills, and on-device `GeminiDocumentExtraction` JSON inspection.
2. **`Case & Audit` ([CaseAndAuditTab.kt](android-ocr-app/app/src/main/java/com/landocr/ui/CaseAndAuditTab.kt)):**
   - **Saved Bundles Switcher** + **`LIVE_ON_DEVICE` Verdict Banner** (`COLLATERAL_ELIGIBLE`, `COLLATERAL_HOLD`, `COLLATERAL_REJECT`, score `0..100`).
   - **3-Role Segmented Switcher** over the reconciled `BundleReconciliationReport`:
     - **`Family (TA/EN)`:** Bilingual Tamil + English plain-language status, prioritized next steps, and legal disclaimer ([BilingualSummaryFormatter.kt](android-ocr-app/app/src/main/java/com/landocr/export/BilingualSummaryFormatter.kt)).
     - **`Audit & Graph`:** Survey lineage (`Old -> Resurvey`), entity clusters, sorted discrepancies with evidence sources and court-pattern refs, plus a separate **`OCR Confusion Candidates (Non-Dispute)`** card (`142/38 ↔ 142/3B`, `205/18 ↔ 205/1B`).
     - **`Bank / Temenos`:** `TemenosCollateralBridge` payload (`riskTier`, `eligibleLtvPercent`, `evaluatedExtentAcres` vs `deedExtentAcres`, `collateralCureChecklist`) + JSON copy/share.
   - **Co-Heir Consensus Packet:** Shareable WhatsApp/SMS checklist (`Intent.ACTION_SEND`) and JSON export.
3. **`VLM Queue` ([VlmQueueTab.kt](android-ocr-app/app/src/main/java/com/landocr/ui/VlmQueueTab.kt)):**
   - Persistent offline queue (`filesDir/vlm_queue/`) with scaled JPEG thumbnails, `fallbackReasons`, Retry/Delete, and queue manifest JSON export.
   - Collapsible **Hybrid VLM Connection** defaulting strictly to **`Offline Only`**, with runtime-only `Proxy URL` or `Gemini Direct` fields (zero hardcoded keys).

---

## Verified Benchmarks & Test Results

> Dataset inventory verified in [phase1_dataset_audit.json](docs/phase1_dataset_audit.json) and [phase2_ocr_benchmark.json](docs/phase2_ocr_benchmark.json): **23 documents / 29 total pages** across 4 bundles (**15 scanned raster-only PDFs = 21 pages** + **8 RGB PNGs = 8 pages**; note an earlier prose heading in `docs/phase1_handoff.md` said 22 PDF pages while its per-file table and both JSON reports verify 21).

### Pipeline Benchmarks (Phases 1–4)

| Stage / Metric | Verified Result | Source |
|---|---|---|
| Dataset Corpus | 23 docs / 29 pages (15 raster PDFs = 21 pg, 8 PNGs = 8 pg) | [phase1_dataset_audit.json](docs/phase1_dataset_audit.json) |
| Offline OCR Confidence | `0.865` (raw) -> `0.765` (binarized) -> **`0.868`** (grayscale norm) | [phase2_ocr_benchmark.json](docs/phase2_ocr_benchmark.json) |
| OCR Key-Anchor Recall | `72/89` (raw, `80.9%`) -> `49/89` (binarized) -> **`78/89` (`87.6%`)** | [phase2_ocr_benchmark.json](docs/phase2_ocr_benchmark.json) |
| Doc-Type Classification | **`23 / 23` (`100.0%`)** across 12 enum classes + 3 compound docs | [phase3_extraction_eval.json](docs/phase3_extraction_eval.json) |
| Deterministic Field Recall | **`44 / 46` (`95.7%`)** on `ON_DEVICE_RULE` docs (`15` on-device, `8` VLM queued) | [phase3_extraction_eval.json](docs/phase3_extraction_eval.json) |
| Collateral Verdict Accuracy | **`4 / 4` (`100%`)** (`ELIGIBLE` / `HOLD` / `REJECT`) | [phase4_reconciliation_eval.json](docs/phase4_reconciliation_eval.json) |
| Score Ordering vs. Oracle | Pred **`96 > 63 > 24 > 12`** vs Oracle **`96 > 52 > 28 > 16`** (`ranking_preserved = True`) | [phase4_reconciliation_eval.json](docs/phase4_reconciliation_eval.json) |
| Discrepancy Recall / Precision | **`17 / 18` (`94.4%`)** recall & **`17 / 18` (`94.4%`)** precision | [phase4_reconciliation_eval.json](docs/phase4_reconciliation_eval.json) |
| OCR Non-Dispute Separation | Homoglyphs isolated (`142/38` ↔ `142/3B`, `205/18` ↔ `205/1B`) | [phase4_handoff.md](docs/phase4_handoff.md) |

> **Honest Recall Gap Note (`17/18`):** The single missed oracle discrepancy (`MISSING_HEIR_BRANCH` in `bundle_d_heavily_entangled_estate`) refers to an omitted granddaughter (`S. Divya`) not named in any scanned artifact; both `03_vao_adangal_tamil_only_2025.png` and `06_unregistered_chain_koorchit_and_sale_memo.png` are automatically escalated to the VLM queue for Varisu verification while the deterministic reconciler flags `ABSENT_CO_HEIR_UNPARTITIONED`.

### Physical Device & Build Verification (OnePlus `CPH2585`)

| Check | Verified Measurement | Details |
|---|---|---|
| Device & ABI | OnePlus `CPH2585`, Android 17 (`arm64-v8a`) | `adb` serial `1a19f4d9` |
| JVM Unit Tests (`testDebugUnitTest`) | **`39 / 39` passed** (`0` failed, `0` skipped) | 14 test classes ([phase5_handoff.md](docs/phase5_handoff.md)) |
| Instrumented Tests (`connectedDebugAndroidTest`) | **`2 / 2` passed** (`EndToEndBundlePipelineTest` `17.629 s`, `OnDeviceOcrSmokeTest` `15.374 s`) | Full offline OCR -> FMB -> Reconciler -> Store -> Formatter |
| Cold `TessBaseAPI` Init (`tam+eng`) | **`167 ms`** observed (`OnDeviceOcrSmokeTest` logcat) | Copies `tessdata` once + initializes native LSTM |
| Tamil Handwritten VAO Adangal Timing | **`1,733 ms`** OCR (`initMs=88`, `setImageMs=13`, `utf8TextMs=1568`, `iteratorMs=7`, `162` blocks) | Logged in [phase3_handoff.md](docs/phase3_handoff.md) |
| Cold App Launch (`am start -W`) | **`982 ms`** (`WaitTime: 986 ms`) | Measured on `com.landocr/.MainActivity` |
| Memory Footprint (`dumpsys meminfo`) | **`120,684 KB` (`117.86 MB`)** `TOTAL PSS` | Native Heap `7,180 KB`, Dalvik `5,072 KB`, Graphics `16,880 KB` |
| Debug APK Size (`assembleDebug`) | **`58,282,090` bytes (`55.58 MB`)** | Includes 4-ABI Tesseract `.so` + `7.01 MB` `tessdata_fast` |

---

## Repository Structure

```text
Doc-OCR/
├── .gitignore
├── README.md
├── android-ocr-app/
│   ├── build.gradle.kts
│   ├── gradle.properties
│   ├── gradlew / gradlew.bat
│   ├── settings.gradle.kts
│   ├── gradle/
│   │   ├── libs.versions.toml
│   │   └── wrapper/
│   └── app/
│       ├── build.gradle.kts
│       └── src/
│           ├── androidTest/java/com/landocr/
│           │   ├── e2e/EndToEndBundlePipelineTest.kt
│           │   └── ocr/OnDeviceOcrSmokeTest.kt
│           ├── debug/                        # Debug-only LAN cleartext network config
│           ├── main/
│           │   ├── AndroidManifest.xml
│           │   ├── assets/tessdata/          # eng.traineddata (3.92 MB) + tam.traineddata (3.09 MB)
│           │   └── java/com/landocr/
│           │       ├── MainActivity.kt
│           │       ├── export/               # BilingualSummaryFormatter, BatchBundleCoordinator
│           │       ├── extract/              # TamilOcrNormalizer, DocumentTypeClassifier, DeterministicFieldExtractor
│           │       ├── fmb/                  # FmbSketchAnalyzer (pure-JVM boundary geometry)
│           │       ├── intake/               # CameraCaptureSheet, ImageDecoderHelper, PdfPageRasterizer
│           │       ├── model/                # GeminiDocumentExtraction (@Serializable 1:1 schema)
│           │       ├── ocr/                  # TesseractOcrEngine, TessDataManager, MultiPageOcrPipeline, ScriptDetector, VlmFallbackRouter
│           │       ├── preprocess/           # ImagePreprocessorCore, DocumentPreprocessor, PreprocessModels
│           │       ├── reconcile/            # EntityAndSurveyResolver, CrossDocReconciler, CaseBundleStore, ReconciliationModels
│           │       ├── ui/                   # Theme, UiHelpers, IntakeAndOcrTab, CaseAndAuditTab, VlmQueueTab, LandOcrAppShell
│           │       └── vlm/                  # OfflineEscalationQueue, HttpProxyVlmClient, GeminiDirectVlmClient, EscalationModels
│           └── test/java/com/landocr/        # 39 pure-JVM unit tests across 14 classes
├── docs/
│   ├── phase1_dataset_audit.json & phase1_handoff.md
│   ├── phase2_ocr_benchmark.json, phase2_handoff.md, & phase2_ocr_samples/
│   ├── phase3_extraction_eval.json, phase3_handoff.md, & phase3_extracted_samples/
│   ├── phase4_reconciliation_eval.json, phase4_handoff.md, & phase4_bundle_outputs/
│   └── phase5_handoff.md & phase5_phone_home.png
└── scripts/
    ├── audit_dataset.py
    ├── benchmark_ocr_phase2.py
    ├── eval_phase3_extraction.py
    └── eval_phase4_reconciliation.py
```

---

## Build, Test & Run Instructions

### Prerequisites
- **Android SDK 35** (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`)
- **JDK 17+** (verified with Android Studio JBR `25.0.4.1`)
- **Python 3.11+** (optional—only for desktop benchmark scripts under `scripts/`)

### Build & Unit Tests (Windows PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Set-Location .\android-ocr-app

.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"
.\gradlew.bat assembleDebug --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"
```
> Keep `--max-workers=1` and `"-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"` quoted on Windows PowerShell to avoid Gradle daemon memory-commit issues.

### Staging Test Fixtures for Instrumented Tests / Live Phone Demo
Raw dataset files (`dataset/`) are excluded from Git. If running `connectedDebugAndroidTest` on a connected device, copy these 4 files from your local dataset into `android-ocr-app/app/src/androidTest/assets/samples/` first:
- `bundle_d_heavily_entangled_estate/01_sro_sale_deed_1983_faded_scan.pdf`
- `bundle_c_clean_control/02_mutated_patta_2025.pdf`
- `bundle_d_heavily_entangled_estate/03_vao_adangal_tamil_only_2025.png`
- `bundle_d_heavily_entangled_estate/05_fmb_boundary_sketch_worn.png`

To stage all 4 document bundles (excluding `ground_truth.json`) onto a phone for live **Batch Import Bundle** testing:
```powershell
adb shell "mkdir -p /sdcard/Download/landocr_bundles"
# Push PDFs/PNGs per bundle folder into /sdcard/Download/landocr_bundles/<bundle_name>/
```
Then run:
```powershell
.\gradlew.bat connectedDebugAndroidTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8"
```

### Desktop Evaluation Scripts (Optional)
```powershell
python scripts/audit_dataset.py
python scripts/benchmark_ocr_phase2.py
python scripts/eval_phase3_extraction.py
python scripts/eval_phase4_reconciliation.py
```

---

## Limitations & Legal Boundary Note

- **Intentional VLM Escalation Gate:** `8 / 23` handwritten Adangals, Koorchits, and worn FMB boundary sketches trigger `VlmFallbackRouter` and queue safely into `OfflineEscalationQueue` instead of hallucinating unreadable Tamil cursive or broken dashed partition boundaries.
- **No Legal Determination:** Bankability scores, discrepancy flags, bilingual family briefings, and `TemenosCollateralBridge` payloads highlight documentary defects and suggested cure steps only. Legal ownership, Patta mutation, and boundary determination rest strictly with Revenue Authorities and Civil Courts.
- **Third-Party Attribution & Checksums:** Uses [Tesseract4Android 4.9.0](https://github.com/adaptech-cz/Tesseract4Android) (Apache-2.0) and `tessdata_fast` (`tam.traineddata` SHA-256 `d02fbec24be4b07e32e80d0ccfc3b6b67a3c5d61c9d0a7c8532677990912c6ec`; `eng.traineddata` SHA-256 `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2`).
