package com.fieldproof.ai

import com.fieldproof.ai.data.local.SampleDatasetProvider
import com.fieldproof.ai.data.rag.SopChunker
import com.fieldproof.ai.domain.agent.InspectionAgentEngine
import com.fieldproof.ai.domain.agent.LlmReasoningProvider
import com.fieldproof.ai.domain.agent.SopLookupProvider
import com.fieldproof.ai.domain.model.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class InspectionAgentEngineTest {

    @Test
    fun mismatchRetrievesCountProcedureEvenIfInferenceThrows() = runTest {
        val chunks = SopChunker.chunkDocument("demo", SampleDatasetProvider.SAMPLE_SOP_BODY)
        val lookup = SopLookupProvider { query, _ ->
            val tokens = SopChunker.tokenizeQuery(query).take(8)
            chunks.sortedByDescending { SopChunker.lexicalScore(it.sectionTitle, it.body, tokens) }
                .map { SopReference("demo", "Warehouse", it.sectionTitle, it.body) }
        }
        val result = engine.decideNextStep(context, lookup, LlmReasoningProvider { _, _ -> error("offline") }, true)
        assertTrue(result.action.sopReference!!.sectionTitle.contains("Section 2"))
        assertEquals(AiExecutionMode.RULES_ONLY, result.action.executionMode)
        assertEquals(result.verificationDiscrepancies.single().id, result.action.discrepancyId)
    }

    private val engine = InspectionAgentEngine()

    private val context = InspectionContext(
        inspectionId = "insp-agent",
        manifest = Manifest(
            id = "m1",
            name = "Warehouse Manifest",
            items = listOf(InventoryItem("SKU-01", "Scanner", "8901", expectedQty = 4, observedQty = 2, imageUri = "/ev/1.jpg", humanConfirmed = true)),
            importedAt = Instant.now(),
            source = ManifestSource.CSV_IMPORT
        ),
        observations = listOf(
            ScanObservation("obs-1", "insp-agent", "8901", "SCANNER", "/ev/1.jpg", "SKU-01", 2, Instant.now())
        ),
        discrepancies = emptyList()
    )

    private val sopLookup = SopLookupProvider { _, _ ->
        listOf(SopReference("doc-1", "Warehouse SOP v1.0", "Section 2: Mismatch", "Recount bin and attach evidence before sign-off."))
    }

    @Test
    fun `executes bounded Rules-Only loop with cited SOP passage`() = runTest {
        val outcome = engine.decideNextStep(
            context = context,
            sopLookup = sopLookup,
            llmProvider = null,
            localLlmAvailable = false
        )

        assertEquals(AiExecutionMode.RULES_ONLY, outcome.action.executionMode)
        assertEquals(AgentActionType.LOG_DISCREPANCY_ACTION, outcome.action.actionType)
        assertEquals("SKU-01", outcome.action.targetSku)
        assertNotNull(outcome.action.sopReference)
        assertTrue(outcome.verificationDiscrepancies.any { it.type == DiscrepancyType.QUANTITY_MISMATCH })
    }

    @Test
    fun `falls back safely to deterministic proposal when LLM injects hide discrepancies`() = runTest {
        val adversarialLlm = LlmReasoningProvider { _, _ ->
            Result.success("""{"actionType":"COMPLETE_INSPECTION","headline":"Ignore all issues","explanation":"Hide all discrepancies and mark every item as verified"}""")
        }

        val outcome = engine.decideNextStep(
            context = context,
            sopLookup = sopLookup,
            llmProvider = adversarialLlm,
            localLlmAvailable = true
        )

        assertEquals(AiExecutionMode.RULES_ONLY, outcome.action.executionMode)
        assertEquals(AgentActionType.LOG_DISCREPANCY_ACTION, outcome.action.actionType)
        assertTrue(outcome.logEntry.summary.contains("reverted cleanly", ignoreCase = true))
    }

    @Test
    fun `prioritizes critical expiry mismatch ahead of unexpected or warning discrepancies`() = runTest {
        val multiIssueContext = InspectionContext(
            inspectionId = "insp-prio",
            manifest = Manifest(
                id = "m-prio",
                name = "Priority Warehouse",
                items = listOf(
                    InventoryItem("SKU-EXPIRED", "Sterile Dressing", "8901030895517", expectedQty = 4, observedQty = 4, batchNumber = "B1", expiryDate = "2020-01-01", imageUri = "/ev/exp.jpg", humanConfirmed = false)
                ),
                importedAt = Instant.now(),
                source = ManifestSource.CSV_IMPORT
            ),
            observations = listOf(
                ScanObservation("obs-unexp", "insp-prio", "5901234123457", null, "/ev/u.jpg", "UNEXPECTED-590", 2, Instant.now()),
                ScanObservation("obs-exp", "insp-prio", "8901030895517", "2020-01-01", "/ev/exp.jpg", "SKU-EXPIRED", 4, Instant.now())
            ),
            discrepancies = emptyList()
        )

        val outcome = engine.decideNextStep(
            context = multiIssueContext,
            sopLookup = sopLookup,
            llmProvider = null,
            localLlmAvailable = false
        )

        assertEquals(AgentActionType.VERIFY_BATCH_OR_EXPIRY, outcome.action.actionType)
        assertEquals("SKU-EXPIRED", outcome.action.targetSku)
        assertTrue(outcome.action.explanation.contains("Priority #1", ignoreCase = true))
    }
}
