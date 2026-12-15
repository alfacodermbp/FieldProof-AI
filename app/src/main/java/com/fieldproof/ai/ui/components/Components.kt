package com.fieldproof.ai.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.fieldproof.ai.domain.model.DiscrepancySeverity
import com.fieldproof.ai.domain.model.ThermalStatus
import com.fieldproof.ai.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

val LocalMotionEnabled = compositionLocalOf { false }

@Composable
fun rememberAnimationsEnabled(
    reducedMotion: Boolean,
    thermalStatus: ThermalStatus?
): Boolean {
    val severeThermal = thermalStatus in setOf(
        ThermalStatus.SEVERE,
        ThermalStatus.CRITICAL,
        ThermalStatus.EMERGENCY
    )
    val context = LocalContext.current.applicationContext
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var saving by remember { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = power.isPowerSaveMode
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return !reducedMotion && !saving && !severeThermal && lifecycle == Lifecycle.State.RESUMED &&
        android.animation.ValueAnimator.areAnimatorsEnabled()
}

/**
 * Lightweight hardware-accelerated 3D wireframe geometric cube for the Inspection Hub hero.
 * Suspends rotation cleanly when reduced motion is enabled or thermal throttling is severe.
 */
@Composable
fun IntelligenceCubeCore(
    animate: Boolean,
    modifier: Modifier = Modifier
) {

    val angleRad by if (animate) {
        rememberInfiniteTransition(label = "intelligence_cube").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "cube_yaw"
        )
    } else {
        remember { mutableStateOf(0.55f) }
    }

    val vertices = remember {
        arrayOf(
            floatArrayOf(-1f, -1f, -1f), floatArrayOf(1f, -1f, -1f),
            floatArrayOf(1f, 1f, -1f), floatArrayOf(-1f, 1f, -1f),
            floatArrayOf(-1f, -1f, 1f), floatArrayOf(1f, -1f, 1f),
            floatArrayOf(1f, 1f, 1f), floatArrayOf(-1f, 1f, 1f)
        )
    }
    val edges = remember {
        arrayOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 0,
            4 to 5, 5 to 6, 6 to 7, 7 to 4,
            0 to 4, 1 to 5, 2 to 6, 3 to 7
        )
    }
    val projected = remember { Array(8) { Offset.Zero } }
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val turn = angleRad
        val span = size.minDimension
        drawCircle(Success.copy(.24f), span * .47f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        repeat(48) { index ->
            val a = index * Math.PI.toFloat() / 24f
            val ray = Offset(cos(a), sin(a))
            drawLine(if (index % 12 == 0) Accent else Success.copy(.45f),
                center + ray * span * .44f, center + ray * span * .47f, 1.dp.toPx())
        }
        repeat(32) { index ->
            val t = (index * .618f + turn / 6.283185f) % 1f
            val x = ((index * 37) % 101) / 100f
            drawCircle(if (index % 3 == 0) Accent else Success, 1.dp.toPx(),
                Offset(size.width * x, size.height * t), alpha = .55f * sin(t * 3.14159f))
        }
        val arm = span * .085f
        val joint = center + Offset(-arm * .24f, arm * .68f)
        drawLine(Accent, center - Offset(arm, 0f), joint, 3.dp.toPx(), StrokeCap.Round)
        drawLine(Accent, joint, center + Offset(arm, -arm * .7f), 3.dp.toPx(), StrokeCap.Round)
        val cy = size.height / 2f
        val radius = size.minDimension * 0.285f
        val pitch = 0.48f
        val cosY = cos(angleRad)
        val sinY = sin(angleRad)
        val cosX = cos(pitch)
        val sinX = sin(pitch)

        for (idx in vertices.indices) {
            val v = vertices[idx]
            val x1 = v[0] * cosY - v[2] * sinY
            val z1 = v[0] * sinY + v[2] * cosY
            val y2 = v[1] * cosX - z1 * sinX
            val z2 = v[1] * sinX + z1 * cosX
            val scale = 2.8f / (3.8f + z2)
            projected[idx] = Offset(cx + x1 * radius * scale, cy + y2 * radius * scale)
        }

        val outerStroke = 1.6.dp.toPx()
        val diagStroke = 1.dp.toPx()
        edges.forEach { (a, b) ->
            drawLine(Accent.copy(alpha = 0.68f), projected[a], projected[b], strokeWidth = outerStroke)
        }
        drawLine(Accent.copy(alpha = 0.12f), projected[0], projected[6], strokeWidth = diagStroke)
        drawLine(Accent.copy(alpha = 0.12f), projected[1], projected[7], strokeWidth = diagStroke)
        projected.forEach { pt ->
            drawCircle(Accent.copy(alpha = 0.95f), radius = 2.0.dp.toPx(), center = pt)
        }
    }
}

// ─── Scan Bracket ─────────────────────────────────────────────────────────────

@Composable
fun ScanBracket(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    bracketColor: Color = Accent
) {
    val infiniteTransition = if (active) rememberInfiniteTransition(label = "scan_bracket") else null
    val alpha by if (infiniteTransition != null) {
        infiniteTransition.animateFloat(
            initialValue = 0.55f,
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
    val scanLinePos by if (infiniteTransition != null) {
        infiniteTransition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "scan_line"
        )
    } else {
        remember { mutableStateOf(0.5f) }
    }

    Canvas(modifier = modifier.semantics { contentDescription = "Scanning frame" }) {
        val w = size.width
        val h = size.height
        val sw = 3.dp.toPx()
        val cl = 32.dp.toPx()
        val c = bracketColor.copy(alpha = alpha)

        val tick = 7.dp.toPx()
        drawLine(c, center - Offset(tick, 0f), center + Offset(tick, 0f), 1.dp.toPx())
        drawLine(c, center - Offset(0f, tick), center + Offset(0f, tick), 1.dp.toPx())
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

        if (active) {
            val y = h * scanLinePos
            drawLine(
                color = bracketColor.copy(alpha = 0.35f),
                start = Offset(12.dp.toPx(), y),
                end = Offset(w - 12.dp.toPx(), y),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}

// ─── Accent Button ────────────────────────────────────────────────────────────

@Composable
fun FieldProofActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (motion && pressed && enabled) 0.96f else 1f,
        animationSpec = if (motion) spring(dampingRatio = .7f, stiffness = Spring.StiffnessMedium) else snap(),
        label = "accent_btn_scale"
    )
    val haptics = LocalHapticFeedback.current

    var touch by remember { mutableStateOf(Offset.Unspecified) }
    val shape = RoundedCornerShape(14.dp)
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = shape,
        border = if (enabled) BorderStroke(1.dp, Accent) else null,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = OnAccent,
            disabledContainerColor = Surface,
            disabledContentColor = OnSurface
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
        modifier = modifier
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (motion && enabled && pressed && touch.isSpecified) {
                    translationX = (touch.x - size.width / 2) * .022f
                    rotationX = (size.height / 2 - touch.y) / size.height.coerceAtLeast(1f) * 4f
                } else {
                    translationX = 0f
                    rotationX = 0f
                }
            }
            .clip(shape)
            .pointerInput(enabled) {
                if (enabled) awaitPointerEventScope {
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        touch = if (change.pressed) change.position else Offset.Unspecified
                    }
                }
            }
            .drawWithCache {
                val face = Brush.verticalGradient(listOf(Color(0xFFD5FF8B), Accent, Color(0xFF99D934)))
                val glow = Brush.radialGradient(listOf(Color.White.copy(.44f), Color.Transparent),
                    center = Offset.Zero, radius = size.height * 1.6f)
                onDrawBehind {
                    if (enabled) {
                        drawRect(face)
                        if (touch.isSpecified && pressed) {
                            withTransform({
                                translate(touch.x, touch.y)
                            }) { drawCircle(glow, size.height * 1.6f, Offset.Zero) }
                        }
                    }
                }
            }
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (motion && pressed && enabled) 0.96f else 1f,
        animationSpec = if (motion) spring(dampingRatio = .7f, stiffness = Spring.StiffnessMedium) else snap(),
        label = "secondary_btn_scale"
    )
    val haptics = LocalHapticFeedback.current

    OutlinedButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = OnBackground,
            disabledContentColor = OnSurface.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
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
        FieldProofActionButton(text = grantLabel, onClick = onGrant, modifier = Modifier.fillMaxWidth())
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
            Text(
                if (unit.isEmpty()) value else "$value $unit",
                style = MaterialTheme.typography.titleLarge,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                color = if (highlight) Accent else OnBackground
            )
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

@Composable
fun EvidenceThumbnail(uri: String, index: Int) {
    val local = remember(uri) {
        when (android.net.Uri.parse(uri).scheme) {
            "content", "file" -> uri
            null -> java.io.File(uri).takeIf { it.isAbsolute }
            else -> null
        }
    }
    Box(Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)).background(SurfaceElevated),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Image, null, tint = OnSurface)
        coil.compose.AsyncImage(
            model = local,
            contentDescription = "Evidence ${index + 1}",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
