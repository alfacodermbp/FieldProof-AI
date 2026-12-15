package com.fieldproof.ai.ui.screens.agent

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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

sealed class AgentUiState {
    object Loading : AgentUiState()
    data class Active(
        val action: AgentAction,
        val inspectionId: String,
        val engineStatus: EngineStatus,
        val actionLogs: List<AgentActionLog>,
        val notice: String? = null
    ) : AgentUiState()
    data class Error(val message: String) : AgentUiState()
}

class AgentViewModel(
    private val inspectionId: String,
    private val aiEngineRepository: AiEngineRepository,
    private val inspectionRepository: InspectionRepository,
    private val inventoryRepository: InventoryRepository,
    private val scanRepository: ScanRepository,
    private val discrepancyRepository: DiscrepancyRepository
) : ViewModel() {

    private val _state = MutableStateFlow<AgentUiState>(AgentUiState.Loading)
    val uiState: StateFlow<AgentUiState> = _state.asStateFlow()

    init {
        refreshDecision()
        observeLogsAndStatus()
    }

    private fun observeLogsAndStatus() {
        viewModelScope.launch {
            combine(
                aiEngineRepository.engineStatus,
                aiEngineRepository.getActionLogs(inspectionId)
            ) { status, logs -> status to logs }
                .collect { (status, logs) ->
                    val current = _state.value
                    if (current is AgentUiState.Active) {
                        _state.value = current.copy(engineStatus = status, actionLogs = logs)
                    }
                }
        }
    }

    private var decisionJob: kotlinx.coroutines.Job? = null
    private var recording = false

    fun refreshDecision(notice: String? = null) {
        if (decisionJob?.isActive == true || recording) return
        decisionJob = viewModelScope.launch {
            _state.value = AgentUiState.Loading
            runCatching {
                val inspection = inspectionRepository.getInspection(inspectionId)
                val manifest = inspection?.manifestId?.let { inventoryRepository.getManifest(it).first() }
                val observations = scanRepository.getObservations(inspectionId).first()
                val discrepancies = discrepancyRepository.getDiscrepancies(inspectionId).first()
                val engineStatus = aiEngineRepository.engineStatus.first()
                val logs = aiEngineRepository.getActionLogs(inspectionId).first()

                val context = InspectionContext(
                    inspectionId = inspectionId,
                    manifest = manifest,
                    observations = observations,
                    discrepancies = discrepancies
                )
                val action = aiEngineRepository.getNextAction(context)
                val updatedLogs = aiEngineRepository.getActionLogs(inspectionId).first()
                AgentUiState.Active(
                    action = action,
                    inspectionId = inspectionId,
                    engineStatus = engineStatus,
                    actionLogs = updatedLogs.ifEmpty { logs },
                    notice = notice
                )
            }.onSuccess {
                _state.value = it
            }.onFailure { err ->
                _state.value = AgentUiState.Error(err.message ?: "Agent reasoning failed.")
            }
        }
    }

    fun recordOutcome(outcome: String, onNavigateToCamera: (() -> Unit)? = null) {
        val active = _state.value as? AgentUiState.Active ?: return
        if (recording) return
        recording = true
        viewModelScope.launch {
            try {
                aiEngineRepository.recordAgentOutcome(active.action.id, outcome)
                if (outcome == "CONFIRMED") {
                    active.action.discrepancyId?.let { id ->
                        discrepancyRepository.confirmDiscrepancy(id, ConfirmationStatus.CONFIRMED)
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = AgentUiState.Error("Could not record the decision. Reload and retry.")
                return@launch
            } finally {
                recording = false
            }
            if (outcome == "RESCANNED" && onNavigateToCamera != null) {
                onNavigateToCamera()
            } else {
                refreshDecision("Recorded '$outcome' for ${active.action.targetSku ?: "session"}")
            }
        }
    }

    fun cancelInference() {
        aiEngineRepository.cancelInference()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentScreen(
    inspectionId: String,
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: AgentViewModel = viewModel(
        key = inspectionId,
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return AgentViewModel(
                    inspectionId,
                    container.aiEngineRepository,
                    container.inspectionRepository,
                    container.inventoryRepository,
                    container.scanRepository,
                    container.discrepancyRepository
                ) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Inspection Agent", color = OnBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) }
                },
                actions = {
                    IconButton(onClick = { vm.refreshDecision() }) {
                        Icon(Icons.Outlined.Refresh, "Re-evaluate", tint = Accent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (state) {
                AgentUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LoadingOverlay("Evaluating evidence & SOP rules…")
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = vm::cancelInference) {
                                Text("Cancel LLM", color = Warning)
                            }
                        }
                    }
                }
                is AgentUiState.Active -> {
                    val active = state as AgentUiState.Active
                    AgentActiveContent(
                        state = active,
                        onSkip = { vm.recordOutcome("SKIPPED") },
                        onRescan = { vm.recordOutcome("RESCANNED", onNavigateToCamera = onBack) },
                        onConfirm = { vm.recordOutcome("CONFIRMED") }
                    )
                }
                is AgentUiState.Error -> {
                    ErrorState(
                        message = (state as AgentUiState.Error).message,
                        onRetry = { vm.refreshDecision() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentActiveContent(
    state: AgentUiState.Active,
    onSkip: () -> Unit,
    onRescan: () -> Unit,
    onConfirm: () -> Unit
) {
    val action = state.action
    Column(Modifier.fillMaxSize()) {
        if (state.engineStatus != EngineStatus.Ready) {
            Surface(color = Warning.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, null, tint = Warning, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Rules-Only Mode (Offline deterministic + SOP RAG). Connect LiteRT-LM in Dev Lab for neural reasoning.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Warning
                    )
                }
            }
        }

        if (state.notice != null) {
            Surface(color = Accent.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                Text(
                    state.notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = Accent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        Surface(color = SurfaceElevated, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(
                        label = action.executionMode.name,
                        isActive = action.executionMode == AiExecutionMode.LOCAL_LLM
                    )
                    StatusChip(
                        label = action.actionType.name.replace('_', ' '),
                        isActive = true
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(action.headline, style = MaterialTheme.typography.titleLarge, color = OnBackground)
                action.targetSku?.let {
                    Spacer(Modifier.height(4.dp))
                    Text("Target SKU: $it", style = MaterialTheme.typography.labelSmall, color = Accent)
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(action.explanation, style = MaterialTheme.typography.bodyLarge, color = OnBackground)

            if (action.sopReference != null) {
                Spacer(Modifier.height(16.dp))
                SopReferenceCard(action.sopReference)
            }

            if (action.evidenceRequirements.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Evidence & Confirmation Needed", style = MaterialTheme.typography.labelSmall, color = Warning)
                Spacer(Modifier.height(8.dp))
                action.evidenceRequirements.forEach { req ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Warning, null, tint = Warning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(req, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
                    }
                }
            }

            if (action.evidenceIds.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Linked Evidence: ${action.evidenceIds.joinToString(", ") { it.substringAfterLast('/') }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "Decision mode: ${action.executionMode.name}",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface
            )

            if (state.actionLogs.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("Audit Trail (${state.actionLogs.size})", style = MaterialTheme.typography.labelSmall, color = Accent)
                Spacer(Modifier.height(8.dp))
                state.actionLogs.take(6).forEach { log ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceElevated,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                "[${log.executionMode.name}] ${log.actionType.name}${log.humanOutcome?.let { " · $it" }.orEmpty()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Accent
                            )
                            Text(log.summary, style = MaterialTheme.typography.bodySmall, color = OnSurface, maxLines = 2)
                        }
                    }
                }
            }
        }

        Surface(color = Surface) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = OnSurface)
                ) { Text("Skip") }
                OutlinedButton(
                    onClick = onRescan,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = OnSurface)
                ) { Text("Rescan") }
                FieldProofActionButton("Confirm", onClick = onConfirm, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SopReferenceCard(ref: SopReference) {
    Surface(shape = RoundedCornerShape(12.dp), color = SurfaceElevated) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MenuBook, null, tint = Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("SOP Citation", style = MaterialTheme.typography.labelSmall, color = Accent)
            }
            Spacer(Modifier.height(8.dp))
            Text(ref.documentTitle, style = MaterialTheme.typography.labelSmall, color = OnSurface)
            Text(ref.sectionTitle, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
            Spacer(Modifier.height(4.dp))
            Text(ref.snippet, style = MaterialTheme.typography.bodyMedium, color = OnSurface, maxLines = 4)
        }
    }
}
