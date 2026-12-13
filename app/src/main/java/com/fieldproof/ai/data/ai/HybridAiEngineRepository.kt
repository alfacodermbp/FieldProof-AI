package com.fieldproof.ai.data.ai

import com.fieldproof.ai.data.ai.litert.LiteRtLmRuntime
import com.fieldproof.ai.data.ai.litert.ModelCatalog
import com.fieldproof.ai.data.ai.litert.ModelManager
import com.fieldproof.ai.data.local.FieldProofDatabase
import com.fieldproof.ai.data.local.entity.AgentActionLogEntity
import com.fieldproof.ai.data.perf.PerformanceMonitor
import com.fieldproof.ai.domain.agent.InspectionAgentEngine
import com.fieldproof.ai.domain.agent.LlmReasoningProvider
import com.fieldproof.ai.domain.agent.SopLookupProvider
import com.fieldproof.ai.domain.model.AgentAction
import com.fieldproof.ai.domain.model.AgentActionLog
import com.fieldproof.ai.domain.model.AgentActionType
import com.fieldproof.ai.domain.model.AgentStepPhase
import com.fieldproof.ai.domain.model.AiExecutionMode
import com.fieldproof.ai.domain.model.EngineStatus
import com.fieldproof.ai.domain.model.InspectionContext
import com.fieldproof.ai.domain.model.ModelCandidate
import com.fieldproof.ai.domain.model.ModelSetupState
import com.fieldproof.ai.domain.model.PerformanceMetrics
import com.fieldproof.ai.domain.repository.AiEngineRepository
import com.fieldproof.ai.domain.repository.SettingsRepository
import com.fieldproof.ai.domain.repository.SopRepository
import com.fieldproof.ai.domain.verification.VerificationEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant

/**
 * Coordinates the bounded InspectionAgentEngine across LiteRT-LM on-device inference
 * and explicit deterministic Rules-Only fallback when weights are absent or device/thermal constraints apply.
 */
class HybridAiEngineRepository(
    private val db: FieldProofDatabase,
    private val sopRepository: SopRepository,
    private val settingsRepository: SettingsRepository,
    private val modelManager: ModelManager,
    private val liteRtRuntime: LiteRtLmRuntime,
    private val performanceMonitor: PerformanceMonitor,
    private val verificationEngine: VerificationEngine = VerificationEngine()
) : AiEngineRepository {

    private val _engineStatus = MutableStateFlow<EngineStatus>(EngineStatus.Unavailable)
    override val engineStatus: Flow<EngineStatus> = _engineStatus.asStateFlow()

    override val modelSetupState: Flow<ModelSetupState> = modelManager.setupState

    private val agentEngine = InspectionAgentEngine(verificationEngine)
    private val actionDao = db.agentActionDao()

    override fun getAvailableModels(): List<ModelCandidate> = ModelCatalog.candidates

    override suspend fun selectModel(modelId: String) {
        settingsRepository.setSelectedModelId(modelId)
        val state = modelManager.refreshState(modelId)
        if (liteRtRuntime.isReady() && liteRtRuntime.loadedModelId() != modelId) {
            liteRtRuntime.unload()
            _engineStatus.value = EngineStatus.Unavailable
        } else if (state !is ModelSetupState.Installed && !liteRtRuntime.isReady()) {
            _engineStatus.value = EngineStatus.Unavailable
        }
    }

    override suspend fun installSelectedModel() {
        val currentSettings = settingsRepository.settings.first()
        val candidate = ModelCatalog.findById(currentSettings.selectedModelId)
        modelManager.downloadModel(candidate, currentSettings.offlineOnly)
    }

    override fun cancelModelInstall() {
        modelManager.cancelDownload()
    }

    override suspend fun deleteInstalledModel(modelId: String) {
        if (liteRtRuntime.loadedModelId() == modelId) {
            liteRtRuntime.unload()
            _engineStatus.value = EngineStatus.Unavailable
        }
        modelManager.deleteModel(modelId)
    }

    override suspend fun loadModelIfReady(): Result<Unit> {
        val currentSettings = settingsRepository.settings.first()
        val candidate = ModelCatalog.findById(currentSettings.selectedModelId)
        val state = modelManager.refreshState(candidate.id)
        if (state !is ModelSetupState.Installed) {
            _engineStatus.value = EngineStatus.Unavailable
            return Result.failure(IllegalStateException("Model '${candidate.displayName}' is not installed."))
        }

        _engineStatus.value = EngineStatus.Loading(0.25f)
        val result = liteRtRuntime.loadModel(candidate, modelManager.modelFileFor(candidate))
        return result.fold(
            onSuccess = {
                _engineStatus.value = EngineStatus.Ready
                Result.success(Unit)
            },
            onFailure = { err ->
                _engineStatus.value = EngineStatus.Error(err.message ?: "Model failed to initialize.")
                Result.failure(err)
            }
        )
    }

    override suspend fun unloadModel() {
        liteRtRuntime.unload()
        _engineStatus.value = EngineStatus.Unavailable
    }

    override fun cancelInference() {
        liteRtRuntime.cancelInference()
    }

    override suspend fun getNextAction(context: InspectionContext): AgentAction {
        performanceMonitor.refreshSystemSnapshot()
        val recentLogs = actionDao.getForInspectionOnce(context.inspectionId).map { it.toDomain() }

        val sopLookup = SopLookupProvider { query, limit ->
            sopRepository.searchWithReferences(query, limit)
        }
        val thermalPaused = performanceMonitor.shouldThrottleHeavyAi()
        if (liteRtRuntime.isReady() && thermalPaused) {
            _engineStatus.value = EngineStatus.Error("Paused (${performanceMonitor.currentThermalStatus()?.name ?: "SEVERE"} thermal) — Rules-Only Active")
        } else if (liteRtRuntime.isReady()) {
            _engineStatus.value = EngineStatus.Ready
        }

        val canRunLlm = liteRtRuntime.isReady() && !thermalPaused
        val llmProvider = if (canRunLlm) {
            LlmReasoningProvider { systemPrompt, userPrompt ->
                liteRtRuntime.generateResponse(systemPrompt, userPrompt)
            }
        } else null

        val outcome = agentEngine.decideNextStep(
            context = context,
            sopLookup = sopLookup,
            llmProvider = llmProvider,
            localLlmAvailable = canRunLlm,
            recentLogs = recentLogs
        )

        actionDao.insert(outcome.logEntry.toEntity())
        return outcome.action
    }

    override suspend fun recordAgentOutcome(logId: String, outcome: String) {
        actionDao.updateOutcome(logId, outcome)
    }

    override fun getActionLogs(inspectionId: String): Flow<List<AgentActionLog>> =
        actionDao.observeForInspection(inspectionId).map { list -> list.map { it.toDomain() } }

    override suspend fun runBenchmark(): PerformanceMetrics {
        performanceMonitor.refreshSystemSnapshot()
        if (liteRtRuntime.isReady()) {
            liteRtRuntime.generateResponse(
                systemPrompt = "Respond with one brief JSON status object.",
                userPrompt = "Return {\"status\":\"ok\"}",
                maxOutputChars = 64,
                timeoutMs = 15_000L
            )
        }
        return performanceMonitor.snapshot()
    }

    override fun getPerformanceMetrics(): Flow<PerformanceMetrics> =
        performanceMonitor.metrics

    private fun AgentActionLog.toEntity() = AgentActionLogEntity(
        id = id,
        inspectionId = inspectionId,
        phase = phase.name,
        actionType = actionType.name,
        targetSku = targetSku,
        summary = summary,
        evidenceIdsJoined = evidenceIds.joinToString("\n"),
        sopReferenceText = sopReferenceText,
        executionMode = executionMode.name,
        humanOutcome = humanOutcome,
        timestampEpochMs = timestamp.toEpochMilli()
    )

    private fun AgentActionLogEntity.toDomain() = AgentActionLog(
        id = id,
        inspectionId = inspectionId,
        phase = runCatching { AgentStepPhase.valueOf(phase) }.getOrDefault(AgentStepPhase.PLAN),
        actionType = runCatching { AgentActionType.valueOf(actionType) }.getOrDefault(AgentActionType.INSPECT_NEXT_ITEM),
        targetSku = targetSku,
        summary = summary,
        evidenceIds = evidenceIdsJoined.split('\n').filter { it.isNotBlank() },
        sopReferenceText = sopReferenceText,
        executionMode = runCatching { AiExecutionMode.valueOf(executionMode) }.getOrDefault(AiExecutionMode.RULES_ONLY),
        humanOutcome = humanOutcome,
        timestamp = Instant.ofEpochMilli(timestampEpochMs)
    )
}
