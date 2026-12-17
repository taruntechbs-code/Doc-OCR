package com.landocr.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.landocr.export.BilingualFamilySummary
import com.landocr.export.BilingualSummaryFormatter
import com.landocr.reconcile.BundleReconciliationReport
import com.landocr.reconcile.CaseBundle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class AuditRoleView(val label: String) {
    FAMILY("Family (TA/EN)"),
    AUDIT("Audit & Graph"),
    BANK("Bank / Temenos")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaseAndAuditTab(
    activeBundleId: String,
    activeBundle: CaseBundle?,
    savedBundles: List<CaseBundle>,
    report: BundleReconciliationReport?,
    bilingualSummary: BilingualFamilySummary?,
    onSwitchBundle: (String) -> Unit,
    onCreateBundle: (String) -> Unit,
    onDeleteBundle: (String) -> Unit,
    onRunReconciliation: () -> Unit,
    onExportReportJson: (BundleReconciliationReport) -> String,
    onExportTemenosJson: (BundleReconciliationReport) -> String
) {
    val context = LocalContext.current
    var selectedRole by remember { mutableStateOf(AuditRoleView.FAMILY) }
    var newBundleInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Saved Bundles Switcher & Bundle Creation
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Case Bundles", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    text = "${activeBundle?.documents?.size ?: 0} docs in active",
                    accent = AccentCyan
                )
            }

            if (savedBundles.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(savedBundles, key = { it.bundleId }) { bundle ->
                        val isSelected = bundle.bundleId == activeBundleId
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) StatusEligibleGreen else SurfaceBorder
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                TextButton(onClick = { onSwitchBundle(bundle.bundleId) }) {
                                    Text(
                                        text = "${bundle.bundleId} (${bundle.documents.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (savedBundles.size > 1) {
                                    IconButton(
                                        onClick = { onDeleteBundle(bundle.bundleId) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete bundle",
                                            tint = MutedSlate,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newBundleInput,
                    onValueChange = { newBundleInput = it },
                    label = { Text("New Bundle Name / ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val cleaned = newBundleInput.trim()
                        if (cleaned.isNotEmpty()) {
                            onCreateBundle(cleaned)
                            newBundleInput = ""
                        }
                    }
                ) {
                    Text("Create")
                }
            }

            if (activeBundle != null && activeBundle.documents.isNotEmpty()) {
                Button(
                    onClick = onRunReconciliation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Run Cross-Document Reconciliation")
                }
            }
        }

        if (report == null) {
            SectionCard {
                Text("No Reconciliation Report Yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Import documents via Batch Import or add single scanned pages in Intake & OCR to generate the bilingual family briefing, discrepancy graph, and Temenos collateral bridge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        // 2. Verdict Banner
        val (statusAccent, statusBg) = collateralColors(report.readinessAssessment.collateralStatus)
        SectionCard(containerColor = statusBg, borderColor = statusAccent.copy(alpha = 0.6f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(report.readinessAssessment.collateralStatus.name, statusAccent)
                StatusPill("LIVE_ON_DEVICE", AccentCyan)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "${report.readinessAssessment.bankabilityScore} / 100",
                        style = MaterialTheme.typography.headlineSmall,
                        color = statusAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${report.documentCount} doc(s) • ${report.discrepancies.size} discrepancies",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (report.vlmEscalatedFiles.isNotEmpty()) {
                    StatusPill("${report.vlmEscalatedFiles.size} VLM Queued", StatusHoldAmber)
                }
            }

            Text(
                text = report.readinessAssessment.rationale,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // 3. Role Switcher Segmented Control
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AuditRoleView.entries.forEach { role ->
                FilterChip(
                    selected = selectedRole == role,
                    onClick = { selectedRole = role },
                    label = { Text(role.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        }

        when (selectedRole) {
            AuditRoleView.FAMILY -> {
                val fam = bilingualSummary ?: BilingualSummaryFormatter.format(report)
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Family Briefing (English + தமிழ்)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(fam.headlineEn, style = MaterialTheme.typography.titleSmall, color = statusAccent)
                    Text(fam.headlineTa, style = MaterialTheme.typography.titleSmall, color = statusAccent)
                    HorizontalDivider(color = SurfaceBorder)
                    Text(fam.statusExplanationEn, style = MaterialTheme.typography.bodyMedium)
                    Text(fam.statusExplanationTa, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    HorizontalDivider(color = SurfaceBorder)
                    Text("Priority Next Steps / அடுத்த நடவடிக்கைகள்", style = MaterialTheme.typography.titleSmall)
                    fam.actionStepsEn.forEachIndexed { idx, stepEn ->
                        val stepTa = fam.actionStepsTa.getOrNull(idx).orEmpty()
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, SurfaceBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${idx + 1}. $stepEn", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                if (stepTa.isNotBlank()) {
                                    Text(stepTa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StatusHoldBg,
                        border = BorderStroke(1.dp, StatusHoldAmber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(fam.legalDisclaimerEn, style = MaterialTheme.typography.bodySmall, color = StatusHoldAmber)
                            Text(fam.legalDisclaimerTa, style = MaterialTheme.typography.bodySmall, color = StatusHoldAmber.copy(alpha = 0.9f))
                        }
                    }
                }
            }

            AuditRoleView.AUDIT -> {
                // Survey Lineage Card
                SectionCard {
                    Text("Survey Lineage & Extent", style = MaterialTheme.typography.titleMedium)
                    if (report.oldSurveys.isNotEmpty()) {
                        KeyValueLine("Old Surveys", report.oldSurveys.joinToString(", "))
                    }
                    if (report.resurveys.isNotEmpty()) {
                        KeyValueLine("Resurveys", report.resurveys.joinToString(", "))
                    }
                    if (report.primarySurveys.isNotEmpty()) {
                        KeyValueLine("Primary Surveys", report.primarySurveys.joinToString(", "))
                    }
                    report.temenosCollateralBridge.collateralAssessment.let { ca ->
                        KeyValueLine(
                            "Extent (Evaluated vs Deed)",
                            "${ca.evaluatedExtentAcres ?: "—"} ac vs ${ca.deedExtentAcres ?: "—"} ac"
                        )
                    }
                    if (report.surveyLineageEdges.isNotEmpty()) {
                        HorizontalDivider(color = SurfaceBorder)
                        report.surveyLineageEdges.forEach { edge ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${edge.fromOldSurvey} → ${edge.toResurvey}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                StatusPill(
                                    text = if (edge.officialCorrelationPresent) "CORRELATED" else "UNCORRELATED",
                                    accent = if (edge.officialCorrelationPresent) StatusEligibleGreen else StatusHoldAmber
                                )
                            }
                        }
                    }
                }

                // Entity Clusters Card
                if (report.entityClusters.isNotEmpty()) {
                    SectionCard {
                        Text("Entity Clusters (${report.entityClusters.size})", style = MaterialTheme.typography.titleMedium)
                        report.entityClusters.forEach { cluster ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, SurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(cluster.canonicalName, style = MaterialTheme.typography.titleSmall)
                                    if (cluster.variants.size > 1) {
                                        Text(
                                            "Variants: ${cluster.variants.joinToString(" • ")}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (cluster.roles.isNotEmpty()) {
                                        Text(
                                            "Roles: ${cluster.roles.joinToString(", ")}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AccentCyan
                                        )
                                    }
                                    if (cluster.notes.isNotEmpty()) {
                                        Text(
                                            cluster.notes.joinToString(" | "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusHoldAmber
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Detected Discrepancies Card
                SectionCard {
                    Text("Detected Discrepancies (${report.discrepancies.size})", style = MaterialTheme.typography.titleMedium)
                    if (report.discrepancies.isEmpty()) {
                        Text(
                            "Zero legal or structural discrepancies detected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusEligibleGreen
                        )
                    } else {
                        report.discrepancies.forEach { d ->
                            val sevColor = severityColor(d.severity)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, sevColor.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StatusPill(d.severity.name, sevColor)
                                        StatusPill(d.category.name, AccentCyan)
                                        StatusPill(d.resolutionTrack.name, MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(d.summary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Action: ${d.remediationAction}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (d.conflictingSources.isNotEmpty()) {
                                        Text(
                                            "Sources: ${d.conflictingSources.joinToString(", ")}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MutedSlate
                                        )
                                    }
                                    d.courtPatternRef?.let { ref ->
                                        Text(
                                            "Precedent Ref: $ref",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AccentCyan
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Separate Non-Dispute OCR Confusion Candidates
                if (report.ocrConfusionCandidates.isNotEmpty()) {
                    SectionCard(borderColor = AccentCyan.copy(alpha = 0.4f)) {
                        Text(
                            "OCR Confusion Candidates (Non-Dispute: ${report.ocrConfusionCandidates.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan
                        )
                        report.ocrConfusionCandidates.forEach { cand ->
                            Text(
                                text = "${cand.rawValue} ↔ ${cand.canonicalCandidate} (${cand.reason}) [${cand.sourceFiles.joinToString()}]",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            AuditRoleView.BANK -> {
                val bridge = report.temenosCollateralBridge
                val ca = bridge.collateralAssessment
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Temenos Collateral Bridge", style = MaterialTheme.typography.titleMedium)
                    }
                    KeyValueLine("Target System", bridge.targetSystem)
                    KeyValueLine("Case Reference", bridge.caseReference)
                    KeyValueLine("Collateral Status", ca.collateralStatus.name, statusAccent)
                    KeyValueLine("Bankability Score", "${ca.bankabilityScore} / 100", statusAccent)
                    KeyValueLine("Risk Tier", ca.riskTier)
                    KeyValueLine("Eligible LTV %", "${ca.eligibleLtvPercent}%")
                    KeyValueLine(
                        "Evaluated / Deed Extent",
                        "${ca.evaluatedExtentAcres ?: "—"} ac / ${ca.deedExtentAcres ?: "—"} ac"
                    )
                    Text(
                        "Hold / Decision Note: ${ca.valuationHoldReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (bridge.collateralCureChecklist.isNotEmpty()) {
                        HorizontalDivider(color = SurfaceBorder)
                        Text("Collateral Cure Checklist", style = MaterialTheme.typography.titleSmall)
                        bridge.collateralCureChecklist.forEachIndexed { idx, item ->
                            Text("${idx + 1}. $item", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { copyToClipboard(context, "Temenos Bridge JSON", onExportTemenosJson(report)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy Temenos", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                sharePlainText(
                                    context,
                                    "Land Collateral Audit: ${report.bundleId}",
                                    onExportReportJson(report)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share Report", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // 4. Co-Heir Consensus Packet Card (always accessible on Case & Audit tab)
        val packet = report.coHeirConsentPacket
        val famSummary = bilingualSummary ?: BilingualSummaryFormatter.format(report)
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = StatusEligibleGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Co-Heir Consensus Packet", style = MaterialTheme.typography.titleMedium)
                }
                StatusPill("${packet.detectedPartiesOrHeirs.size} Parties", AccentCyan)
            }

            if (packet.detectedPartiesOrHeirs.isNotEmpty()) {
                packet.detectedPartiesOrHeirs.take(6).forEach { heir ->
                    KeyValueLine("${heir.name} (${heir.roleHint})", heir.consentStatus)
                }
            }
            Text(packet.bilingualConsentPromptEn, style = MaterialTheme.typography.bodySmall)
            Text(packet.bilingualConsentPromptTa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        sharePlainText(
                            context,
                            "Co-Heir Consent Check — Survey ${packet.primarySurvey}",
                            famSummary.coHeirShareText
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share via Sheet", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        val jsonStr = UiPrettyJson.encodeToString(packet)
                        copyToClipboard(context, "Co-Heir Consent JSON", jsonStr)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Consent JSON", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
