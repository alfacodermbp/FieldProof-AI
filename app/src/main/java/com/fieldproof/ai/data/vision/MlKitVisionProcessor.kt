package com.fieldproof.ai.data.vision

import android.graphics.Bitmap
import com.fieldproof.ai.data.local.FieldProofDatabase
import com.fieldproof.ai.data.local.PrivateEvidenceStorage
import com.fieldproof.ai.data.local.toDomain
import com.fieldproof.ai.data.local.toEntity
import com.fieldproof.ai.data.perf.PerformanceMonitor
import com.fieldproof.ai.domain.model.EvidenceMetadata
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ScanObservation
import com.fieldproof.ai.domain.repository.ScanRepository
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class VisionFrameResult(
    val barcodes: List<String>,
    val ocrText: String?,
    val barcodeLatencyMs: Long,
    val ocrLatencyMs: Long?
)

/**
 * Bundled offline ML Kit barcode + OCR processor.
 * Runs off the main thread, scopes OCR strictly to the center label ROI on captured frames,
 * and skips continuous OCR during live preview to prevent thermal throttling and background text noise.
 */
class MlKitVisionProcessor {

    private val barcodeScanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun analyze(bitmap: Bitmap, includeOcr: Boolean = true): VisionFrameResult =
        withContext(Dispatchers.Default) {
            val barcodeInput = InputImage.fromBitmap(bitmap, 0)

            val bcStart = System.currentTimeMillis()
            val barcodes = runCatching {
                awaitTask(barcodeScanner.process(barcodeInput))
                    .mapNotNull { it.rawValue?.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
            }.getOrDefault(emptyList())
            val bcLatency = (System.currentTimeMillis() - bcStart).coerceAtLeast(1L)

            if (!includeOcr) {
                return@withContext VisionFrameResult(
                    barcodes = barcodes,
                    ocrText = null,
                    barcodeLatencyMs = bcLatency,
                    ocrLatencyMs = null
                )
            }

            // Focus OCR tightly on the central label region inside scan brackets
            val cropW = (bitmap.width * 0.85f).toInt().coerceIn(64, bitmap.width)
            val cropH = (bitmap.height * 0.75f).toInt().coerceIn(64, bitmap.height)
            val ocrBitmap = if (cropW < bitmap.width || cropH < bitmap.height) {
                Bitmap.createBitmap(
                    bitmap,
                    ((bitmap.width - cropW) / 2).coerceAtLeast(0),
                    ((bitmap.height - cropH) / 2).coerceAtLeast(0),
                    cropW,
                    cropH
                )
            } else {
                bitmap
            }

            val ocrStart = System.currentTimeMillis()
            val ocrText = try {
                runCatching {
                    val raw = awaitTask(textRecognizer.process(InputImage.fromBitmap(ocrBitmap, 0))).text
                    cleanRelevantOcrText(raw)
                }.getOrNull()
            } finally {
                if (ocrBitmap !== bitmap) ocrBitmap.recycle()
            }
            val ocrLatency = (System.currentTimeMillis() - ocrStart).coerceAtLeast(1L)

            VisionFrameResult(
                barcodes = barcodes,
                ocrText = ocrText,
                barcodeLatencyMs = bcLatency,
                ocrLatencyMs = ocrLatency
            )
        }

    private fun cleanRelevantOcrText(raw: String): String? {
        val meaningfulLines = raw.lines()
            .map { it.trim() }
            .filter { line -> line.length >= 3 && line.any { ch -> ch.isLetterOrDigit() } }
            .take(6)
        return meaningfulLines.joinToString("\n").take(240).ifBlank { null }
    }

    fun close() {
        runCatching { barcodeScanner.close() }
        runCatching { textRecognizer.close() }
    }

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }.addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
        }
}

class MlKitScanRepository(
    private val db: FieldProofDatabase,
    private val storage: PrivateEvidenceStorage,
    private val visionProcessor: MlKitVisionProcessor,
    private val performanceMonitor: PerformanceMonitor
) : ScanRepository {

    private val dao = db.scanObservationDao()

    override suspend fun processFrame(bitmap: Bitmap): ScanObservation =
        processFrameForInspection(
            inspectionId = "live-preview",
            bitmap = bitmap,
            manifest = null,
            saveEvidence = false
        )

    override suspend fun processFrameForInspection(
        inspectionId: String,
        bitmap: Bitmap,
        manifest: Manifest?,
        saveEvidence: Boolean
    ): ScanObservation = withContext(Dispatchers.Default) {
        val vision = visionProcessor.analyze(bitmap, includeOcr = saveEvidence)
        performanceMonitor.recordVisionLatencies(vision.barcodeLatencyMs, vision.ocrLatencyMs)

        val extracted = IdentifierExtractor.extractAndMatch(
            barcodes = vision.barcodes,
            ocrText = vision.ocrText,
            manifest = manifest
        )
        val quality = if (saveEvidence) {
            EvidenceQualityEvaluator.evaluateBitmapAndExtractions(
                bitmap = bitmap,
                barcodes = vision.barcodes,
                ocrText = vision.ocrText,
                extractedIdentifiers = extracted.candidateIdentifiers,
                ambiguousMatch = extracted.isAmbiguous
            )
        } else {
            val previewIssues = buildList {
                if (vision.barcodes.isEmpty()) add(com.fieldproof.ai.domain.model.EvidenceQualityIssue.MISSING_BARCODE)
                if (extracted.isAmbiguous) add(com.fieldproof.ai.domain.model.EvidenceQualityIssue.AMBIGUOUS_VALUE)
            }
            QualityAssessment(0f, 0f, previewIssues)
        }

        val primaryBarcode = vision.barcodes.firstOrNull()
        val isDuplicate = if (primaryBarcode != null && saveEvidence) {
            withContext(Dispatchers.IO) {
                dao.getForInspectionOnce(inspectionId).any {
                    IdentifierExtractor.barcodesMatch(it.barcode, primaryBarcode)
                }
            }
        } else {
            false
        }

        val obsId = "obs-${UUID.randomUUID()}"
        var savedUri: String? = null
        if (saveEvidence) {
            val savedFile = withContext(Dispatchers.IO) {
                storage.saveEvidenceBitmap(inspectionId, bitmap)
            }
            savedUri = savedFile.uriString
            val meta = EvidenceMetadata(
                id = "ev-${UUID.randomUUID()}",
                inspectionId = inspectionId,
                observationId = obsId,
                filePath = savedFile.file.absolutePath,
                mimeType = "image/jpeg",
                widthPx = savedFile.widthPx,
                heightPx = savedFile.heightPx,
                sizeBytes = savedFile.sizeBytes,
                blurScore = quality.blurScore,
                brightnessScore = quality.brightnessScore,
                sha256 = savedFile.sha256,
                capturedAt = Instant.now()
            )
            withContext(Dispatchers.IO) {
                dao.insertEvidence(meta.toEntity())
            }
        }

        val observation = ScanObservation(
            id = obsId,
            inspectionId = inspectionId,
            barcode = primaryBarcode,
            ocrText = vision.ocrText,
            imageUri = savedUri,
            confirmedSku = extracted.matchedItem?.sku,
            confirmedQty = null, // Never auto-increment physical quantity without confirmation
            timestamp = Instant.now(),
            extractedBatch = extracted.batchNumber,
            extractedExpiry = extracted.expiryDate,
            qualityIssues = quality.issues,
            blurScore = quality.blurScore,
            brightnessScore = quality.brightnessScore,
            isDuplicateScan = isDuplicate,
            requiresManualConfirmation = true,
            suspectedDamage = false,
            barcodeLatencyMs = vision.barcodeLatencyMs,
            ocrLatencyMs = vision.ocrLatencyMs
        )

        if (saveEvidence) {
            withContext(Dispatchers.IO) {
                dao.insert(observation.toEntity())
            }
        }
        observation
    }

    override fun getObservations(inspectionId: String): Flow<List<ScanObservation>> =
        dao.observeForInspection(inspectionId).map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.IO)

    override fun getEvidence(inspectionId: String): Flow<List<EvidenceMetadata>> =
        dao.observeEvidence(inspectionId).map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.IO)

    override suspend fun saveObservation(observation: ScanObservation) = withContext(Dispatchers.IO) {
        dao.insert(observation.toEntity())
    }

    override suspend fun deleteInspectionEvidence(inspectionId: String) = withContext(Dispatchers.IO) {
        dao.deleteEvidenceForInspection(inspectionId)
        dao.deleteObservationsForInspection(inspectionId)
        storage.deleteEvidenceForInspection(inspectionId)
    }
}
