package com.fieldproof.ai.ui.screens.devlab

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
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

data class DevLabUiState(
    val engineStatus: EngineStatus = EngineStatus.Unavailable,
    val setupState: ModelSetupState = ModelSetupState.NotInstalled,
    val models: List<ModelCandidate> = emptyList(),
    val selectedModelId: String = "qwen3-0.6b-int4",
    val metrics: PerformanceMetrics = PerformanceMetrics(null, null, null, null, null, null, null),
    val isBenchmarkRunning: Boolean = false,
    val benchmarkError: String? = null
)

class DevLabViewModel(
    private val repo: AiEngineRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    private val _benchmarkRunning = MutableStateFlow(false)
    private val _benchmarkError = MutableStateFlow<String?>(null)

    private val modelInfoFlow = combine(
        repo.engineStatus,
        repo.modelSetupState,
        settingsRepository.settings.map { it.selectedModelId }.distinctUntilChanged(),
        repo.getPerformanceMetrics()
    ) { status, setup, selectedId, metrics ->
        DevLabUiState(
            engineStatus = status,
            setupState = setup,
            models = repo.getAvailableModels(),
            selectedModelId = selectedId,
            metrics = metrics
        )
    }

    val uiState: StateFlow<DevLabUiState> = combine(
        modelInfoFlow,
        _benchmarkRunning,
        _benchmarkError
    ) { base, running, error ->
        base.copy(
            isBenchmarkRunning = running,
            benchmarkError = error
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DevLabUiState(models = repo.getAvailableModels()))

    init {
        viewModelScope.launch {
            val selected = settingsRepository.settings.first().selectedModelId
            repo.selectModel(selected)
        }
    }

    fun selectModel(id: String) {
        viewModelScope.launch {
            _benchmarkError.value = null
            repo.selectModel(id)
        }
    }

    fun downloadSelectedModel() {
        viewModelScope.launch {
            _benchmarkError.value = null
            repo.installSelectedModel()
        }
    }

    fun cancelDownload() {
        repo.cancelModelInstall()
    }

    fun loadModel() {
        viewModelScope.launch {
            _benchmarkError.value = null
            repo.loadModelIfReady().onFailure { err ->
                _benchmarkError.value = err.message ?: "Unable to initialize model."
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            repo.unloadModel()
        }
    }

    fun deleteModel(id: String) {
        viewModelScope.launch {
            repo.deleteInstalledModel(id)
        }
    }

    fun runBenchmark() {
        viewModelScope.launch {
            _benchmarkRunning.value = true
            _benchmarkError.value = null
            runCatching { repo.runBenchmark() }
                .onFailure { _benchmarkError.value = it.message ?: "Benchmark failed" }
            _benchmarkRunning.value = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevLabScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: DevLabViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(c: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return DevLabViewModel(container.aiEngineRepository, container.settingsRepository) as T
        }
    })
    val state by vm.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Device Intelligence Lab", color = OnBackground) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val (label, active) = when {
                    state.engineStatus == EngineStatus.Ready -> "Local LLM Loaded & Ready" to true
                    state.engineStatus is EngineStatus.Loading -> "Loading Local LLM…" to false
                    state.engineStatus is EngineStatus.Error -> (state.engineStatus as EngineStatus.Error).message to false
                    state.setupState is ModelSetupState.Installed -> "Model Downloaded (Unloaded) · Rules-Only Active" to false
                    else -> "Rules-Only Mode (No Local Weights Installed)" to false
                }
                StatusChip(label = label, isActive = active, modifier = Modifier.fillMaxWidth())
            }

            item {
                Text("LiteRT-LM Model Setup", style = MaterialTheme.typography.labelSmall, color = Accent)
                Text(
                    "Model weights stay private in app storage and are never bundled in Git or the APK. Without weights, Rules-Only verification + FTS4 SOP RAG remain 100% functional offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurface
                )
            }

            items(state.models, key = { it.id }) { candidate ->
                val selected = candidate.id == state.selectedModelId
                val sizeMb = candidate.expectedSizeBytes / (1024L * 1024L)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) SurfaceElevated else Surface,
                    border = BorderStroke(1.dp, if (selected) Accent else BorderSubtle),
                    modifier = Modifier.fillMaxWidth().clickable { vm.selectModel(candidate.id) }
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(candidate.displayName, style = MaterialTheme.typography.titleSmall, color = OnBackground, modifier = Modifier.weight(1f))
                            Text("${sizeMb} MB", style = MaterialTheme.typography.labelSmall, color = Accent)
                        }
                        Text(candidate.description, style = MaterialTheme.typography.bodySmall, color = OnSurface)
                        Text(
                            "License: ${candidate.licenseName} · Min RAM: ${candidate.minRamMb} MB · Backends: ${candidate.supportedBackends.joinToString("/")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnSurface.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            item {
                ModelSetupActions(
                    setupState = state.setupState,
                    engineStatus = state.engineStatus,
                    selectedModelId = state.selectedModelId,
                    onDownload = vm::downloadSelectedModel,
                    onCancelDownload = vm::cancelDownload,
                    onLoad = vm::loadModel,
                    onUnload = vm::unloadModel,
                    onDelete = { vm.deleteModel(state.selectedModelId) }
                )
            }

            item {
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                Text("Runtime Telemetry", style = MaterialTheme.typography.labelSmall, color = OnSurface)
                Text(
                    "Measured strictly at runtime. '—' indicates an unmeasured stage.",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface.copy(alpha = 0.65f)
                )
            }

            item {
                val m = state.metrics
                val inferenceVal = m.inferenceLatencyMs?.let { "$it ms" } ?: "—"
                val ttftVal = m.firstTokenLatencyMs?.let { "$it ms" } ?: "—"
                val ocrVal = m.ocrLatencyMs?.let { "$it ms" } ?: "—"
                val barcodeVal = m.barcodeLatencyMs?.let { "$it ms" } ?: "—"
                val camFrameVal = m.cameraFrameLatencyMs?.let { "$it ms" } ?: "—"
                val coldStartVal = m.coldStartMs?.let { "$it ms" } ?: "—"
                val memVal = m.availableMemoryMb?.let { "$it" } ?: "—"
                val totalMem = m.totalMemoryMb?.let { "$it" } ?: "—"
                val thermal = m.thermalStatus?.name ?: "—"
                val mode = m.executionMode ?: "RULES_ONLY"

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("Inference latency", inferenceVal, modifier = Modifier.weight(1f))
                        MetricCard("First-token latency", ttftVal, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("OCR latency", ocrVal, modifier = Modifier.weight(1f))
                        MetricCard("Barcode latency", barcodeVal, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("Camera analysis", camFrameVal, modifier = Modifier.weight(1f))
                        MetricCard("Cold start", coldStartVal, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("Free memory", memVal, unit = "MB", modifier = Modifier.weight(1f))
                        MetricCard("Total memory", totalMem, unit = "MB", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("Execution mode", mode, modifier = Modifier.weight(1f))
                        MetricCard("Thermal status", thermal, modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                if (state.benchmarkError != null) {
                    Text(state.benchmarkError!!, style = MaterialTheme.typography.labelSmall, color = Critical)
                    Spacer(Modifier.height(8.dp))
                }
                val engineReady = state.engineStatus == EngineStatus.Ready
                FieldProofActionButton(
                    text = if (state.isBenchmarkRunning) "Running…" else "Run LLM Benchmark",
                    onClick = vm::runBenchmark,
                    enabled = engineReady && !state.isBenchmarkRunning,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!engineReady) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Install and load a LiteRT-LM model above to enable on-device LLM benchmarking.",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelSetupActions(
    setupState: ModelSetupState,
    engineStatus: EngineStatus,
    selectedModelId: String,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (setupState) {
                is ModelSetupState.Downloading -> {
                    Text("Downloading ${setupState.modelId} (${(setupState.progress * 100).toInt()}%)", style = MaterialTheme.typography.labelSmall, color = Accent)
                    LinearProgressIndicator(progress = { setupState.progress }, color = Accent, trackColor = Surface, modifier = Modifier.fillMaxWidth())
                    SecondaryButton("Cancel Download", onClick = onCancelDownload, modifier = Modifier.fillMaxWidth())
                }
                is ModelSetupState.Verifying -> {
                    Text("Verifying model file integrity…", style = MaterialTheme.typography.labelSmall, color = Accent)
                    LinearProgressIndicator(color = Accent, modifier = Modifier.fillMaxWidth())
                }
                is ModelSetupState.Installed -> {
                    val mb = setupState.sizeBytes / (1024L * 1024L)
                    Text("Installed locally (${mb} MB)", style = MaterialTheme.typography.labelSmall, color = Accent)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isLoading = engineStatus is EngineStatus.Loading
                        if (engineStatus == EngineStatus.Ready) {
                            SecondaryButton("Unload Engine", onClick = onUnload, modifier = Modifier.weight(1f))
                        } else {
                            FieldProofActionButton(
                                text = if (isLoading) "Loading…" else "Load Model",
                                onClick = onLoad,
                                enabled = !isLoading,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            enabled = !isLoading,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Critical)
                        ) { Text("Delete Weights", color = Critical) }
                    }
                }
                is ModelSetupState.Failed -> {
                    Text(setupState.message, style = MaterialTheme.typography.bodySmall, color = Critical)
                    FieldProofActionButton("Retry Setup Download", onClick = onDownload, modifier = Modifier.fillMaxWidth())
                }
                ModelSetupState.NotInstalled -> {
                    Text("Selected model ($selectedModelId) is not downloaded locally.", style = MaterialTheme.typography.bodySmall, color = OnSurface)
                    FieldProofActionButton("Download Selected Model", onClick = onDownload, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
