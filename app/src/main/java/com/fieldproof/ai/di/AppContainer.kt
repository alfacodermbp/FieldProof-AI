package com.fieldproof.ai.di

import android.content.Context
import com.fieldproof.ai.data.ai.HybridAiEngineRepository
import com.fieldproof.ai.data.ai.litert.LiteRtLmRuntime
import com.fieldproof.ai.data.ai.litert.ModelManager
import com.fieldproof.ai.data.camera.CameraSessionManager
import com.fieldproof.ai.data.local.DataStoreSettingsRepository
import com.fieldproof.ai.data.local.FieldProofDatabase
import com.fieldproof.ai.data.local.PrivateEvidenceStorage
import com.fieldproof.ai.data.local.RoomDiscrepancyRepository
import com.fieldproof.ai.data.local.RoomInspectionRepository
import com.fieldproof.ai.data.local.RoomInventoryRepository
import com.fieldproof.ai.data.perf.ConnectivityMonitor
import com.fieldproof.ai.data.perf.PerformanceMonitor
import com.fieldproof.ai.data.rag.RoomSopRepository
import com.fieldproof.ai.data.rag.SopDocumentParser
import com.fieldproof.ai.data.report.PdfReportExporter
import com.fieldproof.ai.data.report.RoomReportRepository
import com.fieldproof.ai.data.vision.MlKitScanRepository
import com.fieldproof.ai.data.vision.MlKitVisionProcessor
import com.fieldproof.ai.domain.repository.AiEngineRepository
import com.fieldproof.ai.domain.repository.DiscrepancyRepository
import com.fieldproof.ai.domain.repository.InspectionRepository
import com.fieldproof.ai.domain.repository.InventoryRepository
import com.fieldproof.ai.domain.repository.ReportRepository
import com.fieldproof.ai.domain.repository.ScanRepository
import com.fieldproof.ai.domain.repository.SettingsRepository
import com.fieldproof.ai.domain.repository.SopRepository
import com.fieldproof.ai.domain.verification.VerificationEngine

/**
 * Manual DI container wiring Room, CameraX, ML Kit, local FTS4 RAG, LiteRT-LM runtime,
 * deterministic VerificationEngine, DataStore settings, and offline PDF report generation.
 */
class AppContainer(val context: Context) {

    val database: FieldProofDatabase by lazy {
        FieldProofDatabase.getInstance(context)
    }

    val storage: PrivateEvidenceStorage by lazy {
        PrivateEvidenceStorage(context)
    }

    val performanceMonitor: PerformanceMonitor by lazy {
        PerformanceMonitor(context)
    }

    val connectivityMonitor: ConnectivityMonitor by lazy {
        ConnectivityMonitor(context)
    }

    val verificationEngine: VerificationEngine by lazy {
        VerificationEngine()
    }

    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(context, database, storage)
    }

    val inspectionRepository: InspectionRepository by lazy {
        RoomInspectionRepository(database, storage)
    }

    val inventoryRepository: InventoryRepository by lazy {
        RoomInventoryRepository(context, database)
    }

    val discrepancyRepository: DiscrepancyRepository by lazy {
        RoomDiscrepancyRepository(database)
    }

    val visionProcessor: MlKitVisionProcessor by lazy {
        MlKitVisionProcessor()
    }

    val scanRepository: ScanRepository by lazy {
        MlKitScanRepository(database, storage, visionProcessor, performanceMonitor)
    }

    val sopRepository: SopRepository by lazy {
        RoomSopRepository(context, database, storage, SopDocumentParser(context))
    }

    val modelManager: ModelManager by lazy {
        ModelManager(context, storage)
    }

    val liteRtRuntime: LiteRtLmRuntime by lazy {
        LiteRtLmRuntime(context, performanceMonitor)
    }

    val aiEngineRepository: AiEngineRepository by lazy {
        HybridAiEngineRepository(
            db = database,
            sopRepository = sopRepository,
            settingsRepository = settingsRepository,
            modelManager = modelManager,
            liteRtRuntime = liteRtRuntime,
            performanceMonitor = performanceMonitor,
            verificationEngine = verificationEngine
        )
    }

    val reportRepository: ReportRepository by lazy {
        RoomReportRepository(
            context = context,
            db = database,
            storage = storage,
            inspectionRepository = inspectionRepository,
            inventoryRepository = inventoryRepository,
            sopRepository = sopRepository,
            exporter = PdfReportExporter(context),
            verificationEngine = verificationEngine
        )
    }

    fun createCameraSessionManager(): CameraSessionManager =
        CameraSessionManager(context, performanceMonitor)
}
