package com.fieldproof.ai

import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.report.ReportBuilder
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ReportCalculationTest {

    @Test
    fun `computes verified coverage, confirmation summary, and sample limitations`() {
        val inspection = Inspection(
            id = "insp-r1",
            name = "Receiving Dock A",
            location = "Bengaluru Hub",
            inspectorName = "Inspector",
            status = InspectionStatus.IN_PROGRESS,
            manifestId = "man-sample",
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
            completedAt = null
        )
        val manifest = Manifest(
            id = "man-sample",
            name = "Sample",
            items = listOf(
                InventoryItem("S1", "Item 1", "111", expectedQty = 10, observedQty = 5, imageUri = "/ev/1.jpg", humanConfirmed = true),
                InventoryItem("S2", "Item 2", "222", expectedQty = 10, observedQty = 10, imageUri = "/ev/2.jpg", humanConfirmed = true)
            ),
            importedAt = Instant.now(),
            source = ManifestSource.SAMPLE
        )
        val discrepancies = listOf(
            Discrepancy("d1", "insp-r1", DiscrepancyType.QUANTITY_MISMATCH, DiscrepancySeverity.CRITICAL, "S1", "Short by 5", listOf("/ev/1.jpg"), "Recount", true, true, Instant.now(), expectedValue = "10", observedValue = "5", confirmationStatus = ConfirmationStatus.CONFIRMED)
        )

        val report = ReportBuilder.build(
            inspection = inspection,
            manifest = manifest,
            observations = emptyList(),
            discrepancies = discrepancies,
            sopReferences = emptyList(),
            actionLogs = emptyList()
        )

        assertEquals(20, report.totalExpected)
        assertEquals(15, report.totalVerified)
        assertEquals(75f, report.coveragePercent, 0.01f)
        assertEquals(AiExecutionMode.RULES_ONLY, report.aiExecutionMode)
        assertTrue(report.humanConfirmationSummary.contains("2/2"))
        assertTrue(report.limitations.any { it.contains("SYNTHETIC DEMO DATA") })
    }
}
