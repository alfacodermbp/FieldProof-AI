package com.fieldproof.ai

import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.verification.VerificationEngine
import com.fieldproof.ai.domain.verification.VerificationOptions
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class VerificationEngineTest {

    @Test
    fun newestQrCountWinsInEitherOrderAndInvalidatesOldReview() {
        val manifest = baseManifest(listOf(InventoryItem("SKU-A", "A", "0123", 5, null, null)))
        val old = ScanObservation("1", "i", "SKU-A", null, "old.jpg", null, 3, Instant.EPOCH)
        val latest = old.copy(id = "2", confirmedQty = 6, imageUri = "new.jpg", timestamp = Instant.EPOCH.plusSeconds(1))
        val reviewed = engine.verify("i", manifest, listOf(old)).discrepancies.single().copy(humanConfirmed = true)
        for (scans in listOf(listOf(old, latest), listOf(latest, old))) {
            val result = engine.verify("i", manifest, scans, listOf(reviewed))
            val mismatch = result.discrepancies.single { it.type == DiscrepancyType.QUANTITY_MISMATCH }
            assertFalse(mismatch.humanConfirmed)
            assertTrue(mismatch.details.contains("excess by 1"))
            assertEquals(listOf("old.jpg", "new.jpg"), mismatch.evidenceUris)
            assertEquals(5, result.totalVerifiedUnits)
        }
    }

    private val engine = VerificationEngine()
    private val refDate = LocalDate.of(2026, 12, 10)

    private fun baseManifest(items: List<InventoryItem>) = Manifest(
        id = "man-1",
        name = "Test Manifest",
        items = items,
        importedAt = Instant.now(),
        source = ManifestSource.CSV_IMPORT
    )

    @Test
    fun `detects missing, quantity mismatch, unexpected, and duplicate scan without blind count inflation`() {
        val manifest = baseManifest(
            listOf(
                InventoryItem("SKU-A", "Item A", "11111111", expectedQty = 5, observedQty = 3, imageUri = null, humanConfirmed = true),
                InventoryItem("SKU-B", "Item B", "22222222", expectedQty = 4, observedQty = 0, imageUri = null, humanConfirmed = true)
            )
        )
        val observations = listOf(
            // Repeated scans of same barcode SKU-A must flag DUPLICATE_SCAN without changing observedQty=3
            ScanObservation("obs-1", "insp-1", "11111111", null, "/tmp/1.jpg", "SKU-A", 3, Instant.now()),
            ScanObservation("obs-2", "insp-1", "11111111", null, "/tmp/2.jpg", "SKU-A", null, Instant.now(), isDuplicateScan = true),
            // Unknown item
            ScanObservation("obs-3", "insp-1", "99999999", null, "/tmp/3.jpg", null, null, Instant.now())
        )

        val res = engine.verify("insp-1", manifest, observations, options = VerificationOptions(referenceDate = refDate))
        val types = res.discrepancies.map { it.type }

        assertTrue(DiscrepancyType.QUANTITY_MISMATCH in types)
        assertTrue(DiscrepancyType.MISSING in types)
        assertTrue(DiscrepancyType.UNEXPECTED in types)
        assertTrue(DiscrepancyType.DUPLICATE_SCAN in types)

        val qtyMismatch = res.discrepancies.first { it.type == DiscrepancyType.QUANTITY_MISMATCH }
        assertEquals("5", qtyMismatch.expectedValue)
        assertEquals("3", qtyMismatch.observedValue)
    }

    @Test
    fun `detects batch mismatch and expiry issues plus unreadable evidence`() {
        val manifest = baseManifest(
            listOf(
                InventoryItem("SKU-C", "Reagent", "33333333", 2, 2, null, batchNumber = "LOT-90", expiryDate = "2027-01-15", humanConfirmed = true)
            )
        )
        val observations = listOf(
            ScanObservation(
                id = "obs-c1",
                inspectionId = "insp-2",
                barcode = "33333333",
                ocrText = "LOT-99 EXP 2026-11-01",
                imageUri = "/tmp/c1.jpg",
                confirmedSku = "SKU-C",
                confirmedQty = 2,
                timestamp = Instant.now(),
                extractedBatch = "LOT-99",
                extractedExpiry = "2026-11-01",
                qualityIssues = listOf(EvidenceQualityIssue.BLURRY_CAPTURE)
            )
        )

        val res = engine.verify("insp-2", manifest, observations, options = VerificationOptions(referenceDate = refDate))
        val types = res.discrepancies.map { it.type }

        assertTrue(DiscrepancyType.BATCH_MISMATCH in types)
        assertTrue(DiscrepancyType.EXPIRY_ISSUE in types)
        assertTrue(DiscrepancyType.UNREADABLE_LABEL in types)
    }

    @Test
    fun `requires manual physical count instead of assuming 1 on single barcode frame`() {
        val manifest = baseManifest(
            listOf(InventoryItem("SKU-D", "Carton", "44444444", expectedQty = 10, observedQty = null, imageUri = null))
        )
        val obs = listOf(
            ScanObservation("obs-d1", "insp-3", "44444444", "CARTON", "/tmp/d1.jpg", "SKU-D", null, Instant.now())
        )
        val res = engine.verify("insp-3", manifest, obs, options = VerificationOptions(referenceDate = refDate))
        assertTrue(res.discrepancies.any { it.type == DiscrepancyType.INSUFFICIENT_EVIDENCE && it.itemSku == "SKU-D" })
    }
}
