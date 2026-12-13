package com.fieldproof.ai.data.ai.litert

import android.content.Context
import android.os.SystemClock
import com.fieldproof.ai.data.perf.PerformanceMonitor
import com.fieldproof.ai.domain.model.AiExecutionMode
import com.fieldproof.ai.domain.model.ModelCandidate
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * LiteRT-LM on-device runtime wrapper supporting lazy initialization, CPU/GPU backend selection,
 * bounded context length, inference cancellation, TTFT/latency metrics, and safe cleanup.
 */
class LiteRtLmRuntime(
    private val context: Context,
    private val performanceMonitor: PerformanceMonitor
) {
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedModelId: String? = null
    private var activeBackendName: String = "RULES_ONLY"

    @Volatile
    private var activeInferenceJob: Job? = null

    fun isReady(): Boolean = engine != null
    fun loadedModelId(): String? = loadedModelId
    fun activeBackend(): String = activeBackendName

    suspend fun loadModel(
        candidate: ModelCandidate,
        modelFile: File,
        preferGpu: Boolean = true
    ): Result<String> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!modelFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Model artifact missing at ${modelFile.name}"))
            }
            if (loadedModelId == candidate.id && engine != null) {
                return@withContext Result.success(activeBackendName)
            }

            closeInternal()
            val maxTokens = if (performanceMonitor.shouldThrottleHeavyAi()) 768 else 1280

            val tryBackends = buildList {
                if (preferGpu && "GPU" in candidate.supportedBackends && !performanceMonitor.shouldThrottleHeavyAi()) {
                    add("GPU" to Backend.GPU())
                }
                add("CPU" to Backend.CPU())
            }

            var lastError: Throwable? = null
            for ((backendLabel, backendObj) in tryBackends) {
                try {
                    val config = EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = backendObj,
                        cacheDir = context.cacheDir.path,
                        maxNumTokens = maxTokens
                    )
                    val newEngine = Engine(config)
                    newEngine.initialize()
                    engine = newEngine
                    loadedModelId = candidate.id
                    activeBackendName = backendLabel
                    performanceMonitor.updateExecutionMode(backendLabel)
                    return@withContext Result.success(backendLabel)
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            activeBackendName = "RULES_ONLY"
            performanceMonitor.updateExecutionMode("RULES_ONLY")
            Result.failure(lastError ?: IllegalStateException("Failed to initialize LiteRT-LM runtime."))
        }
    }

    suspend fun generateResponse(
        systemPrompt: String,
        userPrompt: String,
        maxOutputChars: Int = 1800,
        timeoutMs: Long = 20_000L
    ): Result<String> = coroutineScope {
        val currentEngine = engine
            ?: return@coroutineScope Result.failure(IllegalStateException("Local LLM engine is not loaded."))

        if (performanceMonitor.shouldThrottleHeavyAi()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Thermal throttling active — deferring to deterministic Rules-Only mode.")
            )
        }

        activeInferenceJob = coroutineContext[Job]
        withContext(Dispatchers.IO) {
            try {
                val startMs = SystemClock.elapsedRealtime()
                var firstTokenMs: Long? = null
                val output = StringBuilder()

                val convConfig = ConversationConfig(
                    systemInstruction = Contents.of(systemPrompt),
                    samplerConfig = SamplerConfig(
                        topK = 24,
                        topP = 0.90,
                        temperature = 0.25
                    )
                )

                withTimeout(timeoutMs) {
                    currentEngine.createConversation(convConfig).use { conversation ->
                        conversation.sendMessageAsync(userPrompt).collect { chunk ->
                            val text = chunk.toString()
                            if (text.isNotEmpty() && firstTokenMs == null) {
                                firstTokenMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                            }
                            if (output.length < maxOutputChars) {
                                val remaining = maxOutputChars - output.length
                                output.append(text.take(remaining))
                            }
                        }
                    }
                }

                val totalMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                performanceMonitor.recordInferenceLatency(
                    totalMs = totalMs,
                    firstTokenMs = firstTokenMs,
                    mode = activeBackendName
                )
                performanceMonitor.refreshSystemSnapshot()

                val finalStr = output.toString().trim()
                if (finalStr.isEmpty()) {
                    Result.failure(IllegalStateException("Model returned empty output."))
                } else {
                    Result.success(finalStr)
                }
            } catch (ce: CancellationException) {
                Result.failure(ce)
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                activeInferenceJob = null
            }
        }
    }

    fun cancelInference() {
        activeInferenceJob?.cancel()
        activeInferenceJob = null
    }

    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.IO) {
            closeInternal()
        }
    }

    private fun closeInternal() {
        runCatching { engine?.close() }
        engine = null
        loadedModelId = null
        activeBackendName = "RULES_ONLY"
        performanceMonitor.updateExecutionMode("RULES_ONLY")
    }

    fun executionMode(): AiExecutionMode =
        if (engine != null) AiExecutionMode.LOCAL_LLM else AiExecutionMode.RULES_ONLY
}
