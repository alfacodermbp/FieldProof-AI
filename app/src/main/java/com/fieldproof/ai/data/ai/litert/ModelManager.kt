package com.fieldproof.ai.data.ai.litert

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import com.fieldproof.ai.data.local.PrivateEvidenceStorage
import com.fieldproof.ai.domain.model.ModelCandidate
import com.fieldproof.ai.domain.model.ModelSetupState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages local availability checks, RAM/disk compatibility, explicit setup download,
 * SHA-256 verification, cancellation, and deletion of LiteRT-LM model artifacts.
 */
class ModelManager(
    private val context: Context,
    private val storage: PrivateEvidenceStorage
) {
    private val _setupState = MutableStateFlow<ModelSetupState>(ModelSetupState.NotInstalled)
    val setupState: StateFlow<ModelSetupState> = _setupState.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    fun refreshState(modelId: String): ModelSetupState {
        val candidate = ModelCatalog.findById(modelId)
        val file = modelFileFor(candidate)
        val state = if (isArtifactValid(file)) {
            ModelSetupState.Installed(
                modelId = candidate.id,
                filePath = file.absolutePath,
                sizeBytes = file.length()
            )
        } else {
            ModelSetupState.NotInstalled
        }
        if (_setupState.value !is ModelSetupState.Downloading && _setupState.value !is ModelSetupState.Verifying) {
            _setupState.value = state
        }
        return state
    }

    fun modelFileFor(candidate: ModelCandidate): File =
        File(storage.modelsRoot, candidate.artifactFileName)

    fun isArtifactValid(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        // Reject tiny error payloads / truncated stubs; valid .litertlm bundles are tens/hundreds of MB
        return file.length() >= 10L * 1024L * 1024L
    }

    fun checkDeviceCompatibility(candidate: ModelCandidate): Result<Unit> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalMb = memInfo.totalMem / (1024L * 1024L)
            if (totalMb in 1 until candidate.minRamMb) {
                return Result.failure(
                    IllegalStateException(
                        "${candidate.displayName} recommends ${candidate.minRamMb} MB RAM, device has ${totalMb} MB."
                    )
                )
            }
        }
        val stat = StatFs(storage.modelsRoot.absolutePath)
        val freeBytes = stat.availableBytes
        val requiredBytes = (candidate.expectedSizeBytes * 1.15).toLong()
        if (freeBytes < requiredBytes) {
            val needMb = requiredBytes / (1024L * 1024L)
            val freeMb = freeBytes / (1024L * 1024L)
            return Result.failure(
                IllegalStateException("Insufficient storage: need ~${needMb} MB free, only ${freeMb} MB available.")
            )
        }
        return Result.success(Unit)
    }

    suspend fun downloadModel(candidate: ModelCandidate, offlineOnly: Boolean): Result<File> =
        coroutineScope {
            if (offlineOnly) {
                val msg = "Offline-Only mode is enabled. Disable Offline-Only in Settings temporarily to download ${candidate.displayName}."
                _setupState.value = ModelSetupState.Failed(candidate.id, msg)
                return@coroutineScope Result.failure(IllegalStateException(msg))
            }

            checkDeviceCompatibility(candidate).onFailure { err ->
                _setupState.value = ModelSetupState.Failed(candidate.id, err.message ?: "Device incompatible.")
                return@coroutineScope Result.failure(err)
            }

            val targetFile = modelFileFor(candidate)
            if (isArtifactValid(targetFile)) {
                _setupState.value = ModelSetupState.Installed(candidate.id, targetFile.absolutePath, targetFile.length())
                return@coroutineScope Result.success(targetFile)
            }

            val partFile = File(storage.modelsRoot, "${candidate.artifactFileName}.part")
            downloadJob = coroutineContext[Job]

            withContext(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    val existingBytes = if (partFile.exists()) partFile.length() else 0L
                    _setupState.value = ModelSetupState.Downloading(
                        modelId = candidate.id,
                        progress = 0f,
                        bytesRead = existingBytes,
                        totalBytes = candidate.expectedSizeBytes
                    )

                    conn = (URL(candidate.downloadUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        instanceFollowRedirects = true
                        if (existingBytes > 0L) {
                            setRequestProperty("Range", "bytes=$existingBytes-")
                        }
                    }
                    conn.connect()
                    val code = conn.responseCode
                    if (code !in 200..299 && code != 206) {
                        error("HTTP $code while downloading ${candidate.displayName} (may require license acceptance or connectivity).")
                    }
                    val append = (code == 206 && existingBytes > 0L)
                    if (!append && partFile.exists()) partFile.delete()

                    val contentLen = conn.contentLengthLong
                    val totalBytes = when {
                        contentLen > 0 && append -> existingBytes + contentLen
                        contentLen > 0 -> contentLen
                        else -> candidate.expectedSizeBytes
                    }

                    var bytesDownloaded = if (append) existingBytes else 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(partFile, append).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var lastUiEmit = 0L
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                bytesDownloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUiEmit >= 200L) {
                                    lastUiEmit = now
                                    val progress = if (totalBytes > 0L) {
                                        (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 0.99f)
                                    } else 0f
                                    _setupState.value = ModelSetupState.Downloading(
                                        candidate.id,
                                        progress,
                                        bytesDownloaded,
                                        totalBytes
                                    )
                                }
                            }
                        }
                    }

                    if (!isActive) throw CancellationException("Model download cancelled by user.")

                    _setupState.value = ModelSetupState.Verifying(candidate.id)
                    if (!isArtifactValid(partFile)) {
                        partFile.delete()
                        error("Downloaded file failed minimum size/integrity verification.")
                    }
                    candidate.expectedSha256?.let { expectedHash ->
                        val actual = storage.sha256File(partFile)
                        if (!actual.equals(expectedHash, ignoreCase = true)) {
                            partFile.delete()
                            error("Model SHA-256 verification failed (expected $expectedHash, got $actual).")
                        }
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!partFile.renameTo(targetFile)) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    _setupState.value = ModelSetupState.Installed(candidate.id, targetFile.absolutePath, targetFile.length())
                    Result.success(targetFile)
                } catch (ce: CancellationException) {
                    _setupState.value = ModelSetupState.NotInstalled
                    Result.failure(ce)
                } catch (e: Exception) {
                    val msg = e.message ?: "Model download failed."
                    _setupState.value = ModelSetupState.Failed(candidate.id, msg)
                    Result.failure(e)
                } finally {
                    conn?.disconnect()
                    downloadJob = null
                }
            }
        }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        if (_setupState.value is ModelSetupState.Downloading) {
            _setupState.value = ModelSetupState.NotInstalled
        }
    }

    suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        val candidate = ModelCatalog.findById(modelId)
        modelFileFor(candidate).delete()
        File(storage.modelsRoot, "${candidate.artifactFileName}.part").delete()
        _setupState.value = ModelSetupState.NotInstalled
    }
}
