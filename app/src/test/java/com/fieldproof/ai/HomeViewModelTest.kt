package com.fieldproof.ai

import com.fieldproof.ai.data.fake.FakeAiEngineRepository
import com.fieldproof.ai.data.fake.FakeInspectionRepository
import com.fieldproof.ai.domain.model.EngineStatus
import com.fieldproof.ai.domain.model.InspectionStatus
import com.fieldproof.ai.ui.screens.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var inspectionRepo: FakeInspectionRepository
    private lateinit var aiRepo: FakeAiEngineRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        inspectionRepo = FakeInspectionRepository()
        aiRepo = FakeAiEngineRepository()
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state has no inspections and engine unavailable`() = runTest {
        val vm = HomeViewModel(inspectionRepo, aiRepo)
        val state = vm.uiState.first { !it.isLoading }
        assertTrue(state.recentInspections.isEmpty())
        assertEquals(EngineStatus.Unavailable, state.engineStatus)
    }

    @Test
    fun `startNewInspection creates an IN_PROGRESS inspection`() = runTest {
        val vm = HomeViewModel(inspectionRepo, aiRepo)
        var createdId: String? = null
        vm.startNewInspection { createdId = it }
        advanceUntilIdle()
        assertNotNull(createdId)
        val inspection = inspectionRepo.getInspection(createdId!!)
        assertNotNull(inspection)
        assertEquals(InspectionStatus.IN_PROGRESS, inspection!!.status)
    }

    @Test
    fun `state reflects new inspection in recent list`() = runTest {
        val vm = HomeViewModel(inspectionRepo, aiRepo)
        vm.startNewInspection {}
        advanceUntilIdle()
        val state = vm.uiState.first { it.recentInspections.isNotEmpty() }
        assertEquals(1, state.recentInspections.size)
    }
}
