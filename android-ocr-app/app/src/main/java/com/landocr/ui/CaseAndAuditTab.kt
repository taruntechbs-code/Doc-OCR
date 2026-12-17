package com.landocr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.landocr.export.BilingualFamilySummary
import com.landocr.export.BilingualSummaryFormatter
import com.landocr.reconcile.BundleReconciliationReport
import com.landocr.reconcile.CaseBundle
import com.landocr.reconcile.CollateralStatus
import com.landocr.reconcile.DetectedDiscrepancy
import com.landocr.reconcile.DiscrepancyCategory
import com.landocr.reconcile.DiscrepancySeverity
import kotlinx.serialization.encodeToString

enum class AuditRoleView(val label: String) {
    FAMILY("Family"),
    AUDIT("Audit"),
    BANK("Bank")
}

private enum class CaseSheetMode {
    NONE,
    TEMENOS_JSON,
    FULL_REPORT_JSON,
    CO_HEIR_PACKET,
    ENTITIES,
    DOCUMENTS,
    CUSTOM_TEXT
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onClearActiveBundle: () -> Unit,
    onGoToScan: () -> Unit,
    onExportReportJson: (BundleReconciliationReport) -> String,
    onExportTemenosJson: (BundleReconciliationReport) -> String
) {
    val context = LocalContext.current
    var selectedRole by remember { mutableStateOf(AuditRoleView.FAMILY) }
    var showSavedCasesSheet by remember { mutableStateOf(false) }
    var selectedDiscrepancy by remember { mutableStateOf<DetectedDiscrepancy?>(null) }
    var activeSheet by remember { mutableStateOf(CaseSheetMode.NONE) }
    var customSheetTitle by remember { mutableStateOf("") }
    var customSheetSubtitle by remember { mutableStateOf<String?>(null) }
    var customSheetBody by remember { mutableStateOf("") }

    val docCount = activeBundle?.documents?.size ?: 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBlack)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LargeScreenHeader(
            title = "Cases",
            subtitle = "$activeBundleId · $docCount docs",
            trailing = {
                StatusDotPill(
                    label = "Saved",
                    color = AccentBlue,
                    modifier = Modifier.clickable { showSavedCasesSheet = true }
                )
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (activeBundle == null || activeBundle.documents.isEmpty()) {
                // Empty state
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceGrouped,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = LabelTertiary,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "No Active Case",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LabelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Scan or batch-import land records from the Scan tab to reconcile ownership, boundaries, and collateral readiness.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = LabelSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        ApplePrimaryButton(
                            label = "Go to Scan",
                            onClick = onGoToScan
                        )
                        if (savedBundles.any { it.documents.isNotEmpty() }) {
                            TextButton(onClick = { showSavedCasesSheet = true }) {
                                Text("Open Saved Cases", color = AccentBlue, maxLines = 1)
                            }
                        }
                    }
                }
            } else if (report == null) {
                // Pending reconciliation state
                GroupedSection(header = "Active Documents ($docCount)") {
                    activeBundle.documents.forEachIndexed { idx, entry ->
                        if (idx > 0) InsetDivider(startIndent = 58.dp)
                        InsetRow(
                            title = entry.sourceFile,
                            subtitle = entry.extraction.documentType.name,
                            leadingIcon = Icons.Default.Description,
                            iconTint = AccentBlue
                        )
                    }
                }
                ApplePrimaryButton(
                    label = "Run Reconciliation",
                    onClick = onRunReconciliation
                )
            } else {
                // 1. Apple Wallet-Style Hero Verdict Card
                val status = report.readinessAssessment.collateralStatus
                val statusAccent = when (status) {
                    CollateralStatus.COLLATERAL_ELIGIBLE -> AccentGreen
                    CollateralStatus.COLLATERAL_HOLD -> AccentAmber
                    CollateralStatus.COLLATERAL_REJECT -> AccentRed
                }
                val statusShortLabel = when (status) {
                    CollateralStatus.COLLATERAL_ELIGIBLE -> "Eligible"
                    CollateralStatus.COLLATERAL_HOLD -> "On Hold"
                    CollateralStatus.COLLATERAL_REJECT -> "Rejected"
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceGrouped,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(statusAccent)
                        )
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusDotPill(label = statusShortLabel, color = statusAccent)
                                Text(
                                    text = "On-Device",
                                    fontSize = 12.sp,
                                    color = LabelSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "${report.readinessAssessment.bankabilityScore}",
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-1.0).sp,
                                    color = LabelPrimary,
                                    maxLines = 1
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "/ 100",
                                    fontSize = 16.sp,
                                    color = LabelSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }

                            Text(
                                text = report.readinessAssessment.rationale,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = LabelSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                HeroStatColumn(
                                    label = "Docs",
                                    value = "${report.documentCount}",
                                    modifier = Modifier.weight(1f)
                                )
                                HeroStatColumn(
                                    label = "Issues",
                                    value = "${report.discrepancies.size}",
                                    valueColor = if (report.discrepancies.isEmpty()) AccentGreen else statusAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                HeroStatColumn(
                                    label = "OCR Notes",
                                    value = "${report.ocrConfusionCandidates.size}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 2. Apple Segmented Control (Family | Audit | Bank)
                AppleSegmentedControl(
                    items = AuditRoleView.entries.map { it to it.label },
                    selected = selectedRole,
                    onSelected = { selectedRole = it }
                )

                // 3. Role Views
                when (selectedRole) {
                    AuditRoleView.FAMILY -> {
                        val fam = bilingualSummary ?: BilingualSummaryFormatter.format(report)
                        GroupedSection(header = "Summary (தமிழ் / English)") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = fam.headlineTa,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LabelPrimary
                                )
                                Text(
                                    text = fam.headlineEn,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusAccent
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                                Text(
                                    text = fam.statusExplanationEn,
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp,
                                    color = LabelPrimary
                                )
                                Text(
                                    text = fam.statusExplanationTa,
                                    fontSize = 13.sp,
                                    lineHeight = 21.sp,
                                    color = LabelSecondary
                                )
                            }
                        }

                        GroupedSection(header = "What To Fix First") {
                            fam.actionStepsEn.forEachIndexed { idx, stepEn ->
                                if (idx > 0) InsetDivider(startIndent = 16.dp)
                                val stepTa = fam.actionStepsTa.getOrNull(idx).orEmpty()
                                InsetRow(
                                    title = "${idx + 1}. $stepEn",
                                    subtitle = stepTa.ifBlank { null },
                                    showChevron = true,
                                    onClick = {
                                        customSheetTitle = "Action Step ${idx + 1}"
                                        customSheetSubtitle = "Priority remediation"
                                        customSheetBody = buildString {
                                            appendLine(stepEn)
                                            if (stepTa.isNotBlank()) {
                                                appendLine()
                                                appendLine(stepTa)
                                            }
                                        }.trim()
                                        activeSheet = CaseSheetMode.CUSTOM_TEXT
                                    }
                                )
                            }
                        }

                        val packet = report.coHeirConsentPacket
                        GroupedSection(header = "Co-Heir Consensus") {
                            InsetRow(
                                title = "Co-Heir Branches",
                                subtitle = packet.bilingualConsentPromptEn,
                                trailingValue = "${packet.detectedPartiesOrHeirs.size} parties",
                                leadingIcon = Icons.Default.Groups,
                                iconTint = AccentGreen,
                                showChevron = true,
                                onClick = { activeSheet = CaseSheetMode.CO_HEIR_PACKET }
                            )
                            InsetDivider(startIndent = 58.dp)
                            InsetRow(
                                title = "Share via WhatsApp / SMS",
                                leadingIcon = Icons.Default.Share,
                                iconTint = AccentBlue,
                                showChevron = true,
                                onClick = {
                                    sharePlainText(
                                        context,
                                        "Co-Heir Consent — Survey ${packet.primarySurvey}",
                                        fam.coHeirShareText
                                    )
                                }
                            )
                        }

                        Text(
                            text = "Informational pre-check only — ownership determination and Patta mutation rest strictly with Revenue Authorities and Civil Courts.",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = LabelTertiary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    AuditRoleView.AUDIT -> {
                        val ca = report.temenosCollateralBridge.collateralAssessment
                        val lineageSummary = if (report.surveyLineageEdges.isNotEmpty()) {
                            report.surveyLineageEdges.joinToString(", ") { "${it.fromOldSurvey} → ${it.toResurvey}" }
                        } else {
                            (report.primarySurveys + report.resurveys + report.oldSurveys)
                                .distinct()
                                .joinToString(", ")
                                .ifBlank { "None detected" }
                        }
                        val extentComparison = "${ca.deedExtentAcres ?: "—"} ac vs ${ca.evaluatedExtentAcres ?: "—"} ac"

                        GroupedSection(header = "Survey & Extent") {
                            InsetRow(
                                title = "Survey Lineage",
                                subtitle = lineageSummary,
                                leadingIcon = Icons.Default.Map,
                                iconTint = AccentBlue
                            )
                            InsetDivider(startIndent = 58.dp)
                            InsetRow(
                                title = "Extent (Deed vs Revenue)",
                                trailingValue = extentComparison,
                                leadingIcon = Icons.Default.Layers,
                                iconTint = AccentGreen
                            )
                        }

                        GroupedSection(header = "Discrepancies (${report.discrepancies.size})") {
                            if (report.discrepancies.isEmpty()) {
                                InsetRow(
                                    title = "No Discrepancies Found",
                                    subtitle = "Submitted documents align across title, Patta, and EC.",
                                    leadingIcon = Icons.Default.CheckCircle,
                                    iconTint = AccentGreen
                                )
                            } else {
                                report.discrepancies.forEachIndexed { idx, d ->
                                    if (idx > 0) InsetDivider(startIndent = 58.dp)
                                    val dotColor = when (d.severity) {
                                        DiscrepancySeverity.CRITICAL -> AccentRed
                                        DiscrepancySeverity.HIGH -> AccentAmber
                                        DiscrepancySeverity.MEDIUM -> AccentBlue
                                        DiscrepancySeverity.LOW -> AccentBlue
                                    }
                                    InsetRow(
                                        title = formatDiscrepancyTitle(d.category),
                                        subtitle = "${d.summary} (${d.conflictingSources.size} docs)",
                                        trailingValue = d.severity.name,
                                        trailingColor = dotColor,
                                        leadingIcon = Icons.Default.WarningAmber,
                                        iconTint = dotColor,
                                        showChevron = true,
                                        onClick = { selectedDiscrepancy = d }
                                    )
                                }
                            }
                        }

                        if (report.ocrConfusionCandidates.isNotEmpty()) {
                            GroupedSection(
                                header = "OCR Confusion Notes (Non-Dispute)",
                                footer = "Likely scan homoglyphs isolated cleanly from legal disputes."
                            ) {
                                report.ocrConfusionCandidates.forEachIndexed { idx, cand ->
                                    if (idx > 0) InsetDivider(startIndent = 58.dp)
                                    InsetRow(
                                        title = "${cand.rawValue} ↔ ${cand.canonicalCandidate}",
                                        subtitle = "${cand.reason} · ${cand.sourceFiles.joinToString()}",
                                        leadingIcon = Icons.Default.Info,
                                        iconTint = AccentBlue
                                    )
                                }
                            }
                        }

                        GroupedSection(header = "Entities & Documents") {
                            InsetRow(
                                title = "Entities",
                                trailingValue = "${report.entityClusters.size}",
                                leadingIcon = Icons.Default.People,
                                iconTint = AccentBlue,
                                showChevron = true,
                                onClick = { activeSheet = CaseSheetMode.ENTITIES }
                            )
                            InsetDivider(startIndent = 58.dp)
                            InsetRow(
                                title = "Source Documents",
                                trailingValue = "${report.documentCount}",
                                leadingIcon = Icons.Default.Description,
                                iconTint = AccentGreen,
                                showChevron = true,
                                onClick = { activeSheet = CaseSheetMode.DOCUMENTS }
                            )
                        }
                    }

                    AuditRoleView.BANK -> {
                        val bridge = report.temenosCollateralBridge
                        val ca = bridge.collateralAssessment

                        GroupedSection(header = "Collateral Assessment") {
                            InsetRow(
                                title = "Status",
                                trailingValue = ca.collateralStatus.name,
                                trailingColor = statusAccent
                            )
                            InsetDivider()
                            InsetRow(
                                title = "Risk Tier",
                                trailingValue = ca.riskTier
                            )
                            InsetDivider()
                            InsetRow(
                                title = "Eligible LTV",
                                trailingValue = "${ca.eligibleLtvPercent}%",
                                trailingColor = AccentBlue
                            )
                            InsetDivider()
                            InsetRow(
                                title = "Evaluated Extent",
                                trailingValue = ca.evaluatedExtentAcres?.let { "$it ac" } ?: "—"
                            )
                            InsetDivider()
                            InsetRow(
                                title = "Deed Extent",
                                trailingValue = ca.deedExtentAcres?.let { "$it ac" } ?: "—"
                            )
                            InsetDivider()
                            InsetRow(
                                title = "Case Reference",
                                trailingValue = bridge.caseReference
                            )
                        }

                        if (bridge.collateralCureChecklist.isNotEmpty()) {
                            GroupedSection(header = "Cure Checklist (${bridge.collateralCureChecklist.size})") {
                                bridge.collateralCureChecklist.forEachIndexed { idx, item ->
                                    if (idx > 0) InsetDivider()
                                    InsetRow(
                                        title = "Step ${idx + 1}",
                                        subtitle = item,
                                        showChevron = true,
                                        onClick = {
                                            customSheetTitle = "Cure Step ${idx + 1}"
                                            customSheetSubtitle = bridge.caseReference
                                            customSheetBody = item
                                            activeSheet = CaseSheetMode.CUSTOM_TEXT
                                        }
                                    )
                                }
                            }
                        }

                        GroupedSection(header = "Export") {
                            InsetRow(
                                title = "View Temenos Bridge JSON",
                                leadingIcon = Icons.Default.AccountBalance,
                                iconTint = AccentBlue,
                                showChevron = true,
                                onClick = { activeSheet = CaseSheetMode.TEMENOS_JSON }
                            )
                            InsetDivider(startIndent = 58.dp)
                            InsetRow(
                                title = "View Full Reconciliation JSON",
                                leadingIcon = Icons.Default.DataObject,
                                iconTint = LabelSecondary,
                                showChevron = true,
                                onClick = { activeSheet = CaseSheetMode.FULL_REPORT_JSON }
                            )
                            InsetDivider(startIndent = 58.dp)
                            InsetRow(
                                title = "Share Summary Report",
                                leadingIcon = Icons.Default.Share,
                                iconTint = AccentBlue,
                                showChevron = true,
                                onClick = {
                                    sharePlainText(
                                        context,
                                        "Land Collateral Audit: ${report.bundleId}",
                                        onExportReportJson(report)
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Saved Cases Sheet
    if (showSavedCasesSheet) {
        var newBundleName by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showSavedCasesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceGrouped,
            contentColor = LabelPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Saved Cases",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LabelPrimary
                    )
                    TextButton(onClick = { showSavedCasesSheet = false }) {
                        Text("Done", color = AccentBlue)
                    }
                }

                GroupedSection(header = "Persisted Bundles") {
                    if (savedBundles.isEmpty()) {
                        InsetRow(title = activeBundleId, trailingValue = "$docCount docs")
                    } else {
                        savedBundles.forEachIndexed { idx, bundle ->
                            if (idx > 0) InsetDivider()
                            val isSelected = bundle.bundleId == activeBundleId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSwitchBundle(bundle.bundleId)
                                        showSavedCasesSheet = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (isSelected) AccentGreen else LabelTertiary)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bundle.bundleId,
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = LabelPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bundle.documents.size} documents",
                                        fontSize = 12.sp,
                                        color = LabelSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (savedBundles.size > 1) {
                                    IconButton(
                                        onClick = { onDeleteBundle(bundle.bundleId) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete case",
                                            tint = AccentRed,
                                            modifier = Modifier.size(18.dp)
                                        )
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
                        value = newBundleName,
                        onValueChange = { newBundleName = it },
                        label = { Text("New Case ID", maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val trimmed = newBundleName.trim()
                            if (trimmed.isNotEmpty()) {
                                onCreateBundle(trimmed)
                                newBundleName = ""
                                showSavedCasesSheet = false
                            }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Create case", tint = AccentBlue)
                    }
                }

                TextButton(
                    onClick = {
                        onClearActiveBundle()
                        showSavedCasesSheet = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Active Case", color = AccentRed, maxLines = 1)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Discrepancy Detail Sheet
    selectedDiscrepancy?.let { disc ->
        val detailBody = buildString {
            appendLine("Severity: ${disc.severity.name}")
            appendLine("Category: ${disc.category.name}")
            appendLine("Resolution Track: ${disc.resolutionTrack.name}")
            disc.courtPatternRef?.let { appendLine("Court Precedent: $it") }
            appendLine()
            appendLine("Summary:")
            appendLine(disc.summary)
            appendLine()
            appendLine("Recommended Cure:")
            appendLine(disc.remediationAction)
            if (disc.conflictingSources.isNotEmpty()) {
                appendLine()
                appendLine("Evidence Sources:")
                disc.conflictingSources.forEach { appendLine("- $it") }
            }
        }.trim()
        TextReaderSheet(
            title = formatDiscrepancyTitle(disc.category),
            subtitle = "${disc.severity.name} · ${disc.resolutionTrack.name}",
            bodyText = detailBody,
            isMonospace = false,
            onCopy = { copyToClipboard(context, "Discrepancy Detail", detailBody) },
            onDismiss = { selectedDiscrepancy = null }
        )
    }

    // JSON / Entity / Document / Co-Heir / Custom Reader Sheets
    if (report != null) {
        when (activeSheet) {
            CaseSheetMode.TEMENOS_JSON -> {
                val jsonText = remember(report) { onExportTemenosJson(report) }
                TextReaderSheet(
                    title = "Temenos Bridge JSON",
                    subtitle = report.temenosCollateralBridge.caseReference,
                    bodyText = jsonText,
                    isMonospace = true,
                    onCopy = { copyToClipboard(context, "Temenos Bridge JSON", jsonText) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.FULL_REPORT_JSON -> {
                val jsonText = remember(report) { onExportReportJson(report) }
                TextReaderSheet(
                    title = "Reconciliation Report JSON",
                    subtitle = report.bundleId,
                    bodyText = jsonText,
                    isMonospace = true,
                    onCopy = { copyToClipboard(context, "Reconciliation JSON", jsonText) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.CO_HEIR_PACKET -> {
                val packet = report.coHeirConsentPacket
                val body = buildString {
                    appendLine("Survey: ${packet.primarySurvey}")
                    appendLine()
                    appendLine(packet.bilingualConsentPromptEn)
                    appendLine(packet.bilingualConsentPromptTa)
                    if (packet.detectedPartiesOrHeirs.isNotEmpty()) {
                        appendLine()
                        appendLine("Detected Parties / Heirs:")
                        packet.detectedPartiesOrHeirs.forEach { h ->
                            appendLine("- ${h.name} (${h.roleHint}) [${h.consentStatus}]")
                        }
                    }
                    if (packet.disputedItemsSummary.isNotEmpty()) {
                        appendLine()
                        appendLine("Disputed Items:")
                        packet.disputedItemsSummary.forEachIndexed { idx, item ->
                            appendLine("${idx + 1}. $item")
                        }
                    }
                }.trim()
                val packetJson = remember(packet) { UiPrettyJson.encodeToString(packet) }
                TextReaderSheet(
                    title = "Co-Heir Consensus Packet",
                    subtitle = "Survey ${packet.primarySurvey}",
                    bodyText = body,
                    isMonospace = false,
                    onCopy = { copyToClipboard(context, "Co-Heir Consent JSON", packetJson) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.ENTITIES -> {
                val body = report.entityClusters.joinToString("\n\n") { c ->
                    buildString {
                        appendLine(c.canonicalName)
                        if (c.roles.isNotEmpty()) appendLine("Roles: ${c.roles.joinToString(", ")}")
                        if (c.variants.size > 1) appendLine("Variants: ${c.variants.joinToString(" • ")}")
                        if (c.notes.isNotEmpty()) appendLine("Notes: ${c.notes.joinToString(" | ")}")
                        append("Sources: ${c.sources.joinToString(", ")}")
                    }
                }
                TextReaderSheet(
                    title = "Entity Clusters (${report.entityClusters.size})",
                    subtitle = report.bundleId,
                    bodyText = body,
                    isMonospace = false,
                    onCopy = { copyToClipboard(context, "Entity Clusters", body) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.DOCUMENTS -> {
                val docs = activeBundle?.documents.orEmpty()
                val body = docs.mapIndexed { idx, d ->
                    "${idx + 1}. ${d.sourceFile}\n   Type: ${d.extraction.documentType.name} | VLM: ${d.needsVlmFallback}"
                }.joinToString("\n\n")
                TextReaderSheet(
                    title = "Source Documents (${docs.size})",
                    subtitle = report.bundleId,
                    bodyText = body,
                    isMonospace = false,
                    onCopy = { copyToClipboard(context, "Source Documents", body) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.CUSTOM_TEXT -> {
                TextReaderSheet(
                    title = customSheetTitle,
                    subtitle = customSheetSubtitle,
                    bodyText = customSheetBody,
                    isMonospace = false,
                    onCopy = { copyToClipboard(context, customSheetTitle, customSheetBody) },
                    onDismiss = { activeSheet = CaseSheetMode.NONE }
                )
            }
            CaseSheetMode.NONE -> Unit
        }
    }
}

@Composable
private fun HeroStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = LabelPrimary
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = LabelSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDiscrepancyTitle(category: DiscrepancyCategory): String =
    category.name.split('_').joinToString(" ") { part ->
        part.lowercase().replaceFirstChar { ch -> ch.uppercaseChar() }
    }
