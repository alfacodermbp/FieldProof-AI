package com.fieldproof.ai.data.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.fieldproof.ai.domain.model.InspectionReport
import com.fieldproof.ai.domain.model.ManifestSource
import java.io.File
import java.io.OutputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Generates an offline multi-page A4 PDF inspection audit report via Android's PdfDocument API.
 */
class PdfReportExporter(private val context: Context) {

    companion object {
        private const val PAGE_WIDTH = 595
        private const val PAGE_HEIGHT = 842
        private const val MARGIN = 36f
        private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2)
        private const val FOOTER_Y = PAGE_HEIGHT - 28f
    }

    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")
        .withZone(ZoneId.systemDefault())

    fun writePdf(report: InspectionReport, outputStream: OutputStream) {
        val doc = PdfDocument()
        try {
            val state = PageState(doc)
            state.startNewPage(report.inspectionId)

            // Title & Metadata
            state.drawHeading("FIELDPROOF AI — INSPECTION AUDIT REPORT")
            if (report.manifest?.source == ManifestSource.SAMPLE) {
                state.drawAccentLine("NOTICE: SYNTHETIC DEMONSTRATION DATASET — NOT COMMERCIAL DATA", Color.rgb(180, 90, 0))
            }
            state.drawKeyValue("Inspection ID", report.inspection.id)
            state.drawKeyValue("Session Name", report.inspection.name)
            state.drawKeyValue("Location", report.inspection.location)
            state.drawKeyValue("Inspector", report.inspection.inspectorName)
            state.drawKeyValue("Generated At", formatter.format(report.generatedAt))
            state.drawKeyValue("AI Execution Mode", report.aiExecutionMode.name)
            state.drawKeyValue("Human Verification", report.humanConfirmationSummary)
            state.space(10f)

            // Coverage & Counts
            val items = report.manifest?.items.orEmpty()
            val matchedSkus = items.count { it.observedQty != null && it.observedQty == it.expectedQty }
            val excessUnits = items.sumOf { ((it.observedQty ?: 0).toLong() - it.expectedQty).coerceAtLeast(0L) }
            val shortfallUnits = items.sumOf { item ->
                val counted = item.observedQty
                if (counted == null) 0 else (item.expectedQty - counted).coerceAtLeast(0)
            }
            val uncounted = items.filter { it.observedQty == null }.sumOf { it.expectedQty }
            state.drawSubHeading("1. Verification Summary")
            state.drawKeyValue("Session Status", report.inspection.status.name)
            state.drawKeyValue("Manifest", report.manifest?.name ?: "None imported")
            state.drawKeyValue("Expected Units", report.totalExpected.toString())
            state.drawKeyValue("Verified Units", "${report.totalVerified} (Matched SKUs: $matchedSkus/${items.size})")
            state.drawKeyValue("Counted stock", "$shortfallUnits short · $excessUnits excess")
            state.drawKeyValue("Awaiting count", "$uncounted expected units without a count")
            state.drawKeyValue("Verification Coverage", "${"%.1f".format(report.coveragePercent)}%")
            state.drawKeyValue("Discrepancies Logged", report.discrepancies.size.toString())
            state.space(10f)

            // Inventory Rows
            state.drawSubHeading("2. Expected vs Observed Inventory")
            if (items.isEmpty()) {
                state.drawWrappedBody("No manifest items recorded.")
            } else {
                items.forEach { item ->
                    val obs = item.observedQty?.toString() ?: "Unscanned"
                    val confirmed = if (item.humanConfirmed) "YES" else "PENDING"
                    val meta = buildString {
                        item.batchNumber?.let { append(" | Batch:$it") }
                        item.expiryDate?.let { append(" | Exp:$it") }
                        if (item.suspectedDamage) append(" | DAMAGE")
                    }
                    state.drawWrappedBody("• ${item.sku} — ${item.name}: Exp ${item.expectedQty}, Obs $obs | Confirmed=$confirmed$meta")
                }
            }
            state.space(10f)

            // Discrepancies
            state.drawSubHeading("3. Discrepancies & Corrective Actions")
            if (report.discrepancies.isEmpty()) {
                state.drawWrappedBody("No discrepancies detected for this session.")
            } else {
                report.discrepancies.forEachIndexed { idx, d ->
                    state.drawWrappedBody(
                        "${idx + 1}. [${d.severity.name}] ${d.type.name} (${d.itemSku ?: "Session"}) — Status: ${d.confirmationStatus.name}",
                        bold = true
                    )
                    state.drawWrappedBody("   Expected: ${d.expectedValue ?: "—"} | Observed: ${d.observedValue ?: "—"}")
                    state.drawWrappedBody("   Reason: ${d.reason}")
                    d.recommendedAction?.let { state.drawWrappedBody("   Corrective Action: $it") }
                    if (d.evidenceUris.isNotEmpty()) {
                        val fileNames = d.evidenceUris.joinToString(", ") { it.substringAfterLast('/') }
                        state.drawWrappedBody("   Evidence Refs: $fileNames")
                    }
                    state.space(4f)
                }
            }
            state.space(8f)

            // SOP References
            state.drawSubHeading("4. Referenced SOP Passages")
            if (report.sopReferences.isEmpty()) {
                state.drawWrappedBody("No matching SOP sections cited.")
            } else {
                report.sopReferences.forEach { ref ->
                    state.drawWrappedBody("• ${ref.documentTitle} — ${ref.sectionTitle}", bold = true)
                    state.drawWrappedBody("  \"${ref.snippet}\"")
                }
            }
            state.space(8f)

            // Recommendations
            if (report.aiRecommendations.isNotEmpty()) {
                state.drawSubHeading("5. Agent Audit Recommendations")
                report.aiRecommendations.forEach { rec ->
                    state.drawWrappedBody("• $rec")
                }
                state.space(8f)
            }

            // Evidence Thumbnails (up to 6 local private JPEG captures)
            val localImages = report.evidenceUris
                .map { path -> File(path.removePrefix("file:")) }
                .filter { it.exists() && it.isFile }
                .take(6)
            if (localImages.isNotEmpty()) {
                state.drawSubHeading("6. Captured Photographic Evidence (${localImages.size})")
                localImages.forEach { imgFile ->
                    val thumb = decodeThumbnail(imgFile, 140, 100)
                    if (thumb != null) {
                        state.drawThumbnail(thumb, imgFile.name)
                        thumb.recycle()
                    }
                }
                state.space(8f)
            }

            // Documented Limitations
            state.drawSubHeading("7. Documented System Limitations")
            report.limitations.forEach { limit ->
                state.drawWrappedBody("• $limit")
            }

            state.finishCurrentPage()
            doc.writeTo(outputStream)
        } finally {
            doc.close()
        }
    }

    private fun decodeThumbnail(file: File, maxW: Int, maxH: Int): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxW * 2 || opts.outHeight / sample > maxH * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    private inner class PageState(private val doc: PdfDocument) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var cursorY = MARGIN
        private var inspectionLabel = ""

        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 25, 20)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val subHeadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 65, 35)
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 20, 20)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 8f
        }
        private val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        fun startNewPage(inspectionId: String) {
            inspectionLabel = inspectionId
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            currentPage = doc.startPage(info)
            canvas = currentPage!!.canvas
            canvas?.drawColor(Color.WHITE)
            cursorY = MARGIN
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            c.drawLine(MARGIN, FOOTER_Y - 12f, PAGE_WIDTH - MARGIN, FOOTER_Y - 12f, linePaint)
            c.drawText("FieldProof AI Offline Audit • $inspectionLabel • Page $pageNumber", MARGIN, FOOTER_Y, footerPaint)
            doc.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun ensureSpace(heightNeeded: Float) {
            if (cursorY + heightNeeded > FOOTER_Y - 20f) {
                startNewPage(inspectionLabel)
            }
        }

        fun space(dp: Float) {
            cursorY += dp
        }

        fun drawHeading(text: String) {
            ensureSpace(24f)
            canvas?.drawText(text, MARGIN, cursorY + 14f, titlePaint)
            cursorY += 22f
            canvas?.drawLine(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY, linePaint)
            cursorY += 10f
        }

        fun drawAccentLine(text: String, colorInt: Int) {
            ensureSpace(16f)
            val p = Paint(boldBodyPaint).apply { color = colorInt }
            canvas?.drawText(text, MARGIN, cursorY + 11f, p)
            cursorY += 16f
        }

        fun drawSubHeading(text: String) {
            ensureSpace(22f)
            canvas?.drawText(text, MARGIN, cursorY + 12f, subHeadingPaint)
            cursorY += 18f
        }

        fun drawKeyValue(key: String, value: String) {
            drawWrappedBody("$key: $value")
        }

        fun drawWrappedBody(text: String, bold: Boolean = false) {
            val paint = if (bold) boldBodyPaint else bodyPaint
            val words = text.split(Regex("\\s+"))
            var line = StringBuilder()
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > CONTENT_WIDTH) {
                    ensureSpace(13f)
                    canvas?.drawText(line.toString(), MARGIN, cursorY + 10f, paint)
                    cursorY += 13f
                    line = StringBuilder(word)
                } else {
                    line = StringBuilder(candidate)
                }
            }
            if (line.isNotEmpty()) {
                ensureSpace(13f)
                canvas?.drawText(line.toString(), MARGIN, cursorY + 10f, paint)
                cursorY += 13f
            }
        }

        fun drawThumbnail(bitmap: Bitmap, label: String) {
            val targetW = 120
            val targetH = ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * targetW).toInt().coerceIn(50, 90)
            ensureSpace(targetH + 20f)
            val dst = Rect(
                MARGIN.toInt(),
                cursorY.toInt(),
                MARGIN.toInt() + targetW,
                cursorY.toInt() + targetH
            )
            canvas?.drawBitmap(bitmap, null, dst, null)
            canvas?.drawText(label, MARGIN + targetW + 10f, cursorY + targetH / 2f, bodyPaint)
            cursorY += targetH + 8f
        }
    }
}
