package com.fieldproof.ai.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Manages application-private storage inside [Context.getFilesDir] for:
 * - Captured inspection evidence images (JPEG, bounded resolution)
 * - Imported SOP document copies
 * - Generated offline PDF inspection reports
 * - Downloaded local LLM model artifacts
 */
class PrivateEvidenceStorage(private val context: Context) {

    val evidenceRoot: File get() = File(context.filesDir, "evidence").apply { mkdirs() }
    val reportsRoot: File get() = File(context.filesDir, "reports").apply { mkdirs() }
    val sopsRoot: File get() = File(context.filesDir, "sops").apply { mkdirs() }
    val modelsRoot: File get() = File(context.filesDir, "models").apply { mkdirs() }

    data class SavedEvidenceFile(
        val file: File,
        val uriString: String,
        val sizeBytes: Long,
        val sha256: String,
        val widthPx: Int,
        val heightPx: Int
    )

    fun saveEvidenceBitmap(inspectionId: String, bitmap: Bitmap, quality: Int = 85): SavedEvidenceFile {
        val dir = File(evidenceRoot, sanitizePathSegment(inspectionId)).apply { mkdirs() }
        val file = File(dir, "ev_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        val bytes = file.readBytes()
        return SavedEvidenceFile(
            file = file,
            uriString = Uri.fromFile(file).toString(),
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256Hex(bytes),
            widthPx = bitmap.width,
            heightPx = bitmap.height
        )
    }

    fun createReportPdfFile(inspectionId: String): File {
        val safeId = sanitizePathSegment(inspectionId)
        return File(reportsRoot, "FieldProof_Report_${safeId}_${System.currentTimeMillis()}.pdf")
    }

    fun shareableUriFor(file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun deleteEvidenceForInspection(inspectionId: String) {
        val dir = File(evidenceRoot, sanitizePathSegment(inspectionId))
        if (dir.exists()) dir.deleteRecursively()
    }

    fun deleteAllUserData() {
        evidenceRoot.deleteRecursively()
        reportsRoot.deleteRecursively()
        sopsRoot.deleteRecursively()
        evidenceRoot.mkdirs()
        reportsRoot.mkdirs()
        sopsRoot.mkdirs()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sanitizePathSegment(input: String): String =
        input.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifEmpty { "default" }
}
