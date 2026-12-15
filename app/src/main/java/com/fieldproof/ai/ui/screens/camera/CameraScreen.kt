package com.fieldproof.ai.ui.screens.camera

import android.Manifest as AndroidManifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fieldproof.ai.data.camera.CameraSessionManager
import com.fieldproof.ai.data.perf.PerformanceMonitor
import com.fieldproof.ai.data.vision.IdentifierExtractor
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import com.fieldproof.ai.domain.verification.VerificationEngine
import com.fieldproof.ai.domain.verification.VerificationOptions
import com.fieldproof.ai.ui.components.*
import com.fieldproof.ai.ui.theme.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import java.time.Instant

// ─── ViewModel ────────────────────────────────────────────────────────────────

sealed class CameraUiState {
    object PermissionRequired : CameraUiState()
    data class CameraError(val message: String) : CameraUiState()
    data class Active(
        val inspectionId: String,
        val engineStatus: EngineStatus,
        val currentManifest: Manifest?,
        val currentScanBanner: ScanObservation?,
        val verifiedCount: Int,
        val totalCount: Int,
        val flashEnabled: Boolean,
        val isCapturing: Boolean,
        val isFinalizing: Boolean,
        val manifestItems: List<InventoryItem>,
        val nextRecommendation: AgentAction?,
        val feedbackMessage: String?,
        val errorNotice: String?,
        val thermalPaused: Boolean
    ) : CameraUiState()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModel(
    private val inspectionId: String,
    private val scanRepository: ScanRepository,
    private val aiEngineRepository: AiEngineRepository,
    private val inspectionRepository: InspectionRepository,
    private val inventoryRepository: InventoryRepository,
    private val discrepancyRepository: DiscrepancyRepository,
    private val performanceMonitor: PerformanceMonitor? = null,
    private val verificationEngine: VerificationEngine = VerificationEngine()
) : ViewModel() {

    private val _flashEnabled = MutableStateFlow(false)
    private val _isCapturing = MutableStateFlow(false)
    private val _isFinalizing = MutableStateFlow(false)
    private val _cameraError = MutableStateFlow<String?>(null)
    private val _currentScanBanner = MutableStateFlow<ScanObservation?>(null)
    private val _feedbackMessage = MutableStateFlow<String?>(null)
    private val _errorNotice = MutableStateFlow<String?>(null)
    private val _nextRecommendation = MutableStateFlow<AgentAction?>(null)
    private val _pendingConfirmationObs = MutableStateFlow<ScanObservation?>(null)
    val pendingConfirmationObs: StateFlow<ScanObservation?> = _pendingConfirmationObs.asStateFlow()

    private val _isLiveAnalyzing = MutableStateFlow(false)

    @Volatile
    private var suppressedBarcodeUntil: Pair<String, Long>? = null

    private val inspectionFlow: Flow<Inspection?> =
        inspectionRepository.getAllInspections().map { list -> list.firstOrNull { it.id == inspectionId } }

    private val manifestFlow: Flow<Manifest?> = inspectionFlow.flatMapLatest { insp ->
        val id = insp?.manifestId
        if (id.isNullOrBlank()) flowOf(null) else inventoryRepository.getManifest(id)
    }

    private data class CoreCameraBundle(
        val engine: EngineStatus,
        val manifest: Manifest?,
        val savedObservations: List<ScanObservation>,
        val scanBanner: ScanObservation?,
        val recommendation: AgentAction?
    )

    private val coreFlow = combine(
        aiEngineRepository.engineStatus,
        manifestFlow,
        scanRepository.getObservations(inspectionId),
        _currentScanBanner,
        _nextRecommendation
    ) { engine, manifest, savedObs, scanBanner, recommendation ->
        CoreCameraBundle(engine, manifest, savedObs, scanBanner, recommendation)
    }

    private data class UiFlags(
        val flash: Boolean,
        val capturing: Boolean,
        val finalizing: Boolean,
        val feedback: String?,
        val errorNotice: String?
    )

    private val flagsFlow = combine(
        _flashEnabled,
        _isCapturing,
        _isFinalizing,
        _feedbackMessage,
        _errorNotice
    ) { flash, capturing, finalizing, feedback, errNotice ->
        UiFlags(flash, capturing, finalizing, feedback, errNotice)
    }

    val uiState: StateFlow<CameraUiState> = combine(
        coreFlow,
        flagsFlow,
        _cameraError
    ) { core, flags, fatalCameraErr ->
        val items = core.manifest?.items.orEmpty()
        val verifiedCount = items.count { item ->
            item.humanConfirmed || item.observedQty != null
        }

        if (fatalCameraErr != null) {
            CameraUiState.CameraError(fatalCameraErr)
        } else {
            CameraUiState.Active(
                inspectionId = inspectionId,
                engineStatus = core.engine,
                currentManifest = core.manifest,
                currentScanBanner = core.scanBanner,
                verifiedCount = verifiedCount,
                totalCount = items.size,
                flashEnabled = flags.flash,
                isCapturing = flags.capturing,
                isFinalizing = flags.finalizing,
                manifestItems = items,
                nextRecommendation = core.recommendation,
                feedbackMessage = flags.feedback,
                errorNotice = flags.errorNotice,
                thermalPaused = performanceMonitor?.shouldThrottleHeavyAi() == true
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CameraUiState.Active(
            inspectionId = inspectionId,
            engineStatus = EngineStatus.Unavailable,
            currentManifest = null,
            currentScanBanner = null,
            verifiedCount = 0,
            totalCount = 0,
            flashEnabled = false,
            isCapturing = false,
            isFinalizing = false,
            manifestItems = emptyList(),
            nextRecommendation = null,
            feedbackMessage = null,
            errorNotice = null,
            thermalPaused = false
        )
    )

    fun setFlashEnabled(enabled: Boolean) {
        _flashEnabled.value = enabled
    }

    fun onCameraError(message: String) {
        _cameraError.value = message
    }

    fun clearCameraError() {
        _cameraError.value = null
    }

    fun dismissFeedback() {
        _feedbackMessage.value = null
        _errorNotice.value = null
    }

    private var attaching = false
    private var saving = false
    private var lastSavedId: String? = null
    private var recommendationJob: kotlinx.coroutines.Job? = null

    fun attachSampleManifest() {
        if (attaching || saving || _isFinalizing.value) return
        attaching = true
        viewModelScope.launch {
            runCatching {
                val insp = inspectionRepository.getInspection(inspectionId)
                    ?: error("Active inspection not found.")
                check(insp.manifestId == null) { "A manifest is already attached." }
                val sample = inventoryRepository.loadSampleManifest()
                inspectionRepository.updateInspection(insp.copy(manifestId = sample.id))
                val observations = scanRepository.getObservations(inspectionId).first()
                runVerificationAndPersist(sample, observations)
                refreshRecommendationAsync(sample, observations)
                _feedbackMessage.value = "Loaded synthetic demo manifest (${sample.items.size} sample SKUs)."
                _errorNotice.value = null
            }.onFailure { err ->
                _errorNotice.value = err.message ?: "Failed to attach demo manifest."
            }
            attaching = false
        }
    }

    fun analyzePreviewFrame(bitmap: android.graphics.Bitmap) {
        if (_pendingConfirmationObs.value != null || _isLiveAnalyzing.value || _isCapturing.value) {
            bitmap.recycle()
            return
        }
        _isLiveAnalyzing.value = true
        viewModelScope.launch {
            try {
                val manifest = manifestFlow.first()
                // Live preview runs barcode-only (`saveEvidence = false`) to avoid OCR noise & thermal spikes
                val obs = scanRepository.processFrameForInspection(
                    inspectionId = inspectionId,
                    bitmap = bitmap,
                    manifest = manifest,
                    saveEvidence = false
                )
                val bc = obs.barcode?.trim()
                if (!bc.isNullOrBlank() && !_isCapturing.value && _pendingConfirmationObs.value == null) {
                    val suppressed = suppressedBarcodeUntil
                    val now = System.currentTimeMillis()
                    if (suppressed != null && now < suppressed.second && IdentifierExtractor.barcodesMatch(suppressed.first, bc)) {
                        return@launch
                    }
                    suppressedBarcodeUntil = null
                    _currentScanBanner.value = obs
                    _errorNotice.value = null
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _errorNotice.value = "Preview analysis unavailable. Try capturing a still."
            } finally {
                bitmap.recycle()
                _isLiveAnalyzing.value = false
            }
        }
    }

    fun captureAndVerifyStill(sessionManager: CameraSessionManager) {
        if (saving || attaching || _isFinalizing.value || _isCapturing.value || _pendingConfirmationObs.value != null) return
        viewModelScope.launch {
            _isCapturing.value = true
            _errorNotice.value = null
            try {
                val bitmap = sessionManager.captureStillBitmap()
                try {
                    val manifest = manifestFlow.first()
                    val obs = scanRepository.processFrameForInspection(
                        inspectionId = inspectionId,
                        bitmap = bitmap,
                        manifest = manifest,
                        saveEvidence = true
                    )
                    _currentScanBanner.value = obs
                    val savedObs = scanRepository.getObservations(inspectionId).first()
                    runVerificationAndPersist(manifest, savedObs)

                    val hasIdentifier = !obs.barcode.isNullOrBlank() || !obs.confirmedSku.isNullOrBlank() || !obs.ocrText.isNullOrBlank()
                    val readableEnough = obs.qualityIssues.none {
                        it == EvidenceQualityIssue.BLURRY_CAPTURE || it == EvidenceQualityIssue.LOW_LIGHT
                    }
                    if (hasIdentifier && readableEnough) {
                        _pendingConfirmationObs.value = obs
                    } else if (!hasIdentifier) {
                        _errorNotice.value = "No barcode or label ID detected inside brackets. Hold steady or tap Confirm Manually."
                    } else {
                        _errorNotice.value = "Captured frame was ${obs.qualityIssues.joinToString { it.name.lowercase().replace('_', ' ') }}. Tap Rescan or Confirm Count."
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (e: Exception) {
                _errorNotice.value = e.message ?: "Failed to capture evidence frame."
            } finally {
                _isCapturing.value = false
            }
        }
    }

    fun openConfirmationForCurrent() {
        val current = _currentScanBanner.value
            ?: (uiState.value as? CameraUiState.Active)?.let { active ->
                val defaultItem = active.manifestItems.firstOrNull { !it.humanConfirmed } ?: active.manifestItems.firstOrNull()
                ScanObservation(
                    id = "obs-manual-${java.util.UUID.randomUUID().toString().take(8)}",
                    inspectionId = inspectionId,
                    barcode = defaultItem?.barcode,
                    ocrText = null,
                    imageUri = null,
                    confirmedSku = defaultItem?.sku,
                    confirmedQty = null,
                    timestamp = Instant.now(),
                    requiresManualConfirmation = true
                )
            } ?: return
        _pendingConfirmationObs.value = current
    }

    fun resetForNextScan() {
        if (saving) return
        _pendingConfirmationObs.value = null
        _currentScanBanner.value = null
        _errorNotice.value = null
        suppressedBarcodeUntil = null
        _feedbackMessage.value = "Cleared previous scan. Ready for next label."
    }

    fun confirmCapturedUnitCount(
        observation: ScanObservation,
        selectedSku: String?,
        isUnexpectedItem: Boolean,
        observedQty: Int,
        suspectedDamage: Boolean
    ) {
        if (saving || attaching || _isFinalizing.value || observation.id == lastSavedId) return
        saving = true
        viewModelScope.launch {
            _errorNotice.value = null
            runCatching {
                require(observedQty in 0..999_999 && observation.inspectionId == inspectionId) { "Invalid count or inspection." }
                val manifest = manifestFlow.first()
                val effectiveSku = when {
                    !isUnexpectedItem && !selectedSku.isNullOrBlank() -> selectedSku.trim().uppercase()
                    !observation.barcode.isNullOrBlank() -> "UNEXPECTED-${observation.barcode.trim()}"
                    else -> "UNEXPECTED-${observation.id.takeLast(6).uppercase()}"
                }

                val updatedObs = observation.copy(
                    confirmedSku = effectiveSku,
                    confirmedQty = observedQty,
                    requiresManualConfirmation = false,
                    suspectedDamage = suspectedDamage
                )
                val matchedManifestItem = manifest?.items?.firstOrNull {
                    !isUnexpectedItem && it.sku.equals(effectiveSku, ignoreCase = true)
                }
                check(isUnexpectedItem || matchedManifestItem != null) { "Select a manifest SKU or Unexpected Item." }
                val refreshedManifest = manifest?.copy(items = manifest.items.map { item ->
                    if (item != matchedManifestItem) item else item.copy(
                        observedQty = observedQty, imageUri = observation.imageUri ?: item.imageUri,
                        suspectedDamage = suspectedDamage, humanConfirmed = true
                    )
                })
                val refreshedObs = listOf(updatedObs) + scanRepository.getObservations(inspectionId)
                    .first().filterNot { it.id == observation.id }
                val existing = discrepancyRepository.getDiscrepancies(inspectionId).first()
                val result = verificationEngine.verify(inspectionId, refreshedManifest, refreshedObs, existing)
                inspectionRepository.commitChanges {
                    scanRepository.saveObservation(updatedObs)
                    if (manifest != null && matchedManifestItem != null) {
                        inventoryRepository.updateItemObservation(
                            manifest.id, matchedManifestItem.sku, observedQty, observation.imageUri, suspectedDamage, true
                        )
                    }
                    discrepancyRepository.replaceDiscrepancies(inspectionId, result.discrepancies)
                }

                lastSavedId = observation.id
                observation.barcode?.let { suppressedBarcodeUntil = it to (System.currentTimeMillis() + 4_000L) }
                _pendingConfirmationObs.value = null
                _currentScanBanner.value = null
                val verifiedNow = refreshedManifest?.items?.count { it.humanConfirmed || it.observedQty != null } ?: 0
                val totalNow = refreshedManifest?.items?.size ?: 0
                _feedbackMessage.value = if (isUnexpectedItem || matchedManifestItem == null) {
                    "Logged unexpected item $effectiveSku (qty $observedQty). Scanning next item…"
                } else {
                    "Saved ${matchedManifestItem.sku} (qty $observedQty · $verifiedNow/$totalNow counted). Scanning next…"
                }

                // Event-driven lightweight recommendation (skipped automatically under severe thermal load)
                refreshRecommendationAsync(refreshedManifest, refreshedObs)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _errorNotice.value = err.message ?: "Failed to save inspection confirmation."
            }
            saving = false
        }
    }

    fun finalizeInspectionAndNavigate(onReadyForReport: () -> Unit) {
        if (saving || attaching || _isCapturing.value || _pendingConfirmationObs.value != null || _isFinalizing.value) return
        _isFinalizing.value = true
        viewModelScope.launch {
            _errorNotice.value = null
            runCatching {
                val inspection = inspectionRepository.getInspection(inspectionId)
                    ?: error("Inspection session '$inspectionId' could not be loaded.")
                val manifest = inspection.manifestId?.let { inventoryRepository.getManifest(it).first() }
                val observations = scanRepository.getObservations(inspectionId).first()
                val existingDiscs = discrepancyRepository.getDiscrepancies(inspectionId).first()

                val finalVerification = verificationEngine.verify(
                    inspectionId = inspectionId,
                    manifest = manifest,
                    observations = observations,
                    existingDiscrepancies = existingDiscs,
                    options = VerificationOptions(treatUnscannedAsMissing = true)
                )

                val hasBlockingIssues = manifest?.items.isNullOrEmpty() || finalVerification.discrepancies.any {
                    it.severity == DiscrepancySeverity.CRITICAL || it.severity == DiscrepancySeverity.WARNING
                }
                val newStatus = if (hasBlockingIssues) InspectionStatus.FLAGGED else InspectionStatus.COMPLETE
                inspectionRepository.commitChanges {
                    discrepancyRepository.replaceDiscrepancies(inspectionId, finalVerification.discrepancies)
                    inspectionRepository.updateInspection(inspection.copy(status = newStatus, completedAt = Instant.now()))
                }
            }.onSuccess {
                _isFinalizing.value = false
                onReadyForReport()
            }.onFailure { err ->
                _isFinalizing.value = false
                _errorNotice.value = err.message ?: "Unable to finalize inspection."
            }
        }
    }

    private suspend fun runVerificationAndPersist(manifest: Manifest?, observations: List<ScanObservation>) {
        val existingDiscs = discrepancyRepository.getDiscrepancies(inspectionId).first()
        val result = verificationEngine.verify(inspectionId, manifest, observations, existingDiscs)
        discrepancyRepository.replaceDiscrepancies(inspectionId, result.discrepancies)
    }

    private fun refreshRecommendationAsync(manifest: Manifest?, observations: List<ScanObservation>) {
        recommendationJob?.cancel()
        _nextRecommendation.value = null
        recommendationJob = viewModelScope.launch {
            runCatching {
                val discs = discrepancyRepository.getDiscrepancies(inspectionId).first()
                val action = aiEngineRepository.getNextAction(
                    InspectionContext(
                        inspectionId = inspectionId,
                        manifest = manifest,
                        observations = observations,
                        discrepancies = discs
                    )
                )
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                _nextRecommendation.value = action
            }.onFailure {
                if (it !is kotlinx.coroutines.CancellationException) {
                    _errorNotice.value = "Recommendation unavailable. Review the inspection findings."
                }
            }
        }
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@Composable
fun CameraScreen(
    inspectionId: String,
    container: AppContainer,
    onOpenAgent: () -> Unit,
    onOpenDiscrepancy: () -> Unit,
    onFinish: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, AndroidManifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }

    val vm: CameraViewModel = viewModel(
        key = inspectionId,
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return CameraViewModel(
                    inspectionId,
                    container.scanRepository,
                    container.aiEngineRepository,
                    container.inspectionRepository,
                    container.inventoryRepository,
                    container.discrepancyRepository,
                    container.performanceMonitor,
                    container.verificationEngine
                ) as T
            }
        }
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val pendingConfirm by vm.pendingConfirmationObs.collectAsStateWithLifecycle()
    var showFinishDialog by remember { mutableStateOf(false) }

    val motion = LocalMotionEnabled.current

    val cameraSession = remember(container) { container.createCameraSessionManager() }
    val previewView: PreviewView = remember(context) {
        val view = PreviewView(context)
        view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        view
    }

    // Pause live frame analysis cleanly whenever a modal dialog is active
    LaunchedEffect(pendingConfirm, showFinishDialog) {
        cameraSession.setAnalysisPaused(pendingConfirm != null || showFinishDialog)
    }

    DisposableEffect(lifecycleOwner, hasPermission) {
        if (hasPermission) {
            cameraSession.bind(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                onFrameAnalyzed = { bmp -> vm.analyzePreviewFrame(bmp) },
                onCameraError = { err -> vm.onCameraError(err.message ?: "Camera initialization error") }
            )
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                cameraSession.unbind()
            } else if (event == Lifecycle.Event.ON_RESUME && hasPermission) {
                cameraSession.bind(
                    lifecycleOwner = lifecycleOwner,
                    previewView = previewView,
                    onFrameAnalyzed = { bmp -> vm.analyzePreviewFrame(bmp) },
                    onCameraError = { err -> vm.onCameraError(err.message ?: "Camera initialization error") }
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cameraSession.release()
        }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        if (!hasPermission) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PermissionRationale(
                    icon = { Icon(Icons.Outlined.CameraAlt, null, Modifier.size(40.dp)) },
                    title = "Camera access required",
                    rationale = "FieldProof needs your camera to scan barcodes and capture offline inspection evidence.",
                    grantLabel = "Grant camera access",
                    onGrant = { permissionLauncher.launch(AndroidManifest.permission.CAMERA) },
                    modifier = Modifier.padding(32.dp)
                )
            }
        } else if (state is CameraUiState.CameraError) {
            val err = (state as CameraUiState.CameraError).message
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = { Icon(Icons.Outlined.VideocamOff, null, Modifier.size(40.dp), tint = Critical) },
                    headline = "Camera Unavailable",
                    subtext = err,
                    action = {
                        SecondaryButton(
                            text = "Retry Camera",
                            onClick = {
                                vm.clearCameraError()
                                cameraSession.bind(
                                    lifecycleOwner = lifecycleOwner,
                                    previewView = previewView,
                                    onFrameAnalyzed = { bmp -> vm.analyzePreviewFrame(bmp) },
                                    onCameraError = { msg -> vm.onCameraError(msg.message ?: "Camera retry failed") }
                                )
                            }
                        )
                    },
                    modifier = Modifier.padding(32.dp)
                )
            }
        } else {
            val activeState = state as? CameraUiState.Active

            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(previewView) {
                        detectTapGestures { offset ->
                            cameraSession.triggerFocus(previewView, offset.x, offset.y)
                        }
                    }
            )

            CameraTopOverlay(
                onBack = onBack,
                onToggleFlash = {
                    val target = !(activeState?.flashEnabled ?: false)
                    vm.setFlashEnabled(cameraSession.setTorchEnabled(target))
                },
                flashEnabled = activeState?.flashEnabled ?: false,
                verifiedCount = activeState?.verifiedCount ?: 0,
                totalCount = activeState?.totalCount ?: 0
            )

            // Manifest missing banner directly inside Camera so users can recover in 1 tap
            if (activeState != null && activeState.currentManifest == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Surface,
                    border = BorderStroke(1.dp, Warning),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 68.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "No manifest attached.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Warning,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = vm::attachSampleManifest) {
                            Text("Load Demo Manifest", color = Accent)
                        }
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 44.dp).padding(top = 128.dp, bottom = 244.dp)
            ) {
                ScanBracket(active = activeState != null && !activeState.thermalPaused && motion, modifier = Modifier.fillMaxSize())
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .statusBarsPadding().padding(top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Transient feedback / next-action / scan result stack
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (activeState?.errorNotice != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Surface,
                            border = BorderStroke(1.dp, Critical)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    activeState.errorNotice,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = vm::openConfirmationForCurrent) {
                                    Text("Manual", color = Accent)
                                }
                                TextButton(onClick = vm::resetForNextScan) {
                                    Text("Rescan", color = Warning)
                                }
                            }
                        }
                    } else if (activeState?.feedbackMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceElevated.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, Accent)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    activeState.feedbackMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Accent,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = vm::dismissFeedback, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Outlined.Close, "Dismiss", tint = OnSurface, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    val obs = activeState?.currentScanBanner
                    AnimatedVisibility(
                        visible = obs != null,
                        enter = fadeIn() + slideInVertically { it / 4 },
                        exit = fadeOut()
                    ) {
                        if (obs != null) {
                            val matchedItem = activeState.manifestItems.firstOrNull { item ->
                                obs.confirmedSku?.equals(item.sku, ignoreCase = true) == true ||
                                    IdentifierExtractor.barcodesMatch(obs.barcode, item.barcode)
                            }
                            ScanResultBanner(
                                observation = obs,
                                matchedItem = matchedItem,
                                onConfirmCount = vm::openConfirmationForCurrent,
                                onRescan = vm::resetForNextScan
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = activeState?.nextRecommendation != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        activeState?.nextRecommendation?.let { rec ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Surface.copy(alpha = 0.92f),
                                modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onOpenAgent)
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.Psychology, null, tint = Accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Next (${rec.executionMode.name}): ${rec.headline}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OnBackground,
                                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                CameraBottomControls(
                    onCapture = {
                        scope.launch { vm.captureAndVerifyStill(cameraSession) }
                    },
                    onOpenAgent = onOpenAgent,
                    onOpenDiscrepancy = onOpenDiscrepancy,
                    onFinish = { showFinishDialog = true },
                    engineStatus = activeState?.engineStatus ?: EngineStatus.Unavailable,
                    thermalPaused = activeState?.thermalPaused == true,
                    isCapturing = activeState?.isCapturing ?: false,
                    isFinalizing = activeState?.isFinalizing ?: false
                )
            }
        }
    }

    if (pendingConfirm != null) {
        val activeState = state as? CameraUiState.Active
        ConfirmObservationDialog(
            observation = pendingConfirm!!,
            manifestItems = activeState?.manifestItems.orEmpty(),
            hasManifest = activeState?.currentManifest != null,
            onDismiss = vm::resetForNextScan,
            onConfirm = { sku, isUnexpected, qty, damage ->
                vm.confirmCapturedUnitCount(pendingConfirm!!, sku, isUnexpected, qty, damage)
            }
        )
    }

    if (showFinishDialog) {
        val active = state as? CameraUiState.Active
        val verified = active?.verifiedCount ?: 0
        val total = active?.totalCount ?: 0
        val unverified = (total - verified).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            containerColor = SurfaceElevated,
            title = { Text("Finish Inspection?", color = OnBackground) },
            text = {
                Text(
                    when {
                        active?.currentManifest == null ->
                            "No manifest is attached. Finalizing now will save any scanned unexpected items and generate an audit report."
                        unverified > 0 ->
                            "$verified of $total SKUs counted. $unverified still need counts. Unscanned stock will be flagged as missing in the final report."
                        else ->
                            "All $total SKUs counted. Review any discrepancies in the report. Finalize session and generate the offline audit report?"
                    },
                    color = OnSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFinishDialog = false
                        vm.finalizeInspectionAndNavigate(onFinish)
                    }
                ) { Text("Finalize & Report", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) { Text("Continue Scanning", color = OnSurface) }
            }
        )
    }
}

@Composable
private fun CameraTopOverlay(
    onBack: () -> Unit,
    onToggleFlash: () -> Unit,
    flashEnabled: Boolean,
    verifiedCount: Int,
    totalCount: Int
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Background.copy(.78f))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground)
        }
        if (totalCount > 0) {
            Surface(shape = RoundedCornerShape(50.dp), color = Background.copy(alpha = 0.78f)) {
                Text(
                    "$verifiedCount / $totalCount SKUs",
                    style = MaterialTheme.typography.labelSmall,
                    color = Accent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        IconButton(onClick = onToggleFlash) {
            Icon(
                if (flashEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                "Toggle flash",
                tint = if (flashEnabled) Accent else OnBackground
            )
        }
    }
}

@Composable
private fun ScanResultBanner(
    observation: ScanObservation,
    matchedItem: InventoryItem?,
    onConfirmCount: () -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasIssues = observation.qualityIssues.any {
        it == EvidenceQualityIssue.BLURRY_CAPTURE || it == EvidenceQualityIssue.LOW_LIGHT
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, if (hasIssues || matchedItem == null) Warning else Accent),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (matchedItem != null) {
                Text(matchedItem.name, style = MaterialTheme.typography.titleSmall, color = OnBackground, maxLines = 1)
                Text(
                    "SKU: ${matchedItem.sku} · Expected: ${matchedItem.expectedQty}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Accent
                )
            } else if (!observation.barcode.isNullOrBlank()) {
                Text("Unexpected Barcode (Not in Manifest)", style = MaterialTheme.typography.labelSmall, color = Warning)
                Text(observation.barcode, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
            }

            if (observation.isDuplicateScan) {
                Text(
                    "Repeat scan detected — count will not auto-increment",
                    style = MaterialTheme.typography.labelSmall,
                    color = Warning
                )
            }

            if (!observation.extractedBatch.isNullOrBlank() || !observation.extractedExpiry.isNullOrBlank()) {
                Text(
                    listOfNotNull(
                        observation.extractedBatch?.let { "Batch: $it" },
                        observation.extractedExpiry?.let { "Expiry: $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onRescan, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Rescan", color = OnSurface)
                }
                TextButton(onClick = onConfirmCount, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Confirm Count", color = Accent)
                }
            }
        }
    }
}

@Composable
private fun CameraBottomControls(
    onCapture: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenDiscrepancy: () -> Unit,
    onFinish: () -> Unit,
    engineStatus: EngineStatus,
    thermalPaused: Boolean,
    isCapturing: Boolean,
    isFinalizing: Boolean
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Background.copy(alpha = .95f), RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .navigationBarsPadding()
            .padding(vertical = 10.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val statusLabel = when {
            thermalPaused -> "Thermal guard active — Rules-Only Mode"
            engineStatus == EngineStatus.Ready -> "Local LLM Ready · Rules-Only fallback ready"
            engineStatus is EngineStatus.Loading -> "Loading Local LLM…"
            engineStatus is EngineStatus.Error -> "Rules-Only Mode (${engineStatus.message.take(36)})"
            else -> "Rules-Only Mode (Offline)"
        }
        Surface(
            shape = RoundedCornerShape(50.dp),
            color = Background.copy(alpha = 0.85f),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            Text(
                statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (thermalPaused) Warning else if (engineStatus == EngineStatus.Ready) Accent else OnSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            IconButton(onClick = onOpenDiscrepancy) {
                Icon(Icons.Outlined.ReportProblem, "Discrepancies", tint = Warning, modifier = Modifier.size(28.dp))
            }

            Box(
                Modifier
                    .size(72.dp)
                    .background(Accent, CircleShape)
                    .clickable(enabled = !isCapturing && !isFinalizing, onClick = onCapture),
                contentAlignment = Alignment.Center
            ) {
                if (isCapturing) {
                    CircularProgressIndicator(color = Background, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                } else {
                    Box(Modifier.size(56.dp).background(Background, CircleShape))
                    Box(Modifier.size(44.dp).background(Accent, CircleShape))
                }
            }

            IconButton(onClick = onOpenAgent) {
                Icon(Icons.Outlined.Psychology, "Agent", tint = Accent, modifier = Modifier.size(28.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        SecondaryButton(
            text = if (isFinalizing) "Finalizing inspection..." else "Finish inspection",
            onClick = onFinish,
            enabled = !isFinalizing
        )
    }
}

@Composable
private fun ConfirmObservationDialog(
    observation: ScanObservation,
    manifestItems: List<InventoryItem>,
    hasManifest: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (sku: String?, isUnexpected: Boolean, qty: Int, damage: Boolean) -> Unit
) {
    val autoMatchedItem = manifestItems.firstOrNull { item ->
        observation.confirmedSku?.equals(item.sku, ignoreCase = true) == true ||
            IdentifierExtractor.barcodesMatch(observation.barcode, item.barcode)
    }

    var isUnexpected by remember(observation) {
        mutableStateOf(autoMatchedItem == null)
    }
    var selectedSku by remember(observation) {
        mutableStateOf(autoMatchedItem?.sku ?: "")
    }
    val activeItem = if (!isUnexpected) {
        manifestItems.firstOrNull { it.sku.equals(selectedSku.trim(), ignoreCase = true) }
    } else null

    var qtyText by remember(observation, activeItem?.sku, isUnexpected) {
        val defaultQty = observation.confirmedQty ?: activeItem?.observedQty ?: activeItem?.expectedQty ?: 1
        mutableStateOf(defaultQty.toString())
    }
    var damaged by remember(observation) { mutableStateOf(observation.suspectedDamage) }
    val parsedQty = qtyText.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        titleContentColor = OnBackground,
        textContentColor = OnSurface,
        title = {
            Text(
                if (activeItem != null) "Confirm · ${activeItem.sku}"
                else "Confirm Scanned Item"
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Barcode: ${observation.barcode ?: "None (manual / OCR)"}", style = MaterialTheme.typography.labelSmall)

                if (activeItem != null) {
                    Surface(shape = RoundedCornerShape(10.dp), color = Surface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(activeItem.name, style = MaterialTheme.typography.bodyMedium, color = OnBackground)
                            Text("Expected qty: ${activeItem.expectedQty}", style = MaterialTheme.typography.labelSmall, color = Accent)
                        }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(10.dp), color = Warning.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (hasManifest) "Barcode not matched on manifest — log as Unexpected Item or tap a SKU below to assign."
                            else "No manifest loaded — logging as Unexpected / Unmanifested observation.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Warning,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    if (manifestItems.isNotEmpty()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = isUnexpected,
                                onClick = {
                                    isUnexpected = true
                                    selectedSku = ""
                                },
                                label = { Text("Unexpected Item") }
                            )
                            manifestItems.take(8).forEach { item ->
                                FilterChip(
                                    selected = !isUnexpected && selectedSku == item.sku,
                                    onClick = {
                                        isUnexpected = false
                                        selectedSku = item.sku
                                    },
                                    label = { Text("${item.sku} (${item.expectedQty})") }
                                )
                            }
                        }
                    }
                }

                if (hasManifest) {
                    OutlinedTextField(
                        value = selectedSku,
                        onValueChange = {
                            selectedSku = it.trim().uppercase()
                            isUnexpected = manifestItems.none { m -> m.sku.equals(selectedSku, ignoreCase = true) }
                        },
                        label = { Text("SKU") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Accent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = OnBackground,
                            unfocusedTextColor = OnBackground
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { s -> if (s.length <= 6 && s.all(Char::isDigit)) qtyText = s },
                    label = {
                        val expLabel = activeItem?.expectedQty?.toString()
                            ?: if (isUnexpected || !hasManifest) "Not on manifest" else "—"
                        Text("Observed physical units (expected: $expLabel)")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (parsedQty != null) {
                                onConfirm(selectedSku.ifBlank { null }, isUnexpected || activeItem == null, parsedQty, damaged)
                            }
                        }
                    ),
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
                    Text("Flag suspected packaging damage", color = OnBackground)
                }
            }
        },
        confirmButton = {
            FieldProofActionButton(
                text = "Confirm & Verify",
                onClick = {
                    if (parsedQty != null) {
                        onConfirm(selectedSku.ifBlank { null }, isUnexpected || activeItem == null, parsedQty, damaged)
                    }
                },
                enabled = parsedQty != null
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Rescan", color = OnSurface)
            }
        }
    )
}
