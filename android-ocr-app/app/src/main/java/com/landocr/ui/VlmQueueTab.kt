package com.landocr.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.landocr.vlm.VlmClientConfig
import com.landocr.vlm.VlmEscalationJob
import com.landocr.vlm.VlmEscalationStatus
import com.landocr.vlm.VlmMode
import kotlinx.serialization.encodeToString
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VlmQueueTab(
    jobs: List<VlmEscalationJob>,
    vlmConfig: VlmClientConfig,
    onUpdateVlmConfig: (VlmClientConfig) -> Unit,
    isSyncing: Boolean,
    syncStatusMessage: String?,
    onSyncPendingJobs: () -> Unit,
    onRefreshQueue: () -> Unit,
    onRetryJob: (String) -> Unit,
    onDeleteJob: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onExportQueueJson: () -> String
) {
    val context = LocalContext.current
    var showConnectionSheet by remember { mutableStateOf(false) }
    var selectedJob by remember { mutableStateOf<VlmEscalationJob?>(null) }
    var showManifestSheet by remember { mutableStateOf(false) }
    var draftJobJsonTarget by remember { mutableStateOf<VlmEscalationJob?>(null) }

    val pendingCount = jobs.count { it.status == VlmEscalationStatus.PENDING }
    val hasCompleted = jobs.any { it.status == VlmEscalationStatus.COMPLETED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBlack)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LargeScreenHeader(
            title = "Queue",
            subtitle = "Offline-first VLM escalation & settings",
            trailing = {
                StatusDotPill(
                    label = if (pendingCount > 0) "$pendingCount Pending" else "Refresh",
                    color = if (pendingCount > 0) AccentAmber else AccentBlue,
                    modifier = Modifier.clickable(onClick = onRefreshQueue)
                )
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Connection Section (Apple Settings style)
            GroupedSection(
                header = "Connection",
                footer = "Offline Only keeps escalated scans stored locally under app filesDir/vlm_queue."
            ) {
                InsetRow(
                    title = "Mode",
                    trailingValue = vlmConfig.mode.label,
                    trailingColor = LabelPrimary,
                    leadingIcon = Icons.Default.Tune,
                    iconTint = AccentBlue,
                    showChevron = true,
                    onClick = { showConnectionSheet = true }
                )
                InsetDivider(startIndent = 58.dp)
                InsetRow(
                    title = if (isSyncing) "Syncing Pending Jobs..." else "Sync Pending Jobs",
                    subtitle = syncStatusMessage,
                    trailingValue = if (vlmConfig.mode == VlmMode.OFFLINE_ONLY) "Offline" else "$pendingCount pending",
                    trailingColor = if (vlmConfig.mode == VlmMode.OFFLINE_ONLY) LabelSecondary else AccentBlue,
                    leadingIcon = Icons.Default.Sync,
                    iconTint = AccentBlue,
                    onClick = if (!isSyncing) onSyncPendingJobs else null
                )
            }

            // 2. Escalated Documents Section
            GroupedSection(header = "Escalated Documents (${jobs.size})") {
                if (jobs.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = null,
                            tint = LabelTertiary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Queue is Clear",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LabelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Handwritten notes, Koorchits, and FMB sketches flagged for VLM review appear here.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = LabelSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    jobs.forEachIndexed { idx, job ->
                        if (idx > 0) InsetDivider(startIndent = 37.dp)
                        val dotColor = jobStatusColor(job.status)
                        val oneLineSummary = "Page ${job.pageIndex + 1} · ${job.fallbackReasons.firstOrNull() ?: job.docTypeHint}"
                        InsetRow(
                            title = job.sourceFile,
                            subtitle = oneLineSummary,
                            trailingValue = jobStatusShortLabel(job.status),
                            trailingColor = dotColor,
                            leadingDotColor = dotColor,
                            showChevron = true,
                            onClick = { selectedJob = job }
                        )
                    }
                }
            }

            // 3. Export & Utilities Section
            GroupedSection(header = "Export") {
                InsetRow(
                    title = "Queue Manifest JSON",
                    trailingValue = "${jobs.size} jobs",
                    leadingIcon = Icons.Default.DataObject,
                    iconTint = AccentBlue,
                    showChevron = true,
                    onClick = { showManifestSheet = true }
                )
                if (hasCompleted) {
                    InsetDivider(startIndent = 58.dp)
                    InsetRow(
                        title = "Clear Completed Jobs",
                        leadingIcon = Icons.Default.DeleteSweep,
                        iconTint = LabelSecondary,
                        onClick = onClearCompleted
                    )
                }
            }
        }
    }

    // Connection Settings ModalBottomSheet
    if (showConnectionSheet) {
        var draftMode by remember(vlmConfig) { mutableStateOf(vlmConfig.mode) }
        var draftProxyUrl by remember(vlmConfig) { mutableStateOf(vlmConfig.proxyUrl) }
        var draftApiKey by remember(vlmConfig) { mutableStateOf(vlmConfig.geminiApiKey) }
        var draftModel by remember(vlmConfig) { mutableStateOf(vlmConfig.geminiModel) }

        ModalBottomSheet(
            onDismissRequest = { showConnectionSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceGrouped,
            contentColor = LabelPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Connection Settings",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LabelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = { showConnectionSheet = false }) {
                        Text("Cancel", color = LabelSecondary, maxLines = 1)
                    }
                }

                AppleSegmentedControl(
                    items = listOf(
                        VlmMode.OFFLINE_ONLY to "Offline",
                        VlmMode.HTTP_PROXY to "Proxy",
                        VlmMode.GEMINI_DIRECT to "Direct"
                    ),
                    selected = draftMode,
                    onSelected = { draftMode = it }
                )

                when (draftMode) {
                    VlmMode.OFFLINE_ONLY -> {
                        Text(
                            text = "Offline-first safe mode active. Escalated pages remain stored locally under filesDir/vlm_queue until you explicitly configure an endpoint.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = LabelSecondary
                        )
                    }
                    VlmMode.HTTP_PROXY -> {
                        OutlinedTextField(
                            value = draftProxyUrl,
                            onValueChange = { draftProxyUrl = it },
                            label = { Text("Proxy Endpoint URL", maxLines = 1) },
                            placeholder = { Text("http://192.168.1.50:8080/extract", maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    VlmMode.GEMINI_DIRECT -> {
                        OutlinedTextField(
                            value = draftApiKey,
                            onValueChange = { draftApiKey = it },
                            label = { Text("Runtime API Key (Memory-only)", maxLines = 1) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draftModel,
                            onValueChange = { draftModel = it },
                            label = { Text("Model ID", maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                ApplePrimaryButton(
                    label = "Save",
                    onClick = {
                        onUpdateVlmConfig(
                            vlmConfig.copy(
                                mode = draftMode,
                                proxyUrl = draftProxyUrl,
                                geminiApiKey = draftApiKey,
                                geminiModel = draftModel.ifBlank { "gemini-2.5-flash" }
                            )
                        )
                        showConnectionSheet = false
                    }
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Job Detail ModalBottomSheet
    selectedJob?.let { job ->
        val dotColor = jobStatusColor(job.status)
        val thumb = remember(job.imagePath) {
            job.imagePath?.let { path ->
                val f = File(path)
                if (f.exists()) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(f.absolutePath, opts)
                } else null
            }
        }

        ModalBottomSheet(
            onDismissRequest = { selectedJob = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceGrouped,
            contentColor = LabelPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = job.sourceFile,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LabelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Page ${job.pageIndex + 1} · ${job.docTypeHint}",
                            fontSize = 12.sp,
                            color = LabelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { selectedJob = null }) {
                        Text("Done", color = AccentBlue, maxLines = 1)
                    }
                }

                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = job.sourceFile,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(label = jobStatusShortLabel(job.status), color = dotColor)
                    Text(
                        text = "Retries: ${job.retryCount}",
                        fontSize = 12.sp,
                        color = LabelSecondary,
                        maxLines = 1
                    )
                }

                if (job.fallbackReasons.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                    Text(
                        text = "Fallback Reasons",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LabelPrimary,
                        maxLines = 1
                    )
                    job.fallbackReasons.forEach { reason ->
                        Text(
                            text = "• $reason",
                            fontSize = 13.sp,
                            color = LabelSecondary
                        )
                    }
                }

                job.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                    Text(
                        text = "Last Error: $err",
                        fontSize = 12.sp,
                        color = AccentRed
                    )
                }

                GroupedSection {
                    InsetRow(
                        title = "View Draft JSON",
                        leadingIcon = Icons.Default.DataObject,
                        iconTint = AccentBlue,
                        showChevron = true,
                        onClick = {
                            selectedJob = null
                            draftJobJsonTarget = job
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            onRetryJob(job.id)
                            selectedJob = null
                        },
                        enabled = job.status != VlmEscalationStatus.UPLOADING,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceElevated,
                            contentColor = AccentBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            onDeleteJob(job.id)
                            selectedJob = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceElevated,
                            contentColor = AccentRed
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Remove", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showManifestSheet) {
        val manifestJson = remember(jobs) { onExportQueueJson() }
        TextReaderSheet(
            title = "Queue Manifest JSON",
            subtitle = "${jobs.size} job(s)",
            bodyText = manifestJson,
            isMonospace = true,
            onCopy = { copyToClipboard(context, "VLM Queue Manifest", manifestJson) },
            onDismiss = { showManifestSheet = false }
        )
    }

    draftJobJsonTarget?.let { job ->
        val jsonBody = remember(job) {
            job.vlmExtraction?.let { UiPrettyJson.encodeToString(it) }
                ?: job.draftExtraction?.let { UiPrettyJson.encodeToString(it) }
                ?: job.rawOcrText
        }
        val isJson = job.vlmExtraction != null || job.draftExtraction != null
        TextReaderSheet(
            title = if (isJson) "Draft Extraction JSON" else "Raw OCR Snapshot",
            subtitle = job.sourceFile,
            bodyText = jsonBody,
            isMonospace = isJson,
            onCopy = { copyToClipboard(context, "Job Draft", jsonBody) },
            onDismiss = { draftJobJsonTarget = null }
        )
    }
}

private fun jobStatusColor(status: VlmEscalationStatus) = when (status) {
    VlmEscalationStatus.PENDING -> AccentAmber
    VlmEscalationStatus.UPLOADING -> AccentBlue
    VlmEscalationStatus.COMPLETED -> AccentGreen
    VlmEscalationStatus.FAILED -> AccentRed
}

private fun jobStatusShortLabel(status: VlmEscalationStatus): String = when (status) {
    VlmEscalationStatus.PENDING -> "Pending"
    VlmEscalationStatus.UPLOADING -> "Uploading"
    VlmEscalationStatus.COMPLETED -> "Done"
    VlmEscalationStatus.FAILED -> "Failed"
}
