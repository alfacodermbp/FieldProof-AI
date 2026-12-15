package com.fieldproof.ai.domain.model

import java.time.Instant

// ─── Inspection ───────────────────────────────────────────────────────────────

enum class InspectionStatus { IN_PROGRESS, COMPLETE, FLAGGED }

data class Inspection(
    val id: String,
    val name: String,
    val location: String,
    val inspectorName: String,
    val status: InspectionStatus,
    val manifestId: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?
)

// ─── Inventory ────────────────────────────────────────────────────────────────

data class InventoryItem(
    val sku: String,
    val name: String,
    val barcode: String?,
    val expectedQty: Int,
    val observedQty: Int?,   // null = not yet scanned
    val imageUri: String?,
    val batchNumber: String? = null,
    val expiryDate: String? = null,
    val suspectedDamage: Boolean = false,
    val humanConfirmed: Boolean = false
)

data class Manifest(
    val id: String,
    val name: String,
    val items: List<InventoryItem>,
    val importedAt: Instant,
    val source: ManifestSource
)

enum class ManifestSource { CSV_IMPORT, MANUAL, SAMPLE }

data class CsvValidationIssue(
    val rowNumber: Int,
    val field: String,
    val message: String
)

// ─── Scan / Observation & Evidence Quality ────────────────────────────────────

enum class EvidenceQualityIssue {
    BLURRY_CAPTURE,
    LOW_LIGHT,
    UNREADABLE_TEXT,
    MISSING_BARCODE,
    AMBIGUOUS_VALUE
}

data class EvidenceMetadata(
    val id: String,
    val inspectionId: String,
    val observationId: String?,
    val filePath: String,
    val mimeType: String,
    val widthPx: Int,
    val heightPx: Int,
    val sizeBytes: Long,
    val blurScore: Float?,
    val brightnessScore: Float?,
    val sha256: String,
    val capturedAt: Instant
)

data class ScanObservation(
    val id: String,
    val inspectionId: String,
    val barcode: String?,
    val ocrText: String?,
    val imageUri: String?,
    val confirmedSku: String?,
    val confirmedQty: Int?,
    val timestamp: Instant,
    val extractedBatch: String? = null,
    val extractedExpiry: String? = null,
    val qualityIssues: List<EvidenceQualityIssue> = emptyList(),
    val blurScore: Float? = null,
    val brightnessScore: Float? = null,
    val isDuplicateScan: Boolean = false,
    val requiresManualConfirmation: Boolean = false,
    val suspectedDamage: Boolean = false,
    val barcodeLatencyMs: Long? = null,
    val ocrLatencyMs: Long? = null
)

// ─── Discrepancy ──────────────────────────────────────────────────────────────

enum class DiscrepancyType {
    MISSING,
    UNEXPECTED,
    QUANTITY_MISMATCH,
    UNREADABLE_LABEL,
    DUPLICATE_SCAN,
    SUSPECTED_DAMAGE,
    BATCH_MISMATCH,
    EXPIRY_ISSUE,
    INCOMPLETE_INSPECTION,
    INSUFFICIENT_EVIDENCE
}

enum class DiscrepancySeverity { CRITICAL, WARNING, INFO }

enum class ConfirmationStatus { PENDING, CONFIRMED, DISMISSED }

data class Discrepancy(
    val id: String,
    val inspectionId: String,
    val type: DiscrepancyType,
    val severity: DiscrepancySeverity,
    val itemSku: String?,
    val details: String,
    val evidenceUris: List<String>,
    val recommendedAction: String?,
    val requiresHumanConfirmation: Boolean,
    val humanConfirmed: Boolean,
    val detectedAt: Instant,
    val expectedValue: String? = null,
    val observedValue: String? = null,
    val reason: String = details,
    val confirmationStatus: ConfirmationStatus = if (humanConfirmed) ConfirmationStatus.CONFIRMED else ConfirmationStatus.PENDING
)

// ─── SOP ──────────────────────────────────────────────────────────────────────

data class SopSection(
    val documentId: String,
    val sectionTitle: String,
    val body: String,
    val pageNumber: Int?,
    val chunkIndex: Int = 0
)

data class SopDocument(
    val id: String,
    val title: String,
    val uri: String,
    val sections: List<SopSection>,
    val importedAt: Instant,
    val version: String = "1.0",
    val sourceType: String = "TEXT"
)

data class SopReference(
    val documentId: String,
    val documentTitle: String,
    val sectionTitle: String,
    val snippet: String
)

// ─── AI Engine & Agent ────────────────────────────────────────────────────────

enum class AiExecutionMode { LOCAL_LLM, RULES_ONLY }

enum class AgentStepPhase {
    OBSERVE,
    VERIFY,
    RETRIEVE,
    REASON,
    PLAN,
    CONFIRM
}

enum class AgentActionType {
    INSPECT_NEXT_ITEM,
    REQUEST_RESCAN,
    REQUEST_HUMAN_CONFIRMATION,
    LOG_DISCREPANCY_ACTION,
    VERIFY_BATCH_OR_EXPIRY,
    PREPARE_REPORT,
    COMPLETE_INSPECTION
}

sealed class EngineStatus {
    object Unavailable : EngineStatus()
    data class Loading(val progress: Float) : EngineStatus()
    object Ready : EngineStatus()
    data class Error(val message: String) : EngineStatus()
}

data class ModelCandidate(
    val id: String,
    val displayName: String,
    val artifactFileName: String,
    val huggingFaceRepo: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String?, // null when upstream digest is verified via size + magic header at setup
    val minRamMb: Long,
    val licenseName: String,
    val supportedBackends: List<String>,
    val description: String
)

sealed class ModelSetupState {
    object NotInstalled : ModelSetupState()
    data class Downloading(val modelId: String, val progress: Float, val bytesRead: Long, val totalBytes: Long) : ModelSetupState()
    data class Verifying(val modelId: String) : ModelSetupState()
    data class Installed(val modelId: String, val filePath: String, val sizeBytes: Long) : ModelSetupState()
    data class Failed(val modelId: String, val message: String) : ModelSetupState()
}

data class InspectionContext(
    val inspectionId: String,
    val manifest: Manifest?,
    val observations: List<ScanObservation>,
    val discrepancies: List<Discrepancy>,
    val targetSku: String? = null
)

data class AgentAction(
    val id: String,
    val headline: String,
    val explanation: String,
    val sopReference: SopReference?,
    val evidenceRequirements: List<String>,
    val confidence: Float,   // 0.0–1.0, real value from engine or deterministic rule score
    val actionType: AgentActionType = AgentActionType.INSPECT_NEXT_ITEM,
    val targetSku: String? = null,
    val evidenceIds: List<String> = emptyList(),
    val requiresHumanConfirmation: Boolean = true,
    val executionMode: AiExecutionMode = AiExecutionMode.RULES_ONLY,
    val discrepancyId: String? = null
)

data class AgentActionLog(
    val id: String,
    val inspectionId: String,
    val phase: AgentStepPhase,
    val actionType: AgentActionType,
    val targetSku: String?,
    val summary: String,
    val evidenceIds: List<String>,
    val sopReferenceText: String?,
    val executionMode: AiExecutionMode,
    val humanOutcome: String?, // "CONFIRMED", "CORRECTED", "RESCANNED", "SKIPPED", or null
    val timestamp: Instant
)

// ─── Report ───────────────────────────────────────────────────────────────────

data class InspectionReport(
    val inspectionId: String,
    val inspection: Inspection,
    val manifest: Manifest?,
    val totalExpected: Int,
    val totalVerified: Int,
    val discrepancies: List<Discrepancy>,
    val evidenceUris: List<String>,
    val sopReferences: List<SopReference>,
    val aiRecommendations: List<String>,   // empty or grounded rules/LLM outputs only
    val generatedAt: Instant,
    val coveragePercent: Float = if (totalExpected > 0) (totalVerified.toFloat() / totalExpected).coerceIn(0f, 1f) * 100f else 0f,
    val humanConfirmationSummary: String = "",
    val aiExecutionMode: AiExecutionMode = AiExecutionMode.RULES_ONLY,
    val limitations: List<String> = emptyList()
)

// ─── Performance Metrics ──────────────────────────────────────────────────────

data class PerformanceMetrics(
    val inferenceLatencyMs: Long?,       // null = not measured / unavailable
    val ocrLatencyMs: Long?,
    val barcodeLatencyMs: Long?,
    val availableMemoryMb: Long?,
    val totalMemoryMb: Long?,
    val thermalStatus: ThermalStatus?,   // null = API not available on device
    val executionMode: String?,          // "CPU" / "GPU" / "NPU" / "RULES_ONLY" / null
    val coldStartMs: Long? = null,
    val cameraFrameLatencyMs: Long? = null,
    val firstTokenLatencyMs: Long? = null,
    val batteryDrainMah: Float? = null,
    val batteryPercentDelta: Int? = null
)

enum class ThermalStatus { NONE, LIGHT, MODERATE, SEVERE, CRITICAL, EMERGENCY }

// ─── Settings ─────────────────────────────────────────────────────────────────

enum class AppThemeMode { SYSTEM, DARK, LIGHT }
enum class AppLanguageMode { ENGLISH, HINDI }

data class AppSettings(
    val theme: AppThemeMode = AppThemeMode.DARK,
    val language: AppLanguageMode = AppLanguageMode.ENGLISH,
    val reducedMotion: Boolean = false,
    val offlineOnly: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val selectedModelId: String = "qwen3-0.6b-int4"
)
