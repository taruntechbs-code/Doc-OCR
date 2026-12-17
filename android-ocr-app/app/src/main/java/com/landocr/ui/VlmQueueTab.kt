package com.landocr.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.landocr.vlm.VlmClientConfig
import com.landocr.vlm.VlmEscalationJob
import com.landocr.vlm.VlmEscalationStatus
import com.landocr.vlm.VlmMode
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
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
    var settingsExpanded by remember { mutableStateOf(false) }

    val pendingCount = jobs.count { it.status == VlmEscalationStatus.PENDING }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Queue Header
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudQueue, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Hybrid VLM Queue", style = MaterialTheme.typography.titleMedium)
                }
                StatusPill(
                    text = "$pendingCount Pending / ${jobs.size} Total",
                    accent = if (pendingCount > 0) StatusHoldAmber else StatusEligibleGreen
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onRefreshQueue,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Refresh", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { copyToClipboard(context, "VLM Queue Manifest", onExportQueueJson()) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export JSON", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (jobs.any { it.status == VlmEscalationStatus.COMPLETED }) {
                TextButton(onClick = onClearCompleted) {
                    Text("Clear Completed Jobs")
                }
            }
        }

        // 2. Collapsible Hybrid VLM Connection Settings
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Hybrid VLM Connection", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Current mode: ${vlmConfig.mode.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { settingsExpanded = !settingsExpanded }) {
                    Icon(
                        if (settingsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle connection settings"
                    )
                }
            }

            if (settingsExpanded) {
                HorizontalDivider(color = SurfaceBorder)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VlmMode.entries.forEach { mode ->
                        FilterChip(
                            selected = vlmConfig.mode == mode,
                            onClick = { onUpdateVlmConfig(vlmConfig.copy(mode = mode)) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                when (vlmConfig.mode) {
                    VlmMode.OFFLINE_ONLY -> {
                        Text(
                            text = "Offline-first safe mode active. Escalated pages remain stored locally under filesDir/vlm_queue/ until connectivity and an explicit endpoint are configured.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    VlmMode.HTTP_PROXY -> {
                        OutlinedTextField(
                            value = vlmConfig.proxyUrl,
                            onValueChange = { onUpdateVlmConfig(vlmConfig.copy(proxyUrl = it)) },
                            label = { Text("Proxy Endpoint URL") },
                            placeholder = { Text("http://192.168.1.50:8080/extract") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    VlmMode.GEMINI_DIRECT -> {
                        OutlinedTextField(
                            value = vlmConfig.geminiApiKey,
                            onValueChange = { onUpdateVlmConfig(vlmConfig.copy(geminiApiKey = it)) },
                            label = { Text("Runtime Gemini API Key (Memory-only)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = vlmConfig.geminiModel,
                            onValueChange = { onUpdateVlmConfig(vlmConfig.copy(geminiModel = it)) },
                            label = { Text("Model ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Button(
                onClick = onSyncPendingJobs,
                enabled = !isSyncing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isSyncing) "Syncing Pending Jobs..." else "Test / Sync Pending Jobs")
            }

            if (syncStatusMessage != null) {
                Text(
                    text = syncStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentCyan
                )
            }
        }

        // 3. Job List
        if (jobs.isEmpty()) {
            SectionCard {
                Text("Escalation Queue Empty", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Handwritten Adangals, Koorchits, FMB sketches, or low-confidence scans appear here automatically during Batch Import or manual escalation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            jobs.forEach { job ->
                val statusAccent = vlmStatusColor(job.status)
                SectionCard(borderColor = statusAccent.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        val thumb = remember(job.imagePath) {
                            job.imagePath?.let { path ->
                                val f = File(path)
                                if (f.exists()) {
                                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                    BitmapFactory.decodeFile(f.absolutePath, opts)
                                } else null
                            }
                        }
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = job.sourceFile,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 56.dp, height = 72.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${job.sourceFile} (p.${job.pageIndex + 1})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(job.status.name, statusAccent)
                            }
                            Text(
                                text = "Hint: ${job.docTypeHint} • Retries: ${job.retryCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (job.fallbackReasons.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    job.fallbackReasons.forEach { reason ->
                                        StatusPill(reason, StatusHoldAmber)
                                    }
                                }
                            }
                            job.lastError?.let { err ->
                                Text(
                                    text = "Last error: $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusRejectRed
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (job.status == VlmEscalationStatus.FAILED) {
                            TextButton(onClick = { onRetryJob(job.id) }) {
                                Text("Retry")
                            }
                        }
                        IconButton(onClick = { onDeleteJob(job.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete job", tint = MutedSlate)
                        }
                    }
                }
            }
        }
    }
}
