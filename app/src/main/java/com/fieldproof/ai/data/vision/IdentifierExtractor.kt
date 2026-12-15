package com.fieldproof.ai.data.vision

import com.fieldproof.ai.domain.model.InventoryItem
import com.fieldproof.ai.domain.model.Manifest
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class ExtractedLabelFields(
    val candidateIdentifiers: List<String>,
    val batchNumber: String?,
    val expiryDate: String?,
    val matchedItem: InventoryItem?,
    val isAmbiguous: Boolean
)

/**
 * Extracts structured identifiers, batch numbers, and expiry dates from barcode + OCR text
 * and validates them against the imported manifest without guessing.
 */
object IdentifierExtractor {

    private val SKU_OR_CODE_REGEX = Regex("""\b([A-Z0-9]{2,6}[-_][A-Z0-9]{2,8}|[0-9]{8,14})\b""")
    private val BATCH_REGEX = Regex("""(?i)\b(?:batch|lot|b\.?no\.?|lot\s*no\.?)[:\s#-]*([A-Z0-9][A-Z0-9\-_/]{1,20})\b""")
    private val EXPIRY_LABEL_REGEX = Regex("""(?i)\b(?:exp(?:iry)?|best\s*before|bb|use\s*by)[:\s#-]*([0-9]{2,4}[-/][0-9]{2}(?:[-/][0-9]{2,4})?)\b""")
    private val ISO_DATE_REGEX = Regex("""\b(20[2-3][0-9]-[01][0-9]-[0-3][0-9])\b""")

    fun extractAndMatch(
        barcodes: List<String>,
        ocrText: String?,
        manifest: Manifest?
    ): ExtractedLabelFields {
        val normalizedBarcodes = barcodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val text = ocrText.orEmpty()

        val ocrIds = SKU_OR_CODE_REGEX.findAll(text.uppercase())
            .map { it.groupValues[1] }
            .distinct()
            .toList()

        val batch = BATCH_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()?.uppercase()
        val rawExpiry = EXPIRY_LABEL_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
            ?: ISO_DATE_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
        val normalizedExpiry = rawExpiry?.let { normalizeDateOrNull(it) }

        val allCandidates = (normalizedBarcodes + ocrIds).distinct()
        if (manifest == null) {
            return ExtractedLabelFields(
                candidateIdentifiers = allCandidates,
                batchNumber = batch,
                expiryDate = normalizedExpiry,
                matchedItem = null,
                isAmbiguous = normalizedBarcodes.size > 1
            )
        }

        // Barcode match first (preserving leading zeros + UPC-A <-> EAN-13 zero-prefix equivalence)
        val barcodeMatches = manifest.items.filter { item ->
            !item.barcode.isNullOrBlank() &&
                normalizedBarcodes.any { scanned -> barcodesMatch(scanned, item.barcode) }
        }
        if (barcodeMatches.size == 1) {
            return ExtractedLabelFields(
                candidateIdentifiers = allCandidates,
                batchNumber = batch,
                expiryDate = normalizedExpiry,
                matchedItem = barcodeMatches.first(),
                isAmbiguous = normalizedBarcodes.size > 1
            )
        }
        if (barcodeMatches.size > 1) {
            return ExtractedLabelFields(allCandidates, batch, normalizedExpiry, null, isAmbiguous = true)
        }

        // Also allow Code-128 / QR barcode encoding the SKU directly
        val barcodeAsSkuMatches = manifest.items.filter { item ->
            normalizedBarcodes.any { scanned -> scanned.equals(item.sku.trim(), ignoreCase = true) }
        }
        if (barcodeAsSkuMatches.size == 1) {
            return ExtractedLabelFields(
                candidateIdentifiers = allCandidates,
                batchNumber = batch,
                expiryDate = normalizedExpiry,
                matchedItem = barcodeAsSkuMatches.first(),
                isAmbiguous = normalizedBarcodes.size > 1
            )
        }

        // An unknown barcode must not be silently reassigned from surrounding OCR.
        if (normalizedBarcodes.isNotEmpty()) {
            return ExtractedLabelFields(allCandidates, batch, normalizedExpiry, null, normalizedBarcodes.size > 1)
        }
        // Fallback SKU match from OCR text
        val skuMatches = manifest.items.filter { item ->
            ocrIds.any { it.equals(item.sku.trim(), ignoreCase = true) }
        }
        return when (skuMatches.size) {
            1 -> ExtractedLabelFields(allCandidates, batch, normalizedExpiry, skuMatches.first(), isAmbiguous = false)
            0 -> ExtractedLabelFields(allCandidates, batch, normalizedExpiry, null, isAmbiguous = false)
            else -> ExtractedLabelFields(allCandidates, batch, normalizedExpiry, null, isAmbiguous = true)
        }
    }

    /**
     * Returns canonical string variants of a barcode while strictly preserving leading zeros
     * and supporting 12-digit UPC-A <-> 13-digit leading-zero EAN-13 equivalence.
     */
    fun barcodeVariants(raw: String?): Set<String> {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return emptySet()
        val variants = linkedSetOf(clean, clean.uppercase())
        if (clean.all { it.isDigit() }) {
            if (clean.length == 12) {
                variants += "0$clean"
            } else if (clean.length == 13 && clean.startsWith('0')) {
                variants += clean.substring(1)
            }
        }
        return variants
    }

    fun barcodesMatch(a: String?, b: String?): Boolean {
        val va = barcodeVariants(a)
        if (va.isEmpty()) return false
        val vb = barcodeVariants(b)
        return va.any { it in vb }
    }

    /**
     * Normalizes unambiguously readable date formats into ISO-8601 `yyyy-MM-dd`.
     * Returns null if a date cannot be reliably interpreted (no guessing).
     */
    fun normalizeDateOrNull(raw: String): String? {
        val cleaned = raw.trim().replace('/', '-')
        // yyyy-MM-dd
        runCatching { return LocalDate.parse(cleaned, DateTimeFormatter.ISO_LOCAL_DATE).toString() }
        // dd-MM-yyyy (only unambiguous if first part > 12 or explicit 4-digit year)
        val dmy = Regex("""^(\d{2})-(\d{2})-(\d{4})$""").matchEntire(cleaned)
        if (dmy != null) {
            val d = dmy.groupValues[1].toInt()
            val m = dmy.groupValues[2].toInt()
            val y = dmy.groupValues[3].toInt()
            if (m in 1..12 && d in 1..31) {
                runCatching { return LocalDate.of(y, m, d).toString() }
            }
        }
        // MM-yyyy or yyyy-MM -> end of month
        val ym = Regex("""^(\d{4})-(\d{2})$""").matchEntire(cleaned)
        if (ym != null) {
            val y = ym.groupValues[1].toInt()
            val m = ym.groupValues[2].toInt()
            if (m in 1..12) return YearMonth.of(y, m).atEndOfMonth().toString()
        }
        val my = Regex("""^(\d{2})-(\d{4})$""").matchEntire(cleaned)
        if (my != null) {
            val m = my.groupValues[1].toInt()
            val y = my.groupValues[2].toInt()
            if (m in 1..12) return YearMonth.of(y, m).atEndOfMonth().toString()
        }
        return null
    }
}
