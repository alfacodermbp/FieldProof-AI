package com.fieldproof.ai.ui.screens.sop

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SopUiState(
    val documents: List<SopDocument> = emptyList(),
    val query: String = "",
    val results: List<SopSection> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isLoading: Boolean = true
)

class SopViewModel(private val repo: SopRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    private val _results = MutableStateFlow<List<SopSection>>(emptyList())
    private val _error = MutableStateFlow<String?>(null)
    private val _status = MutableStateFlow<String?>(null)
    private var searchJob: Job? = null

    val uiState: StateFlow<SopUiState> = combine(
        repo.getAllDocuments(),
        _query,
        _results,
        _error,
        _status
    ) { docs, q, res, err, status ->
        SopUiState(docs, q, res, err, status, false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SopUiState())

    fun onQueryChanged(q: String) {
        _query.value = q
        searchJob?.cancel()
        if (q.trim().length >= 2) {
            searchJob = viewModelScope.launch {
                _results.value = repo.search(q)
            }
        } else {
            _results.value = emptyList()
        }
    }

    fun importUri(uri: Uri) {
        viewModelScope.launch {
            _error.value = null
            _status.value = null
            repo.importDocument(uri).fold(
                onSuccess = { doc ->
                    _status.value = "Imported '${doc.title}' v${doc.version} (${doc.sections.size} sections)"
                },
                onFailure = { err ->
                    _error.value = err.message ?: "Failed to import SOP document."
                }
            )
        }
    }

    fun loadSampleSop() {
        viewModelScope.launch {
            _error.value = null
            runCatching { repo.loadSampleSop() }.fold(
                onSuccess = { doc ->
                    _status.value = "Loaded synthetic sample SOP '${doc.title}' (${doc.sections.size} sections)"
                },
                onFailure = { err ->
                    _error.value = err.message ?: "Failed to load sample SOP."
                }
            )
        }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch {
            repo.deleteDocument(id)
            if (_query.value.trim().length >= 2) {
                _results.value = repo.search(_query.value)
            }
        }
    }

    fun clearBanner() {
        _error.value = null
        _status.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SopLibraryScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: SopViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(c: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return SopViewModel(container.sopRepository) as T
        }
    })
    val state by vm.uiState.collectAsStateWithLifecycle()
    var docToDelete by remember { mutableStateOf<SopDocument?>(null) }

    val sopPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importUri(uri)
    }

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("SOP Library", color = OnBackground) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
                actions = {
                    IconButton(
                        onClick = { sopPicker.launch(arrayOf("text/plain", "text/markdown", "application/pdf", "text/*")) }
                    ) {
                        Icon(Icons.Outlined.UploadFile, "Import SOP", tint = Accent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.errorMessage != null) {
                Surface(color = Critical.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.errorMessage!!, style = MaterialTheme.typography.bodySmall, color = Critical, modifier = Modifier.weight(1f))
                        IconButton(onClick = vm::clearBanner) {
                            Icon(Icons.Outlined.Close, "Dismiss", tint = Critical, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            } else if (state.statusMessage != null) {
                Surface(color = Accent.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                    Text(state.statusMessage!!, style = MaterialTheme.typography.labelSmall, color = Accent, modifier = Modifier.padding(12.dp))
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryButton(
                    text = "Import TXT / MD / PDF",
                    onClick = { sopPicker.launch(arrayOf("text/plain", "text/markdown", "application/pdf", "text/*")) },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "Load Demo SOP",
                    onClick = vm::loadSampleSop,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChanged,
                placeholder = { Text("Search SOP procedures offline (FTS4)…", color = OnSurface) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = OnSurface) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = BorderSubtle,
                    focusedTextColor = OnBackground,
                    unfocusedTextColor = OnBackground,
                    cursorColor = Accent
                ),
                singleLine = true
            )

            if (state.query.trim().length >= 2) {
                if (state.results.isEmpty()) {
                    EmptyState(
                        icon = { Icon(Icons.Outlined.SearchOff, null, Modifier.size(40.dp)) },
                        headline = "No matching SOP passages",
                        subtext = "Try different procedure keywords or import additional SOP manuals.",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("FTS4 Matches (${state.results.size})", style = MaterialTheme.typography.labelSmall, color = Accent, modifier = Modifier.padding(horizontal = 16.dp))
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.results) { section ->
                            SopSectionCard(section)
                        }
                    }
                }
            } else if (state.documents.isEmpty()) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.UploadFile, null, Modifier.size(40.dp)) },
                    headline = "No documents imported",
                    subtext = "Import TXT, Markdown, or text-based PDF SOP manuals for offline citation lookup.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("Documents (${state.documents.size})", style = MaterialTheme.typography.labelSmall, color = OnSurface, modifier = Modifier.padding(horizontal = 16.dp))
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.documents, key = { it.id }) { doc ->
                        DocumentRow(doc = doc, onDelete = { docToDelete = doc })
                    }
                }
            }
        }
    }

    if (docToDelete != null) {
        AlertDialog(
            onDismissRequest = { docToDelete = null },
            containerColor = SurfaceElevated,
            title = { Text("Delete SOP Document?", color = OnBackground) },
            text = { Text("Remove '${docToDelete!!.title}' and its indexed chunks from offline storage?", color = OnSurface) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteDocument(docToDelete!!.id)
                    docToDelete = null
                }) { Text("Delete", color = Critical) }
            },
            dismissButton = {
                TextButton(onClick = { docToDelete = null }) { Text("Cancel", color = OnSurface) }
            }
        )
    }
}

@Composable
private fun DocumentRow(doc: SopDocument, onDelete: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = Surface) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Description, null, tint = Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
                Text("${doc.sections.size} sections · v${doc.version} · ${doc.sourceType}", style = MaterialTheme.typography.labelSmall, color = OnSurface)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, "Delete SOP", tint = Critical)
            }
        }
    }
}

@Composable
private fun SopSectionCard(section: SopSection) {
    Surface(shape = RoundedCornerShape(12.dp), color = Surface) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bookmark, null, tint = Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(section.sectionTitle, style = MaterialTheme.typography.labelSmall, color = Accent)
            }
            Spacer(Modifier.height(6.dp))
            Text(section.body, style = MaterialTheme.typography.bodyMedium, color = OnBackground, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                "Source: ${section.documentId}${section.pageNumber?.let { " · p.$it" }.orEmpty()}",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface
            )
        }
    }
}
