package com.fieldproof.ai.ui.screens.history

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class HistoryUiState(
    val inspections: List<Inspection> = emptyList(),
    val query: String = "",
    val deleteTarget: Inspection? = null,
    val isLoading: Boolean = true
)

class HistoryViewModel(private val repo: InspectionRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    private val _deleteTarget = MutableStateFlow<Inspection?>(null)
    val uiState: StateFlow<HistoryUiState> = combine(
        repo.getAllInspections(), _query, _deleteTarget
    ) { all, q, del ->
        val filtered = if (q.isBlank()) all else all.filter { it.name.contains(q, true) }
        HistoryUiState(filtered.sortedByDescending { it.updatedAt }, q, del, false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    fun onQueryChanged(q: String) { _query.value = q }
    fun promptDelete(i: Inspection) { _deleteTarget.value = i }
    fun dismissDelete() { _deleteTarget.value = null }
    fun confirmDelete() {
        viewModelScope.launch {
            _deleteTarget.value?.let { repo.deleteInspection(it.id) }
            _deleteTarget.value = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    container: AppContainer,
    onOpenInspection: (String) -> Unit,
    onResumeInspection: (String) -> Unit,
    onOpenManifest: (String) -> Unit,
    onBack: () -> Unit
) {
    val vm: HistoryViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(c: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return HistoryViewModel(container.inspectionRepository) as T
        }
    })
    val state by vm.uiState.collectAsStateWithLifecycle()

    if (state.deleteTarget != null) {
        ConfirmDeleteDialog(
            title = "Delete inspection",
            body = "\"${state.deleteTarget!!.name}\" will be permanently deleted.",
            onConfirm = vm::confirmDelete,
            onDismiss = vm::dismissDelete
        )
    }

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("History", color = OnBackground) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChanged,
                placeholder = { Text("Search inspections…", color = OnSurface) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = OnSurface) },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = BorderSubtle, focusedTextColor = OnBackground, unfocusedTextColor = OnBackground, cursorColor = Accent),
                singleLine = true
            )
            if (state.inspections.isEmpty()) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.History, null, Modifier.size(40.dp)) },
                    headline = "No inspections yet",
                    subtext = "Completed inspections appear here.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn {
                    items(state.inspections, key = { it.id }) { inspection ->
                        HistoryRow(
                            inspection = inspection,
                            onOpen = {
                                when {
                                    inspection.status != InspectionStatus.IN_PROGRESS -> onOpenInspection(inspection.id)
                                    inspection.manifestId == null -> onOpenManifest(inspection.id)
                                    else -> onResumeInspection(inspection.id)
                                }
                            },
                            onDelete = { vm.promptDelete(inspection) }
                        )
                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(inspection: Inspection, onOpen: () -> Unit, onDelete: () -> Unit) {
    val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy  HH:mm").withZone(ZoneId.systemDefault())
    val statusColor = when (inspection.status) {
        InspectionStatus.IN_PROGRESS -> Warning
        InspectionStatus.COMPLETE    -> Accent
        InspectionStatus.FLAGGED     -> Critical
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier.weight(1f).clickable(onClick = onOpen)
                .drawBehind {
                    val x = 6.dp.toPx()
                    drawLine(BorderSubtle, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    drawCircle(statusColor, 4.dp.toPx(), Offset(x, 14.dp.toPx()))
                }.padding(start = 24.dp)
        ) {
            Text(fmt.format(inspection.updatedAt), style = MaterialTheme.typography.labelSmall, color = OnSurface)
            Text(inspection.name, style = MaterialTheme.typography.titleMedium, color = OnBackground)
            Text(inspection.status.name.replace('_', ' '), style = MaterialTheme.typography.labelSmall, color = statusColor)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.DeleteOutline, "Delete", tint = OnSurface, modifier = Modifier.size(20.dp))
        }
    }
}
