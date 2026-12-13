package com.fieldproof.ai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "manifests")
data class ManifestEntity(
    @PrimaryKey val id: String,
    val name: String,
    val source: String,
    @ColumnInfo(name = "imported_at_epoch_ms") val importedAtEpochMs: Long
)

@Entity(
    tableName = "inventory_items",
    primaryKeys = ["manifest_id", "sku"],
    foreignKeys = [
        ForeignKey(
            entity = ManifestEntity::class,
            parentColumns = ["id"],
            childColumns = ["manifest_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["manifest_id"]),
        Index(value = ["barcode"])
    ]
)
data class InventoryItemEntity(
    @ColumnInfo(name = "manifest_id") val manifestId: String,
    val sku: String,
    val name: String,
    val barcode: String?,
    @ColumnInfo(name = "expected_qty") val expectedQty: Int,
    @ColumnInfo(name = "observed_qty") val observedQty: Int?,
    @ColumnInfo(name = "image_uri") val imageUri: String?,
    @ColumnInfo(name = "batch_number") val batchNumber: String? = null,
    @ColumnInfo(name = "expiry_date") val expiryDate: String? = null,
    @ColumnInfo(name = "suspected_damage") val suspectedDamage: Boolean = false,
    @ColumnInfo(name = "human_confirmed") val humanConfirmed: Boolean = false
)

@Entity(
    tableName = "inspections",
    indices = [Index(value = ["status"]), Index(value = ["updated_at_epoch_ms"])]
)
data class InspectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val location: String,
    @ColumnInfo(name = "inspector_name") val inspectorName: String,
    val status: String,
    @ColumnInfo(name = "manifest_id") val manifestId: String?,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "completed_at_epoch_ms") val completedAtEpochMs: Long?
)

@Entity(
    tableName = "scan_observations",
    foreignKeys = [
        ForeignKey(
            entity = InspectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["inspection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["inspection_id"]), Index(value = ["barcode"])]
)
data class ScanObservationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "inspection_id") val inspectionId: String,
    val barcode: String?,
    @ColumnInfo(name = "ocr_text") val ocrText: String?,
    @ColumnInfo(name = "image_uri") val imageUri: String?,
    @ColumnInfo(name = "confirmed_sku") val confirmedSku: String?,
    @ColumnInfo(name = "confirmed_qty") val confirmedQty: Int?,
    @ColumnInfo(name = "timestamp_epoch_ms") val timestampEpochMs: Long,
    @ColumnInfo(name = "extracted_batch") val extractedBatch: String? = null,
    @ColumnInfo(name = "extracted_expiry") val extractedExpiry: String? = null,
    @ColumnInfo(name = "quality_issues_csv") val qualityIssuesCsv: String = "",
    @ColumnInfo(name = "blur_score") val blurScore: Float? = null,
    @ColumnInfo(name = "brightness_score") val brightnessScore: Float? = null,
    @ColumnInfo(name = "is_duplicate_scan") val isDuplicateScan: Boolean = false,
    @ColumnInfo(name = "requires_manual_confirmation") val requiresManualConfirmation: Boolean = false,
    @ColumnInfo(name = "suspected_damage") val suspectedDamage: Boolean = false,
    @ColumnInfo(name = "barcode_latency_ms") val barcodeLatencyMs: Long? = null,
    @ColumnInfo(name = "ocr_latency_ms") val ocrLatencyMs: Long? = null
)

@Entity(
    tableName = "evidence_metadata",
    foreignKeys = [
        ForeignKey(
            entity = InspectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["inspection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["inspection_id"])]
)
data class EvidenceMetadataEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "inspection_id") val inspectionId: String,
    @ColumnInfo(name = "observation_id") val observationId: String?,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "width_px") val widthPx: Int,
    @ColumnInfo(name = "height_px") val heightPx: Int,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "blur_score") val blurScore: Float?,
    @ColumnInfo(name = "brightness_score") val brightnessScore: Float?,
    val sha256: String,
    @ColumnInfo(name = "captured_at_epoch_ms") val capturedAtEpochMs: Long
)

@Entity(
    tableName = "discrepancies",
    foreignKeys = [
        ForeignKey(
            entity = InspectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["inspection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["inspection_id"]), Index(value = ["severity"])]
)
data class DiscrepancyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "inspection_id") val inspectionId: String,
    val type: String,
    val severity: String,
    @ColumnInfo(name = "item_sku") val itemSku: String?,
    val details: String,
    @ColumnInfo(name = "evidence_uris_joined") val evidenceUrisJoined: String,
    @ColumnInfo(name = "recommended_action") val recommendedAction: String?,
    @ColumnInfo(name = "requires_human_confirmation") val requiresHumanConfirmation: Boolean,
    @ColumnInfo(name = "human_confirmed") val humanConfirmed: Boolean,
    @ColumnInfo(name = "detected_at_epoch_ms") val detectedAtEpochMs: Long,
    @ColumnInfo(name = "expected_value") val expectedValue: String? = null,
    @ColumnInfo(name = "observed_value") val observedValue: String? = null,
    val reason: String = details,
    @ColumnInfo(name = "confirmation_status") val confirmationStatus: String = "PENDING"
)

@Entity(tableName = "sop_documents")
data class SopDocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val uri: String,
    @ColumnInfo(name = "imported_at_epoch_ms") val importedAtEpochMs: Long,
    val version: String = "1.0",
    @ColumnInfo(name = "source_type") val sourceType: String = "TEXT"
)

@Entity(
    tableName = "sop_chunks",
    foreignKeys = [
        ForeignKey(
            entity = SopDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["document_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["document_id"])]
)
data class SopChunkEntity(
    @PrimaryKey(autoGenerate = true) val rowid: Long = 0,
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "section_title") val sectionTitle: String,
    val body: String,
    @ColumnInfo(name = "page_number") val pageNumber: Int?,
    @ColumnInfo(name = "chunk_index") val chunkIndex: Int
)

@Fts4(contentEntity = SopChunkEntity::class)
@Entity(tableName = "sop_chunks_fts")
data class SopChunkFtsEntity(
    @ColumnInfo(name = "section_title") val sectionTitle: String,
    val body: String
)

@Entity(
    tableName = "agent_actions",
    foreignKeys = [
        ForeignKey(
            entity = InspectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["inspection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["inspection_id"]), Index(value = ["timestamp_epoch_ms"])]
)
data class AgentActionLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "inspection_id") val inspectionId: String,
    val phase: String,
    @ColumnInfo(name = "action_type") val actionType: String,
    @ColumnInfo(name = "target_sku") val targetSku: String?,
    val summary: String,
    @ColumnInfo(name = "evidence_ids_joined") val evidenceIdsJoined: String,
    @ColumnInfo(name = "sop_reference_text") val sopReferenceText: String?,
    @ColumnInfo(name = "execution_mode") val executionMode: String,
    @ColumnInfo(name = "human_outcome") val humanOutcome: String?,
    @ColumnInfo(name = "timestamp_epoch_ms") val timestampEpochMs: Long
)

@Entity(
    tableName = "reports",
    foreignKeys = [
        ForeignKey(
            entity = InspectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["inspection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReportEntity(
    @PrimaryKey @ColumnInfo(name = "inspection_id") val inspectionId: String,
    @ColumnInfo(name = "total_expected") val totalExpected: Int,
    @ColumnInfo(name = "total_verified") val totalVerified: Int,
    @ColumnInfo(name = "coverage_percent") val coveragePercent: Float,
    @ColumnInfo(name = "evidence_uris_joined") val evidenceUrisJoined: String,
    @ColumnInfo(name = "sop_references_json") val sopReferencesJson: String,
    @ColumnInfo(name = "ai_recommendations_joined") val aiRecommendationsJoined: String,
    @ColumnInfo(name = "human_confirmation_summary") val humanConfirmationSummary: String,
    @ColumnInfo(name = "ai_execution_mode") val aiExecutionMode: String,
    @ColumnInfo(name = "limitations_joined") val limitationsJoined: String,
    @ColumnInfo(name = "generated_at_epoch_ms") val generatedAtEpochMs: Long
)
