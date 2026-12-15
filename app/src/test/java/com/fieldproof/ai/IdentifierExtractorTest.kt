package com.fieldproof.ai

import com.fieldproof.ai.data.vision.IdentifierExtractor
import com.fieldproof.ai.domain.model.InventoryItem
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ManifestSource
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class IdentifierExtractorTest {
    @Test
    fun unknownBarcodeCannotBeOverriddenByNearbySkuText() {
        val result = IdentifierExtractor.extractAndMatch(listOf("5901234123457"), "SKU-001", manifest)
        assertNull(result.matchedItem)
        assertEquals("SKU-001", IdentifierExtractor.extractAndMatch(listOf("SKU-001"), null, manifest).matchedItem?.sku)
    }

    private val manifest = Manifest(
        id = "m-ext",
        name = "Ext Test",
        items = listOf(
            InventoryItem("SKU-001", "Scanner", "8901030895517", 4, null, null, "BATCH-S01", "2027-08-30"),
            InventoryItem("SKU-UPC", "UPC Carton", "012345678905", 8, null, null, null, null)
        ),
        importedAt = Instant.now(),
        source = ManifestSource.CSV_IMPORT
    )

    @Test
    fun `extracts barcode, batch, and normalized ISO expiry cleanly`() {
        val result = IdentifierExtractor.extractAndMatch(
            barcodes = listOf("8901030895517"),
            ocrText = "ITEM SKU-001\nBATCH: BATCH-S02\nEXP: 30/08/2027",
            manifest = manifest
        )
        assertNotNull(result.matchedItem)
        assertEquals("SKU-001", result.matchedItem!!.sku)
        assertEquals("BATCH-S02", result.batchNumber)
        assertEquals("2027-08-30", result.expiryDate)
        assertFalse(result.isAmbiguous)
    }

    @Test
    fun `matches UPC-A and 0-prefixed EAN-13 while preserving leading zeros`() {
        val ean13ScanOfUpca = IdentifierExtractor.extractAndMatch(
            barcodes = listOf("0012345678905"),
            ocrText = null,
            manifest = manifest
        )
        assertNotNull(ean13ScanOfUpca.matchedItem)
        assertEquals("SKU-UPC", ean13ScanOfUpca.matchedItem!!.sku)
        assertEquals("012345678905", ean13ScanOfUpca.matchedItem!!.barcode)
        assertEquals(8, ean13ScanOfUpca.matchedItem!!.expectedQty)
    }

    @Test
    fun `returns null matchedItem for unknown barcode`() {
        val unknown = IdentifierExtractor.extractAndMatch(
            barcodes = listOf("0009998887771"),
            ocrText = null,
            manifest = manifest
        )
        assertNull(unknown.matchedItem)
        assertFalse(unknown.isAmbiguous)
    }

    @Test
    fun `flags ambiguous recognition when multiple manifest barcodes appear`() {
        val twoItemManifest = manifest.copy(
            items = manifest.items + InventoryItem("SKU-002", "Label", "8901491101837", 10, null, null)
        )
        val result = IdentifierExtractor.extractAndMatch(
            barcodes = listOf("8901030895517", "8901491101837"),
            ocrText = null,
            manifest = twoItemManifest
        )
        assertNull(result.matchedItem)
        assertTrue(result.isAmbiguous)
    }
}
