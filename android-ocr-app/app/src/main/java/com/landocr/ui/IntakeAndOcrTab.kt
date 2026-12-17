package com.landocr.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.landocr.export.BatchProgressState
import com.landocr.extract.DocumentExtractionBundle
import com.landocr.model.GeminiDocumentExtraction
import com.landocr.ocr.DocumentOcrResult
import com.landocr.preprocess.AndroidPreprocessResult
import com.landocr.preprocess.DocumentHint
import kotlin.math.roundToInt

private enum class ReaderSheetMode {
    NONE,
    RAW_OCR,
    STRUCTURED_JSON,
    ANOMALIES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntakeAndOcrTab(
    selectedSourceLabel: String,
    selectedHint: DocumentHint,
    onHintSelected: (DocumentHint) -> Unit,
    enableShadowFlattening: Boolean,
    onToggleShadowFlattening: (Boolean) -> Unit,
    enableDeskew: Boolean,
    onToggleDeskew: (Boolean) -> Unit,
    cameraQueue: List<Bitmap>,
    onOpenCamera: () -> Unit,
    onRemoveCameraPage: (Int) -> Unit,
    onClearCameraQueue: () -> Unit,
    onRunCameraQueueOcr: () -> Unit,
    onPickSingleImage: () -> Unit,
    onPickSinglePdf: () -> Unit,
    onPickBatchBundle: () -> Unit,
    onCancelBatch: () -> Unit,
    isProcessingSingle: Boolean,
    ocrProgressText: String,
    batchProgress: BatchProgressState,
    originalBitmap: Bitmap?,
    preprocessResult: AndroidPreprocessResult?,
    ocrResult: DocumentOcrResult?,
    extractionBundle: DocumentExtractionBundle?,
    isAddedToCase: Boolean,
    isQueuedForVlm: Boolean,
    onRunOfflineOcr: () -> Unit,
    onAddToBundle: () -> Unit,
    onEnqueueVlm: () -> Unit,
    activeBundleDocCount: Int,
    onOpenCaseTab: () -> Unit,
    statusMessage: String?
) {
    val context = LocalContext.current
    var showAfterPreview by remember { mutableStateOf(true) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showFullPreviewSheet by remember { mutableStateOf(false) }
    var readerMode by remember { mutableStateOf(ReaderSheetMode.NONE) }

    val inputsLocked = batchProgress.isRunning || isProcessingSingle

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBlack)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LargeScreenHeader(
            title = "Scan",
            subtitle = "Offline Tamil & English land record OCR",
            trailing = if (activeBundleDocCount > 0) {
                {
                    StatusDotPill(
                        label = "$activeBundleDocCount in Case",
                        color = AccentBlue,
                        modifier = Modifier.clickable(onClick = onOpenCaseTab)
                    )
                }
            } else null
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Clean 2x2 Quick Intake Grid
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IntakeTile(
                        title = "Camera",
                        subtitle = "Snap pages",
                        icon = Icons.Default.AddAPhoto,
                        iconTint = AccentGreen,
                        enabled = !inputsLocked,
                        onClick = onOpenCamera,
                        modifier = Modifier.weight(1f)
                    )
                    IntakeTile(
                        title = "Photo",
                        subtitle = "Gallery image",
                        icon = Icons.Default.Image,
                        iconTint = LabelPrimary,
                        enabled = !inputsLocked,
                        onClick = onPickSingleImage,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IntakeTile(
                        title = "PDF",
                        subtitle = "Single file",
                        icon = Icons.Default.PictureAsPdf,
                        iconTint = AccentAmber,
                        enabled = !inputsLocked,
                        onClick = onPickSinglePdf,
                        modifier = Modifier.weight(1f)
                    )
                    IntakeTile(
                        title = "Bundle",
                        subtitle = "Multi-file case",
                        icon = Icons.Default.FolderOpen,
                        iconTint = AccentBlue,
                        enabled = !inputsLocked,
                        onClick = onPickBatchBundle,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Transient status pill (e.g., Added / Saved / Error)
            if (!statusMessage.isNullOrBlank() && !batchProgress.isRunning) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceGrouped,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusMessage,
                            fontSize = 13.sp,
                            color = LabelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isAddedToCase) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Open Cases",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentBlue,
                                maxLines = 1,
                                modifier = Modifier.clickable(onClick = onOpenCaseTab)
                            )
                        }
                    }
                }
            }

            // 2. Live Batch Progress Banner
            if (batchProgress.isRunning) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceGrouped,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Processing ${batchProgress.currentIndex} of ${batchProgress.totalFiles}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LabelPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onCancelBatch,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Cancel", color = AccentRed, maxLines = 1)
                            }
                        }
                        val fraction = if (batchProgress.totalFiles > 0) {
                            batchProgress.currentIndex.toFloat() / batchProgress.totalFiles.toFloat()
                        } else 0f
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = AccentBlue,
                            trackColor = SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = batchProgress.currentFileName,
                            fontSize = 12.sp,
                            color = LabelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 3. Camera Multi-Page Strip
            if (cameraQueue.isNotEmpty()) {
                GroupedSection(header = "Camera Queue (${cameraQueue.size})") {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(cameraQueue) { index, bmp ->
                                Box(modifier = Modifier.size(width = 72.dp, height = 96.dp)) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Page ${index + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Surface(
                                        onClick = { onRemoveCameraPage(index) },
                                        shape = CircleShape,
                                        color = CanvasBlack.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(22.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove page",
                                                tint = LabelPrimary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PrimaryPillButton(
                                label = if (cameraQueue.size == 1) "Run OCR on 1 Page" else "Run OCR on ${cameraQueue.size} Pages",
                                enabled = !inputsLocked,
                                onClick = onRunCameraQueueOcr,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearCameraQueue) {
                                Text("Clear", color = LabelSecondary, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 4. Loaded Document Preview & Hint Selector
            if (preprocessResult != null) {
                val previewBmp = if (showAfterPreview) preprocessResult.enhancedBitmap else originalBitmap
                val hasWarnings = preprocessResult.qualityReport.warnings.isNotEmpty()

                GroupedSection(header = "Document Preview") {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Top metadata bar: filename + Options sheet trigger
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedSourceLabel.ifBlank { "Loaded document" },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LabelPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                onClick = { showOptionsSheet = true },
                                shape = RoundedCornerShape(999.dp),
                                color = SurfaceElevated
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = null,
                                        tint = LabelSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Options",
                                        fontSize = 12.sp,
                                        color = LabelSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Compact 3-segment hint control: Printed | Handwritten | FMB
                        SegmentedPillBar(
                            items = listOf(
                                DocumentHint.PRINTED_FORM_OR_DEED to "Printed",
                                DocumentHint.HANDWRITTEN_NOTE to "Handwritten",
                                DocumentHint.FMB_SKETCH to "FMB"
                            ),
                            selected = selectedHint,
                            onSelected = onHintSelected
                        )

                        // Thumbnail preview (tap for full-screen sheet)
                        if (previewBmp != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CanvasBlack)
                                    .clickable { showFullPreviewSheet = true }
                            ) {
                                Image(
                                    bitmap = previewBmp.asImageBitmap(),
                                    contentDescription = "Document preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = CanvasBlack.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        text = "Tap to expand",
                                        fontSize = 11.sp,
                                        color = LabelPrimary,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Compact Before / After pill + quality dot
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusDotPill(
                                label = if (hasWarnings) {
                                    "${preprocessResult.qualityReport.warnings.size} Quality Alert"
                                } else {
                                    "Quality Good"
                                },
                                color = if (hasWarnings) AccentAmber else AccentGreen
                            )

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SurfaceElevated
                            ) {
                                Row(modifier = Modifier.padding(2.dp)) {
                                    CompactTogglePill(
                                        label = "Before",
                                        selected = !showAfterPreview,
                                        onClick = { showAfterPreview = false }
                                    )
                                    CompactTogglePill(
                                        label = "After",
                                        selected = showAfterPreview,
                                        onClick = { showAfterPreview = true }
                                    )
                                }
                            }
                        }

                        // Single primary action button
                        if (extractionBundle == null) {
                            PrimaryPillButton(
                                label = if (isProcessingSingle) ocrProgressText.ifBlank { "Running OCR..." } else "Run Offline OCR",
                                isLoading = isProcessingSingle,
                                enabled = !inputsLocked,
                                onClick = onRunOfflineOcr
                            )
                        } else {
                            PrimaryPillButton(
                                label = if (isAddedToCase) "Added to Case" else "Add to Active Case",
                                containerColor = if (isAddedToCase) AccentGreen.copy(alpha = 0.22f) else AccentBlue,
                                contentColor = if (isAddedToCase) AccentGreen else Color.White,
                                enabled = !inputsLocked && !isAddedToCase,
                                onClick = onAddToBundle
                            )
                        }
                    }
                }
            }

            // 5. Progressive Disclosure Extraction Summary (ZERO TEXT DUMPING)
            if (ocrResult != null && extractionBundle != null) {
                val primaryDoc = extractionBundle.extractions.firstOrNull()
                val docTypeLabel = extractionBundle.extractions
                    .map { it.documentType.name }
                    .distinct()
                    .joinToString(" + ")
                val confPct = (ocrResult.avgConfidence * 100f).roundToInt()
                val scriptShort = when (ocrResult.scriptDetected) {
                    "MIXED_TAMIL_LATIN" -> "Tamil + EN"
                    "TAMIL" -> "Tamil"
                    "LATIN" -> "English"
                    else -> "Mixed"
                }
                val latencySec = "%.1fs".format(ocrResult.totalLatencyMs / 1000.0)
                val keyFieldsSummary = primaryDoc?.let { buildKeyFieldsSummary(it) }.orEmpty()
                val anomalies = extractionBundle.extractions.flatMap { it.anomaliesObserved }.distinct()

                GroupedSection(
                    header = "Extraction Summary",
                    footer = if (ocrResult.needsVlmFallback) {
                        "Flagged for VLM verification due to script/layout complexity."
                    } else null
                ) {
                    InsetRow(
                        title = "Document Type",
                        trailingValue = docTypeLabel.ifBlank { "UNKNOWN" },
                        trailingColor = LabelPrimary,
                        leadingIcon = Icons.Default.AutoAwesome,
                        iconTint = AccentBlue
                    )
                    InsetDivider(startIndent = 58.dp)
                    InsetRow(
                        title = "Routing Mode",
                        trailingValue = if (ocrResult.needsVlmFallback) "VLM Queued" else "On-Device",
                        trailingColor = if (ocrResult.needsVlmFallback) AccentAmber else AccentGreen,
                        leadingIcon = Icons.Default.CheckCircle,
                        iconTint = if (ocrResult.needsVlmFallback) AccentAmber else AccentGreen
                    )
                    InsetDivider(startIndent = 58.dp)
                    InsetRow(
                        title = "Confidence & Script",
                        trailingValue = "$confPct% · $scriptShort · $latencySec",
                        leadingIcon = Icons.Default.Speed,
                        iconTint = AccentGreen
                    )
                    if (keyFieldsSummary.isNotBlank()) {
                        InsetDivider(startIndent = 58.dp)
                        InsetRow(
                            title = "Key Fields",
                            subtitle = keyFieldsSummary,
                            leadingIcon = Icons.Default.DocumentScanner,
                            iconTint = AccentBlue
                        )
                    }
                    if (anomalies.isNotEmpty()) {
                        InsetDivider(startIndent = 58.dp)
                        InsetRow(
                            title = "Anomalies",
                            trailingValue = "${anomalies.size} flagged",
                            trailingColor = AccentAmber,
                            leadingIcon = Icons.Default.WarningAmber,
                            iconTint = AccentAmber,
                            showChevron = true,
                            onClick = { readerMode = ReaderSheetMode.ANOMALIES }
                        )
                    }
                    InsetDivider(startIndent = 58.dp)
                    InsetRow(
                        title = "View Raw OCR Text",
                        trailingValue = "${ocrResult.combinedText.length} chars",
                        leadingIcon = Icons.Default.Description,
                        iconTint = LabelSecondary,
                        showChevron = true,
                        onClick = { readerMode = ReaderSheetMode.RAW_OCR }
                    )
                    InsetDivider(startIndent = 58.dp)
                    InsetRow(
                        title = "View Structured JSON",
                        leadingIcon = Icons.Default.DataObject,
                        iconTint = AccentBlue,
                        showChevron = true,
                        onClick = { readerMode = ReaderSheetMode.STRUCTURED_JSON }
                    )
                }

                if (extractionBundle.needsVlmEscalation) {
                    GroupedSection(header = "Hybrid Fallback") {
                        InsetRow(
                            title = if (isQueuedForVlm) "Saved to VLM Queue" else "Save to VLM Queue",
                            subtitle = extractionBundle.fallbackReasons.firstOrNull() ?: "Recommended for VLM review",
                            trailingValue = if (isQueuedForVlm) "Saved" else null,
                            trailingColor = AccentGreen,
                            leadingIcon = Icons.Default.CloudUpload,
                            iconTint = if (isQueuedForVlm) AccentGreen else AccentAmber,
                            showChevron = !isQueuedForVlm,
                            onClick = if (!isQueuedForVlm) onEnqueueVlm else null
                        )
                    }
                }
            }

            // 6. Clean Empty State
            if (preprocessResult == null && cameraQueue.isEmpty() && !batchProgress.isRunning) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceGrouped,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DocumentScanner,
                            contentDescription = null,
                            tint = LabelTertiary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Select Camera, Photo, PDF, or Bundle to scan land records offline.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = LabelSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Bottom sheets for progressive disclosure
    if (readerMode == ReaderSheetMode.RAW_OCR && ocrResult != null) {
        TextReaderSheet(
            title = "Raw OCR Text",
            subtitle = "${ocrResult.pageCount} page(s) · ${ocrResult.combinedText.length} chars",
            bodyText = ocrResult.combinedText,
            isMonospace = false,
            onCopy = { copyToClipboard(context, "OCR Text", ocrResult.combinedText) },
            onDismiss = { readerMode = ReaderSheetMode.NONE }
        )
    }

    if (readerMode == ReaderSheetMode.STRUCTURED_JSON && extractionBundle != null) {
        val jsonText = remember(extractionBundle) { extractionBundle.toJson() }
        TextReaderSheet(
            title = "Structured Extraction JSON",
            subtitle = extractionBundle.sourceFile,
            bodyText = jsonText,
            isMonospace = true,
            onCopy = { copyToClipboard(context, "Extraction JSON", jsonText) },
            onDismiss = { readerMode = ReaderSheetMode.NONE }
        )
    }

    if (readerMode == ReaderSheetMode.ANOMALIES && extractionBundle != null) {
        val anomalies = extractionBundle.extractions.flatMap { it.anomaliesObserved }.distinct()
        val body = anomalies.mapIndexed { i, item -> "${i + 1}. $item" }.joinToString("\n\n")
        TextReaderSheet(
            title = "Observed Anomalies (${anomalies.size})",
            subtitle = extractionBundle.sourceFile,
            bodyText = body,
            isMonospace = false,
            onCopy = { copyToClipboard(context, "Observed Anomalies", body) },
            onDismiss = { readerMode = ReaderSheetMode.NONE }
        )
    }

    if (showOptionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceGrouped,
            contentColor = LabelPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Enhancement Options",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LabelPrimary
                    )
                    TextButton(onClick = { showOptionsSheet = false }) {
                        Text("Done", color = AccentBlue)
                    }
                }
                GroupedSection {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Shadow Flatten", fontSize = 15.sp, color = LabelPrimary, maxLines = 1)
                            Text("Normalize uneven lighting on photos", fontSize = 12.sp, color = LabelSecondary, maxLines = 1)
                        }
                        Switch(
                            checked = enableShadowFlattening,
                            onCheckedChange = onToggleShadowFlattening,
                            colors = SwitchDefaults.colors(checkedTrackColor = AccentGreen)
                        )
                    }
                    InsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto Deskew", fontSize = 15.sp, color = LabelPrimary, maxLines = 1)
                            Text("Straighten tilted page scans", fontSize = 12.sp, color = LabelSecondary, maxLines = 1)
                        }
                        Switch(
                            checked = enableDeskew,
                            onCheckedChange = onToggleDeskew,
                            colors = SwitchDefaults.colors(checkedTrackColor = AccentGreen)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showFullPreviewSheet && preprocessResult != null) {
        val fullBmp = if (showAfterPreview) preprocessResult.enhancedBitmap else originalBitmap
        if (fullBmp != null) {
            ModalBottomSheet(
                onDismissRequest = { showFullPreviewSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = CanvasBlack,
                contentColor = LabelPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAfterPreview) "Enhanced Preview" else "Original Preview",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LabelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = { showFullPreviewSheet = false }) {
                            Text("Done", color = AccentBlue)
                        }
                    }
                    Image(
                        bitmap = fullBmp.asImageBitmap(),
                        contentDescription = "Full document preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(480.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun IntakeTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = SurfaceGrouped,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) LabelPrimary else LabelTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = LabelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun <T> SegmentedPillBar(
    items: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items.forEach { (value, label) ->
                val active = value == selected
                Surface(
                    onClick = { onSelected(value) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (active) SurfaceGrouped else Color.Transparent,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) LabelPrimary else LabelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) SurfaceGrouped else Color.Transparent
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) LabelPrimary else LabelSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun PrimaryPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    containerColor: Color = AccentBlue,
    contentColor: Color = Color.White
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.45f),
            disabledContentColor = contentColor.copy(alpha = 0.7f)
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun buildKeyFieldsSummary(doc: GeminiDocumentExtraction): String {
    val f = doc.extractedFields
    val parts = mutableListOf<String>()
    val surveys = (f.surveyNumbers + f.resurveyNumbers + f.oldSurveyNumbers).distinct()
    if (surveys.isNotEmpty()) parts.add("Survey ${surveys.joinToString(", ")}")
    f.pattaNumber?.takeIf { it.isNotBlank() }?.let { parts.add("Patta $it") }
    f.documentNumber?.takeIf { it.isNotBlank() }?.let { parts.add("Doc $it") }
    f.extent?.let { ext ->
        val extText = ext.acres?.let { "$it ac" } ?: ext.hectares?.let { "$it ha" }
        if (!extText.isNullOrBlank()) parts.add(extText)
    }
    if (f.parties.isNotEmpty()) parts.add("${f.parties.size} parties")
    if (f.encumbranceEntries.isNotEmpty()) parts.add("${f.encumbranceEntries.size} EC rows")
    return parts.joinToString(" · ")
}
