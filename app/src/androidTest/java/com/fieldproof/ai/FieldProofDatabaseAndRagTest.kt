package com.fieldproof.ai

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fieldproof.ai.data.local.*
import com.fieldproof.ai.data.rag.RoomSopRepository
import com.fieldproof.ai.data.rag.SopDocumentParser
import com.fieldproof.ai.data.report.PdfReportExporter
import com.fieldproof.ai.data.report.RoomReportRepository
import com.fieldproof.ai.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class FieldProofDatabaseAndRagTest {

    private lateinit var db: FieldProofDatabase
    private lateinit var storage: PrivateEvidenceStorage

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, FieldProofDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = PrivateEvidenceStorage(ctx)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun startResumeInspection_importManifest_searchSopFts_andGenerateOfflinePdf() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val inspRepo = RoomInspectionRepository(db, storage)
        val invRepo = RoomInventoryRepository(ctx, db)
        val sopRepo = RoomSopRepository(ctx, db, storage, SopDocumentParser(ctx))
        val reportRepo = RoomReportRepository(ctx, db, storage, inspRepo, invRepo, sopRepo, PdfReportExporter(ctx))

        // 1. Start & persist inspection
        val inspection = Inspection(
            id = "insp-e2e-1",
            name = "Dock B Session",
            location = "Bay 4",
            inspectorName = "Tester",
            status = InspectionStatus.IN_PROGRESS,
            manifestId = null,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
            completedAt = null
        )
        inspRepo.saveInspection(inspection)

        // 2. Import CSV manifest
        val csv = """
            sku,product_name,barcode,expected_quantity,batch_number,expiry_date
            TEST-SKU-1,Optical Sensor,8901234567890,5,LOT-A1,2027-06-01
        """.trimIndent()
        val manifestResult = invRepo.importCsvText("dock_b.csv", csv)
        assertTrue(manifestResult.isSuccess)
        val manifest = manifestResult.getOrThrow()
        inspRepo.updateInspection(inspection.copy(manifestId = manifest.id))

        // 3. Resume inspection from DB
        val resumed = inspRepo.getInspection("insp-e2e-1")
        assertNotNull(resumed)
        assertEquals(manifest.id, resumed!!.manifestId)

        // 4. Ingest SOP & query via FTS4
        sopRepo.loadSampleSop()
        val hits = sopRepo.searchWithReferences("barcode discrepancy", 3)
        assertTrue(hits.isNotEmpty())

        // 5. Record manual physical count & generate offline PDF
        invRepo.updateItemObservation(manifest.id, "TEST-SKU-1", 4, null, suspectedDamage = false, humanConfirmed = true)
        val report = reportRepo.generateReport("insp-e2e-1")
        assertEquals(5, report.totalExpected)
        assertEquals(4, report.totalVerified)
        assertTrue(report.discrepancies.any { it.type == DiscrepancyType.QUANTITY_MISMATCH })

        val pdfBytes = ByteArrayOutputStream()
        PdfReportExporter(ctx).writePdf(report, pdfBytes)
        assertTrue(pdfBytes.size() > 500)
        assertEquals("%PDF-", String(pdfBytes.toByteArray().copyOfRange(0, 5)))
    }
}
