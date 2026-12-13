package com.fieldproof.ai

import com.fieldproof.ai.data.local.CsvManifestParser
import com.fieldproof.ai.data.local.CsvParseResult
import org.junit.Assert.*
import org.junit.Test

class CsvManifestParserTest {

    @Test
    fun `parses valid CSV with batch and expiry`() {
        val csv = """
            sku,product_name,barcode,expected_quantity,batch_number,expiry_date
            SKU-100,"Sensor Module, Rev 2",8901111222233,12,B-09,2027-05-01
            SKU-200,Thermal Ribbon,8901111222240,5,,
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
