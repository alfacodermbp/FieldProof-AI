package com.fieldproof.ai.domain.repository

import android.graphics.Bitmap
import android.net.Uri
import com.fieldproof.ai.domain.model.*
import kotlinx.coroutines.flow.Flow

interface InspectionRepository {
    suspend fun commitChanges(write: suspend () -> Unit) = write()
    fun getAllInspections(): Flow<List<Inspection>>
    suspend fun getInspection(id: String): Inspection?
    suspend fun saveInspection(inspection: Inspection)
    suspend fun updateInspection(inspection: Inspection)
    suspend fun deleteInspection(id: String)
    fun getActiveInspection(): Flow<Inspection?>
}

interface InventoryRepository {
    fun getManifest(manifestId: String): Flow<Manifest?>
    fun getAllManifests(): Flow<List<Manifest>>
    suspend fun importCsv(uri: Uri): Result<Manifest>
    suspend fun importCsvText(name: String, csvContent: String): Result<Manifest>
    suspend fun loadSampleManifest(): Manifest
    suspend fun updateItemObservation(
        manifestId: String,
        sku: String,
        observedQty: Int,
        imageUri: String?,
        suspectedDamage: Boolean = false,
        humanConfirmed: Boolean = true
    )
    suspend fun deleteManifest(manifestId: String)
}

interface ScanRepository {
    suspend fun processFrame(bitmap: Bitmap): ScanObservation
    suspend fun processFrameForInspection(
        inspectionId: String,
        bitmap: Bitmap,
        manifest: Manifest?,
        saveEvidence: Boolean
    ): ScanObservation
    fun getObservations(inspectionId: String): Flow<List<ScanObservation>>
    fun getEvidence(inspectionId: String): Flow<List<EvidenceMetadata>>
    suspend fun saveObservation(observation: ScanObservation)
    suspend fun deleteInspectionEvidence(inspectionId: String)
}

interface DiscrepancyRepository {
    fun getDiscrepancies(inspectionId: String): Flow<List<Discrepancy>>
    suspend fun saveDiscrepancy(discrepancy: Discrepancy)
    suspend fun replaceDiscrepancies(inspectionId: String, discrepancies: List<Discrepancy>)
    suspend fun updateDiscrepancy(discrepancy: Discrepancy)
    suspend fun confirmDiscrepancy(id: String, status: ConfirmationStatus)
    suspend fun deleteDiscrepancy(id: String)
}

interface SopRepository {
    fun getAllDocuments(): Flow<List<SopDocument>>
    suspend fun importDocument(uri: Uri): Result<SopDocument>
    suspend fun importTextDocument(title: String, body: String, sourceType: String = "TEXT"): Result<SopDocument>
    suspend fun loadSampleSop(): SopDocument
    suspend fun search(query: String): List<SopSection>
    suspend fun searchWithReferences(query: String, limit: Int = 3): List<SopReference>
    suspend fun deleteDocument(id: String)
}

interface ReportRepository {
    suspend fun generateReport(inspectionId: String): InspectionReport
    suspend fun exportPdf(report: InspectionReport, outputUri: Uri): Result<Unit>
    suspend fun createShareablePdfFile(report: InspectionReport): Result<Uri>
    fun getReport(inspectionId: String): Flow<InspectionReport?>
}

interface AiEngineRepository {
    val engineStatus: Flow<EngineStatus>
    val modelSetupState: Flow<ModelSetupState>
    fun getAvailableModels(): List<ModelCandidate>
    suspend fun selectModel(modelId: String)
    suspend fun installSelectedModel()
    fun cancelModelInstall()
    suspend fun deleteInstalledModel(modelId: String)
    suspend fun loadModelIfReady(): Result<Unit>
    suspend fun unloadModel()
    fun cancelInference()
    suspend fun getNextAction(context: InspectionContext): AgentAction
    suspend fun recordAgentOutcome(logId: String, outcome: String)
    fun getActionLogs(inspectionId: String): Flow<List<AgentActionLog>>
    suspend fun runBenchmark(): PerformanceMetrics
    fun getPerformanceMetrics(): Flow<PerformanceMetrics>
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setTheme(theme: AppThemeMode)
    suspend fun setLanguage(language: AppLanguageMode)
    suspend fun setReducedMotion(enabled: Boolean)
    suspend fun setOfflineOnly(enabled: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setSelectedModelId(modelId: String)
    suspend fun clearAllLocalData()
}
