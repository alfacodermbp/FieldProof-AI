package com.fieldproof.ai

import com.fieldproof.ai.data.local.CsvManifestParser
import com.fieldproof.ai.data.local.CsvParseResult
import com.fieldproof.ai.data.local.SampleDatasetProvider
import org.junit.Assert.*
import org.junit.Test

class CsvManifestParserTest {
    @Test
    fun rejectsEquivalentIdentifiersAndUnrepresentableCounts() {
        val header = "sku,product_name,barcode,expected_quantity\n"
        for (rows in listOf("X,A,036000291452,1\nY,B,0036000291452,1", "X,A,0123,1000000")) {
            assertTrue(CsvManifestParser.parse("demo", header + rows) is CsvParseResult.Failure)
        }
    }

    @Test
    fun `parses valid CSV with batch and expiry`() {
        val csv = """
            sku,product_name,barcode,expected_quantity,batch_number,expiry_date
            SKU-100,"Sensor Module, Rev 2",8901030895517,12,B-09,2027-05-01
            SKU-200,Thermal Ribbon,8901491101837,5,,
        """.trimIndent()

        val result = CsvManifestParser.parse("inbound.csv", csv)
        assertTrue(result is CsvParseResult.Success)
        val manifest = (result as CsvParseResult.Success).manifest
        assertEquals(2, manifest.items.size)
        assertEquals("Sensor Module, Rev 2", manifest.items[0].name)
        assertEquals(12, manifest.items[0].expectedQty)
        assertEquals("B-09", manifest.items[0].batchNumber)
        assertEquals("2027-05-01", manifest.items[0].expiryDate)
        assertNull(manifest.items[1].batchNumber)
    }

    @Test
    fun `validates explicit EAN-13 and UPC-A check digits without rejecting Code-128 or QR`() {
        val validCsv = """
            sku,product_name,barcode,barcode_format,expected_quantity
            S1,Scanner,8901030895517,EAN-13,4
            S2,UPC Carton,012345678905,UPC-A,6
            S3,Custom Bin Label,BIN-A12-QR-99,QR,3
            S4,Internal Code 128,WH-2026-XYZ,CODE-128,2
        """.trimIndent()
        assertTrue(CsvManifestParser.parse("valid_formats.csv", validCsv) is CsvParseResult.Success)

        val badChecksumCsv = """
            sku,product_name,barcode,barcode_format,expected_quantity
            S1,Bad EAN,8901030895512,EAN-13,4
            S2,Bad UPC,012345678900,UPC-A,5
        """.trimIndent()
        val failResult = CsvManifestParser.parse("bad_checksum.csv", badChecksumCsv)
        assertTrue(failResult is CsvParseResult.Failure)
        val errors = (failResult as CsvParseResult.Failure).errors
        assertEquals(2, errors.size)
        assertTrue(errors.all { it.field == "barcode" && it.message.contains("checksum", ignoreCase = true) })
    }

    @Test
    fun `sample dataset barcodes all satisfy GS1 EAN-13 check digits`() {
        val sample = SampleDatasetProvider.buildSampleManifest()
        sample.items.forEach { item ->
            assertTrue("Expected valid EAN-13 for ${item.sku}: ${item.barcode}", CsvManifestParser.isValidEan13(item.barcode!!))
        }
    }

    @Test
    fun `rejects negative quantity and duplicate SKU or barcode`() {
        val csv = """
            sku,product_name,barcode,expected_quantity
            SKU-1,Widget A,12345678,-2
            SKU-1,Widget B,12345678,4
        """.trimIndent()

        val result = CsvManifestParser.parse("bad.csv", csv)
        assertTrue(result is CsvParseResult.Failure)
        val errors = (result as CsvParseResult.Failure).errors
        assertTrue(errors.any { it.field == "expected_quantity" })
        assertTrue(errors.any { it.field == "sku" })
        assertTrue(errors.any { it.field == "barcode" })
    }

    @Test
    fun `rejects unsupported headers cleanly`() {
        val csv = """
            sku,product_name,expected_quantity,unauthorized_col
            SKU-1,Item,5,foo
        """.trimIndent()

        val result = CsvManifestParser.parse("bad_header.csv", csv)
        assertTrue(result is CsvParseResult.Failure)
        assertTrue((result as CsvParseResult.Failure).summaryMessage().contains("Unsupported column"))
    }
}
