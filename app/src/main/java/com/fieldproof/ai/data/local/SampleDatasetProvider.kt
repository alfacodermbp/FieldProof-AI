package com.fieldproof.ai.data.local

import com.fieldproof.ai.domain.model.InventoryItem
import com.fieldproof.ai.domain.model.Manifest
import com.fieldproof.ai.domain.model.ManifestSource
import java.time.Instant

/**
 * Clearly labelled synthetic demonstration dataset for offline evaluation.
 * Never represented as real commercial warehouse data.
 */
object SampleDatasetProvider {

    const val SAMPLE_MANIFEST_ID = "sample-demo-manifest-2026"
    const val SAMPLE_SOP_ID = "sample-demo-sop-2026"

    val SAMPLE_CSV: String = """
        sku,product_name,barcode,expected_quantity,batch_number,expiry_date
        DEMO-SKU-001,Wireless Inspection Scanner (Sample),8901030895517,4,BATCH-S01,2027-08-30
        DEMO-SKU-002,Industrial Thermal Label Roll (Sample),8901491101837,10,BATCH-S02,2027-12-31
        DEMO-SKU-003,USB-C Calibration Hub (Sample),8901725121235,6,BATCH-S03,
        DEMO-SKU-004,Protective Packaging Seal Pack (Sample),8902080102037,12,BATCH-S04,2026-10-01
    """.trimIndent()

    fun buildSampleManifest(): Manifest = Manifest(
        id = SAMPLE_MANIFEST_ID,
        name = "Synthetic Demo Manifest (Sample Only)",
        source = ManifestSource.SAMPLE,
        importedAt = Instant.now(),
        items = listOf(
            InventoryItem("DEMO-SKU-001", "Wireless Inspection Scanner (Sample)", "8901030895517", 4, null, null, "BATCH-S01", "2027-08-30"),
            InventoryItem("DEMO-SKU-002", "Industrial Thermal Label Roll (Sample)", "8901491101837", 10, null, null, "BATCH-S02", "2027-12-31"),
            InventoryItem("DEMO-SKU-003", "USB-C Calibration Hub (Sample)", "8901725121235", 6, null, null, "BATCH-S03", null),
            InventoryItem("DEMO-SKU-004", "Protective Packaging Seal Pack (Sample)", "8902080102037", 12, null, null, "BATCH-S04", "2026-10-01")
        )
    )

    val SAMPLE_SOP_TITLE = "Warehouse Receiving & Discrepancy SOP (Sample Demo)"
    val SAMPLE_SOP_BODY = """
        # Section 1: Barcode Verification and Evidence Capture
        Every received SKU must be verified against the active manifest using a clear, well-lit label photograph.
        If the barcode is missing, smudged, or captured with motion blur, capture a clean rescan before recording counts.
        Never increment stock counts from repeated scans of the same physical unit without manual physical count confirmation.

        # Section 2: Quantity Mismatch and Unexpected Items
        When observed physical quantity differs from expected manifest quantity, flag a QUANTITY_MISMATCH discrepancy and perform a second physical count in the bin before supervisor sign-off.
        Unexpected items not listed on the manifest must be quarantined in the holding bay and logged with photographic evidence.

        # Section 3: Batch Numbers, Expiry Dates, and Packaging Damage
        Items carrying a batch number or expiry date must have both fields compared against the manifest. Expired stock or batches within 30 days of expiry must be segregated immediately.
        Any crushed, torn, or moisture-compromised carton requires manual human confirmation as SUSPECTED_DAMAGE before release.
    """.trimIndent()
}
