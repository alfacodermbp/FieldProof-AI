package com.fieldproof.ai.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.fieldproof.ai.domain.model.DiscrepancySeverity
import com.fieldproof.ai.ui.theme.*
// ─── Scan Bracket ─────────────────────────────────────────────────────────────

@Composable
fun ScanBracket(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    bracketColor: Color = Accent
) {
    val animDurationScale = LocalContext.current.resources.configuration
        .let { 1f } // Actual scale read below

    val infiniteTransition = rememberInfiniteTransition(label = "scan_bracket")
    val alpha by if (active) {
        infiniteTransition.animateFloat(
            initialValue = 0.5f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bracket_alpha"
        )
    } else {
        remember { mutableStateOf(1f) }
    }

    Canvas(modifier = modifier.semantics { contentDescription = "Scanning frame" }) {
        val w = size.width
        val h = size.height
        val sw = 3.dp.toPx()
        val cl = 32.dp.toPx()
        val c = bracketColor.copy(alpha = alpha)

        // Top-left
        drawLine(c, Offset(0f, 0f), Offset(cl, 0f), sw)
        drawLine(c, Offset(0f, 0f), Offset(0f, cl), sw)
        // Top-right
        drawLine(c, Offset(w, 0f), Offset(w - cl, 0f), sw)
        drawLine(c, Offset(w, 0f), Offset(w, cl), sw)
        // Bottom-left
        drawLine(c, Offset(0f, h), Offset(cl, h), sw)
        drawLine(c, Offset(0f, h), Offset(0f, h - cl), sw)
        // Bottom-right
        drawLine(c, Offset(w, h), Offset(w - cl, h), sw)
        drawLine(c, Offset(w, h), Offset(w, h - cl), sw)
    }
}

// ─── Accent Button ────────────────────────────────────────────────────────────

@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = OnAccent,
            disabledContainerColor = Surface,
            disabledContentColor = OnSurface
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        modifier = modifier.height(56.dp)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = OnBackground,
            disabledContentColor = OnSurface.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier.height(48.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ─── Status Chip ──────────────────────────────────────────────────────────────

@Composable
fun StatusChip(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val dotColor = if (isActive) Accent else OnSurface.copy(alpha = 0.5f)
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = Surface,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(dotColor, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) OnBackground else OnSurface
            )
        }
    }
}

// ─── Severity Badge ───────────────────────────────────────────────────────────

@Composable
fun SeverityBadge(severity: DiscrepancySeverity, modifier: Modifier = Modifier) {
    val (bg, label) = when (severity) {
        DiscrepancySeverity.CRITICAL -> Critical.copy(alpha = 0.2f) to "CRITICAL"
        DiscrepancySeverity.WARNING  -> Warning.copy(alpha = 0.2f) to "WARNING"
        DiscrepancySeverity.INFO     -> DiscrepancyInfo.copy(alpha = 0.2f) to "INFO"
    }
    val textColor = when (severity) {
        DiscrepancySeverity.CRITICAL -> Critical
        DiscrepancySeverity.WARNING  -> Warning
        DiscrepancySeverity.INFO     -> DiscrepancyInfo
    }
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

// ─── Inspection Progress Bar ──────────────────────────────────────────────────

@Composable
fun InspectionProgressBar(
    verified: Int,
    total: Int,
    modifier: Modifier = Modifier
) {
    val fraction = if (total > 0) verified.toFloat() / total else 0f
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(500, easing = FastOutSlowInEasing),
        label = "progress"
    )

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Verified",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface
            )
            Text(
                "$verified / $total",
                style = MaterialTheme.typography.labelSmall,
                color = Accent
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { animated },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50.dp)),
            color = Accent,
            trackColor = Surface
        )
    }
}

// ─── Empty State ──────────────────────────────────────────────────────────────

@Composable
fun EmptyState(
    icon: @Composable () -> Unit,
    headline: String,
    subtext: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CompositionLocalProvider(LocalContentColor provides OnSurface) {
            icon()
        }
        Spacer(Modifier.height(16.dp))
        Text(
            headline,
            style = MaterialTheme.typography.titleMedium,
            color = OnBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtext,
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurface,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

// ─── Error State ──────────────────────────────────────────────────────────────

@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = Critical, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurface,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                border = BorderStroke(1.dp, Accent)
            ) {
                Text("Retry")
            }
        }
    }
}

// ─── Permission Rationale ─────────────────────────────────────────────────────

@Composable
fun PermissionRationale(
    icon: @Composable () -> Unit,
    title: String,
    rationale: String,
    grantLabel: String,
    onGrant: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(16.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CompositionLocalProvider(LocalContentColor provides Accent) { icon() }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = OnBackground)
        Spacer(Modifier.height(8.dp))
        Text(rationale, style = MaterialTheme.typography.bodyMedium, color = OnSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        AccentButton(text = grantLabel, onClick = onGrant, modifier = Modifier.fillMaxWidth())
    }
}

// ─── Loading Overlay ──────────────────────────────────────────────────────────

@Composable
fun LoadingOverlay(message: String = "Loading…") {
    Box(
        Modifier
            .fillMaxSize()
            .background(Background.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Accent)
            Spacer(Modifier.height(16.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = OnSurface)
        }
    }
}

// ─── Metric Card (Dev Lab) ────────────────────────────────────────────────────

@Composable
fun MetricCard(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        modifier = modifier
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = OnSurface)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    style = MaterialTheme.typography.displayLarge,
                    color = if (highlight) Accent else OnBackground
                )
                if (unit.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, style = MaterialTheme.typography.labelSmall, color = OnSurface,
                        modifier = Modifier.padding(bottom = 4.dp))
                }
            }
        }
    }
}

// ─── Confirm Delete Dialog ────────────────────────────────────────────────────

@Composable
fun ConfirmDeleteDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = { Text(title, color = OnBackground) },
        text  = { Text(body, color = OnSurface) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = Critical)) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = OnSurface)) {
                Text("Cancel")
            }
        }
    )
}

// ─── Evidence Card ────────────────────────────────────────────────────────────

@Composable
fun EvidenceCard(
    imageUri: String?,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Surface,
        modifier = modifier
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(SurfaceElevated, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Image, null, tint = OnSurface, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
        }
    }
}

// ─── Offline Banner ───────────────────────────────────────────────────────────

@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    Surface(
        color = Warning.copy(alpha = 0.15f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.WifiOff, null, tint = Warning, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Offline — all data is local", style = MaterialTheme.typography.labelSmall, color = Warning)
        }
    }
}
