package com.landocr.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.landocr.export.BatchProgressState
import com.landocr.extract.DocumentExtractionBundle
import com.landocr.ocr.DocumentOcrResult
import com.landocr.preprocess.AndroidPreprocessResult
import com.landocr.preprocess.DocumentHint
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntakeAndOcrTab(
    selectedSourceLabel: String,
    suggestedHint: DocumentHint?,
    selectedHint: DocumentHint,
    onHintSelected: (DocumentHint) -> Unit,
    enableShadowFlattening: Boolean,
    onToggleShadowFlattening: (Boolean) -> Unit,
    enableDeskew: Boolean,
    onToggleDeskew: (Boolean) -> Unit,
    cameraQueue: List<Bitmap>,
    onOpenCamera: () -> Unit,
    onMoveCameraPage: (from: Int, to: Int) -> Unit,
    onRemoveCameraPage: (Int) -> Unit,
    onClearCameraQueue: () -> Unit,
    onRunCameraQueueOcr: () -> Unit,
    onPickSingleImage: () -> Unit,
    onPickSinglePdf: () -> Unit,
    onPickBatchBundle: () -> Unit,
    isProcessingSingle: Boolean,
    ocrProgressText: String,
    batchProgress: BatchProgressState,
    originalBitmap: Bitmap?,
    preprocessResult: AndroidPreprocessResult?,
    ocrResult: DocumentOcrResult?,
    extractionBundle: DocumentExtractionBundle?,
    onRunOfflineOcr: () -> Unit,
    onRunExtraction: () -> Unit,
    onAddToBundle: () -> Unit,
    onEnqueueVlm: () -> Unit,
    activeBundleDocCount: Int,
    onOpenCaseTab: () -> Unit,
    statusMessage: String?
) {
    val context = LocalContext.current
    var showPreprocessedPreview by remember { mutableStateOf(true) }
    var expandRawOcr by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Document Intake Actions
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Document Intake", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    text = "Bundle: $activeBundleDocCount docs",
                    accent = AccentCyan,
                    background = AccentCyanBg
                )
            }

            if (statusMessage != null) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentCyan
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val compactPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                Button(
                    onClick = onOpenCamera,
                    enabled = !batchProgress.isRunning && !isProcessingSingle,
                    contentPadding = compactPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Camera", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onPickSingleImage,
                    enabled = !batchProgress.isRunning && !isProcessingSingle,
                    contentPadding = compactPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Image", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onPickSinglePdf,
                    enabled = !batchProgress.isRunning && !isProcessingSingle,
                    contentPadding = compactPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("PDF", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }

            Button(
                onClick = onPickBatchBundle,
                enabled = !batchProgress.isRunning && !isProcessingSingle,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = Color(0xFF042030)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Batch Import Bundle (PDF / PNG)", maxLines = 1, softWrap = false)
            }

            if (batchProgress.isRunning) {
                Spacer(Modifier.height(4.dp))
                val fraction = if (batchProgress.totalFiles > 0) {
                    batchProgress.currentIndex.toFloat() / batchProgress.totalFiles.toFloat()
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Processing ${batchProgress.currentIndex} / ${batchProgress.totalFiles}: ${batchProgress.currentFileName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            } else if (batchProgress.completedFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Last batch: ${batchProgress.completedFiles.size} processed, ${batchProgress.failedFiles.size} failed",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusEligibleGreen
                    )
                    TextButton(onClick = onOpenCaseTab) {
                        Text("View Audit →")
                    }
                }
            }
        }

        // 2. Multi-Page Camera Queue (when pages captured)
        if (cameraQueue.isNotEmpty()) {
            SectionCard(borderColor = AccentCyan.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Camera Page Queue (${cameraQueue.size} pages)",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan
                    )
                    TextButton(onClick = onClearCameraQueue) {
                        Text("Clear")
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(cameraQueue) { index, bmp ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, SurfaceBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 96.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Text(
                                    text = "Page ${index + 1}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Row {
                                    IconButton(
                                        onClick = { onMoveCameraPage(index, index - 1) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Move left",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveCameraPage(index) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove page",
                                            tint = StatusRejectRed,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveCameraPage(index, index + 1) },
                                        enabled = index < cameraQueue.lastIndex,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = "Move right",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onRunCameraQueueOcr,
                    enabled = !isProcessingSingle && !batchProgress.isRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Run OCR on ${cameraQueue.size} Captured Page(s)")
                }
            }
        }

        // 3. Document Hint & Preprocess Configuration
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Document Hint & Enhancement", style = MaterialTheme.typography.titleMedium)
                if (suggestedHint != null) {
                    StatusPill(text = "Auto: ${suggestedHint.label}", accent = StatusEligibleGreen)
                }
            }

            if (selectedSourceLabel.isNotBlank()) {
                Text(
                    text = "Active file: $selectedSourceLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DocumentHint.entries.forEach { hint ->
                    FilterChip(
                        selected = selectedHint == hint,
                        onClick = { onHintSelected(hint) },
                        label = { Text(hint.label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Shadow flatten", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = enableShadowFlattening, onCheckedChange = onToggleShadowFlattening)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Deskew", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = enableDeskew, onCheckedChange = onToggleDeskew)
                }
            }
        }

        // 4. Preprocess Preview + Quality Flags + Offline OCR Trigger
        if (preprocessResult != null) {
            val quality = preprocessResult.qualityReport
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preprocess Quality & Preview", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = showPreprocessedPreview,
                            onClick = { showPreprocessedPreview = true },
                            label = { Text("Enhanced") }
                        )
                        FilterChip(
                            selected = !showPreprocessedPreview,
                            onClick = { showPreprocessedPreview = false },
                            label = { Text("Original") }
                        )
                    }
                }

                val previewBmp = if (showPreprocessedPreview) preprocessResult.enhancedBitmap else originalBitmap
                if (previewBmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = previewBmp.asImageBitmap(),
                            contentDescription = "Document preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                KeyValueLine(
                    "Mode / Latency",
                    "${preprocessResult.appliedMode.name} • ${preprocessResult.latencyMs} ms"
                )
                KeyValueLine(
                    "Blur / Contrast / Skew",
                    "Lap=${quality.laplacianVariance.roundToInt()} • Spread=${quality.contrastSpread} • Skew=${"%.1f".format(quality.estimatedSkewDegrees)}°"
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (quality.warnings.isEmpty()) {
                        StatusPill("IMAGE_QUALITY_OK", StatusEligibleGreen)
                    } else {
                        quality.warnings.forEach { warn ->
                            StatusPill(warn, StatusHoldAmber)
                        }
                    }
                }

                Button(
                    onClick = onRunOfflineOcr,
                    enabled = !isProcessingSingle && !batchProgress.isRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isProcessingSingle) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(ocrProgressText.ifBlank { "Running Offline OCR..." })
                    } else {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run Offline Tamil + English OCR")
                    }
                }
            }
        }

        // 5. OCR Results & Provenance Card
        if (ocrResult != null) {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("OCR Output (${ocrResult.pageCount} pg)", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = if (ocrResult.needsVlmFallback) "ESCALATE_VLM" else "ON_DEVICE_OK",
                        accent = if (ocrResult.needsVlmFallback) StatusHoldAmber else StatusEligibleGreen
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill("Script: ${ocrResult.scriptDetected}", AccentCyan)
                    StatusPill(
                        "TA ${(ocrResult.scriptRatios.tamilRatio * 100).roundToInt()}% / EN ${(ocrResult.scriptRatios.latinRatio * 100).roundToInt()}%",
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusPill("Conf ${(ocrResult.avgConfidence * 100).roundToInt()}%", StatusEligibleGreen)
                    StatusPill("${ocrResult.latencyMsOrTotal()} ms", MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (ocrResult.fallbackReasons.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ocrResult.fallbackReasons.forEach { reason ->
                            StatusPill(reason, StatusHoldAmber)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, SurfaceBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandRawOcr = !expandRawOcr }
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (expandRawOcr) ocrResult.combinedText else ocrResult.combinedText.take(420),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (ocrResult.combinedText.length > 420) {
                            Text(
                                text = if (expandRawOcr) "Tap to collapse" else "Tap to view full (${ocrResult.combinedText.length} chars)",
                                style = MaterialTheme.typography.labelMedium,
                                color = AccentCyan,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { copyToClipboard(context, "OCR Text", ocrResult.combinedText) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy Text", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            val json = UiPrettyJson.encodeToString(ocrResult)
                            copyToClipboard(context, "OCR JSON", json)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy JSON", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Button(
                    onClick = onRunExtraction,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extract Structured JSON (On-Device)")
                }
            }
        }

        // 6. Structured Extraction Card + Bundle / VLM Actions
        if (extractionBundle != null) {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Structured Extraction", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = extractionBundle.extractionSource.name,
                        accent = AccentCyan
                    )
                }

                extractionBundle.extractions.forEachIndexed { idx, doc ->
                    if (idx > 0) HorizontalDivider(color = SurfaceBorder, modifier = Modifier.padding(vertical = 4.dp))
                    val f = doc.extractedFields
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(doc.documentType.name, StatusEligibleGreen)
                        Text(
                            text = "Conf ${(((doc.extractionConfidence ?: 0.0) * 100.0).roundToInt())}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (f.surveyNumbers.isNotEmpty() || f.resurveyNumbers.isNotEmpty() || f.oldSurveyNumbers.isNotEmpty()) {
                        KeyValueLine(
                            "Surveys",
                            (f.surveyNumbers + f.resurveyNumbers + f.oldSurveyNumbers).distinct().joinToString(", ")
                        )
                    }
                    f.pattaNumber?.let { KeyValueLine("Patta No", it) }
                    f.documentNumber?.let { KeyValueLine("Doc No", it) }
                    f.extent?.let { ext ->
                        val extStr = buildString {
                            ext.acres?.let { append("$it ac ") }
                            ext.hectares?.let { append("($it ha)") }
                        }.trim()
                        if (extStr.isNotBlank()) KeyValueLine("Extent", extStr)
                    }
                    if (f.parties.isNotEmpty()) {
                        KeyValueLine("Parties", "${f.parties.size} detected")
                    }
                    if (f.encumbranceEntries.isNotEmpty()) {
                        KeyValueLine("EC Entries", "${f.encumbranceEntries.size} rows")
                    }
                    if (doc.anomaliesObserved.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            doc.anomaliesObserved.forEach { anomaly ->
                                StatusPill(anomaly, StatusHoldAmber)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { copyToClipboard(context, "Extraction JSON", extractionBundle.toJson()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Copy Extract JSON", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = onAddToBundle,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Add to Bundle", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (extractionBundle.needsVlmEscalation) {
                    OutlinedButton(
                        onClick = onEnqueueVlm,
                        border = BorderStroke(1.dp, StatusHoldAmber.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Enqueue for Hybrid VLM Fallback",
                            color = StatusHoldAmber,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

private fun DocumentOcrResult.latencyMsOrTotal(): Long = totalLatencyMs
