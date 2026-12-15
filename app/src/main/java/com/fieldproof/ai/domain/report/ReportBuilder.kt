package com.fieldproof.ai.domain.report

import com.fieldproof.ai.domain.model.AgentActionLog
import com.fieldproof.ai.domain.model.AiExecutionMode
import com.fieldproof.ai.domain.model.ConfirmationStatus
import com.fieldproof.ai.domain.model.Discrepancy
import com.fieldproof.ai.domain.model.Inspection
import com.fieldproof.ai.domain.model.InspectionReport
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ManifestSource
import com.fieldproof.ai.domain.model.ScanObservation
import com.fieldproof.ai.domain.model.SopReference
import java.time.Instant

/**
 * Pure deterministic report calculator & assembler. Ensures expected/observed counts,
 * coverage %, confirmation statuses, and limitations reflect verified ground truth.
 */
object ReportBuilder {

    fun build(
        inspection: Inspection,
        manifest: Manifest?,
        observations: List<ScanObservation>,
        discrepancies: List<Discrepancy>,
        sopReferences: List<SopReference>,
        actionLogs: List<AgentActionLog>,
        generatedAt: Instant = Instant.now()
    ): InspectionReport {
        val totalExpected = manifest?.items?.sumOf { it.expectedQty.coerceAtLeast(0) } ?: 0
        val obsBySku = observations.sortedBy { it.timestamp }
            .filter { !it.confirmedSku.isNullOrBlank() && it.confirmedQty != null }
            .associate { it.confirmedSku!!.trim().uppercase() to it.confirmedQty!! }

        val totalVerified = manifest?.items?.sumOf { item ->
            val obsQty = item.observedQty ?: obsBySku[item.sku.trim().uppercase()] ?: 0
            obsQty.coerceIn(0, item.expectedQty.coerceAtLeast(0))
        } ?: 0

        val coveragePercent = if (totalExpected > 0) {
            ((totalVerified.toFloat() / totalExpected) * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }

        val itemCount = manifest?.items?.size ?: 0
        val confirmedItems = manifest?.items?.count { it.humanConfirmed } ?: 0
        val matchedSkus = manifest?.items?.count { item ->
            val obs = item.observedQty ?: obsBySku[item.sku.trim().uppercase()]
            obs != null && obs == item.expectedQty
        } ?: 0
        val excessUnits = manifest?.items?.sumOf { item ->
            val obs = item.observedQty ?: obsBySku[item.sku.trim().uppercase()] ?: 0
            (obs.toLong() - item.expectedQty.coerceAtLeast(0)).coerceAtLeast(0L)
        } ?: 0L
        val unexpectedCount = discrepancies.count { it.type == com.fieldproof.ai.domain.model.DiscrepancyType.UNEXPECTED }
        val confirmedDiscrepancies = discrepancies.count { it.confirmationStatus == ConfirmationStatus.CONFIRMED }
        val pendingDiscrepancies = discrepancies.count { it.confirmationStatus == ConfirmationStatus.PENDING }

        val confirmationSummary = buildString {
            append("$confirmedItems/$itemCount manifest SKUs human-confirmed ($matchedSkus exact match")
            if (excessUnits > 0) append(", $excessUnits excess units")
            if (unexpectedCount > 0) append(", $unexpectedCount unexpected")
            append(")")
            if (discrepancies.isNotEmpty()) {
                append("; discrepancies reviewed: $confirmedDiscrepancies confirmed, $pendingDiscrepancies pending")
            } else {
                append("; 0 discrepancies flagged")
            }
        }

        val mode = actionLogs.maxByOrNull { it.timestamp }?.executionMode ?: AiExecutionMode.RULES_ONLY

        val evidenceUris = buildList {
            manifest?.items?.mapNotNull { it.imageUri }?.forEach { add(it) }
            observations.mapNotNull { it.imageUri }.forEach { add(it) }
            discrepancies.flatMap { it.evidenceUris }.forEach { add(it) }
        }.distinct()

        val sortedDiscrepancies = discrepancies.sortedWith(
            compareBy<Discrepancy> { it.confirmationStatus == ConfirmationStatus.CONFIRMED }
                .thenBy { it.severity.ordinal }
        )

        val recommendations = buildList {
            sortedDiscrepancies.firstOrNull { !it.humanConfirmed }?.let { top ->
                add("Resolve first [${top.severity.name}]: ${top.type.name} (${top.itemSku ?: "Session"}) — ${top.recommendedAction ?: top.reason}")
            }
            actionLogs.take(5).forEach { log ->
                add("[${log.actionType.name}] ${log.summary}")
            }
            if (isEmpty()) {
                sortedDiscrepancies.mapNotNull { disc ->
                    disc.recommendedAction?.let { "[${disc.type.name}${disc.itemSku?.let { s -> " - $s" }.orEmpty()}] $it" }
                }.take(6).forEach { add(it) }
            }
        }.distinct()

        val limitations = buildList {
            if (manifest?.source == ManifestSource.SAMPLE) {
                add("SYNTHETIC DEMO DATA: Generated against clearly labelled sample manifest data, not a commercial shipment.")
            }
            if (mode == AiExecutionMode.RULES_ONLY) {
                add("AI Execution Mode: RULES_ONLY (deterministic verification + lexical SOP retrieval; no accepted model output for the latest step).")
            }
            add("Physical unit counting and packaging damage classification require explicit human inspector confirmation in this MVP.")
            add("Expiry warnings apply only where label or manifest dates match unambiguous calendar formats.")
        }

        return InspectionReport(
            inspectionId = inspection.id,
            inspection = inspection,
            manifest = manifest?.copy(items = manifest.items.map { item ->
                item.copy(observedQty = item.observedQty ?: obsBySku[item.sku.trim().uppercase()])
            }),
            totalExpected = totalExpected,
            totalVerified = totalVerified,
            discrepancies = discrepancies,
            evidenceUris = evidenceUris,
            sopReferences = sopReferences.distinctBy { "${it.documentId}::${it.sectionTitle}" },
            aiRecommendations = recommendations,
            generatedAt = generatedAt,
            coveragePercent = coveragePercent,
            humanConfirmationSummary = confirmationSummary,
            aiExecutionMode = mode,
            limitations = limitations
        )
    }
}
