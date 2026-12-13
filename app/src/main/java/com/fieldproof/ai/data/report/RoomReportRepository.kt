package com.fieldproof.ai.data.report

import android.content.Context
import android.net.Uri
import com.fieldproof.ai.data.local.FieldProofDatabase
import com.fieldproof.ai.data.local.PrivateEvidenceStorage
import com.fieldproof.ai.data.local.entity.ReportEntity
import com.fieldproof.ai.data.local.toDomain
import com.fieldproof.ai.data.local.toEntity
import com.fieldproof.ai.domain.model.AiExecutionMode
import com.fieldproof.ai.domain.model.DiscrepancyType
import com.fieldproof.ai.domain.model.InspectionReport
import com.fieldproof.ai.domain.model.SopReference
import com.fieldproof.ai.domain.report.ReportBuilder
import com.fieldproof.ai.domain.repository.InspectionRepository
import com.fieldproof.ai.domain.repository.InventoryRepository
import com.fieldproof.ai.domain.repository.ReportRepository
import com.fieldproof.ai.domain.repository.SopRepository
import com.fieldproof.ai.domain.verification.VerificationEngine
import com.fieldproof.ai.domain.verification.VerificationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileOutputStream
import java.time.Instant

class RoomReportRepository(
    private val context: Context,
    private val db: FieldProofDatabase,
    private val storage: PrivateEvidenceStorage,
    private val inspectionRepository: InspectionRepository,
    private val inventoryRepository: InventoryRepository,
    private val sopRepository: SopRepository,
    private val exporter: PdfReportExporter = PdfReportExporter(context),
    private val verificationEngine: VerificationEngine = VerificationEngine()
) : ReportRepository {

    private val reportDao = db.reportDao()
    private val scanDao = db.scanObservationDao()
    private val discDao = db.discrepancyDao()
    private val actionDao = db.agentActionDao()

    override suspend fun generateReport(inspectionId: String): InspectionReport =
        withContext(Dispatchers.IO) {
            val inspection = inspectionRepository.getInspection(inspectionId)
                ?: error("Inspection '$inspectionId' not found.")
            val manifest = inspection.manifestId?.let { inventoryRepository.getManifest(it).first() }
            val observations = scanDao.getForInspectionOnce(inspectionId).map { it.toDomain() }
            val existingDiscrepancies = discDao.getForInspectionOnce(inspectionId).map { it.toDomain() }

            // Re-run verification so report captures exact deterministic discrepancy state
            val isFinalized = inspection.status != com.fieldproof.ai.domain.model.InspectionStatus.IN_PROGRESS
            val verification = verificationEngine.verify(
                inspectionId = inspectionId,
                manifest = manifest,
                observations = observations,
                existingDiscrepancies = existingDiscrepancies,
                options = VerificationOptions(treatUnscannedAsMissing = isFinalized)
            )
            val discrepancies = verification.discrepancies
            discDao.replaceForInspection(inspectionId, discrepancies.map { it.toEntity() })

            val sopQuery = buildString {
                discrepancies.take(3).forEach { append(it.type.name).append(' ') }
                append("barcode verification discrepancy report")
            }
            val sopRefs = sopRepository.searchWithReferences(sopQuery, 3)
            val actionLogs = actionDao.getForInspectionOnce(inspectionId).map { log ->
                com.fieldproof.ai.domain.model.AgentActionLog(
                    id = log.id,
                    inspectionId = log.inspectionId,
                    phase = runCatching { com.fieldproof.ai.domain.model.AgentStepPhase.valueOf(log.phase) }
                        .getOrDefault(com.fieldproof.ai.domain.model.AgentStepPhase.PLAN),
                    actionType = runCatching { com.fieldproof.ai.domain.model.AgentActionType.valueOf(log.actionType) }
                        .getOrDefault(com.fieldproof.ai.domain.model.AgentActionType.INSPECT_NEXT_ITEM),
                    targetSku = log.targetSku,
                    summary = log.summary,
                    evidenceIds = log.evidenceIdsJoined.split('\n').filter { it.isNotBlank() },
                    sopReferenceText = log.sopReferenceText,
                    executionMode = runCatching { AiExecutionMode.valueOf(log.executionMode) }
                        .getOrDefault(AiExecutionMode.RULES_ONLY),
                    humanOutcome = log.humanOutcome,
                    timestamp = Instant.ofEpochMilli(log.timestampEpochMs)
                )
            }

            val report = ReportBuilder.build(
                inspection = inspection,
                manifest = manifest,
                observations = observations,
                discrepancies = discrepancies,
                sopReferences = sopRefs,
                actionLogs = actionLogs
            )

            reportDao.upsert(
                ReportEntity(
                    inspectionId = inspectionId,
                    totalExpected = report.totalExpected,
                    totalVerified = report.totalVerified,
                    coveragePercent = report.coveragePercent,
                    evidenceUrisJoined = report.evidenceUris.joinToString("\n"),
                    sopReferencesJson = encodeSopRefs(report.sopReferences),
                    aiRecommendationsJoined = report.aiRecommendations.joinToString("\n"),
                    humanConfirmationSummary = report.humanConfirmationSummary,
                    aiExecutionMode = report.aiExecutionMode.name,
                    limitationsJoined = report.limitations.joinToString("\n"),
                    generatedAtEpochMs = report.generatedAt.toEpochMilli()
                )
            )
            report
        }

    override suspend fun exportPdf(report: InspectionReport, outputUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    exporter.writePdf(report, out)
                } ?: error("Unable to open destination file stream.")
                Unit
            }
        }

    override suspend fun createShareablePdfFile(report: InspectionReport): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pdfFile = storage.createReportPdfFile(report.inspectionId)
                FileOutputStream(pdfFile).use { out ->
                    exporter.writePdf(report, out)
                }
                storage.shareableUriFor(pdfFile)
            }
        }

    override fun getReport(inspectionId: String): Flow<InspectionReport?> =
        reportDao.observeReport(inspectionId).map { entity ->
            if (entity == null) return@map null
            val inspection = inspectionRepository.getInspection(inspectionId) ?: return@map null
            val manifest = inspection.manifestId?.let { inventoryRepository.getManifest(it).first() }
            val discrepancies = discDao.getForInspectionOnce(inspectionId).map { it.toDomain() }
            InspectionReport(
                inspectionId = entity.inspectionId,
                inspection = inspection,
                manifest = manifest,
                totalExpected = entity.totalExpected,
                totalVerified = entity.totalVerified,
                discrepancies = discrepancies,
                evidenceUris = entity.evidenceUrisJoined.split('\n').filter { it.isNotBlank() },
                sopReferences = decodeSopRefs(entity.sopReferencesJson),
                aiRecommendations = entity.aiRecommendationsJoined.split('\n').filter { it.isNotBlank() },
                generatedAt = Instant.ofEpochMilli(entity.generatedAtEpochMs),
                coveragePercent = entity.coveragePercent,
                humanConfirmationSummary = entity.humanConfirmationSummary,
                aiExecutionMode = runCatching { AiExecutionMode.valueOf(entity.aiExecutionMode) }
                    .getOrDefault(AiExecutionMode.RULES_ONLY),
                limitations = entity.limitationsJoined.split('\n').filter { it.isNotBlank() }
            )
        }

    private fun encodeSopRefs(refs: List<SopReference>): String {
        val arr = JSONArray()
        refs.forEach { ref ->
            arr.put(
                JSONObject()
                    .put("documentId", ref.documentId)
                    .put("documentTitle", ref.documentTitle)
                    .put("sectionTitle", ref.sectionTitle)
                    .put("snippet", ref.snippet)
            )
        }
        return arr.toString()
    }

    private fun decodeSopRefs(raw: String): List<SopReference> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        SopReference(
                            documentId = obj.optString("documentId"),
                            documentTitle = obj.optString("documentTitle"),
                            sectionTitle = obj.optString("sectionTitle"),
                            snippet = obj.optString("snippet")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
