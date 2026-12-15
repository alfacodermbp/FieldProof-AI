package com.fieldproof.ai.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.domain.repository.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

data class HomeUiState(
    val recentInspections: List<Inspection> = emptyList(),
    val activeInspection: Inspection? = null,
    val engineStatus: EngineStatus = EngineStatus.Unavailable,
    val isOnline: Boolean = false,
    val isLoading: Boolean = true
)

class HomeViewModel(
    private val inspectionRepository: InspectionRepository,
    private val aiEngineRepository: AiEngineRepository,
    private val onlineFlow: Flow<Boolean> = flowOf(false)
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                inspectionRepository.getAllInspections(),
                inspectionRepository.getActiveInspection(),
                aiEngineRepository.engineStatus,
                onlineFlow
            ) { all, active, engine, online ->
                HomeUiState(
                    recentInspections = all.sortedByDescending { it.updatedAt }.take(5),
                    activeInspection = active,
                    engineStatus = engine,
                    isOnline = online,
                    isLoading = false
                )
            }.collect { _uiState.value = it }
        }
    }

    private var creating = false
    val creationError = MutableStateFlow<String?>(null)

    fun startNewInspection(onCreated: (String) -> Unit) {
        if (creating) return
        creating = true
        creationError.value = null
        viewModelScope.launch {
            val now = Instant.now()
            val id = "insp-${UUID.randomUUID()}"
            val inspection = Inspection(
                id = id,
                name = "Inspection ${java.time.ZoneId.systemDefault().let { java.time.format.DateTimeFormatter.ofPattern("MMM dd HH:mm").withZone(it).format(now) }}",
                location = "Warehouse Zone A",
                inspectorName = "Field Inspector",
                status = InspectionStatus.IN_PROGRESS,
                manifestId = null,
                createdAt = now,
                updatedAt = now,
                completedAt = null
            )
            try {
                inspectionRepository.saveInspection(inspection)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                creationError.value = "Could not save the inspection. Check available storage and retry."
                return@launch
            } finally {
                creating = false
            }
            onCreated(id)
        }
    }
}
