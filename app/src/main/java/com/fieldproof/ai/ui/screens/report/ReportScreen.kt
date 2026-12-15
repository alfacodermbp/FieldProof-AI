package com.fieldproof.ai.ui.screens.report

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import com.fieldproof.ai.ui.components.*
import com.fieldproof.ai.ui.theme.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class TimelineEntry(
    val timestamp: Instant,
    val title: String,
    val detail: String,
    val isAlert: Boolean = false
)

sealed class ReportUiState {
    object Loading : ReportUiState()
    data class Ready(
        val report: InspectionReport,
        val timeline: List<TimelineEntry> = emptyList(),
        val isExporting: Boolean = false,
        val statusNotice: String? = null,
        val exportError: String? = null
    ) : ReportUiState()
    data class Error(val message: String) : ReportUiState()
}

class ReportViewModel(
    private val inspectionId: String,
    private val reportRepository: ReportRepository,
    private val scanRepository: ScanRepository? = null,
    private val aiEngineRepository: AiEngineRepository? = null
) : ViewModel() {
    private val _state = MutableStateFlow<ReportUiState>(ReportUiState.Loading)
    val uiState: StateFlow<ReportUiState> = _state.asStateFlow()

    init {
        generate()
    }

    fun generate() {
        viewModelScope.launch {
            _state.value = ReportUiState.Loading
            runCatching {
                val report = reportRepository.generateReport(inspectionId)
                val obs = scanRepository?.getObservations(inspectionId)?.first().orEmpty()
                val logs = aiEngineRepository?.getActionLogs(inspectionId)?.first().orEmpty()

                val entries = buildList {
                    add(
                        TimelineEntry(
                            timestamp = report.inspection.createdAt,
                            title = "Inspection Started",
                            detail = report.manifest?.name ?: "No manifest attached"
                        )
                    )
                    obs.forEach { o ->
                        val label = o.confirmedSku ?: o.barcode ?: "Unidentified frame"
                        val qtyStr = o.confirmedQty?.let { " · qty $it" } ?: ""
                        add(
                            TimelineEntry(
                                timestamp = o.timestamp,
                                title = "Observation: $label$qtyStr",
                                detail = when {
                                    o.imageUri == null -> "No photo attached"
                                    o.qualityIssues.isNotEmpty() -> "Photo needs review"
                                    else -> "Local photo attached"
                                },
                                isAlert = o.suspectedDamage || o.qualityIssues.isNotEmpty()
                            )
                        )
                    }
                    logs.forEach { log ->
                        add(
                            TimelineEntry(
                                timestamp = log.timestamp,
                                title = "Agent (${log.executionMode.name}): ${log.actionType.name.replace('_', ' ')}",
                                detail = log.summary,
                                isAlert = false
                            )
                        )
                    }
                    add(
                        TimelineEntry(
                            timestamp = report.generatedAt,
                            title = "Report Generated",
                            detail = "${report.totalVerified}/${report.totalExpected} units verified (${report.discrepancies.size} discrepancies)"
                        )
                    )
                }.sortedByDescending { it.timestamp }

                ReportUiState.Ready(report = report, timeline = entries)
            }.onSuccess {
                _state.value = it
            }.onFailure {
                _state.value = ReportUiState.Error(it.message ?: "Failed to generate report")
            }
        }
    }

    fun exportToUri(uri: Uri) {
        val current = _state.value as? ReportUiState.Ready ?: return
        viewModelScope.launch {
            _state.value = current.copy(isExporting = true, statusNotice = null, exportError = null)
            reportRepository.exportPdf(current.report, uri).fold(
                onSuccess = {
                    _state.value = current.copy(
                        isExporting = false,
                        statusNotice = "PDF audit report exported offline.",
                        exportError = null
                    )
                },
                onFailure = { err ->
                    _state.value = current.copy(
                        isExporting = false,
                        exportError = err.message ?: "PDF export failed.",
                        statusNotice = null
                    )
                }
            )
        }
    }

    fun prepareShareUri(onReady: (Uri) -> Unit) {
        val current = _state.value as? ReportUiState.Ready ?: return
        viewModelScope.launch {
            _state.value = current.copy(isExporting = true, exportError = null)
            reportRepository.createShareablePdfFile(current.report).fold(
                onSuccess = { uri ->
                    _state.value = current.copy(isExporting = false, statusNotice = null, exportError = null)
                    onReady(uri)
                },
                onFailure = { err ->
                    _state.value = current.copy(
                        isExporting = false,
                        exportError = err.message ?: "Failed to create shareable PDF."
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    inspectionId: String,
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val vm: ReportViewModel = viewModel(
        key = inspectionId,
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ReportViewModel(
                    inspectionId = inspectionId,
                    reportRepository = container.reportRepository,
                    scanRepository = container.scanRepository,
                    aiEngineRepository = container.aiEngineRepository
                ) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val animationsEnabled = LocalMotionEnabled.current

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) vm.exportToUri(uri)
    }

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Inspection Report", color = OnBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = OnBackground)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        when (state) {
            ReportUiState.Loading -> LoadingOverlay("Generating report…")
            is ReportUiState.Error -> ErrorState(
                message = (state as ReportUiState.Error).message,
                onRetry = vm::generate,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            is ReportUiState.Ready -> {
                val ready = state as ReportUiState.Ready
                ReportContent(
                    state = ready,
                    animationsEnabled = animationsEnabled,
                    onExportPdf = { savePdfLauncher.launch("FieldProof_${ready.report.inspectionId}.pdf") },
                    onSharePdf = {
                        vm.prepareShareUri { shareUri ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                putExtra(Intent.EXTRA_SUBJECT, "FieldProof Audit Report (${ready.report.inspection.name})")
                                clipData = ClipData.newRawUri("Inspection Report PDF", shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share Inspection PDF"))
                            }.onFailure {
                                android.widget.Toast.makeText(context, "Sharing unavailable. Use Export PDF.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportContent(
    state: ReportUiState.Ready,
    animationsEnabled: Boolean,
    onExportPdf: () -> Unit,
    onSharePdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = state.report
    val fraction = if (report.totalExpected > 0) report.totalVerified.toFloat() / report.totalExpected else 0f
    val animVerified by animateIntAsState(
        targetValue = report.totalVerified,
        animationSpec = if (animationsEnabled) tween(650, easing = FastOutSlowInEasing) else snap(),
        label = "verified_count"
    )
    val criticalCount = report.discrepancies.count { it.severity == DiscrepancySeverity.CRITICAL }
    val warningCount = report.discrepancies.count { it.severity == DiscrepancySeverity.WARNING }
    val infoCount = report.discrepancies.count { it.severity == DiscrepancySeverity.INFO }
    var expandTimeline by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        if (state.exportError != null) {
            Surface(color = Critical.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
                Text(state.exportError, style = MaterialTheme.typography.bodySmall, color = Critical, modifier = Modifier.padding(12.dp))
            }
        } else if (state.statusNotice != null) {
            Surface(color = Accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Text(state.statusNotice, style = MaterialTheme.typography.bodySmall, color = Accent, modifier = Modifier.padding(12.dp))
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Surface(color = SurfaceElevated) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    VerifiedCircle(fraction = fraction, animationsEnabled = animationsEnabled)
                    Spacer(Modifier.height(14.dp))
                    Text(report.inspection.name, style = MaterialTheme.typography.titleLarge, color = OnBackground, textAlign = TextAlign.Center)
                    Text(report.inspection.location.ifBlank { "No location" }, style = MaterialTheme.typography.bodyMedium, color = OnSurface)
                    Spacer(Modifier.height(10.dp))
                    StatusChip(
                        label = "${report.inspection.status.name.replace('_', ' ')} · ${report.aiExecutionMode.name}",
                        isActive = report.aiExecutionMode == AiExecutionMode.LOCAL_LLM
                    )
                }
            }

            FlowRow(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatItem("Matched units", "$animVerified / ${report.totalExpected}")
                StatItem("Coverage", "${"%.0f".format(report.coveragePercent)}%")
                StatItem("Critical", "$criticalCount", if (criticalCount > 0) Critical else Accent)
            }

            ReportOverview(report, animationsEnabled)

            if (report.humanConfirmationSummary.isNotBlank()) {
                Text(
                    report.humanConfirmationSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            // Expected vs Observed Inventory Chart
            val manifestItems = report.manifest?.items.orEmpty()
            if (manifestItems.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Expected vs Observed Inventory",
                    style = MaterialTheme.typography.labelSmall,
                    color = Accent,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        manifestItems.take(8).forEach { item ->
                            ExpectedObservedBarRow(item = item, animationsEnabled = animationsEnabled)
                        }
                    }
                }
            }

            // Discrepancy Severity Breakdown Bar
            if (report.discrepancies.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Discrepancy Breakdown (${report.discrepancies.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(6.dp))
                SeverityBreakdownBar(
                    critical = criticalCount,
                    warning = warningCount,
                    info = infoCount,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))
                report.discrepancies.take(8).forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SeverityBadge(d.severity)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${d.type.name.replace('_', ' ')}${d.itemSku?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.bodyMedium, color = OnBackground)
                            Text("Status: ${d.confirmationStatus.name}", style = MaterialTheme.typography.labelSmall, color = OnSurface)
                        }
                    }
                }
            }

            // Expandable Evidence-Backed Timeline
            if (state.timeline.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clickable { expandTimeline = !expandTimeline }
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Evidence-Backed Timeline (${state.timeline.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = Accent,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (expandTimeline) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                "Toggle timeline",
                                tint = OnSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        val formatter = remember {
                            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
                        }
                        val shown = if (expandTimeline) state.timeline else state.timeline.take(3)
                        shown.forEach { entry ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                Text(formatter.format(entry.timestamp), style = MaterialTheme.typography.labelSmall, color = OnSurface)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (entry.isAlert) Warning else OnBackground
                                    )
                                    Text(entry.detail, style = MaterialTheme.typography.labelSmall, color = OnSurface, maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }

            if (report.aiRecommendations.isNotEmpty()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recommended actions", style = MaterialTheme.typography.titleMedium, color = Accent)
                    report.aiRecommendations.forEach { Text(it, color = OnBackground) }
                }
            }
            if (report.sopReferences.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("SOP Citations", style = MaterialTheme.typography.labelSmall, color = Accent, modifier = Modifier.padding(horizontal = 20.dp))
                report.sopReferences.forEach { ref ->
                    Text(
                        "• ${ref.documentTitle} — ${ref.sectionTitle}",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Surface,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Documented Limitations", style = MaterialTheme.typography.labelSmall, color = Warning)
                    report.limitations.forEach { lim ->
                        Text("• $lim", style = MaterialTheme.typography.bodySmall, color = OnSurface)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        Surface(color = Surface) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SecondaryButton(
                    text = if (state.isExporting) "Working…" else "Share PDF",
                    onClick = onSharePdf,
                    enabled = !state.isExporting,
                    modifier = Modifier.weight(1f)
                )
                FieldProofActionButton(
                    text = if (state.isExporting) "Exporting…" else "Export PDF",
                    onClick = onExportPdf,
                    enabled = !state.isExporting,
                    modifier = Modifier.weight(1f),
                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    }
}

@Composable
private fun ExpectedObservedBarRow(item: InventoryItem, animationsEnabled: Boolean) {
    val obs = item.observedQty ?: 0
    val maxVal = maxOf(item.expectedQty, obs, 1)
    val obsTarget = (obs.toFloat() / maxVal).coerceIn(0f, 1f)
    val barFraction by animateFloatAsState(
        targetValue = obsTarget,
        animationSpec = if (animationsEnabled) tween(550, easing = FastOutSlowInEasing) else snap(),
        label = "sku_bar_${item.sku}"
    )
    val barColor = when {
        item.observedQty == null -> OnSurface.copy(alpha = 0.35f)
        obs == item.expectedQty && !item.suspectedDamage -> Accent
        item.suspectedDamage -> Critical
        else -> Warning
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.sku, style = MaterialTheme.typography.labelSmall, color = OnBackground)
            Text("Obs ${item.observedQty ?: "—"} / Exp ${item.expectedQty}", style = MaterialTheme.typography.labelSmall, color = OnSurface)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Surface)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(barFraction)
                    .fillMaxHeight()
                    .background(barColor, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun SeverityBreakdownBar(critical: Int, warning: Int, info: Int, modifier: Modifier = Modifier) {
    val total = (critical + warning + info).coerceAtLeast(1)
    Row(
        modifier
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Surface)
    ) {
        if (critical > 0) Box(Modifier.weight(critical.toFloat() / total).fillMaxHeight().background(Critical))
        if (warning > 0) Box(Modifier.weight(warning.toFloat() / total).fillMaxHeight().background(Warning))
        if (info > 0) Box(Modifier.weight(info.toFloat() / total).fillMaxHeight().background(DiscrepancyInfo))
    }
}

@Composable
private fun VerifiedCircle(fraction: Float, animationsEnabled: Boolean) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animated by animateFloatAsState(
        targetValue = if (entered || !animationsEnabled) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = if (animationsEnabled) tween(750, easing = FastOutSlowInEasing) else snap(),
        label = "report_circle"
    )
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { animated },
            modifier = Modifier.size(136.dp),
            color = Accent,
            trackColor = Surface,
            strokeWidth = 8.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${"%.0f".format(fraction.coerceIn(0f, 1f) * 100)}%", style = MaterialTheme.typography.headlineMedium, color = OnBackground)
            Text("MATCHED", style = MaterialTheme.typography.labelSmall, color = OnSurface)
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, valueColor: Color = Accent) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = valueColor)
        Text(label, style = MaterialTheme.typography.labelSmall, color = OnSurface)
    }
}

@Composable
private fun ReportOverview(report: InspectionReport, motion: Boolean) {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val tabs = listOf("Overview", "Evidence", "Actions")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row {
            tabs.forEachIndexed { index, label ->
                val active = index == pager.currentPage
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(active, role = androidx.compose.ui.semantics.Role.Tab) {
                            scope.launch {
                                if (motion) pager.animateScrollToPage(index) else pager.scrollToPage(index)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = if (active) Accent else OnSurface,
                        style = MaterialTheme.typography.labelLarge)
                    if (active) HorizontalDivider(Modifier.align(Alignment.BottomCenter), 2.dp, Accent)
                }
            }
        }
        HorizontalPager(state = pager, pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { page ->
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    if (motion) {
                        val delta = (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                        cameraDistance = 16f * density
                        rotationY = 14f * delta
                        scaleY = 1f - .09f * kotlin.math.abs(delta)
                    }
                }.background(Surface, RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(when (page) {
                    0 -> report.inspection.status.name.replace('_', ' ')
                    1 -> "Evidence files  /  ${report.evidenceUris.size}"
                    else -> report.aiExecutionMode.name.replace('_', ' ')
                }, style = MaterialTheme.typography.titleMedium, color = Accent)
                when (page) {
                    0 -> {
                        Text("${report.totalVerified} / ${report.totalExpected} verified", color = OnBackground)
                        val items = report.manifest?.items.orEmpty()
                        if (items.isNotEmpty()) {
                            val counted = items.mapNotNull { it.observedQty }
                            Text("Units expected ${items.sumOf { it.expectedQty }}", color = OnSurface)
                            Text("Units observed ${counted.sumOf { it.toLong() }.takeIf { counted.isNotEmpty() } ?: "pending"}", color = OnSurface)
                        }
                        Text("${report.discrepancies.size} discrepancies", color = OnBackground)
                    }
                    1 -> {
                        if (report.evidenceUris.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(report.evidenceUris.size) { index ->
                                    EvidenceThumbnail(report.evidenceUris[index], index)
                                }
                            }
                        }
                        val issues = report.discrepancies
                        Text("Missing ${issues.count { it.type == DiscrepancyType.MISSING }}  /  Unexpected ${issues.count { it.type == DiscrepancyType.UNEXPECTED }}", color = OnBackground)
                        Text("Quantity mismatches ${issues.count { it.type == DiscrepancyType.QUANTITY_MISMATCH }}", color = OnBackground)
                        Text(report.humanConfirmationSummary, color = OnSurface)
                    }
                    else -> {
                        val action = report.aiRecommendations.firstOrNull()
                            ?: report.discrepancies.firstNotNullOfOrNull { it.recommendedAction }
                        Text(action ?: "No recommendation recorded", color = OnBackground)
                        Text("${report.sopReferences.size} SOP references", color = OnSurface)
                        report.sopReferences.firstOrNull()?.let { Text(it.sectionTitle, color = Accent) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
