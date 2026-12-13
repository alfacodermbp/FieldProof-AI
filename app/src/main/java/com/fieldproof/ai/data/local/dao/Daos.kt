package com.fieldproof.ai.data.local.dao

import androidx.room.*
import com.fieldproof.ai.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ManifestDao {
    @Query("SELECT * FROM manifests ORDER BY imported_at_epoch_ms DESC")
    fun observeAllManifests(): Flow<List<ManifestEntity>>

    @Query("SELECT * FROM manifests WHERE id = :manifestId LIMIT 1")
    fun observeManifest(manifestId: String): Flow<ManifestEntity?>

    @Query("SELECT * FROM manifests WHERE id = :manifestId LIMIT 1")
    suspend fun getManifestOnce(manifestId: String): ManifestEntity?

    @Query("SELECT * FROM inventory_items WHERE manifest_id = :manifestId ORDER BY sku ASC")
    fun observeItemsForManifest(manifestId: String): Flow<List<InventoryItemEntity>>

    @Query("SELECT * FROM inventory_items WHERE manifest_id = :manifestId ORDER BY sku ASC")
    suspend fun getItemsForManifestOnce(manifestId: String): List<InventoryItemEntity>

    @Query(
        """
        SELECT * FROM inventory_items
        WHERE manifest_id = :manifestId
          AND (sku LIKE '%' || :query || '%'
               OR name LIKE '%' || :query || '%'
               OR barcode LIKE '%' || :query || '%')
        ORDER BY sku ASC
        """
    )
    suspend fun searchItems(manifestId: String, query: String): List<InventoryItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertManifest(manifest: ManifestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<InventoryItemEntity>)

    @Query("UPDATE inventory_items SET barcode = :newBarcode WHERE manifest_id = :manifestId AND sku = :sku AND barcode != :newBarcode")
    suspend fun updateItemBarcodeIfChanged(manifestId: String, sku: String, newBarcode: String)

    @Transaction
    suspend fun insertManifestWithItems(manifest: ManifestEntity, items: List<InventoryItemEntity>) {
        insertManifest(manifest)
        insertItems(items)
    }

    @Query(
        """
        UPDATE inventory_items
        SET observed_qty = :observedQty,
            image_uri = COALESCE(:imageUri, image_uri),
            suspected_damage = :suspectedDamage,
            human_confirmed = :humanConfirmed
        WHERE manifest_id = :manifestId AND sku = :sku
        """
    )
    suspend fun updateItemObservation(
        manifestId: String,
        sku: String,
        observedQty: Int,
        imageUri: String?,
        suspectedDamage: Boolean,
        humanConfirmed: Boolean
    )

    @Query("DELETE FROM manifests WHERE id = :manifestId")
    suspend fun deleteManifest(manifestId: String)

    @Query("DELETE FROM manifests")
    suspend fun deleteAllManifests()
}

@Dao
interface InspectionDao {
    @Query("SELECT * FROM inspections ORDER BY updated_at_epoch_ms DESC")
    fun observeAll(): Flow<List<InspectionEntity>>

    @Query("SELECT * FROM inspections WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): InspectionEntity?

    @Query("SELECT * FROM inspections WHERE status = 'IN_PROGRESS' ORDER BY updated_at_epoch_ms DESC LIMIT 1")
    fun observeActive(): Flow<InspectionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InspectionEntity)

    @Update
    suspend fun update(entity: InspectionEntity)

    @Query("DELETE FROM inspections WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM inspections")
    suspend fun deleteAll()
}

@Dao
interface ScanObservationDao {
    @Query("SELECT * FROM scan_observations WHERE inspection_id = :inspectionId ORDER BY timestamp_epoch_ms DESC")
    fun observeForInspection(inspectionId: String): Flow<List<ScanObservationEntity>>

    @Query("SELECT * FROM scan_observations WHERE inspection_id = :inspectionId ORDER BY timestamp_epoch_ms ASC")
    suspend fun getForInspectionOnce(inspectionId: String): List<ScanObservationEntity>

    @Query("SELECT * FROM scan_observations WHERE inspection_id = :inspectionId AND barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(inspectionId: String, barcode: String): ScanObservationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ScanObservationEntity)

    @Query("SELECT * FROM evidence_metadata WHERE inspection_id = :inspectionId ORDER BY captured_at_epoch_ms DESC")
    fun observeEvidence(inspectionId: String): Flow<List<EvidenceMetadataEntity>>

    @Query("SELECT * FROM evidence_metadata WHERE inspection_id = :inspectionId")
    suspend fun getEvidenceOnce(inspectionId: String): List<EvidenceMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvidence(entity: EvidenceMetadataEntity)

    @Query("DELETE FROM evidence_metadata WHERE inspection_id = :inspectionId")
    suspend fun deleteEvidenceForInspection(inspectionId: String)

    @Query("DELETE FROM scan_observations WHERE inspection_id = :inspectionId")
    suspend fun deleteObservationsForInspection(inspectionId: String)
}

@Dao
interface DiscrepancyDao {
    @Query("SELECT * FROM discrepancies WHERE inspection_id = :inspectionId ORDER BY detected_at_epoch_ms DESC")
    fun observeForInspection(inspectionId: String): Flow<List<DiscrepancyEntity>>

    @Query("SELECT * FROM discrepancies WHERE inspection_id = :inspectionId")
    suspend fun getForInspectionOnce(inspectionId: String): List<DiscrepancyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DiscrepancyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DiscrepancyEntity>)

    @Query("DELETE FROM discrepancies WHERE inspection_id = :inspectionId")
    suspend fun deleteForInspection(inspectionId: String)

    @Transaction
    suspend fun replaceForInspection(inspectionId: String, entities: List<DiscrepancyEntity>) {
        deleteForInspection(inspectionId)
        if (entities.isNotEmpty()) upsertAll(entities)
    }

    @Query("UPDATE discrepancies SET human_confirmed = :confirmed, confirmation_status = :status WHERE id = :id")
    suspend fun updateConfirmation(id: String, confirmed: Boolean, status: String)

    @Query("DELETE FROM discrepancies WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SopDao {
    @Query("SELECT * FROM sop_documents ORDER BY imported_at_epoch_ms DESC")
    fun observeAllDocuments(): Flow<List<SopDocumentEntity>>

    @Query("SELECT * FROM sop_documents WHERE id = :documentId LIMIT 1")
    suspend fun getDocumentOnce(documentId: String): SopDocumentEntity?

    @Query("SELECT * FROM sop_chunks WHERE document_id = :documentId ORDER BY chunk_index ASC")
    suspend fun getChunksForDocument(documentId: String): List<SopChunkEntity>

    @Query("SELECT * FROM sop_chunks ORDER BY document_id, chunk_index ASC")
    suspend fun getAllChunksOnce(): List<SopChunkEntity>

    @Query(
        """
        SELECT sop_chunks.* FROM sop_chunks
        JOIN sop_chunks_fts ON sop_chunks.rowid = sop_chunks_fts.rowid
        WHERE sop_chunks_fts MATCH :ftsQuery
        LIMIT :limit
        """
    )
    suspend fun searchChunksFts(ftsQuery: String, limit: Int): List<SopChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(doc: SopDocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<SopChunkEntity>)

    @Transaction
    suspend fun insertDocumentWithChunks(doc: SopDocumentEntity, chunks: List<SopChunkEntity>) {
        insertDocument(doc)
        insertChunks(chunks)
    }

    @Query("DELETE FROM sop_documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("DELETE FROM sop_documents")
    suspend fun deleteAllDocuments()
}

@Dao
interface AgentActionDao {
    @Query("SELECT * FROM agent_actions WHERE inspection_id = :inspectionId ORDER BY timestamp_epoch_ms DESC")
    fun observeForInspection(inspectionId: String): Flow<List<AgentActionLogEntity>>

    @Query("SELECT * FROM agent_actions WHERE inspection_id = :inspectionId ORDER BY timestamp_epoch_ms DESC")
    suspend fun getForInspectionOnce(inspectionId: String): List<AgentActionLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AgentActionLogEntity)

    @Query("UPDATE agent_actions SET human_outcome = :outcome WHERE id = :id")
    suspend fun updateOutcome(id: String, outcome: String)
}

@Dao
interface ReportDao {
    @Query("SELECT * FROM reports WHERE inspection_id = :inspectionId LIMIT 1")
    fun observeReport(inspectionId: String): Flow<ReportEntity?>

    @Query("SELECT * FROM reports WHERE inspection_id = :inspectionId LIMIT 1")
    suspend fun getReportOnce(inspectionId: String): ReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReportEntity)
}
