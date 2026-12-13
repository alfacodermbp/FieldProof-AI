package com.fieldproof.ai.ui.screens.report

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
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

sealed class ReportUiState {
    object Loading : ReportUiState()
    data class Ready(val report: InspectionReport, val statusNotice: String? = null, val exportError: String? = null) : ReportUiState()
    data class Error(val message: String) : ReportUiState()
}

class ReportViewModel(
    private val inspectionId: String,
    private val reportRepository: ReportRepository
) : ViewModel() {
    private val _state = MutableStateFlow<ReportUiState>(ReportUiState.Loading)
    val uiState: StateFlow<ReportUiState> = _state.asStateFlow()

    init {
        generate()
    }

    fun generate() {
        viewModelScope.launch {
            _state.value = ReportUiState.Loading
            runCatching { reportRepository.generateReport(inspectionId) }
                .onSuccess { _state.value = ReportUiState.Ready(it) }
                .onFailure { _state.value = ReportUiState.Error(it.message ?: "Failed to generate report") }
        }
    }

    fun exportToUri(uri: Uri) {
        val current = _state.value as? ReportUiState.Ready ?: return
        viewModelScope.launch {
            reportRepository.exportPdf(current.report, uri).fold(
                onSuccess = {
                    _state.value = current.copy(statusNotice = "PDF audit report exported offline.", exportError = null)
                },
                onFailure = { err ->
                    _state.value = current.copy(exportError = err.message ?: "PDF export failed.", statusNotice = null)
                }
            )
        }
    }

    fun prepareShareUri(onReady: (Uri) -> Unit) {
        val current = _state.value as? ReportUiState.Ready ?: return
        viewModelScope.launch {
            reportRepository.createShareablePdfFile(current.report).fold(
                onSuccess = { uri ->
                    _state.value = current.copy(statusNotice = null, exportError = null)
                    onReady(uri)
                },
                onFailure = { err ->
                    _state.value = current.copy(exportError = err.message ?: "Failed to create shareable PDF.")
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
                return ReportViewModel(inspectionId, container.reportRepository) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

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
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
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
                    onExportPdf = { savePdfLauncher.launch("FieldProof_${ready.report.inspectionId}.pdf") },
                    onSharePdf = {
                        vm.prepareShareUri { shareUri ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                putExtra(Intent.EXTRA_SUBJECT, "FieldProof Audit Report (${ready.report.inspection.name})")
                                clipData = android.content.ClipData.newRawUri("Inspection Report PDF", shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share Inspection PDF"))
                            }
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
            }
        }
    }
}

@Composable
private fun ReportContent(
    state: ReportUiState.Ready,
    onExportPdf: () -> Unit,
    onSharePdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = state.report
    val fraction = if (report.totalExpected > 0) report.totalVerified.toFloat() / report.totalExpected else 0f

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
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    VerifiedCircle(fraction = fraction)
                    Spacer(Modifier.height(14.dp))
                    Text(report.inspection.name, style = MaterialTheme.typography.titleLarge, color = OnBackground, textAlign = TextAlign.Center)
                    Text(report.inspection.location.ifBlank { "No location" }, style = MaterialTheme.typography.bodyMedium, color = OnSurface)
                    Spacer(Modifier.height(10.dp))
                    StatusChip(
                        label = "Mode: ${report.aiExecutionMode.name}",
                        isActive = report.aiExecutionMode == AiExecutionMode.LOCAL_LLM
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatItem("Verified", "${report.totalVerified} / ${report.totalExpected}")
                StatItem("Coverage", "${"%.0f".format(report.coveragePercent)}%")
                StatItem("Critical", "${report.discrepancies.count { it.severity == DiscrepancySeverity.CRITICAL }}", Critical)
            }

            if (report.humanConfirmationSummary.isNotBlank()) {
                Text(
                    report.humanConfirmationSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

            if (report.discrepancies.isNotEmpty()) {
                Text("Discrepancies (${report.discrepancies.size})", style = MaterialTheme.typography.labelSmall, color = OnSurface, modifier = Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(6.dp))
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
                OutlinedButton(
                    onClick = onSharePdf,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = OnBackground)
                ) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share PDF")
                }
                AccentButton(
                    text = "Export PDF",
                    onClick = onExportPdf,
                    modifier = Modifier.weight(1f),
                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    }
}

@Composable
private fun VerifiedCircle(fraction: Float) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(800, easing = FastOutSlowInEasing), label = "report_circle")
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { animated },
            modifier = Modifier.size(100.dp),
            color = Accent,
            trackColor = Surface,
            strokeWidth = 8.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(animated * 100).toInt()}%", style = MaterialTheme.typography.displayLarge, color = OnBackground)
            Text("VERIFIED", style = MaterialTheme.typography.labelSmall, color = OnSurface)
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
