package com.fieldproof.ai.ui.screens.inventory

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import com.fieldproof.ai.domain.verification.VerificationEngine
import com.fieldproof.ai.ui.components.*
import com.fieldproof.ai.ui.theme.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ─── ViewModel ────────────────────────────────────────────────────────────────

data class InventoryUiState(
    val manifest: Manifest? = null,
    val filteredItems: List<InventoryItem> = emptyList(),
    val query: String = "",
    val isSampleMode: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel(
    private val inspectionId: String,
    private val inventoryRepository: InventoryRepository,
    private val inspectionRepository: InspectionRepository,
    private val scanRepository: ScanRepository,
    private val discrepancyRepository: DiscrepancyRepository,
    private val verificationEngine: VerificationEngine = VerificationEngine()
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _manifestId = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _isLoading = MutableStateFlow(true)
    private val _state = MutableStateFlow(InventoryUiState())
    val uiState: StateFlow<InventoryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val inspection = inspectionRepository.getInspection(inspectionId)
            _manifestId.value = inspection?.manifestId
            _isLoading.value = false

            combine(
                _manifestId.flatMapLatest { id ->
                    if (id == null) flowOf(null) else inventoryRepository.getManifest(id)
                },
                _query,
                _errorMessage,
                _statusMessage,
                _isLoading
            ) { manifest, query, error, status, loading ->
                val items = manifest?.items ?: emptyList()
                val filtered = if (query.isBlank()) items
                else items.filter {
                    it.sku.contains(query, true) ||
                        it.name.contains(query, true) ||
                        it.barcode?.contains(query, true) == true ||
                        it.batchNumber?.contains(query, true) == true
                }
                InventoryUiState(
                    manifest = manifest,
                    filteredItems = filtered,
                    query = query,
                    isSampleMode = manifest?.source == ManifestSource.SAMPLE,
                    errorMessage = error,
                    statusMessage = status,
                    isLoading = loading
                )
            }.collect { _state.value = it }
        }
    }

    fun onQueryChanged(q: String) {
        _query.value = q
    }

    fun clearBanner() {
        _errorMessage.value = null
        _statusMessage.value = null
    }

    private fun saveChange(block: suspend () -> Unit) {
        if (_isLoading.value) return
        _isLoading.value = true
        _errorMessage.value = null
        _statusMessage.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _errorMessage.value = error.message ?: "Could not save inventory. Please retry."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun importCsvUri(uri: Uri) = saveChange {
        check(_manifestId.value == null) { "Start a new inspection to use another manifest." }
        val manifest = inventoryRepository.importCsv(uri).getOrThrow()
        attachManifestToInspection(manifest.id)
        _statusMessage.value = "Imported ${manifest.items.size} SKU(s) from ${manifest.name}"
    }

    fun loadSampleDemoManifest() = saveChange {
        check(_manifestId.value == null) { "Start a new inspection to load a fresh demo." }
        val sample = inventoryRepository.loadSampleManifest()
        attachManifestToInspection(sample.id)
        _statusMessage.value = "Loaded synthetic demo manifest (${sample.items.size} sample SKUs)."
    }

    fun confirmItemCount(sku: String, observedQty: Int, suspectedDamage: Boolean) = saveChange {
        val manifestId = checkNotNull(_manifestId.value) { "Load a manifest first." }
        require(observedQty in 0..999_999) { "Enter a count from 0 to 999999." }
        inventoryRepository.updateItemObservation(manifestId, sku, observedQty, null, suspectedDamage, true)
        val manifest = inventoryRepository.getManifest(manifestId).first()
        val observations = scanRepository.getObservations(inspectionId).first()
        val existing = discrepancyRepository.getDiscrepancies(inspectionId).first()
        val result = verificationEngine.verify(inspectionId, manifest, observations, existing)
        discrepancyRepository.replaceDiscrepancies(inspectionId, result.discrepancies)
        _statusMessage.value = "Confirmed $sku count = $observedQty${if (suspectedDamage) " (damage flagged)" else ""}"
    }

    private suspend fun attachManifestToInspection(manifestId: String) {
        val inspection = inspectionRepository.getInspection(inspectionId) ?: error("Inspection not found.")
        inspectionRepository.updateInspection(inspection.copy(manifestId = manifestId))
        _manifestId.value = manifestId
        val manifest = inventoryRepository.getManifest(manifestId).first()
        val observations = scanRepository.getObservations(inspectionId).first()
        val existingDiscs = discrepancyRepository.getDiscrepancies(inspectionId).first()
        val verification = verificationEngine.verify(inspectionId, manifest, observations, existingDiscs)
        discrepancyRepository.replaceDiscrepancies(inspectionId, verification.discrepancies)
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    inspectionId: String,
    container: AppContainer,
    onStartScan: () -> Unit,
    onBack: () -> Unit
) {
    val vm: InventoryViewModel = viewModel(
        key = inspectionId,
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return InventoryViewModel(
                    inspectionId,
                    container.inventoryRepository,
                    container.inspectionRepository,
                    container.scanRepository,
                    container.discrepancyRepository,
                    container.verificationEngine
                ) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    var itemToConfirm by remember { mutableStateOf<InventoryItem?>(null) }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCsvUri(uri)
    }

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Manifest", color = OnBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground)
                    }
                },
                actions = {
                    IconButton(onClick = { csvLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) }) {
                        Icon(Icons.Outlined.FileUpload, "Import CSV Manifest", tint = Accent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp)) {
                FieldProofActionButton(
                    text = "Start Scanning",
                    onClick = onStartScan,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.isSampleMode) {
                Surface(color = Warning.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, null, tint = Warning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Synthetic demo dataset (sample only — not commercial shipment data)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Warning
                        )
                    }
                }
            }

            if (state.errorMessage != null) {
                Surface(color = Critical.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, null, tint = Critical, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            state.errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Critical,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = vm::clearBanner) {
                            Icon(Icons.Outlined.Close, "Dismiss error", tint = Critical, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            } else if (state.statusMessage != null) {
                Surface(color = Accent.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.CheckCircleOutline, null, tint = Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            state.statusMessage!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = Accent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryButton(
                    text = "Import CSV",
                    onClick = { csvLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "Load Demo (Sample)",
                    onClick = vm::loadSampleDemoManifest,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChanged,
                placeholder = { Text("Search SKU, barcode, name, batch…", color = OnSurface) },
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

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            } else if (state.manifest == null || state.manifest!!.items.isEmpty()) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.FileUpload, null, Modifier.size(40.dp)) },
                    headline = "No manifest loaded",
                    subtext = "Import a CSV manifest (sku, product_name, barcode, expected_quantity, batch_number, expiry_date) or load the labelled sample demo.",
                    action = {
                        FieldProofActionButton(
                            text = "Choose CSV File",
                            onClick = { csvLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) }
                        )
                    },
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
                )
            } else if (state.filteredItems.isEmpty()) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.SearchOff, null, Modifier.size(40.dp)) },
                    headline = "No results",
                    subtext = "Try a different search term.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("SKU · Tap to count", style = MaterialTheme.typography.labelSmall, color = OnSurface)
                    Text("Expected / Observed", style = MaterialTheme.typography.labelSmall, color = OnSurface)
                }
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                LazyColumn {
                    items(state.filteredItems, key = { it.sku }) { item ->
                        InventoryItemRow(item = item, onClick = { itemToConfirm = item })
                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    if (itemToConfirm != null) {
        ManualCountConfirmDialog(
            item = itemToConfirm!!,
            onDismiss = { itemToConfirm = null },
            onConfirm = { qty, damaged ->
                vm.confirmItemCount(itemToConfirm!!.sku, qty, damaged)
                itemToConfirm = null
            }
        )
    }
}

@Composable
private fun InventoryItemRow(item: InventoryItem, onClick: () -> Unit) {
    val observed = item.observedQty
    val match = observed != null && observed == item.expectedQty && !item.suspectedDamage
    val mismatch = observed != null && (observed != item.expectedQty || item.suspectedDamage)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Column {
                Text(item.sku, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = OnSurface)
                if (item.humanConfirmed) {
                    Text("CONFIRMED", style = MaterialTheme.typography.labelSmall, color = Accent)
                }
                if (item.suspectedDamage) {
                    Text("DAMAGED", style = MaterialTheme.typography.labelSmall, color = Critical)
                }
            }
            Text(item.name, style = MaterialTheme.typography.bodyMedium, color = OnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!item.batchNumber.isNullOrBlank() || !item.expiryDate.isNullOrBlank()) {
                Text(
                    listOfNotNull(
                        item.batchNumber?.let { "Batch: $it" },
                        item.expiryDate?.let { "Exp: $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
            Text("Exp ${item.expectedQty}", style = MaterialTheme.typography.bodyMedium, color = OnSurface)
            Text(
                observed?.let { "Obs $it" } ?: "—",
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    match -> Accent
                    mismatch -> if (item.suspectedDamage) Critical else Warning
                    else -> OnSurface
                }
            )
        }
    }
}

@Composable
private fun ManualCountConfirmDialog(
    item: InventoryItem,
    onDismiss: () -> Unit,
    onConfirm: (Int, Boolean) -> Unit
) {
    var qtyText by remember(item) { mutableStateOf((item.observedQty ?: item.expectedQty).toString()) }
    var damaged by remember(item) { mutableStateOf(item.suspectedDamage) }
    val parsed = qtyText.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        titleContentColor = OnBackground,
        textContentColor = OnSurface,
        title = { Text("Confirm Physical Count · ${item.sku}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${item.name} (Expected: ${item.expectedQty})")
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { input -> if (input.length <= 6 && input.all(Char::isDigit)) qtyText = input },
                    label = { Text("Observed physical quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = OnBackground,
                        unfocusedTextColor = OnBackground
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { damaged = !damaged }
                ) {
                    Checkbox(
                        checked = damaged,
                        onCheckedChange = { damaged = it },
                        colors = CheckboxDefaults.colors(checkedColor = Critical)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Suspected packaging / item damage", color = OnBackground)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (parsed != null) onConfirm(parsed, damaged) },
                enabled = parsed != null
            ) {
                Text("Confirm", color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = OnSurface)
            }
        }
    )
}
