package com.fieldproof.ai.domain.verification

import com.fieldproof.ai.domain.model.ConfirmationStatus
import com.fieldproof.ai.domain.model.Discrepancy
import com.fieldproof.ai.domain.model.DiscrepancySeverity
import com.fieldproof.ai.domain.model.DiscrepancyType
import com.fieldproof.ai.domain.model.EvidenceQualityIssue
import com.fieldproof.ai.domain.model.InventoryItem
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ScanObservation
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs

data class VerificationOptions(
    val treatUnscannedAsMissing: Boolean = false,
    val expiryWarningDays: Long = 30L,
    val referenceDate: LocalDate = LocalDate.now()
)

data class VerificationResult(
    val discrepancies: List<Discrepancy>,
    val totalExpectedUnits: Int,
    val totalVerifiedUnits: Int,
    val verifiedSkuCount: Int,
    val totalSkuCount: Int,
    val coveragePercent: Float
)

/**
 * Deterministic verification engine independent of any language model.
 * Computes factual inventory discrepancies from manifest expectations, deduplicated
 * scan observations, and explicit human confirmations.
 */
class VerificationEngine {

    fun verify(
        inspectionId: String,
        manifest: Manifest?,
        observations: List<ScanObservation>,
        existingDiscrepancies: List<Discrepancy> = emptyList(),
        options: VerificationOptions = VerificationOptions()
    ): VerificationResult {
        val now = Instant.now()
        val existingById = existingDiscrepancies.associateBy { it.id }
        val discrepancies = mutableListOf<Discrepancy>()

        fun makeDiscrepancy(
            type: DiscrepancyType,
            severity: DiscrepancySeverity,
            itemSku: String?,
            suffix: String,
            details: String,
            evidenceUris: List<String>,
            recommendedAction: String,
            expectedValue: String?,
            observedValue: String?,
            requiresHumanConfirmation: Boolean = true
        ): Discrepancy {
            val id = buildDeterministicId(inspectionId, type, itemSku, suffix)
            val previous = existingById[id]?.takeIf {
                it.expectedValue == expectedValue && it.observedValue == observedValue &&
                    it.evidenceUris == evidenceUris.distinct()
            }
            return Discrepancy(
                id = id,
                inspectionId = inspectionId,
                type = type,
                severity = severity,
                itemSku = itemSku,
                details = details,
                evidenceUris = evidenceUris.distinct(),
                recommendedAction = recommendedAction,
                requiresHumanConfirmation = requiresHumanConfirmation,
                humanConfirmed = previous?.humanConfirmed ?: false,
                detectedAt = previous?.detectedAt ?: now,
                expectedValue = expectedValue,
                observedValue = observedValue,
                reason = details,
                confirmationStatus = previous?.confirmationStatus ?: ConfirmationStatus.PENDING
            )
        }

        if (manifest == null) {
            val obsWithIds = observations.filter { !it.barcode.isNullOrBlank() || !it.confirmedSku.isNullOrBlank() }
            obsWithIds.groupBy { (it.confirmedSku ?: it.barcode ?: it.id).trim() }
                .forEach { (key, group) ->
                    discrepancies += makeDiscrepancy(
                        type = DiscrepancyType.UNEXPECTED,
                        severity = DiscrepancySeverity.WARNING,
                        itemSku = key,
                        suffix = "no-manifest",
                        details = "Scanned identifier '$key' without an imported manifest to validate against.",
                        evidenceUris = group.mapNotNull { it.imageUri },
                        recommendedAction = "Import the expected manifest CSV before continuing or quarantine unrecognized stock.",
                        expectedValue = "Manifest loaded",
                        observedValue = key
                    )
                }
            return VerificationResult(
                discrepancies = discrepancies,
                totalExpectedUnits = 0,
                totalVerifiedUnits = 0,
                verifiedSkuCount = 0,
                totalSkuCount = 0,
                coveragePercent = 0f
            )
        }

        val itemsBySku = manifest.items.associateBy { it.sku.trim().uppercase() }
        val itemsByBarcode = buildMap<String, InventoryItem> {
            manifest.items.forEach { item ->
                val rawBc = item.barcode?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                put(rawBc, item)
                if (rawBc.all { it.isDigit() }) {
                    if (rawBc.length == 12) put("0$rawBc", item)
                    if (rawBc.length == 13 && rawBc.startsWith('0')) put(rawBc.substring(1), item)
                }
            }
        }

        val matchedObservations = mutableMapOf<String, MutableList<ScanObservation>>()
        val unmatchedWithIdentifier = mutableListOf<ScanObservation>()
        val ambiguousUnmatched = mutableListOf<ScanObservation>()

        for (obs in observations.sortedBy { it.timestamp }) {
            val matchedItem = obs.confirmedSku?.trim()?.uppercase()?.let { itemsBySku[it] }
                ?: obs.barcode?.takeIf { obs.confirmedSku.isNullOrBlank() }?.trim()?.let { bc ->
                    itemsByBarcode[bc] ?: itemsBySku[bc.uppercase()] ?: if (bc.all { it.isDigit() } && bc.length == 12) {
                        itemsByBarcode["0$bc"]
                    } else if (bc.all { it.isDigit() } && bc.length == 13 && bc.startsWith('0')) {
                        itemsByBarcode[bc.substring(1)]
                    } else null
                }
            if (matchedItem != null) {
                matchedObservations.getOrPut(matchedItem.sku) { mutableListOf() }.add(obs)
            } else if (!obs.barcode.isNullOrBlank() || !obs.confirmedSku.isNullOrBlank()) {
                unmatchedWithIdentifier += obs
            } else if (obs.qualityIssues.isNotEmpty() || obs.requiresManualConfirmation) {
                ambiguousUnmatched += obs
            }
        }

        val uninspectedSkus = mutableListOf<String>()
        var totalVerifiedUnits = 0
        var verifiedSkuCount = 0

        for (item in manifest.items) {
            val itemObs = matchedObservations[item.sku].orEmpty()
            val evidenceUris = buildList {
                item.imageUri?.let { add(it) }
                itemObs.mapNotNull { it.imageUri }.forEach { add(it) }
            }.distinct()

            val effectiveObservedQty: Int? = item.observedQty
                ?: itemObs.lastOrNull { it.confirmedQty != null }?.confirmedQty

            // Duplicate barcode scan detection without blind stock inflation
            val barcodeGroups = itemObs
                .filter { !it.barcode.isNullOrBlank() }
                .groupBy { it.barcode!!.trim() }
            val hasDuplicates = itemObs.any { it.isDuplicateScan } || barcodeGroups.values.any { it.size > 1 }
            if (hasDuplicates) {
                val dupCount = barcodeGroups.values.maxOfOrNull { it.size } ?: itemObs.size
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.DUPLICATE_SCAN,
                    severity = DiscrepancySeverity.INFO,
                    itemSku = item.sku,
                    suffix = "dup",
                    details = "Barcode for ${item.sku} was scanned $dupCount times. Duplicate scans are deduplicated and do not increment physical stock count.",
                    evidenceUris = evidenceUris,
                    recommendedAction = "Confirm physical unit count manually rather than re-scanning the same label.",
                    expectedValue = "1 unique observation per bin check",
                    observedValue = "$dupCount barcode scans recorded",
                    requiresHumanConfirmation = false
                )
            }

            // Evidence quality & unreadable label checks
            val cleanObs = itemObs.filter {
                EvidenceQualityIssue.BLURRY_CAPTURE !in it.qualityIssues &&
                    EvidenceQualityIssue.LOW_LIGHT !in it.qualityIssues &&
                    EvidenceQualityIssue.UNREADABLE_TEXT !in it.qualityIssues
            }
            if (itemObs.isNotEmpty() && cleanObs.isEmpty()) {
                val issues = itemObs.flatMap { it.qualityIssues }.distinct().joinToString(", ") { it.name }
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.UNREADABLE_LABEL,
                    severity = DiscrepancySeverity.WARNING,
                    itemSku = item.sku,
                    suffix = "quality",
                    details = "Captured evidence for ${item.sku} failed quality checks ($issues). Retake photo in clear lighting.",
                    evidenceUris = evidenceUris,
                    recommendedAction = "Hold camera steady with torch enabled if needed and capture another sharp label frame.",
                    expectedValue = "Sharp, readable label evidence",
                    observedValue = issues
                )
            }

            // Physical count / presence checks
            when {
                effectiveObservedQty == 0 && item.expectedQty > 0 -> {
                    discrepancies += makeDiscrepancy(
                        type = DiscrepancyType.MISSING,
                        severity = DiscrepancySeverity.CRITICAL,
                        itemSku = item.sku,
                        suffix = "missing",
                        details = "${item.name} (${item.sku}) has observed count 0 against expected ${item.expectedQty}.",
                        evidenceUris = evidenceUris,
                        recommendedAction = "Re-check storage bin, staging pallet, and receiving dock; escalate missing stock if unlocated.",
                        expectedValue = item.expectedQty.toString(),
                        observedValue = "0"
                    )
                }

                effectiveObservedQty == null && itemObs.isEmpty() -> {
                    if (options.treatUnscannedAsMissing && item.expectedQty > 0) {
                        discrepancies += makeDiscrepancy(
                            type = DiscrepancyType.MISSING,
                            severity = DiscrepancySeverity.CRITICAL,
                            itemSku = item.sku,
                            suffix = "unscanned-missing",
                            details = "No scan observation or physical count was recorded for ${item.name} (${item.sku}).",
                            evidenceUris = evidenceUris,
                            recommendedAction = "Locate ${item.sku} and capture barcode + physical count or confirm as missing.",
                            expectedValue = item.expectedQty.toString(),
                            observedValue = "0 (not observed)"
                        )
                    } else {
                        uninspectedSkus += item.sku
                    }
                }

                effectiveObservedQty == null && itemObs.isNotEmpty() -> {
                    discrepancies += makeDiscrepancy(
                        type = DiscrepancyType.INSUFFICIENT_EVIDENCE,
                        severity = DiscrepancySeverity.WARNING,
                        itemSku = item.sku,
                        suffix = "qty-unconfirmed",
                        details = "Barcode scanned for ${item.sku}, but physical unit quantity has not been confirmed.",
                        evidenceUris = evidenceUris,
                        recommendedAction = "Physically count units in the bin and confirm observed quantity on the inventory or camera sheet.",
                        expectedValue = "${item.expectedQty} units (confirmed)",
                        observedValue = "Barcode observed, quantity unconfirmed"
                    )
                }

                effectiveObservedQty != null -> {
                    totalVerifiedUnits += effectiveObservedQty.coerceAtMost(item.expectedQty)
                    if (effectiveObservedQty != item.expectedQty) {
                        val delta = abs(item.expectedQty - effectiveObservedQty)
                        val severity = if (effectiveObservedQty == 0 || delta >= 5 || delta * 5 >= item.expectedQty) {
                            DiscrepancySeverity.CRITICAL
                        } else {
                            DiscrepancySeverity.WARNING
                        }
                        discrepancies += makeDiscrepancy(
                            type = DiscrepancyType.QUANTITY_MISMATCH,
                            severity = severity,
                            itemSku = item.sku,
                            suffix = "qty",
                            details = "${item.name} (${item.sku}) quantity mismatch (${if (effectiveObservedQty < item.expectedQty) "short" else "excess"} by $delta): expected ${item.expectedQty}, observed $effectiveObservedQty.",
                            evidenceUris = evidenceUris,
                            recommendedAction = "Perform a second independent bin count and capture photographic proof of remaining stock.",
                            expectedValue = item.expectedQty.toString(),
                            observedValue = effectiveObservedQty.toString()
                        )
                    } else if (item.humanConfirmed || cleanObs.isNotEmpty()) {
                        verifiedSkuCount += 1
                    }
                }
            }

            // Batch mismatch detection
            val observedBatch = itemObs.lastOrNull { !it.extractedBatch.isNullOrBlank() }?.extractedBatch?.trim()
            if (!item.batchNumber.isNullOrBlank() && !observedBatch.isNullOrBlank() &&
                !item.batchNumber.trim().equals(observedBatch, ignoreCase = true)
            ) {
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.BATCH_MISMATCH,
                    severity = DiscrepancySeverity.CRITICAL,
                    itemSku = item.sku,
                    suffix = "batch",
                    details = "Batch mismatch on ${item.sku}: manifest expects '${item.batchNumber}', label OCR extracted '$observedBatch'.",
                    evidenceUris = evidenceUris,
                    recommendedAction = "Verify printed lot/batch code visually and quarantine mismatched batch until QA sign-off.",
                    expectedValue = item.batchNumber,
                    observedValue = observedBatch
                )
            }

            // Expiry detection when dates can be reliably interpreted
            val observedExpiryRaw = itemObs.lastOrNull { !it.extractedExpiry.isNullOrBlank() }?.extractedExpiry?.trim()
            val expectedExpiryParsed = parseReliableExpiryDate(item.expiryDate)
            val observedExpiryParsed = parseReliableExpiryDate(observedExpiryRaw)

            if (expectedExpiryParsed != null && observedExpiryParsed != null && expectedExpiryParsed != observedExpiryParsed) {
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.EXPIRY_ISSUE,
                    severity = DiscrepancySeverity.WARNING,
                    itemSku = item.sku,
                    suffix = "expiry-mismatch",
                    details = "Expiry date on ${item.sku} label ($observedExpiryRaw) differs from manifest (${item.expiryDate}).",
                    evidenceUris = evidenceUris,
                    recommendedAction = "Verify printed expiry date on carton label and update batch/expiry record with supervisor approval.",
                    expectedValue = item.expiryDate,
                    observedValue = observedExpiryRaw
                )
            }

            val effectiveExpiryDate = observedExpiryParsed ?: expectedExpiryParsed
            val effectiveExpiryRaw = observedExpiryRaw ?: item.expiryDate
            if (effectiveExpiryDate != null && (itemObs.isNotEmpty() || effectiveObservedQty != null)) {
                val threshold = options.referenceDate.plusDays(options.expiryWarningDays)
                if (effectiveExpiryDate.isBefore(options.referenceDate)) {
                    discrepancies += makeDiscrepancy(
                        type = DiscrepancyType.EXPIRY_ISSUE,
                        severity = DiscrepancySeverity.CRITICAL,
                        itemSku = item.sku,
                        suffix = "expired",
                        details = "Expired stock detected for ${item.sku} (expiry $effectiveExpiryRaw < ${options.referenceDate}).",
                        evidenceUris = evidenceUris,
                        recommendedAction = "Segregate expired units immediately in quarantine zone and block release.",
                        expectedValue = "Expiry >= ${options.referenceDate}",
                        observedValue = effectiveExpiryRaw
                    )
                } else if (!effectiveExpiryDate.isAfter(threshold)) {
                    discrepancies += makeDiscrepancy(
                        type = DiscrepancyType.EXPIRY_ISSUE,
                        severity = DiscrepancySeverity.WARNING,
                        itemSku = item.sku,
                        suffix = "near-expiry",
                        details = "Near-expiry stock detected for ${item.sku} ($effectiveExpiryRaw within ${options.expiryWarningDays} days).",
                        evidenceUris = evidenceUris,
                        recommendedAction = "Prioritize FEFO dispatch or confirm shelf-life acceptability against SOP.",
                        expectedValue = "> $threshold",
                        observedValue = effectiveExpiryRaw
                    )
                }
            }

            // Suspected packaging damage (human-confirmed / flagged)
            if (item.suspectedDamage || itemObs.any { it.suspectedDamage }) {
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.SUSPECTED_DAMAGE,
                    severity = DiscrepancySeverity.CRITICAL,
                    itemSku = item.sku,
                    suffix = "damage",
                    details = "Suspected packaging or product damage flagged on ${item.name} (${item.sku}).",
                    evidenceUris = evidenceUris,
                    recommendedAction = "Quarantine affected units, attach clear close-up damage photos, and record supervisor disposition.",
                    expectedValue = "Intact packaging",
                    observedValue = "Damaged / compromised unit flagged"
                )
            }
        }

        // Unexpected scanned barcodes / SKUs not present on manifest
        unmatchedWithIdentifier
            .groupBy { (it.confirmedSku ?: it.barcode ?: it.id).trim() }
            .forEach { (identifier, obsGroup) ->
                discrepancies += makeDiscrepancy(
                    type = DiscrepancyType.UNEXPECTED,
                    severity = DiscrepancySeverity.WARNING,
                    itemSku = identifier,
                    suffix = "unexpected",
                    details = "Observed identifier '$identifier' is not present in manifest '${manifest.name}'.",
                    evidenceUris = obsGroup.mapNotNull { it.imageUri },
                    recommendedAction = "Quarantine unexpected item and verify if a revised manifest or PO line exists.",
                    expectedValue = "Not in manifest",
                    observedValue = identifier
                )
            }

        // Unmatched low-quality / ambiguous scans
        if (ambiguousUnmatched.isNotEmpty()) {
            val latest = ambiguousUnmatched.last()
            val issueNames = ambiguousUnmatched.flatMap { it.qualityIssues }.distinct().joinToString(", ") { it.name }
            discrepancies += makeDiscrepancy(
                type = DiscrepancyType.INSUFFICIENT_EVIDENCE,
                severity = DiscrepancySeverity.WARNING,
                itemSku = null,
                suffix = "unmatched-evidence",
                details = "${ambiguousUnmatched.size} captured frame(s) lacked a readable barcode or confirmed SKU ($issueNames).",
                evidenceUris = ambiguousUnmatched.mapNotNull { it.imageUri },
                recommendedAction = "Rescan item label with barcode centered and steady lighting, or assign SKU manually.",
                expectedValue = "Readable barcode + SKU evidence",
                observedValue = latest.ocrText?.take(80)?.ifBlank { issueNames } ?: issueNames
            )
        }

        // Incomplete inspection check
        if (uninspectedSkus.isNotEmpty() && !options.treatUnscannedAsMissing) {
            val preview = uninspectedSkus.take(5).joinToString(", ")
            val extra = if (uninspectedSkus.size > 5) " +${uninspectedSkus.size - 5} more" else ""
            discrepancies += makeDiscrepancy(
                type = DiscrepancyType.INCOMPLETE_INSPECTION,
                severity = if (observations.isEmpty()) DiscrepancySeverity.INFO else DiscrepancySeverity.WARNING,
                itemSku = uninspectedSkus.firstOrNull(),
                suffix = "incomplete",
                details = "${uninspectedSkus.size} of ${manifest.items.size} manifest SKU(s) still await scan/count verification: $preview$extra.",
                evidenceUris = emptyList(),
                recommendedAction = "Inspect remaining unverified SKUs or confirm missing stock before finalizing report.",
                expectedValue = "${manifest.items.size} SKUs verified",
                observedValue = "${manifest.items.size - uninspectedSkus.size}/${manifest.items.size} inspected",
                requiresHumanConfirmation = false
            )
        }

        val totalExpectedUnits = manifest.items.sumOf { it.expectedQty.coerceAtLeast(0) }
        val coveragePercent = if (manifest.items.isNotEmpty()) {
            val itemObservedCount = manifest.items.count { item ->
                item.observedQty != null || !matchedObservations[item.sku].isNullOrEmpty()
            }
            (itemObservedCount.toFloat() / manifest.items.size) * 100f
        } else {
            0f
        }

        return VerificationResult(
            discrepancies = discrepancies.sortedWith(
                compareBy<Discrepancy> { severityRank(it.severity) }
                    .thenBy { it.humanConfirmed }
                    .thenBy { it.itemSku ?: "ZZZ" }
            ),
            totalExpectedUnits = totalExpectedUnits,
            totalVerifiedUnits = totalVerifiedUnits,
            verifiedSkuCount = verifiedSkuCount,
            totalSkuCount = manifest.items.size,
            coveragePercent = coveragePercent.coerceIn(0f, 100f)
        )
    }

    fun parseReliableExpiryDate(raw: String?): LocalDate? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Strict YYYY-MM-DD or YYYY/MM/DD
        val fullIso = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$""").matchEntire(text)
        if (fullIso != null) {
            return runCatching {
                LocalDate.of(
                    fullIso.groupValues[1].toInt(),
                    fullIso.groupValues[2].toInt(),
                    fullIso.groupValues[3].toInt()
                )
            }.getOrNull()
        }
        // DD/MM/YYYY or DD-MM-YYYY when day > 12 (unambiguous)
        val dmy = Regex("""^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$""").matchEntire(text)
        if (dmy != null) {
            val a = dmy.groupValues[1].toInt()
            val b = dmy.groupValues[2].toInt()
            val y = dmy.groupValues[3].toInt()
            if (a in 13..31 && b in 1..12) {
                return runCatching { LocalDate.of(y, b, a) }.getOrNull()
            }
            if (b in 13..31 && a in 1..12) {
                return runCatching { LocalDate.of(y, a, b) }.getOrNull()
            }
        }
        // YYYY-MM or MM/YYYY -> last day of that month
        val ym = Regex("""^(\d{4})[-/](\d{1,2})$""").matchEntire(text)
        if (ym != null) {
            return runCatching {
                YearMonth.of(ym.groupValues[1].toInt(), ym.groupValues[2].toInt()).atEndOfMonth()
            }.getOrNull()
        }
        val my = Regex("""^(\d{1,2})[-/](\d{4})$""").matchEntire(text)
        if (my != null) {
            return runCatching {
                YearMonth.of(my.groupValues[2].toInt(), my.groupValues[1].toInt()).atEndOfMonth()
            }.getOrNull()
        }
        return runCatching { LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
    }

    private fun severityRank(severity: DiscrepancySeverity): Int = when (severity) {
        DiscrepancySeverity.CRITICAL -> 0
        DiscrepancySeverity.WARNING -> 1
        DiscrepancySeverity.INFO -> 2
    }

    private fun buildDeterministicId(
        inspectionId: String,
        type: DiscrepancyType,
        itemSku: String?,
        suffix: String
    ): String {
        val safeSku = java.net.URLEncoder.encode(itemSku ?: "session", "UTF-8")
        return "disc-$inspectionId-${type.name}-$safeSku-$suffix"
    }
}
