package com.landocr.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.landocr.reconcile.CollateralStatus
import com.landocr.reconcile.DiscrepancySeverity
import com.landocr.vlm.VlmEscalationStatus
import kotlinx.serialization.json.Json

val UiPrettyJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun sharePlainText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(intent, subject).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

fun collateralColors(status: CollateralStatus): Pair<Color, Color> = when (status) {
    CollateralStatus.COLLATERAL_ELIGIBLE -> StatusEligibleGreen to StatusEligibleBg
    CollateralStatus.COLLATERAL_HOLD -> StatusHoldAmber to StatusHoldBg
    CollateralStatus.COLLATERAL_REJECT -> StatusRejectRed to StatusRejectBg
}

fun severityColor(severity: DiscrepancySeverity): Color = when (severity) {
    DiscrepancySeverity.CRITICAL -> StatusRejectRed
    DiscrepancySeverity.HIGH -> Color(0xFFFB923C)
    DiscrepancySeverity.MEDIUM -> StatusHoldAmber
    DiscrepancySeverity.LOW -> AccentCyan
}

fun vlmStatusColor(status: VlmEscalationStatus): Color = when (status) {
    VlmEscalationStatus.PENDING -> StatusHoldAmber
    VlmEscalationStatus.UPLOADING -> AccentCyan
    VlmEscalationStatus.COMPLETED -> StatusEligibleGreen
    VlmEscalationStatus.FAILED -> StatusRejectRed
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = SurfaceElevated,
    borderColor: Color = SurfaceBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    accent: Color,
    background: Color = accent.copy(alpha = 0.14f)
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = background,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun KeyValueLine(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = valueColor
        )
    }
}
