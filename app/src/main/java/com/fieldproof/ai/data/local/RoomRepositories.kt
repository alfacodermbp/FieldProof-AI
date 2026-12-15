package com.fieldproof.ai.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.fieldproof.ai.data.local.entity.*
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.time.Instant

// ─── Entity Mappers ───────────────────────────────────────────────────────────

internal fun InspectionEntity.toDomain() = Inspection(
    id = id,
    name = name,
    location = location,
    inspectorName = inspectorName,
    status = runCatching { InspectionStatus.valueOf(status) }.getOrDefault(InspectionStatus.IN_PROGRESS),
    manifestId = manifestId,
    createdAt = Instant.ofEpochMilli(createdAtEpochMs),
    updatedAt = Instant.ofEpochMilli(updatedAtEpochMs),
    completedAt = completedAtEpochMs?.let { Instant.ofEpochMilli(it) }
)

internal fun Inspection.toEntity() = InspectionEntity(
    id = id,
    name = name,
    location = location,
    inspectorName = inspectorName,
    status = status.name,
    manifestId = manifestId,
    createdAtEpochMs = createdAt.toEpochMilli(),
    updatedAtEpochMs = updatedAt.toEpochMilli(),
    completedAtEpochMs = completedAt?.toEpochMilli()
)

internal fun InventoryItemEntity.toDomain() = InventoryItem(
    sku = sku,
    name = name,
    barcode = barcode,
    expectedQty = expectedQty,
    observedQty = observedQty,
    imageUri = imageUri,
    batchNumber = batchNumber,
    expiryDate = expiryDate,
    suspectedDamage = suspectedDamage,
    humanConfirmed = humanConfirmed
)

internal fun InventoryItem.toEntity(manifestId: String) = InventoryItemEntity(
    manifestId = manifestId,
    sku = sku,
    name = name,
    barcode = barcode,
    expectedQty = expectedQty,
    observedQty = observedQty,
    imageUri = imageUri,
    batchNumber = batchNumber,
    expiryDate = expiryDate,
    suspectedDamage = suspectedDamage,
    humanConfirmed = humanConfirmed
)

internal fun ScanObservationEntity.toDomain() = ScanObservation(
    id = id,
    inspectionId = inspectionId,
    barcode = barcode,
    ocrText = ocrText,
    imageUri = imageUri,
    confirmedSku = confirmedSku,
    confirmedQty = confirmedQty,
    timestamp = Instant.ofEpochMilli(timestampEpochMs),
    extractedBatch = extractedBatch,
    extractedExpiry = extractedExpiry,
    qualityIssues = qualityIssuesCsv.split(',').filter { it.isNotBlank() }
        .mapNotNull { runCatching { EvidenceQualityIssue.valueOf(it) }.getOrNull() },
    blurScore = blurScore,
    brightnessScore = brightnessScore,
    isDuplicateScan = isDuplicateScan,
    requiresManualConfirmation = requiresManualConfirmation,
    suspectedDamage = suspectedDamage,
    barcodeLatencyMs = barcodeLatencyMs,
    ocrLatencyMs = ocrLatencyMs
)

internal fun ScanObservation.toEntity() = ScanObservationEntity(
    id = id,
    inspectionId = inspectionId,
    barcode = barcode,
    ocrText = ocrText,
    imageUri = imageUri,
    confirmedSku = confirmedSku,
    confirmedQty = confirmedQty,
    timestampEpochMs = timestamp.toEpochMilli(),
    extractedBatch = extractedBatch,
    extractedExpiry = extractedExpiry,
    qualityIssuesCsv = qualityIssues.joinToString(",") { it.name },
    blurScore = blurScore,
    brightnessScore = brightnessScore,
    isDuplicateScan = isDuplicateScan,
    requiresManualConfirmation = requiresManualConfirmation,
    suspectedDamage = suspectedDamage,
    barcodeLatencyMs = barcodeLatencyMs,
    ocrLatencyMs = ocrLatencyMs
)

internal fun EvidenceMetadataEntity.toDomain() = EvidenceMetadata(
    id = id,
    inspectionId = inspectionId,
    observationId = observationId,
    filePath = filePath,
    mimeType = mimeType,
    widthPx = widthPx,
    heightPx = heightPx,
    sizeBytes = sizeBytes,
    blurScore = blurScore,
    brightnessScore = brightnessScore,
    sha256 = sha256,
    capturedAt = Instant.ofEpochMilli(capturedAtEpochMs)
)

internal fun EvidenceMetadata.toEntity() = EvidenceMetadataEntity(
    id = id,
    inspectionId = inspectionId,
    observationId = observationId,
    filePath = filePath,
    mimeType = mimeType,
    widthPx = widthPx,
    heightPx = heightPx,
    sizeBytes = sizeBytes,
    blurScore = blurScore,
    brightnessScore = brightnessScore,
    sha256 = sha256,
    capturedAtEpochMs = capturedAt.toEpochMilli()
)

private const val URI_SEP = "\n"

internal fun DiscrepancyEntity.toDomain() = Discrepancy(
    id = id,
    inspectionId = inspectionId,
    type = runCatching { DiscrepancyType.valueOf(type) }.getOrDefault(DiscrepancyType.INSUFFICIENT_EVIDENCE),
    severity = runCatching { DiscrepancySeverity.valueOf(severity) }.getOrDefault(DiscrepancySeverity.WARNING),
    itemSku = itemSku,
    details = details,
    evidenceUris = evidenceUrisJoined.split(URI_SEP).filter { it.isNotBlank() },
    recommendedAction = recommendedAction,
    requiresHumanConfirmation = requiresHumanConfirmation,
    humanConfirmed = humanConfirmed,
    detectedAt = Instant.ofEpochMilli(detectedAtEpochMs),
    expectedValue = expectedValue,
    observedValue = observedValue,
    reason = reason.ifBlank { details },
    confirmationStatus = runCatching { ConfirmationStatus.valueOf(confirmationStatus) }.getOrDefault(ConfirmationStatus.PENDING)
)

internal fun Discrepancy.toEntity() = DiscrepancyEntity(
    id = id,
    inspectionId = inspectionId,
    type = type.name,
    severity = severity.name,
    itemSku = itemSku,
    details = details,
    evidenceUrisJoined = evidenceUris.joinToString(URI_SEP),
    recommendedAction = recommendedAction,
    requiresHumanConfirmation = requiresHumanConfirmation,
    humanConfirmed = humanConfirmed,
    detectedAtEpochMs = detectedAt.toEpochMilli(),
    expectedValue = expectedValue,
    observedValue = observedValue,
    reason = reason,
    confirmationStatus = confirmationStatus.name
)

internal fun AgentActionLogEntity.toDomain() = AgentActionLog(
    id = id,
    inspectionId = inspectionId,
    phase = runCatching { AgentStepPhase.valueOf(phase) }.getOrDefault(AgentStepPhase.OBSERVE),
    actionType = runCatching { AgentActionType.valueOf(actionType) }.getOrDefault(AgentActionType.REQUEST_HUMAN_CONFIRMATION),
    targetSku = targetSku,
    summary = summary,
    evidenceIds = evidenceIdsJoined.split(URI_SEP).filter { it.isNotBlank() },
    sopReferenceText = sopReferenceText,
    executionMode = runCatching { AiExecutionMode.valueOf(executionMode) }.getOrDefault(AiExecutionMode.RULES_ONLY),
    humanOutcome = humanOutcome,
    timestamp = Instant.ofEpochMilli(timestampEpochMs)
)

internal fun AgentActionLog.toEntity() = AgentActionLogEntity(
    id = id,
    inspectionId = inspectionId,
    phase = phase.name,
    actionType = actionType.name,
    targetSku = targetSku,
    summary = summary,
    evidenceIdsJoined = evidenceIds.joinToString(URI_SEP),
    sopReferenceText = sopReferenceText,
    executionMode = executionMode.name,
    humanOutcome = humanOutcome,
    timestampEpochMs = timestamp.toEpochMilli()
)

// ─── Room Repositories ────────────────────────────────────────────────────────

class RoomInspectionRepository(
    private val db: FieldProofDatabase,
    private val storage: PrivateEvidenceStorage
) : InspectionRepository {

    private val dao = db.inspectionDao()

    override suspend fun commitChanges(write: suspend () -> Unit) = db.withTransaction { write() }

    override fun getAllInspections(): Flow<List<Inspection>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.IO)

    override suspend fun getInspection(id: String): Inspection? = withContext(Dispatchers.IO) {
        dao.getById(id)?.toDomain()
    }

    override suspend fun saveInspection(inspection: Inspection) = withContext(Dispatchers.IO) {
        dao.upsert(inspection.toEntity())
    }

    override suspend fun updateInspection(inspection: Inspection) = withContext(Dispatchers.IO) {
        // REPLACE deletes the parent and cascades through observations, evidence and decisions.
        check(dao.update(inspection.copy(updatedAt = Instant.now()).toEntity()) == 1) {
            "Inspection no longer exists."
        }
    }

    override suspend fun deleteInspection(id: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteById(id)
        }
        storage.deleteEvidenceForInspection(id)
    }

    override fun getActiveInspection(): Flow<Inspection?> =
        dao.observeActive().map { it?.toDomain() }.flowOn(Dispatchers.IO)
}

class RoomInventoryRepository(
    private val context: Context,
    private val db: FieldProofDatabase
) : InventoryRepository {

    private val dao = db.manifestDao()

    override fun getManifest(manifestId: String): Flow<Manifest?> =
        combine(
            dao.observeManifest(manifestId),
            dao.observeItemsForManifest(manifestId)
        ) { entity, items ->
            entity?.let {
                Manifest(
                    id = it.id,
                    name = it.name,
                    items = items.map { item -> item.toDomain() },
                    importedAt = Instant.ofEpochMilli(it.importedAtEpochMs),
                    source = runCatching { ManifestSource.valueOf(it.source) }.getOrDefault(ManifestSource.CSV_IMPORT)
                )
            }
        }.onStart {
            if (manifestId == SampleDatasetProvider.SAMPLE_MANIFEST_ID) {
                refreshSampleBarcodesSafely()
            }
        }.flowOn(Dispatchers.IO)

    override fun getAllManifests(): Flow<List<Manifest>> =
        dao.observeAllManifests().map { list ->
            list.map { entity ->
                val items = dao.getItemsForManifestOnce(entity.id)
                Manifest(
                    id = entity.id,
                    name = entity.name,
                    items = items.map { it.toDomain() },
                    importedAt = Instant.ofEpochMilli(entity.importedAtEpochMs),
                    source = runCatching { ManifestSource.valueOf(entity.source) }.getOrDefault(ManifestSource.CSV_IMPORT)
                )
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun importCsv(uri: Uri): Result<Manifest> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri) ?: "Imported CSV Manifest"
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = stream.buffered().use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (output.size() <= CsvManifestParser.MAX_CSV_BYTES) {
                        val count = input.read(chunk)
                        if (count < 0) break
                        output.write(chunk, 0, count)
                    }
                    output.toByteArray()
                }
                if (buffer.size > CsvManifestParser.MAX_CSV_BYTES) {
                    throw IllegalArgumentException("CSV file exceeds 2 MB size limit.")
                }
                buffer
            } ?: throw IllegalArgumentException("Unable to read selected CSV file.")

            when (val parsed = CsvManifestParser.parse(fileName, bytes.toString(Charsets.UTF_8))) {
                is CsvParseResult.Failure -> throw IllegalArgumentException(parsed.summaryMessage())
                is CsvParseResult.Success -> {
                    persistManifest(parsed.manifest)
                    parsed.manifest
                }
            }
        }
    }

    override suspend fun importCsvText(name: String, csvContent: String): Result<Manifest> = withContext(Dispatchers.IO) {
        runCatching {
            when (val parsed = CsvManifestParser.parse(name, csvContent)) {
                is CsvParseResult.Failure -> throw IllegalArgumentException(parsed.summaryMessage())
                is CsvParseResult.Success -> {
                    persistManifest(parsed.manifest)
                    parsed.manifest
                }
            }
        }
    }

    override suspend fun loadSampleManifest(): Manifest = withContext(Dispatchers.IO) {
        // Counts live on manifest rows. Each new inspection needs a private copy.
        val sample = SampleDatasetProvider.buildSampleManifest().copy(
            id = "demo-${java.util.UUID.randomUUID()}"
        )
        persistManifest(sample)
        sample
    }

    /**
     * Updates legacy sample barcodes in-place without deleting user-entered observed quantities
     * or modifying any user-imported manifests.
     */
    private suspend fun refreshSampleBarcodesSafely() {
        SampleDatasetProvider.buildSampleManifest().items.forEach { sampleItem ->
            sampleItem.barcode?.let { validBarcode ->
                dao.updateItemBarcodeIfChanged(
                    manifestId = SampleDatasetProvider.SAMPLE_MANIFEST_ID,
                    sku = sampleItem.sku,
                    newBarcode = validBarcode
                )
            }
        }
    }

    override suspend fun updateItemObservation(
        manifestId: String,
        sku: String,
        observedQty: Int,
        imageUri: String?,
        suspectedDamage: Boolean,
        humanConfirmed: Boolean
    ) = withContext(Dispatchers.IO) {
        dao.updateItemObservation(
            manifestId = manifestId,
            sku = sku,
            observedQty = observedQty.coerceAtLeast(0),
            imageUri = imageUri,
            suspectedDamage = suspectedDamage,
            humanConfirmed = humanConfirmed
        )
    }

    override suspend fun deleteManifest(manifestId: String) = withContext(Dispatchers.IO) {
        dao.deleteManifest(manifestId)
    }

    private suspend fun persistManifest(manifest: Manifest) {
        val manifestEntity = ManifestEntity(
            id = manifest.id,
            name = manifest.name,
            source = manifest.source.name,
            importedAtEpochMs = manifest.importedAt.toEpochMilli()
        )
        val itemEntities = manifest.items.map { it.toEntity(manifest.id) }
        db.withTransaction {
            dao.insertManifestWithItems(manifestEntity, itemEntities)
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }
}

class RoomDiscrepancyRepository(
    private val db: FieldProofDatabase
) : DiscrepancyRepository {

    private val dao = db.discrepancyDao()

    override fun getDiscrepancies(inspectionId: String): Flow<List<Discrepancy>> =
        dao.observeForInspection(inspectionId).map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.IO)

    override suspend fun saveDiscrepancy(discrepancy: Discrepancy) = withContext(Dispatchers.IO) {
        dao.upsert(discrepancy.toEntity())
    }

    override suspend fun replaceDiscrepancies(inspectionId: String, discrepancies: List<Discrepancy>) =
        withContext(Dispatchers.IO) {
            dao.replaceForInspection(inspectionId, discrepancies.map { it.toEntity() })
        }

    override suspend fun updateDiscrepancy(discrepancy: Discrepancy) = withContext(Dispatchers.IO) {
        dao.upsert(discrepancy.toEntity())
    }

    override suspend fun confirmDiscrepancy(id: String, status: ConfirmationStatus) = withContext(Dispatchers.IO) {
        dao.updateConfirmation(
            id = id,
            confirmed = status == ConfirmationStatus.CONFIRMED,
            status = status.name
        )
    }

    override suspend fun deleteDiscrepancy(id: String) = withContext(Dispatchers.IO) {
        dao.deleteById(id)
    }
}
