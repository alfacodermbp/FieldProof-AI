package com.fieldproof.ai.ui.screens.discrepancy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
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

sealed class DiscrepancyFilter { object All : DiscrepancyFilter(); object Critical : DiscrepancyFilter(); object Warning : DiscrepancyFilter(); object Info : DiscrepancyFilter() }

data class DiscrepancyUiState(
    val discrepancies: List<Discrepancy> = emptyList(),
    val filter: DiscrepancyFilter = DiscrepancyFilter.All,
    val isLoading: Boolean = true
)

class DiscrepancyViewModel(
    inspectionId: String,
    private val repo: DiscrepancyRepository
) : ViewModel() {
    private val _filter = MutableStateFlow<DiscrepancyFilter>(DiscrepancyFilter.All)
    val uiState: StateFlow<DiscrepancyUiState> = combine(
        repo.getDiscrepancies(inspectionId), _filter
    ) { all, f ->
        val filtered = when (f) {
            DiscrepancyFilter.All -> all
            DiscrepancyFilter.Critical -> all.filter { it.severity == DiscrepancySeverity.CRITICAL }
            DiscrepancyFilter.Warning -> all.filter { it.severity == DiscrepancySeverity.WARNING }
            DiscrepancyFilter.Info -> all.filter { it.severity == DiscrepancySeverity.INFO }
        }
        DiscrepancyUiState(filtered, f, false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DiscrepancyUiState())

    fun setFilter(f: DiscrepancyFilter) { _filter.value = f }

    fun confirm(id: String) {
        viewModelScope.launch {
            repo.confirmDiscrepancy(id, ConfirmationStatus.CONFIRMED)
        }
    }

    fun dismiss(id: String) {
        viewModelScope.launch {
            repo.confirmDiscrepancy(id, ConfirmationStatus.DISMISSED)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscrepancyScreen(
    inspectionId: String,
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: DiscrepancyViewModel = viewModel(
        key = inspectionId,
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return DiscrepancyViewModel(inspectionId, container.discrepancyRepository) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Discrepancies", color = OnBackground) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    DiscrepancyFilter.All to "All",
                    DiscrepancyFilter.Critical to "Critical",
                    DiscrepancyFilter.Warning to "Warning",
                    DiscrepancyFilter.Info to "Info"
                ).forEach { (f, label) ->
                    FilterChip(
                        selected = state.filter == f,
                        onClick = { vm.setFilter(f) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = OnAccent
                        )
                    )
                }
            }

            if (state.discrepancies.isEmpty()) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.CheckCircle, null, Modifier.size(40.dp)) },
                    headline = "No discrepancies",
                    subtext = "All scanned items match the manifest.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.discrepancies, key = { it.id }) { d ->
                        DiscrepancyCard(
                            d = d,
                            onConfirm = { vm.confirm(d.id) },
                            onDismiss = { vm.dismiss(d.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscrepancyCard(
    d: Discrepancy,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val typeIcon = when (d.type) {
        DiscrepancyType.MISSING -> Icons.Outlined.RemoveCircleOutline
        DiscrepancyType.UNEXPECTED -> Icons.Outlined.AddCircleOutline
        DiscrepancyType.QUANTITY_MISMATCH -> Icons.Outlined.SwapVert
        DiscrepancyType.UNREADABLE_LABEL -> Icons.Outlined.VisibilityOff
        DiscrepancyType.DUPLICATE_SCAN -> Icons.Outlined.ContentCopy
        DiscrepancyType.SUSPECTED_DAMAGE -> Icons.Outlined.BrokenImage
        DiscrepancyType.BATCH_MISMATCH -> Icons.Outlined.QrCode2
        DiscrepancyType.EXPIRY_ISSUE -> Icons.Outlined.EventBusy
        DiscrepancyType.INCOMPLETE_INSPECTION -> Icons.Outlined.PendingActions
        DiscrepancyType.INSUFFICIENT_EVIDENCE -> Icons.Outlined.CameraEnhance
    }
    val severityColor = when (d.severity) {
        DiscrepancySeverity.CRITICAL -> Critical
        DiscrepancySeverity.WARNING -> Warning
        DiscrepancySeverity.INFO -> DiscrepancyInfo
    }
    Surface(shape = RoundedCornerShape(12.dp), color = Surface) {
        Column(Modifier.padding(16.dp)) {
            HorizontalDivider(thickness = 2.dp, color = severityColor)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(typeIcon, null, tint = severityColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(d.type.name.replace('_', ' '), style = MaterialTheme.typography.titleMedium, color = OnBackground, modifier = Modifier.weight(1f))
                SeverityBadge(d.severity)
            }
            Spacer(Modifier.height(8.dp))
            d.itemSku?.let { Text("SKU: $it", style = MaterialTheme.typography.labelSmall, color = Accent) }
            if (!d.expectedValue.isNullOrBlank() || !d.observedValue.isNullOrBlank()) {
                Text(
                    "Expected: ${d.expectedValue ?: "—"} · Observed: ${d.observedValue ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(d.details, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
            if (d.evidenceUris.isNotEmpty()) {
                var showEvidence by remember(d.id) { mutableStateOf(false) }
                TextButton(onClick = { showEvidence = !showEvidence }) {
                    Text(if (showEvidence) "Hide evidence" else "View evidence (${d.evidenceUris.size})", color = Accent)
                }
                if (showEvidence) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(d.evidenceUris.size) { index ->
                            EvidenceThumbnail(d.evidenceUris[index], index)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Evidence refs (${d.evidenceUris.size}): ${d.evidenceUris.joinToString(", ") { it.substringAfterLast('/') }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface
                )
            }
            if (d.recommendedAction != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lightbulb, null, tint = Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(d.recommendedAction, style = MaterialTheme.typography.bodyMedium, color = OnSurface)
                }
            }
            if (d.requiresHumanConfirmation) {
                Spacer(Modifier.height(10.dp))
                if (d.confirmationStatus != ConfirmationStatus.PENDING) {
                    StatusChip(
                        label = "Human Review: ${d.confirmationStatus.name}",
                        isActive = d.confirmationStatus == ConfirmationStatus.CONFIRMED
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Dismiss", color = OnSurface)
                        }
                        FieldProofActionButton(
                            text = "Confirm",
                            onClick = onConfirm,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
