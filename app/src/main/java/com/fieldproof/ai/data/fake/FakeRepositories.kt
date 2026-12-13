package com.fieldproof.ai.data.fake

import android.graphics.Bitmap
import android.net.Uri
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import kotlinx.coroutines.flow.*
import java.time.Instant

// ─────────────────────────────────────────────────────────────────────────────
// FAKE REPOSITORIES — for Compose previews and unit tests ONLY.
// Production code uses Room, CameraX, ML Kit, FTS, and LiteRT-LM implementations.
// ─────────────────────────────────────────────────────────────────────────────

class FakeInspectionRepository : InspectionRepository {
    private val inspections = MutableStateFlow<List<Inspection>>(emptyList())

    override fun getAllInspections(): Flow<List<Inspection>> = inspections
    override suspend fun getInspection(id: String) = inspections.value.find { it.id == id }
    override suspend fun saveInspection(inspection: Inspection) {
        inspections.update { list ->
            if (list.any { it.id == inspection.id }) list.map { if (it.id == inspection.id) inspection else it }
            else list + inspection
        }
    }
    override suspend fun updateInspection(inspection: Inspection) {
        inspections.update { list -> list.map { if (it.id == inspection.id) inspection else it } }
    }
    override suspend fun deleteInspection(id: String) {
        inspections.update { it.filterNot { i -> i.id == id } }
    }
    override fun getActiveInspection(): Flow<Inspection?> =
        inspections.map { it.firstOrNull { i -> i.status == InspectionStatus.IN_PROGRESS } }
}

class FakeInventoryRepository : InventoryRepository {
    private val manifests = MutableStateFlow<List<Manifest>>(listOf(sampleManifest()))

    override fun getManifest(manifestId: String) = manifests.map { it.find { m -> m.id == manifestId } }
    override fun getAllManifests() = manifests.asStateFlow()
    override suspend fun importCsv(uri: Uri): Result<Manifest> =
        Result.failure(NotImplementedError("Use RoomInventoryRepository in production."))
    override suspend fun importCsvText(name: String, csvContent: String): Result<Manifest> =
        Result.failure(NotImplementedError("Use RoomInventoryRepository in production."))
    override suspend fun loadSampleManifest(): Manifest = sampleManifest().also { sample ->
        if (manifests.value.none { it.id == sample.id }) {
            manifests.update { it + sample }
        }
    }
    override suspend fun updateItemObservation(
        manifestId: String,
        sku: String,
        observedQty: Int,
        imageUri: String?,
        suspectedDamage: Boolean,
        humanConfirmed: Boolean
    ) {
        manifests.update { list ->
            list.map { m ->
                if (m.id != manifestId) m else m.copy(
                    items = m.items.map { item ->
                        if (item.sku != sku) item else item.copy(
                            observedQty = observedQty,
                            imageUri = imageUri ?: item.imageUri,
                            suspectedDamage = suspectedDamage,
                            humanConfirmed = humanConfirmed
                        )
                    }
                )
            }
        }
    }
    override suspend fun deleteManifest(manifestId: String) {
        manifests.update { it.filterNot { m -> m.id == manifestId } }
    }

    companion object {
        fun sampleManifest() = Manifest(
            id = "sample-manifest-01",
            name = "Sample Manifest (Demo)",
            source = ManifestSource.SAMPLE,
            importedAt = Instant.now(),
            items = listOf(
                InventoryItem("SKU-001", "Wireless Keyboard", "1234567890123", 10, null, null, "BATCH-DEMO-A", "2027-06-30"),
                InventoryItem("SKU-002", "USB-C Hub 7-port", "2345678901234", 5, null, null, "BATCH-DEMO-B", "2027-09-15"),
                InventoryItem("SKU-003", "HDMI Cable 2m", "3456789012345", 20, null, null, "BATCH-DEMO-C", null),
                InventoryItem("SKU-004", "Laptop Stand", "4567890123456", 8, null, null, null, null),
                InventoryItem("SKU-005", "Webcam 1080p", "5678901234567", 6, null, null, "BATCH-DEMO-E", "2026-12-31"),
            )
        )
    }
}

class FakeDiscrepancyRepository : DiscrepancyRepository {
    private val items = MutableStateFlow<List<Discrepancy>>(emptyList())
    override fun getDiscrepancies(inspectionId: String) = items.map { it.filter { d -> d.inspectionId == inspectionId } }
    override suspend fun saveDiscrepancy(d: Discrepancy) { items.update { it + d } }
    override suspend fun replaceDiscrepancies(inspectionId: String, discrepancies: List<Discrepancy>) {
        items.update { existing -> existing.filterNot { it.inspectionId == inspectionId } + discrepancies }
    }
    override suspend fun updateDiscrepancy(d: Discrepancy) { items.update { it.map { x -> if (x.id == d.id) d else x } } }
    override suspend fun confirmDiscrepancy(id: String, status: ConfirmationStatus) {
        items.update { list ->
            list.map {
                if (it.id == id) it.copy(
                    humanConfirmed = status == ConfirmationStatus.CONFIRMED,
                    confirmationStatus = status
                ) else it
            }
        }
    }
    override suspend fun deleteDiscrepancy(id: String) { items.update { it.filterNot { d -> d.id == id } } }
}

class FakeScanRepository : ScanRepository {
    private val observations = MutableStateFlow<List<ScanObservation>>(emptyList())
    override suspend fun processFrame(bitmap: Bitmap): ScanObservation =
        throw NotImplementedError("Use MlKitScanRepository in production.")
    override suspend fun processFrameForInspection(
        inspectionId: String,
        bitmap: Bitmap,
        manifest: Manifest?,
        saveEvidence: Boolean
    ): ScanObservation = throw NotImplementedError("Use MlKitScanRepository in production.")
    override fun getObservations(inspectionId: String) =
        observations.map { it.filter { o -> o.inspectionId == inspectionId } }
    override fun getEvidence(inspectionId: String): Flow<List<EvidenceMetadata>> = flowOf(emptyList())
    override suspend fun saveObservation(observation: ScanObservation) {
        observations.update { it + observation }
    }
    override suspend fun deleteInspectionEvidence(inspectionId: String) {
        observations.update { it.filterNot { o -> o.inspectionId == inspectionId } }
    }
}

class FakeSopRepository : SopRepository {
    private val docs = MutableStateFlow<List<SopDocument>>(emptyList())
    override fun getAllDocuments() = docs.asStateFlow()
    override suspend fun importDocument(uri: Uri): Result<SopDocument> =
        Result.failure(NotImplementedError("Use RoomSopRepository in production."))
    override suspend fun importTextDocument(title: String, body: String, sourceType: String): Result<SopDocument> =
        Result.failure(NotImplementedError("Use RoomSopRepository in production."))
    override suspend fun loadSampleSop(): SopDocument =
        throw NotImplementedError("Use RoomSopRepository in production.")
    override suspend fun search(query: String): List<SopSection> = emptyList()
    override suspend fun searchWithReferences(query: String, limit: Int): List<SopReference> = emptyList()
    override suspend fun deleteDocument(id: String) { docs.update { it.filterNot { d -> d.id == id } } }
}

class FakeReportRepository(
    private val inspectionRepo: InspectionRepository,
    private val inventoryRepo: InventoryRepository,
    private val discrepancyRepo: DiscrepancyRepository
) : ReportRepository {
    override suspend fun generateReport(inspectionId: String): InspectionReport {
        val inspection = inspectionRepo.getInspection(inspectionId)
            ?: throw IllegalArgumentException("Inspection $inspectionId not found")
        val manifest = inspection.manifestId?.let {
            inventoryRepo.getManifest(it).first()
        }
        val discrepancies = discrepancyRepo.getDiscrepancies(inspectionId).first()
        return InspectionReport(
            inspectionId = inspectionId,
            inspection = inspection,
            manifest = manifest,
            totalExpected = manifest?.items?.sumOf { it.expectedQty } ?: 0,
            totalVerified = manifest?.items?.sumOf { it.observedQty ?: 0 } ?: 0,
            discrepancies = discrepancies,
            evidenceUris = discrepancies.flatMap { it.evidenceUris },
            sopReferences = emptyList(),
            aiRecommendations = emptyList(),
            generatedAt = Instant.now()
        )
    }
    override suspend fun exportPdf(report: InspectionReport, outputUri: Uri): Result<Unit> =
        Result.failure(NotImplementedError("Use RoomReportRepository in production."))
    override suspend fun createShareablePdfFile(report: InspectionReport): Result<Uri> =
        Result.failure(NotImplementedError("Use RoomReportRepository in production."))
    override fun getReport(inspectionId: String): Flow<InspectionReport?> = flow { emit(null) }
}

class FakeAiEngineRepository : AiEngineRepository {
    override val engineStatus: Flow<EngineStatus> = flowOf(EngineStatus.Unavailable)
    override val modelSetupState: Flow<ModelSetupState> = flowOf(ModelSetupState.NotInstalled)
    override fun getAvailableModels(): List<ModelCandidate> = emptyList()
    override suspend fun selectModel(modelId: String) {}
    override suspend fun installSelectedModel() {}
    override fun cancelModelInstall() {}
    override suspend fun deleteInstalledModel(modelId: String) {}
    override suspend fun loadModelIfReady(): Result<Unit> = Result.failure(IllegalStateException("Unavailable"))
    override suspend fun unloadModel() {}
    override fun cancelInference() {}
    override suspend fun getNextAction(context: InspectionContext): AgentAction =
        throw NotImplementedError("Use HybridAiEngineRepository in production.")
    override suspend fun recordAgentOutcome(logId: String, outcome: String) {}
    override fun getActionLogs(inspectionId: String): Flow<List<AgentActionLog>> = flowOf(emptyList())
    override suspend fun runBenchmark(): PerformanceMetrics =
        throw NotImplementedError("Use HybridAiEngineRepository in production.")
    override fun getPerformanceMetrics(): Flow<PerformanceMetrics> = flowOf(
        PerformanceMetrics(null, null, null, null, null, null, null)
    )
}
