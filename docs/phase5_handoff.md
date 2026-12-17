# Phase 5 Handoff — Tangled Land Audit Android App

**Date:** 2026-12-17  
**Device Verified:** OnePlus `CPH2585` (`adb` serial `1a19f4d9`, Android 17, ARM64)  
**APK Path:** `android-ocr-app/app/build/outputs/apk/debug/app-debug.apk`  
**APK Size:** `58,282,090` bytes (`55.58 MB`)

---

## 1. Files Created / Refactored in Phase 5

### Pure-JVM Export & Batch Coordination (`com.landocr.export`)
- `android-ocr-app/app/src/main/java/com/landocr/export/BilingualSummaryFormatter.kt` — Translates `BundleReconciliationReport` into Tamil + English family headlines, plain-language explanations, prioritized remediation steps, informational legal disclaimers, and a WhatsApp/SMS-ready `coHeirShareText`.
- `android-ocr-app/app/src/main/java/com/landocr/export/BatchBundleCoordinator.kt` — Sequential multi-URI batch orchestrator (`processBatchUris`) with automatic filename/MIME hint suggestion, per-file error isolation, FMB geometry analysis, offline VLM queue routing, and `CrossDocReconciler` + `BilingualSummaryFormatter` aggregation.

### Multi-Page Camera Pipeline Enhancement (`com.landocr.ocr`)
- `android-ocr-app/app/src/main/java/com/landocr/ocr/MultiPageOcrPipeline.kt` — Added `runOnBitmaps(...)` supporting multi-page CameraX page queues with per-page preprocessing and memory cleanup.

### Clean 3-Tab Dark-Mode UI (`com.landocr.ui`)
- `android-ocr-app/app/src/main/java/com/landocr/ui/Theme.kt` — Crisp dark palette (`#090D12` background, `#111827` surface, `#161E2B` elevated cards, semantic green/amber/red status tokens).
- `android-ocr-app/app/src/main/java/com/landocr/ui/UiHelpers.kt` — Shared `SectionCard`, `StatusPill`, `KeyValueLine`, clipboard/share-sheet helpers (`copyToClipboard`, `sharePlainText`), and shared `UiPrettyJson`.
- `android-ocr-app/app/src/main/java/com/landocr/ui/IntakeAndOcrTab.kt` — Tab 1 (`Intake & OCR`): Camera multi-page queue, single Image/PDF pickers, `Batch Import Bundle` (`OpenMultipleDocuments`), auto-hint + manual `DocumentHint`, Shadow/Deskew toggles, Enhanced vs Original preview, OCR provenance card, and on-device JSON extraction.
- `android-ocr-app/app/src/main/java/com/landocr/ui/CaseAndAuditTab.kt` — Tab 2 (`Case & Audit`): Saved bundles switcher/creator, `LIVE_ON_DEVICE` Verdict Banner, 3-role segmented switcher (`Family (TA/EN)`, `Audit & Graph`, `Bank / Temenos`), separate `OCR Confusion Candidates (Non-Dispute)` card, and Co-Heir Consensus Share Sheet export.
- `android-ocr-app/app/src/main/java/com/landocr/ui/VlmQueueTab.kt` — Tab 3 (`VLM Queue`): Persistent `OfflineEscalationQueue` job inspector with scaled thumbnail previews, collapsible Hybrid VLM settings (`Offline Only` default, `Proxy URL`, `Gemini Direct` with runtime-only key), Retry/Delete, and `Export JSON`.
- `android-ocr-app/app/src/main/java/com/landocr/ui/LandOcrAppShell.kt` & `LandOcrHomeScreen.kt` — 3-tab `Scaffold` + `NavigationBar` with live doc-count and pending-VLM badges.

### Tests
- `android-ocr-app/app/src/test/java/com/landocr/export/BilingualSummaryFormatterTest.kt` — JVM tests for Tamil Unicode + English summaries across `ELIGIBLE`, `HOLD`, and `REJECT` states.
- `android-ocr-app/app/src/androidTest/java/com/landocr/e2e/EndToEndBundlePipelineTest.kt` — Full on-device pipeline instrumented test reusing the 4 staged `androidTest` assets.

---

## 2. Verification & Metrics

### JVM Unit Tests (`testDebugUnitTest`) — **39 / 39 Passed (0 failures, 0 errors, 0 skipped)**
| Test Class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `com.landocr.export.BilingualSummaryFormatterTest` | 1 | 0 | 0 | 0 |
| `com.landocr.extract.DeterministicFieldExtractorTest` | 5 | 0 | 0 | 0 |
| `com.landocr.extract.DocumentTypeClassifierTest` | 4 | 0 | 0 | 0 |
| `com.landocr.extract.TamilOcrNormalizerTest` | 2 | 0 | 0 | 0 |
| `com.landocr.fmb.FmbSketchAnalyzerTest` | 2 | 0 | 0 | 0 |
| `com.landocr.model.GeminiDocumentExtractionSerializationTest` | 3 | 0 | 0 | 0 |
| `com.landocr.ocr.OcrModelsSerializationTest` | 1 | 0 | 0 | 0 |
| `com.landocr.ocr.ScriptDetectorTest` | 4 | 0 | 0 | 0 |
| `com.landocr.ocr.VlmFallbackRouterTest` | 6 | 0 | 0 | 0 |
| `com.landocr.preprocess.ImagePreprocessorCoreTest` | 4 | 0 | 0 | 0 |
| `com.landocr.reconcile.CrossDocReconcilerTest` | 1 | 0 | 0 | 0 |
| `com.landocr.reconcile.EntityAndSurveyResolverTest` | 4 | 0 | 0 | 0 |
| `com.landocr.reconcile.TemenosBridgeSerializationTest` | 1 | 0 | 0 | 0 |
| `com.landocr.vlm.OfflineEscalationQueueTest` | 1 | 0 | 0 | 0 |

### Instrumented Tests on `CPH2585` (`connectedDebugAndroidTest`) — **2 / 2 Passed**
- `com.landocr.e2e.EndToEndBundlePipelineTest#fullOfflinePipelineReconcilesStagedBundleOnDevice`: **PASS** (`17.629 s`)
- `com.landocr.ocr.OnDeviceOcrSmokeTest#benchmarkFourStagedLandRecordsOnPhysicalArm64Device`: **PASS** (`15.374 s`)

### Runtime Metrics on `CPH2585`
- **Cold Launch Time (`am start -W`):** `982 ms` (`WaitTime: 986 ms`)
- **Memory Footprint (`dumpsys meminfo com.landocr`):** `TOTAL PSS = 120,684 KB` (`117.86 MB`), `Native Heap = 7,180 KB`, `Dalvik Heap = 5,072 KB`, `Graphics = 16,880 KB`
- **Verified Home UI Screenshot:** `docs/phase5_phone_home.png` (`172,156` bytes)

### Staged Demo Bundles on `CPH2585` (`/sdcard/Download/landocr_bundles/`, `ground_truth.json` excluded)
- `bundle_a_unpartitioned_estate`: **7 files**
- `bundle_b_boundary_drift`: **4 files**
- `bundle_c_clean_control`: **4 files**
- `bundle_d_heavily_entangled_estate`: **8 files**

---

## 3. 60-Second Live Phone Demo Runbook

1. **0–15s (Clean Offline Batch Intake):** Open **Tangled Land Audit** on `CPH2585` (`Intake & OCR` tab) -> tap **Batch Import Bundle (PDF / PNG)** -> browse to `Downloads/landocr_bundles/bundle_c_clean_control/` -> select all 4 files (`01`..`04`) -> watch the live `"Processing X / 4"` bar run Tesseract `tam+eng` + extraction + FMB check offline and auto-switch to `Case & Audit`.
2. **15–30s (Verdict + 3 Role Views):** Show the green **`COLLATERAL_ELIGIBLE`** banner (`LIVE_ON_DEVICE`), tap **`Family (TA/EN)`** to highlight the plain-language Tamil + English summary and legal disclaimer, then tap **`Bank / Temenos`** to show `eligibleLtvPercent` and **Copy Temenos**.
3. **30–50s (Entangled Case + Non-Dispute Separation):** Switch back to `Intake & OCR`, tap **Batch Import Bundle** on `Downloads/landocr_bundles/bundle_d_heavily_entangled_estate/` (or `Case & Audit` -> create a second bundle `bundle_d` first) -> show the red **`COLLATERAL_REJECT`** banner, **`Audit & Graph`** (Old -> Resurvey lineage, deceased pattadar, civil suit precedent refs, and the separate **`OCR Confusion Candidates (Non-Dispute)`** card), and tap **Share via Sheet** on the **Co-Heir Consensus Packet**.
4. **50–60s (Offline-First Hybrid VLM Fallback):** Open the **`VLM Queue`** tab (note the live amber badge count) -> show the queued handwritten/worn FMB pages with cropped JPEG thumbnails stored under `filesDir/vlm_queue/`, and expand **Hybrid VLM Connection** showing `Offline Only` safe mode by default with runtime `Proxy URL` / `Gemini Direct` ready.

---

## 4. Remaining Checks Before Pitch
- **Manual Document Picker Check on `CPH2585`:** Tap **Batch Import Bundle** once in Android's system file picker to confirm `Downloads -> landocr_bundles` renders all 4 subfolders cleanly (if any folder isn't indexed yet by MediaStore, navigate via `CPH2585 internal storage -> Download -> landocr_bundles` in the picker hamburger menu).
- **CameraX Multi-Page Capture Check:** Tap **Camera** -> capture 2 pages -> verify thumbnail strip reordering and **"Run OCR on 2 Captured Page(s)"** against a printed sheet in room lighting.
