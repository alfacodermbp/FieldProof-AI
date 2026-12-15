package com.fieldproof.ai.data.local

import com.fieldproof.ai.domain.model.CsvValidationIssue
import com.fieldproof.ai.domain.model.InventoryItem
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ManifestSource
import java.time.Instant
import java.util.UUID

sealed class CsvParseResult {
    data class Success(val manifest: Manifest, val warnings: List<CsvValidationIssue> = emptyList()) : CsvParseResult()
    data class Failure(val errors: List<CsvValidationIssue>) : CsvParseResult() {
        fun summaryMessage(): String = errors.take(4).joinToString("\n") {
            if (it.rowNumber > 0) "Row ${it.rowNumber} (${it.field}): ${it.message}" else "${it.field}: ${it.message}"
        }
    }
}

/**
 * Validates and parses inventory CSV manifests with strict input limits,
 * RFC-4180 quote handling, duplicate identifier checks, and negative quantity guards.
 */
object CsvManifestParser {
    const val MAX_CSV_BYTES = 2 * 1024 * 1024 // 2 MB
    const val MAX_ROWS = 5_000

    private val SUPPORTED_HEADERS = mapOf(
        "sku" to "sku",
        "item_sku" to "sku",
        "product_name" to "name",
        "name" to "name",
        "product" to "name",
        "barcode" to "barcode",
        "ean" to "barcode",
        "upc" to "barcode",
        "expected_quantity" to "expected_qty",
        "expected_qty" to "expected_qty",
        "qty" to "expected_qty",
        "quantity" to "expected_qty",
        "batch_number" to "batch_number",
        "batch" to "batch_number",
        "lot" to "batch_number",
        "expiry_date" to "expiry_date",
        "expiry" to "expiry_date",
        "exp_date" to "expiry_date",
        "barcode_format" to "barcode_format",
        "format" to "barcode_format"
    )

    private val REQUIRED_CANONICAL = setOf("sku", "name", "expected_qty")

    fun parse(manifestName: String, rawCsv: String, source: ManifestSource = ManifestSource.CSV_IMPORT): CsvParseResult {
        if (rawCsv.toByteArray(Charsets.UTF_8).size > MAX_CSV_BYTES) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "file", "CSV exceeds 2 MB size limit.")))
        }

        val cleaned = rawCsv.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "file", "CSV file is empty.")))
        }

        val lines = splitCsvRecords(cleaned)
        if (lines.size < 2) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "file", "CSV must contain a header row and at least one item row.")))
        }
        if (lines.size - 1 > MAX_ROWS) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "file", "CSV exceeds $MAX_ROWS row limit.")))
        }

        val headerTokens = parseCsvLine(lines.first())
        val errors = mutableListOf<CsvValidationIssue>()
        val columnIndexByCanonical = mutableMapOf<String, Int>()

        headerTokens.forEachIndexed { idx, rawHeader ->
            val key = rawHeader.trim().lowercase().replace(' ', '_')
            val canonical = SUPPORTED_HEADERS[key]
            if (canonical == null) {
                errors += CsvValidationIssue(1, rawHeader.trim(), "Unsupported column '$rawHeader'. Supported: sku, product_name, barcode, expected_quantity, batch_number, expiry_date.")
            } else if (canonical in columnIndexByCanonical) {
                errors += CsvValidationIssue(1, rawHeader.trim(), "Duplicate header mapping for '$canonical'.")
            } else {
                columnIndexByCanonical[canonical] = idx
            }
        }

        for (req in REQUIRED_CANONICAL) {
            if (req !in columnIndexByCanonical) {
                errors += CsvValidationIssue(1, req, "Missing required column '$req'.")
            }
        }
        if (errors.isNotEmpty()) {
            return CsvParseResult.Failure(errors)
        }

        val items = mutableListOf<InventoryItem>()
        val seenSkus = mutableSetOf<String>()
        val seenBarcodes = mutableSetOf<String>()

        for (i in 1 until lines.size) {
            val rowNum = i + 1
            val line = lines[i]
            if (line.isBlank()) continue
            val fields = parseCsvLine(line)
            if (fields.size != headerTokens.size) {
                errors += CsvValidationIssue(rowNum, "row", "Malformed row: expected ${headerTokens.size} columns but found ${fields.size}.")
                continue
            }

            fun field(canonical: String): String? =
                columnIndexByCanonical[canonical]?.let { idx -> fields.getOrNull(idx)?.trim() }?.takeIf { it.isNotEmpty() }

            val sku = field("sku")
            val name = field("name")
            val barcode = field("barcode")
            val barcodeFormat = field("barcode_format")
            val qtyRaw = field("expected_qty")
            val batch = field("batch_number")
            val expiry = field("expiry_date")

            var rowValid = true
            if (sku == null) {
                errors += CsvValidationIssue(rowNum, "sku", "SKU cannot be blank.")
                rowValid = false
            } else {
                val skuNorm = sku.uppercase()
                if (!seenSkus.add(skuNorm)) {
                    errors += CsvValidationIssue(rowNum, "sku", "Duplicate SKU '$sku'.")
                    rowValid = false
                }
            }
            if (name == null) {
                errors += CsvValidationIssue(rowNum, "product_name", "Product name cannot be blank for SKU '${sku ?: "?"}'.")
                rowValid = false
            }
            val qty = qtyRaw?.toIntOrNull()
            if (qty == null) {
                errors += CsvValidationIssue(rowNum, "expected_quantity", "Expected quantity '$qtyRaw' must be a valid integer.")
                rowValid = false
            } else if (qty > 999_999) {
                errors += CsvValidationIssue(rowNum, "expected_quantity", "Quantity exceeds the six-digit count limit.")
                rowValid = false
            } else if (qty < 0) {
                errors += CsvValidationIssue(rowNum, "expected_quantity", "Negative quantity ($qty) is not allowed for SKU '${sku ?: "?"}'.")
                rowValid = false
            }
            val barcodeKey = barcode?.let {
                if (it.length == 13 && it.startsWith('0') && it.all(Char::isDigit)) it.drop(1) else it.uppercase()
            }
            if (barcodeKey != null && !seenBarcodes.add(barcodeKey)) {
                errors += CsvValidationIssue(rowNum, "barcode", "Duplicate barcode '$barcode'.")
                rowValid = false
            }
            if (barcode != null && !barcodeFormat.isNullOrBlank()) {
                val fmtError = validateDeclaredBarcodeChecksum(barcode, barcodeFormat)
                if (fmtError != null) {
                    errors += CsvValidationIssue(rowNum, "barcode", fmtError)
                    rowValid = false
                }
            }

            if (rowValid && sku != null && name != null && qty != null) {
                items += InventoryItem(
                    sku = sku,
                    name = name,
                    barcode = barcode,
                    expectedQty = qty,
                    observedQty = null,
                    imageUri = null,
                    batchNumber = batch,
                    expiryDate = expiry
                )
            }
        }

        if (errors.isNotEmpty()) {
            return CsvParseResult.Failure(errors)
        }
        if (items.sumOf { it.expectedQty.toLong() } > Int.MAX_VALUE) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "expected_quantity", "Total quantity exceeds supported range.")))
        }
        if (items.isEmpty()) {
            return CsvParseResult.Failure(listOf(CsvValidationIssue(0, "rows", "No valid inventory rows found.")))
        }

        return CsvParseResult.Success(
            Manifest(
                id = "manifest-${UUID.randomUUID()}",
                name = manifestName.ifBlank { "Imported CSV Manifest" },
                items = items,
                importedAt = Instant.now(),
                source = source
            )
        )
    }

    private fun splitCsvRecords(raw: String): List<String> {
        val records = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when (c) {
                '"' -> {
                    inQuotes = !inQuotes
                    sb.append(c)
                }
                '\r' -> {
                    if (!inQuotes) {
                        if (i + 1 < raw.length && raw[i + 1] == '\n') i++
                        records += sb.toString()
                        sb.clear()
                    } else {
                        sb.append(c)
                    }
                }
                '\n' -> {
                    if (!inQuotes) {
                        records += sb.toString()
                        sb.clear()
                    } else {
                        sb.append(c)
                    }
                }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty()) records += sb.toString()
        return records
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (c == ',' && !inQuotes) {
                out += cur.toString()
                cur.clear()
            } else {
                cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }

    /**
     * Validates GS1 check digits only when [barcodeFormat] explicitly declares `EAN-13`/`EAN13`
     * or `UPC-A`/`UPCA`. Arbitrary SKU, QR, or Code 128 identifiers pass unmodified.
     */
    private fun validateDeclaredBarcodeChecksum(barcode: String, barcodeFormat: String?): String? {
        val normFormat = barcodeFormat?.trim()?.uppercase()?.replace("-", "")?.replace("_", "")
        if (normFormat.isNullOrBlank()) return null
        return when (normFormat) {
            "EAN13" -> if (isValidEan13(barcode)) null else "Invalid EAN-13 checksum (check digit): '$barcode'"
            "UPCA" -> if (isValidUpcA(barcode)) null else "Invalid UPC-A checksum (check digit): '$barcode'"
            else -> null
        }
    }

    fun isValidEan13(code: String): Boolean = isValidGtinCheckDigit(code, 13)

    fun isValidUpcA(code: String): Boolean = isValidGtinCheckDigit(code, 12)

    private fun isValidGtinCheckDigit(code: String, expectedLength: Int): Boolean {
        if (code.length != expectedLength || !code.all { it.isDigit() }) return false
        var weightedSum = 0
        // Iterate digits excluding the trailing check digit from right to left (odd positions weight 3).
        for (offsetFromRight in 1 until expectedLength) {
            val digit = code[expectedLength - 1 - offsetFromRight] - '0'
            val weight = if (offsetFromRight % 2 == 1) 3 else 1
            weightedSum += digit * weight
        }
        val expectedCheck = (10 - (weightedSum % 10)) % 10
        return (code.last() - '0') == expectedCheck
    }
}
