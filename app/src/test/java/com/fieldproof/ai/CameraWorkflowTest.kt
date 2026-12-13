package com.fieldproof.ai

import com.fieldproof.ai.data.fake.*
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import com.fieldproof.ai.ui.screens.camera.CameraUiState
import com.fieldproof.ai.ui.screens.camera.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class CameraWorkflowTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var inspectionRepo: FakeInspectionRepository
    private lateinit var inventoryRepo: FakeInventoryRepository
    private lateinit var scanRepo: FakeScanRepository
    private lateinit var discrepancyRepo: FakeDiscrepancyRepository
    private lateinit var aiRepo: AiEngineRepository

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        inspectionRepo = FakeInspectionRepository()
        inventoryRepo = FakeInventoryRepository()
        scanRepo = FakeScanRepository()
        discrepancyRepo = FakeDiscrepancyRepository()
        aiRepo = object : AiEngineRepository by FakeAiEngineRepository() {
            override suspend fun getNextAction(context: InspectionContext): AgentAction {
                // Simulate AI runtime returning Rules-Only deterministic fallback
                return AgentAction(
                    id = "act-rules",
                    headline = "Inspect Next Item",
                    explanation = "Rules-Only deterministic fallback.",
                    sopReference = null,
                    evidenceRequirements = emptyList(),
                    confidence = 0.9f,
                    actionType = AgentActionType.INSPECT_NEXT_ITEM,
                    executionMode = AiExecutionMode.RULES_ONLY
                )
            }
        }
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `confirming known item clears scan state updates progress and allows finalizing report`() = runTest {
        val manifest = inventoryRepo.loadSampleManifest()
        val inspection = Inspection(
            id = "insp-cam-1",
            name = "Dock Test",
            location = "Bay 1",
            inspectorName = "Tester",
            status = InspectionStatus.IN_PROGRESS,
            manifestId = manifest.id,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
            completedAt = null
        )
        inspectionRepo.saveInspection(inspection)

        val vm = CameraViewModel(
            inspectionId = inspection.id,
            scanRepository = scanRepo,
            aiEngineRepository = aiRepo,
            inspectionRepository = inspectionRepo,
            inventoryRepository = inventoryRepo,
            discrepancyRepository = discrepancyRepo
        )
        advanceUntilIdle()

        val firstSku = manifest.items.first()
        val obs = ScanObservation(
            id = "obs-1",
            inspectionId = inspection.id,
            barcode = firstSku.barcode,
            ocrText = firstSku.name,
            imageUri = "/private/obs1.jpg",
            confirmedSku = firstSku.sku,
            confirmedQty = null,
            timestamp = Instant.now()
        )

        // Confirm mismatch quantity -> closes dialog, clears banner, updates verifiedCount, creates QUANTITY_MISMATCH
        vm.confirmCapturedUnitCount(
            observation = obs,
            selectedSku = firstSku.sku,
            isUnexpectedItem = false,
            observedQty = firstSku.expectedQty - 1,
            suspectedDamage = false
        )
        advanceUntilIdle()

        assertNull(vm.pendingConfirmationObs.value)
        val activeState = vm.uiState.first { it is CameraUiState.Active } as CameraUiState.Active
        assertNull(activeState.currentScanBanner)
        assertEquals(1, activeState.verifiedCount)
        assertEquals(manifest.items.size, activeState.totalCount)
        assertNotNull(activeState.nextRecommendation)
        assertEquals(AiExecutionMode.RULES_ONLY, activeState.nextRecommendation!!.executionMode)

        // Log unexpected barcode cleanly without hanging
        val unexpectedObs = ScanObservation(
            id = "obs-2",
            inspectionId = inspection.id,
            barcode = "999888777666",
            ocrText = null,
            imageUri = "/private/obs2.jpg",
            confirmedSku = null,
            confirmedQty = null,
            timestamp = Instant.now()
        )
        vm.confirmCapturedUnitCount(
            observation = unexpectedObs,
            selectedSku = null,
            isUnexpectedItem = true,
            observedQty = 2,
            suspectedDamage = false
        )
        advanceUntilIdle()

        val discs = discrepancyRepo.getDiscrepancies(inspection.id).first()
        assertTrue(discs.any { it.type == DiscrepancyType.QUANTITY_MISMATCH && it.itemSku == firstSku.sku })
        assertTrue(discs.any { it.type == DiscrepancyType.UNEXPECTED })

        // Finalize inspection validates and navigates
        var navigated = false
        vm.finalizeInspectionAndNavigate { navigated = true }
        advanceUntilIdle()
        assertTrue(navigated)

        val finalized = inspectionRepo.getInspection(inspection.id)!!
        assertEquals(InspectionStatus.FLAGGED, finalized.status)
        assertNotNull(finalized.completedAt)
    }
}
