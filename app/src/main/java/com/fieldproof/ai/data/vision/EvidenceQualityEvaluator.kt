package com.fieldproof.ai.data.vision

import android.graphics.Bitmap
import com.fieldproof.ai.domain.model.EvidenceQualityIssue
import kotlin.math.min

data class QualityAssessment(
    val blurScore: Float,
    val brightnessScore: Float,
    val issues: List<EvidenceQualityIssue>
) {
    val isAcceptable: Boolean get() = issues.isEmpty()
}

/**
 * Computes measurable image quality heuristics (Laplacian variance for blur and mean
 * luminance for lighting) plus recognition completeness checks.
 * Never guesses obscured data; flags insufficient evidence for rescan.
 */
object EvidenceQualityEvaluator {

    const val MIN_BLUR_VARIANCE = 45f
    const val MIN_MEAN_LUMA = 38f

    fun evaluateBitmapAndExtractions(
        bitmap: Bitmap,
        barcodes: List<String>,
        ocrText: String?,
        extractedIdentifiers: List<String>,
        ambiguousMatch: Boolean
    ): QualityAssessment {
        val sampleWidth = min(bitmap.width, 160)
        val sampleHeight = min(bitmap.height, 160)
        val scaled = if (bitmap.width != sampleWidth || bitmap.height != sampleHeight) {
            Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true)
        } else {
            bitmap
        }

        val pixels = IntArray(sampleWidth * sampleHeight)
        scaled.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight)
        if (scaled !== bitmap) scaled.recycle()

        val luma = FloatArray(pixels.size)
        var sumLuma = 0.0
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = y
            sumLuma += y
        }
        val meanBrightness = (sumLuma / pixels.size.coerceAtLeast(1)).toFloat()

        // Discrete 4-neighbor Laplacian variance across interior pixels
        var lapSum = 0.0
        var lapSqSum = 0.0
        var count = 0
        for (y in 1 until sampleHeight - 1) {
            val row = y * sampleWidth
            for (x in 1 until sampleWidth - 1) {
                val idx = row + x
                val lap = 4f * luma[idx] - luma[idx - 1] - luma[idx + 1] - luma[idx - sampleWidth] - luma[idx + sampleWidth]
                lapSum += lap
                lapSqSum += lap * lap
                count++
            }
        }
        val meanLap = if (count > 0) lapSum / count else 0.0
        val blurVariance = if (count > 0) ((lapSqSum / count) - (meanLap * meanLap)).toFloat() else 0f

        val issues = mutableListOf<EvidenceQualityIssue>()
        if (blurVariance < MIN_BLUR_VARIANCE) {
            issues += EvidenceQualityIssue.BLURRY_CAPTURE
        }
        if (meanBrightness < MIN_MEAN_LUMA) {
            issues += EvidenceQualityIssue.LOW_LIGHT
        }
        if (barcodes.isEmpty()) {
            issues += EvidenceQualityIssue.MISSING_BARCODE
        }
        val cleanOcr = ocrText?.trim().orEmpty()
        if (cleanOcr.length < 3 && barcodes.isEmpty()) {
            issues += EvidenceQualityIssue.UNREADABLE_TEXT
        }
        if (ambiguousMatch || (barcodes.distinct().size > 1) || (extractedIdentifiers.distinct().size > 2 && barcodes.isEmpty())) {
            issues += EvidenceQualityIssue.AMBIGUOUS_VALUE
        }

        return QualityAssessment(
            blurScore = blurVariance,
            brightnessScore = meanBrightness,
            issues = issues.distinct()
        )
    }
}
