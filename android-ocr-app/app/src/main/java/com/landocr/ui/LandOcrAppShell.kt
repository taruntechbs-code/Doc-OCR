package com.landocr.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.landocr.export.BatchBundleCoordinator
import com.landocr.export.BatchProgressState
import com.landocr.export.BilingualFamilySummary
import com.landocr.export.BilingualSummaryFormatter
import com.landocr.extract.DeterministicFieldExtractor
import com.landocr.extract.DocumentExtractionBundle
import com.landocr.fmb.FmbSketchAnalyzer
import com.landocr.fmb.FmbSpatialReport
import com.landocr.intake.CameraCaptureScreen
import com.landocr.intake.ImageDecoderHelper
import com.landocr.intake.PdfPageRasterizer
import com.landocr.model.DocumentType
import com.landocr.ocr.DocumentOcrResult
import com.landocr.ocr.MultiPageOcrPipeline
import com.landocr.ocr.TesseractOcrEngine
import com.landocr.preprocess.AndroidPreprocessResult
import com.landocr.preprocess.DocumentHint
import com.landocr.preprocess.DocumentPreprocessor
import com.landocr.preprocess.PreprocessConfig
import com.landocr.reconcile.BundleDocumentEntry
import com.landocr.reconcile.BundleReconciliationReport
import com.landocr.reconcile.CaseBundle
import com.landocr.reconcile.CaseBundleStore
import com.landocr.reconcile.CrossDocReconciler
import com.landocr.vlm.GeminiDirectVlmClient
import com.landocr.vlm.HttpProxyVlmClient
import com.landocr.vlm.OfflineEscalationQueue
import com.landocr.vlm.VlmClientConfig
import com.landocr.vlm.VlmEscalationJob
import com.landocr.vlm.VlmEscalationStatus
import com.landocr.vlm.VlmMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class AppTab(val label: String) {
    INTAKE("Intake & OCR"),
    AUDIT("Case & Audit"),
    VLM("VLM Queue")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandOcrAppShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val ocrEngine = remember(context) { TesseractOcrEngine(context.applicationContext) }
    val pipeline = remember(context, ocrEngine) { MultiPageOcrPipeline(context.applicationContext, ocrEngine) }
    val bundleStore = remember(context) { CaseBundleStore.forContext(context.applicationContext) }
    val escalationQueue = remember(context) { OfflineEscalationQueue.forContext(context.applicationContext) }

    var activeTab by remember { mutableStateOf(AppTab.INTAKE) }
    var showCamera by remember { mutableStateOf(false) }

    // Intake & OCR state
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedIsPdf by remember { mutableStateOf(false) }
    var selectedSourceLabel by remember { mutableStateOf("") }
    var suggestedHint by remember { mutableStateOf<DocumentHint?>(null) }
    var selectedHint by remember { mutableStateOf(DocumentHint.PRINTED_FORM_OR_DEED) }
    var enableShadowFlattening by remember { mutableStateOf(true) }
    var enableDeskew by remember { mutableStateOf(true) }

    var cameraQueue by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var preprocessResult by remember { mutableStateOf<AndroidPreprocessResult?>(null) }
    var ocrResult by remember { mutableStateOf<DocumentOcrResult?>(null) }
    var extractionBundle by remember { mutableStateOf<DocumentExtractionBundle?>(null) }
    var fmbReport by remember { mutableStateOf<FmbSpatialReport?>(null) }

    var isProcessingSingle by remember { mutableStateOf(false) }
    var ocrProgressText by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var batchProgress by remember { mutableStateOf(BatchProgressState()) }

    // Case & Audit state
    var activeBundleId by remember { mutableStateOf("active_case_01") }
    var savedBundles by remember { mutableStateOf<List<CaseBundle>>(emptyList()) }
    var activeBundle by remember { mutableStateOf<CaseBundle?>(null) }
    var reconciliationReport by remember { mutableStateOf<BundleReconciliationReport?>(null) }
    var bilingualSummary by remember { mutableStateOf<BilingualFamilySummary?>(null) }

    // VLM Queue state
    var vlmJobs by remember { mutableStateOf<List<VlmEscalationJob>>(emptyList()) }
    var vlmConfig by remember { mutableStateOf(VlmClientConfig()) }
    var isSyncingVlm by remember { mutableStateOf(false) }
    var vlmSyncMessage by remember { mutableStateOf<String?>(null) }

    fun refreshBundlesAndReport(targetBundleId: String = activeBundleId) {
        val all = bundleStore.listBundles()
        savedBundles = all
        val loaded = bundleStore.loadBundle(targetBundleId) ?: CaseBundle(bundleId = targetBundleId)
        activeBundle = loaded
        if (loaded.documents.isNotEmpty()) {
            val rep = CrossDocReconciler.reconcile(loaded)
            bundleStore.saveReport(rep)
            reconciliationReport = rep
            bilingualSummary = BilingualSummaryFormatter.format(rep)
        } else {
            reconciliationReport = null
            bilingualSummary = null
        }
    }

    fun refreshQueue() {
        vlmJobs = escalationQueue.listJobs()
    }

    LaunchedEffect(Unit) {
        refreshBundlesAndReport(activeBundleId)
        refreshQueue()
    }

    fun currentConfig(): PreprocessConfig = PreprocessConfig(
        enableShadowFlattening = enableShadowFlattening,
        enableDeskew = enableDeskew
    )

    fun loadSingleBitmapForPreview(
        bitmap: Bitmap,
        label: String,
        hint: DocumentHint
    ) {
        scope.launch {
            isProcessingSingle = true
            statusMessage = "Preprocessing $label..."
            ocrResult = null
            extractionBundle = null
            fmbReport = null
            try {
                val res = withContext(Dispatchers.Default) {
                    DocumentPreprocessor.enhance(bitmap, hint, currentConfig())
                }
                originalBitmap = bitmap
                preprocessResult = res
                statusMessage = "Ready: $label (${res.appliedMode.name})"
            } catch (t: Throwable) {
                statusMessage = "Preprocess error: ${t.message}"
            } finally {
                isProcessingSingle = false
            }
        }
    }

    val singleImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingSingle = true
                selectedUri = uri
                selectedIsPdf = false
                val name = BatchBundleCoordinator.resolveDisplayName(context, uri) ?: "picked_image.png"
                selectedSourceLabel = name
                val autoHint = BatchBundleCoordinator.suggestDocumentHint(name, "image/*")
                suggestedHint = autoHint
                selectedHint = autoHint
                try {
                    val bmp = withContext(Dispatchers.IO) { ImageDecoderHelper.decodeBitmapFromUri(context, uri) }
                    loadSingleBitmapForPreview(bmp, name, autoHint)
                } catch (t: Throwable) {
                    statusMessage = "Image load failed: ${t.message}"
                    isProcessingSingle = false
                }
            }
        }
    }

    val singlePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingSingle = true
                selectedUri = uri
                selectedIsPdf = true
                val name = BatchBundleCoordinator.resolveDisplayName(context, uri) ?: "picked_document.pdf"
                selectedSourceLabel = name
                val autoHint = BatchBundleCoordinator.suggestDocumentHint(name, "application/pdf")
                suggestedHint = autoHint
                selectedHint = autoHint
                try {
                    val firstPage = withContext(Dispatchers.IO) {
                        PdfPageRasterizer.renderPage(context, uri, pageIndex = 0)
                    }
                    statusMessage = "$name (${firstPage.pageCount} page(s), ${firstPage.effectiveDpi} DPI)"
                    loadSingleBitmapForPreview(firstPage.bitmap, name, autoHint)
                } catch (t: Throwable) {
                    statusMessage = "PDF load failed: ${t.message}"
                    isProcessingSingle = false
                }
            }
        }
    }

    val batchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                batchProgress = BatchProgressState(isRunning = true, totalFiles = uris.size)
                statusMessage = "Batch importing ${uris.size} documents..."
                try {
                    val result = BatchBundleCoordinator.processBatchUris(
                        context = context,
                        uris = uris,
                        bundleId = activeBundleId,
                        pipeline = pipeline,
                        bundleStore = bundleStore,
                        escalationQueue = escalationQueue,
                        preprocessConfig = currentConfig(),
                        onProgress = { progress -> batchProgress = progress }
                    )
                    batchProgress = result.progress
                    activeBundle = result.bundle
                    savedBundles = bundleStore.listBundles()
                    reconciliationReport = result.report
                    bilingualSummary = result.summary
                    refreshQueue()
                    statusMessage = "Batch done: ${result.progress.completedFiles.size}/${uris.size} imported into $activeBundleId"
                    activeTab = AppTab.AUDIT
                } catch (t: Throwable) {
                    statusMessage = "Batch import failed: ${t.message}"
                    batchProgress = batchProgress.copy(isRunning = false)
                }
            }
        }
    }

    fun runOcrOnCurrentSource() {
        val label = selectedSourceLabel.ifBlank { "document" }
        scope.launch {
            isProcessingSingle = true
            ocrProgressText = "Starting OCR..."
            try {
                val res = if (selectedIsPdf && selectedUri != null) {
                    pipeline.runOnPdfUri(
                        pdfUri = selectedUri!!,
                        sourceLabel = label,
                        hint = selectedHint,
                        preprocessConfig = currentConfig(),
                        onProgress = { cur, tot -> ocrProgressText = "Page $cur of $tot..." }
                    )
                } else if (!selectedIsPdf && selectedUri != null) {
                    ocrProgressText = "Recognizing image..."
                    pipeline.runOnImageUri(
                        imageUri = selectedUri!!,
                        sourceLabel = label,
                        hint = selectedHint,
                        preprocessConfig = currentConfig()
                    )
                } else if (originalBitmap != null) {
                    ocrProgressText = "Recognizing capture..."
                    pipeline.runOnBitmap(
                        bitmap = originalBitmap!!,
                        sourceLabel = label,
                        hint = selectedHint,
                        preprocessConfig = currentConfig()
                    )
                } else {
                    throw IllegalStateException("Select or capture a document first")
                }

                ocrResult = res
                val extracted = DeterministicFieldExtractor.extractBundle(res, label)
                extractionBundle = extracted
                val isFmb = selectedHint == DocumentHint.FMB_SKETCH ||
                    extracted.extractions.any { it.documentType == DocumentType.FMB_SKETCH }
                fmbReport = if (isFmb && preprocessResult != null) {
                    FmbSketchAnalyzer.analyze(
                        image = preprocessResult!!.rawGrayscale,
                        sourceFile = label,
                        ocrResult = res.pages.firstOrNull(),
                        extraction = extracted.extractions.firstOrNull()
                    )
                } else null
                statusMessage = "OCR + extraction completed (${res.totalLatencyMs} ms)"
            } catch (t: Throwable) {
                statusMessage = "OCR failed: ${t.message}"
            } finally {
                isProcessingSingle = false
                ocrProgressText = ""
            }
        }
    }

    fun runCameraQueueOcr() {
        if (cameraQueue.isEmpty()) return
        val pages = cameraQueue.toList()
        val label = "camera_scan_${System.currentTimeMillis() % 10000}.jpg"
        selectedUri = null
        selectedIsPdf = false
        selectedSourceLabel = label
        suggestedHint = selectedHint
        scope.launch {
            isProcessingSingle = true
            ocrProgressText = "Processing ${pages.size} camera pages..."
            try {
                val preview = withContext(Dispatchers.Default) {
                    DocumentPreprocessor.enhance(pages.first(), selectedHint, currentConfig())
                }
                originalBitmap = pages.first()
                preprocessResult = preview

                val res = pipeline.runOnBitmaps(
                    bitmaps = pages,
                    sourceLabel = label,
                    hint = selectedHint,
                    preprocessConfig = currentConfig(),
                    onProgress = { cur, tot -> ocrProgressText = "Camera page $cur of $tot..." }
                )
                ocrResult = res
                val extracted = DeterministicFieldExtractor.extractBundle(res, label)
                extractionBundle = extracted
                fmbReport = if (selectedHint == DocumentHint.FMB_SKETCH) {
                    FmbSketchAnalyzer.analyze(
                        image = preview.rawGrayscale,
                        sourceFile = label,
                        ocrResult = res.pages.firstOrNull(),
                        extraction = extracted.extractions.firstOrNull()
                    )
                } else null
                cameraQueue = emptyList()
                statusMessage = "Camera multi-page OCR complete (${res.pageCount} pages, ${res.totalLatencyMs} ms)"
            } catch (t: Throwable) {
                statusMessage = "Camera queue OCR failed: ${t.message}"
            } finally {
                isProcessingSingle = false
                ocrProgressText = ""
            }
        }
    }

    if (showCamera) {
        CameraCaptureScreen(
            onCaptured = { bmp ->
                cameraQueue = cameraQueue + bmp
                showCamera = false
                statusMessage = "Added camera page ${cameraQueue.size} to queue"
                if (originalBitmap == null) {
                    selectedUri = null
                    selectedIsPdf = false
                    selectedSourceLabel = "camera_page_${cameraQueue.size}.jpg"
                    loadSingleBitmapForPreview(bmp, selectedSourceLabel, selectedHint)
                }
            },
            onError = { msg ->
                statusMessage = msg
                showCamera = false
            },
            onClose = { showCamera = false }
        )
        return
    }

    val pendingVlmCount = vlmJobs.count { it.status == VlmEscalationStatus.PENDING }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Tangled Land Audit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = activeTab == AppTab.INTAKE,
                    onClick = { activeTab = AppTab.INTAKE },
                    icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                    label = { Text(AppTab.INTAKE.label) }
                )
                NavigationBarItem(
                    selected = activeTab == AppTab.AUDIT,
                    onClick = { activeTab = AppTab.AUDIT },
                    icon = {
                        BadgedBox(
                            badge = {
                                val count = activeBundle?.documents?.size ?: 0
                                if (count > 0) Badge { Text("$count") }
                            }
                        ) {
                            Icon(Icons.Default.AccountTree, contentDescription = null)
                        }
                    },
                    label = { Text(AppTab.AUDIT.label) }
                )
                NavigationBarItem(
                    selected = activeTab == AppTab.VLM,
                    onClick = {
                        refreshQueue()
                        activeTab = AppTab.VLM
                    },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (pendingVlmCount > 0) Badge { Text("$pendingVlmCount") }
                            }
                        ) {
                            Icon(Icons.Default.CloudQueue, contentDescription = null)
                        }
                    },
                    label = { Text(AppTab.VLM.label) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                AppTab.INTAKE -> IntakeAndOcrTab(
                    selectedSourceLabel = selectedSourceLabel,
                    suggestedHint = suggestedHint,
                    selectedHint = selectedHint,
                    onHintSelected = { newHint ->
                        selectedHint = newHint
                        originalBitmap?.let { bmp ->
                            loadSingleBitmapForPreview(bmp, selectedSourceLabel.ifBlank { "document" }, newHint)
                        }
                    },
                    enableShadowFlattening = enableShadowFlattening,
                    onToggleShadowFlattening = { enableShadowFlattening = it },
                    enableDeskew = enableDeskew,
                    onToggleDeskew = { enableDeskew = it },
                    cameraQueue = cameraQueue,
                    onOpenCamera = { showCamera = true },
                    onMoveCameraPage = { from, to ->
                        if (from in cameraQueue.indices && to in cameraQueue.indices) {
                            val mutable = cameraQueue.toMutableList()
                            val moved = mutable.removeAt(from)
                            mutable.add(to, moved)
                            cameraQueue = mutable
                        }
                    },
                    onRemoveCameraPage = { idx ->
                        if (idx in cameraQueue.indices) {
                            cameraQueue = cameraQueue.toMutableList().apply { removeAt(idx) }
                        }
                    },
                    onClearCameraQueue = { cameraQueue = emptyList() },
                    onRunCameraQueueOcr = ::runCameraQueueOcr,
                    onPickSingleImage = {
                        singleImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickSinglePdf = {
                        singlePdfLauncher.launch(arrayOf("application/pdf"))
                    },
                    onPickBatchBundle = {
                        batchLauncher.launch(arrayOf("image/*", "application/pdf"))
                    },
                    isProcessingSingle = isProcessingSingle,
                    ocrProgressText = ocrProgressText,
                    batchProgress = batchProgress,
                    originalBitmap = originalBitmap,
                    preprocessResult = preprocessResult,
                    ocrResult = ocrResult,
                    extractionBundle = extractionBundle,
                    onRunOfflineOcr = ::runOcrOnCurrentSource,
                    onRunExtraction = {
                        val res = ocrResult ?: return@IntakeAndOcrTab
                        val label = selectedSourceLabel.ifBlank { res.sourceLabel }
                        extractionBundle = DeterministicFieldExtractor.extractBundle(res, label)
                        statusMessage = "Structured JSON extracted"
                    },
                    onAddToBundle = {
                        val extracted = extractionBundle ?: return@IntakeAndOcrTab
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                extracted.extractions.forEach { doc ->
                                    val entryFmb = if (doc.documentType == DocumentType.FMB_SKETCH) fmbReport else null
                                    bundleStore.addDocumentEntry(
                                        activeBundleId,
                                        BundleDocumentEntry(
                                            sourceFile = extracted.sourceFile,
                                            extraction = doc,
                                            fmbReport = entryFmb,
                                            needsVlmFallback = extracted.needsVlmEscalation
                                        )
                                    )
                                }
                            }
                            refreshBundlesAndReport(activeBundleId)
                            statusMessage = "Added ${extracted.sourceFile} to $activeBundleId"
                        }
                    },
                    onEnqueueVlm = {
                        val res = ocrResult ?: return@IntakeAndOcrTab
                        val extracted = extractionBundle
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                escalationQueue.enqueueWithBitmap(
                                    sourceFile = res.sourceLabel,
                                    pageIndex = 0,
                                    rawOcrText = res.combinedText,
                                    draftExtraction = extracted?.extractions?.firstOrNull(),
                                    fallbackReasons = res.fallbackReasons,
                                    docTypeHint = selectedHint.name,
                                    bitmap = originalBitmap
                                )
                            }
                            refreshQueue()
                            statusMessage = "Enqueued ${res.sourceLabel} for Hybrid VLM fallback"
                        }
                    },
                    activeBundleDocCount = activeBundle?.documents?.size ?: 0,
                    onOpenCaseTab = { activeTab = AppTab.AUDIT },
                    statusMessage = statusMessage
                )

                AppTab.AUDIT -> CaseAndAuditTab(
                    activeBundleId = activeBundleId,
                    activeBundle = activeBundle,
                    savedBundles = savedBundles,
                    report = reconciliationReport,
                    bilingualSummary = bilingualSummary,
                    onSwitchBundle = { id ->
                        activeBundleId = id
                        refreshBundlesAndReport(id)
                    },
                    onCreateBundle = { newId ->
                        activeBundleId = newId
                        bundleStore.saveBundle(CaseBundle(bundleId = newId))
                        refreshBundlesAndReport(newId)
                    },
                    onDeleteBundle = { delId ->
                        bundleStore.removeBundle(delId)
                        val remaining = bundleStore.listBundles()
                        activeBundleId = remaining.firstOrNull()?.bundleId ?: "active_case_01"
                        refreshBundlesAndReport(activeBundleId)
                    },
                    onRunReconciliation = { refreshBundlesAndReport(activeBundleId) },
                    onExportReportJson = { bundleStore.exportReportJson(it) },
                    onExportTemenosJson = { bundleStore.exportTemenosJson(it.temenosCollateralBridge) }
                )

                AppTab.VLM -> VlmQueueTab(
                    jobs = vlmJobs,
                    vlmConfig = vlmConfig,
                    onUpdateVlmConfig = { vlmConfig = it },
                    isSyncing = isSyncingVlm,
                    syncStatusMessage = vlmSyncMessage,
                    onSyncPendingJobs = {
                        val pending = vlmJobs.filter { it.status == VlmEscalationStatus.PENDING }
                        if (vlmConfig.mode == VlmMode.OFFLINE_ONLY) {
                            vlmSyncMessage = "Offline-only mode active (${pending.size} pending jobs preserved safely on-device)."
                            return@VlmQueueTab
                        }
                        if (pending.isEmpty()) {
                            vlmSyncMessage = "No PENDING jobs to sync."
                            return@VlmQueueTab
                        }
                        val client = when (vlmConfig.mode) {
                            VlmMode.HTTP_PROXY -> {
                                if (vlmConfig.proxyUrl.isBlank()) {
                                    vlmSyncMessage = "Enter a valid Proxy URL first."
                                    return@VlmQueueTab
                                }
                                HttpProxyVlmClient(vlmConfig.proxyUrl.trim())
                            }
                            VlmMode.GEMINI_DIRECT -> {
                                if (vlmConfig.geminiApiKey.isBlank()) {
                                    vlmSyncMessage = "Enter a runtime Gemini API Key first."
                                    return@VlmQueueTab
                                }
                                GeminiDirectVlmClient(vlmConfig.geminiApiKey.trim(), vlmConfig.geminiModel.trim())
                            }
                            VlmMode.OFFLINE_ONLY -> return@VlmQueueTab
                        }

                        scope.launch {
                            isSyncingVlm = true
                            var okCount = 0
                            var failCount = 0
                            for (job in pending) {
                                val bytes = withContext(Dispatchers.IO) {
                                    job.imagePath?.let { p ->
                                        val f = File(p)
                                        if (f.exists()) f.readBytes() else null
                                    } ?: ByteArray(0)
                                }
                                escalationQueue.markStatus(job.id, VlmEscalationStatus.UPLOADING)
                                val result = client.extract(job, bytes)
                                result.onSuccess { extracted ->
                                    escalationQueue.markStatus(
                                        id = job.id,
                                        status = VlmEscalationStatus.COMPLETED,
                                        vlmExtraction = extracted
                                    )
                                    okCount++
                                }.onFailure { err ->
                                    escalationQueue.markFailed(job.id, err.message ?: "Sync failed")
                                    failCount++
                                }
                            }
                            refreshQueue()
                            vlmSyncMessage = "Sync finished: $okCount completed, $failCount failed."
                            isSyncingVlm = false
                        }
                    },
                    onRefreshQueue = { refreshQueue() },
                    onRetryJob = { id ->
                        escalationQueue.retryJob(id)
                        refreshQueue()
                    },
                    onDeleteJob = { id ->
                        escalationQueue.remove(id)
                        refreshQueue()
                    },
                    onClearCompleted = {
                        vlmJobs.filter { it.status == VlmEscalationStatus.COMPLETED }
                            .forEach { escalationQueue.remove(it.id) }
                        refreshQueue()
                    },
                    onExportQueueJson = { escalationQueue.exportManifestJson() }
                )
            }
        }
    }
}
