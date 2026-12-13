package com.fieldproof.ai.data.perf

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.fieldproof.ai.domain.model.PerformanceMetrics
import com.fieldproof.ai.domain.model.ThermalStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Tracks real runtime latencies, memory headroom, thermal state, and controlled
 * battery measurements without inventing benchmark numbers.
 */
class PerformanceMonitor(private val context: Context) {

    private val appInitElapsedMs: Long = SystemClock.elapsedRealtime()
    private var coldStartRecordedMs: Long? = null
    private var initialBatteryPct: Int? = readBatteryPercentage()
    private var initialChargeCounterUah: Long? = readChargeCounterUah()
    private var lastBatterySampleMs: Long = 0L
    private var cachedPctDelta: Int? = null
    private var cachedMahDelta: Float? = null

    private val _metrics = MutableStateFlow(sampleSystemMetrics())
    val metrics: Flow<PerformanceMetrics> = _metrics.asStateFlow()

    fun snapshot(): PerformanceMetrics = _metrics.value

    fun markFirstFrameRendered() {
        if (coldStartRecordedMs == null) {
            coldStartRecordedMs = (SystemClock.elapsedRealtime() - appInitElapsedMs).coerceAtLeast(1L)
            refreshSystemSnapshot()
        }
    }

    fun recordCameraFrameLatency(ms: Long) {
        _metrics.update {
            sampleSystemMetrics(base = it).copy(cameraFrameLatencyMs = ms)
        }
    }

    fun recordVisionLatencies(barcodeMs: Long?, ocrMs: Long?) {
        _metrics.update {
            sampleSystemMetrics(base = it).copy(
                barcodeLatencyMs = barcodeMs ?: it.barcodeLatencyMs,
                ocrLatencyMs = ocrMs ?: it.ocrLatencyMs
            )
        }
    }

    fun recordInferenceLatency(totalMs: Long, firstTokenMs: Long?, mode: String) {
        _metrics.update {
            sampleSystemMetrics(base = it).copy(
                inferenceLatencyMs = totalMs,
                firstTokenLatencyMs = firstTokenMs ?: it.firstTokenLatencyMs,
                executionMode = mode
            )
        }
    }

    fun updateExecutionMode(mode: String?) {
        _metrics.update {
            sampleSystemMetrics(base = it).copy(executionMode = mode)
        }
    }

    fun refreshSystemSnapshot(): PerformanceMetrics {
        val updated = sampleSystemMetrics(base = _metrics.value)
        _metrics.value = updated
        return updated
    }

    fun currentThermalStatus(): ThermalStatus? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalStatus.NONE
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatus.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatus.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalStatus.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL -> ThermalStatus.CRITICAL
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalStatus.EMERGENCY
            else -> null
        }
    }

    /**
     * Thermal-aware throttling interval for camera frame analysis.
     */
    fun recommendedFrameIntervalMs(): Long {
        return when (currentThermalStatus()) {
            ThermalStatus.SEVERE, ThermalStatus.CRITICAL, ThermalStatus.EMERGENCY -> 2000L
            ThermalStatus.MODERATE -> 1200L
            ThermalStatus.LIGHT -> 750L
            ThermalStatus.NONE, null -> 550L
        }
    }

    fun shouldThrottleHeavyAi(): Boolean {
        return when (currentThermalStatus()) {
            ThermalStatus.SEVERE, ThermalStatus.CRITICAL, ThermalStatus.EMERGENCY -> true
            else -> false
        }
    }

    private fun sampleSystemMetrics(base: PerformanceMetrics? = null): PerformanceMetrics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val availMb = if (memInfo.availMem > 0) memInfo.availMem / (1024L * 1024L) else null
        val totalMb = if (memInfo.totalMem > 0) memInfo.totalMem / (1024L * 1024L) else null

        val now = SystemClock.elapsedRealtime()
        if (now - lastBatterySampleMs >= 10_000L) {
            lastBatterySampleMs = now
            val curPct = readBatteryPercentage()
            cachedPctDelta = if (initialBatteryPct != null && curPct != null) (initialBatteryPct!! - curPct) else cachedPctDelta
            val curCharge = readChargeCounterUah()
            cachedMahDelta = if (initialChargeCounterUah != null && curCharge != null) {
                ((initialChargeCounterUah!! - curCharge) / 1000f).takeIf { it >= 0f }
            } else cachedMahDelta
        }

        return PerformanceMetrics(
            inferenceLatencyMs = base?.inferenceLatencyMs,
            ocrLatencyMs = base?.ocrLatencyMs,
            barcodeLatencyMs = base?.barcodeLatencyMs,
            availableMemoryMb = availMb,
            totalMemoryMb = totalMb,
            thermalStatus = currentThermalStatus(),
            executionMode = base?.executionMode,
            coldStartMs = coldStartRecordedMs ?: base?.coldStartMs,
            cameraFrameLatencyMs = base?.cameraFrameLatencyMs,
            firstTokenLatencyMs = base?.firstTokenLatencyMs,
            batteryDrainMah = cachedMahDelta ?: base?.batteryDrainMah,
            batteryPercentDelta = cachedPctDelta ?: base?.batteryPercentDelta
        )
    }

    private fun readBatteryPercentage(): Int? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return ((level * 100f) / scale).toInt()
    }

    private fun readChargeCounterUah(): Long? {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
        val uah = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        return if (uah > 0L) uah else null
    }
}
