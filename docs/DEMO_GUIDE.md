# FieldProof AI — Reproducible Offline Demo Guide

This guide walks evaluators step by step through a deterministic offline inspection using the bundled synthetic fixtures in [samples/](../samples/).

> **Offline Capability Note**: Core manifest import, barcode scanning, OCR evidence capture, deterministic verification, SQLite FTS4 SOP retrieval, `RULES_ONLY` agent recommendations (or loaded `.litertlm` weights), and PDF export work offline without internet connectivity once installed (confirmed in Airplane Mode testing by the developer).

---

## Demo Fixtures Used
- **Manifest**: [samples/sample_manifest.csv](../samples/sample_manifest.csv) (`4` SKUs, `32` total expected units)
- **SOP Manual**: [samples/sample_sop.txt](../samples/sample_sop.txt)
- **Verified EAN-13 Labels**: [samples/barcodes/](../samples/barcodes/)

| SKU | Product Name | EAN-13 Barcode | Expected Qty | Batch | Expiry |
|---|---|---|---:|---|---|
| `DEMO-SKU-001` | Wireless Inspection Scanner (Sample) | `8901030895517` | 4 | `BATCH-S01` | `2027-08-30` |
| `DEMO-SKU-002` | Industrial Thermal Label Roll (Sample) | `8901491101837` | 10 | `BATCH-S02` | `2027-12-31` |
| `DEMO-SKU-003` | USB-C Calibration Hub (Sample) | `8901725121235` | 6 | `BATCH-S03` | `—` |
| `DEMO-SKU-004` | Protective Packaging Seal Pack (Sample) | `8902080102037` | 12 | `BATCH-S04` | `2026-10-01` |

---

## 10-Step Walkthrough & Expected Outcomes

1. **Load Sample Manifest**: Tap **New Inspection** -> select **Load Demo (Sample)**. Confirm the synthetic dataset notice banner renders and `4` manifest SKUs (`32` expected units) appear.
2. **Import Offline SOP**: In **SOPs**, tap **Load Demo SOP** (or import `samples/sample_sop.txt`) so SQLite FTS4 indexes Sections 1–3.
3. **Scan a Valid Matched Barcode**: Open **Start Scanning** and point the ROI frame at `samples/barcodes/DEMO-SKU-001_8901030895517.png`.
   - *Expected*: Barcode matches `DEMO-SKU-001`; auto-fills expected quantity `4`. Confirm **`4`** undamaged -> saves evidence in Room, clears dialog, and resumes scanning (`1/4` SKUs verified).
4. **Trigger & Detect a Quantity Discrepancy**: Scan `samples/barcodes/DEMO-SKU-002_8901491101837.png` (expected `10`). Enter observed quantity **`8`**.
   - *Expected*: Verification engine records a **`QUANTITY_MISMATCH`** (`CRITICAL` / `WARNING` variance `-2`) linked to the captured image URI.
5. **Receive Evidence-Grounded Agent Recommendation & SOP Citation**: Inspect the next-action card.
   - *Expected*: Agent prioritizes the unresolved `DEMO-SKU-002` variance (`LOG_DISCREPANCY_ACTION`), cites SOP **Section 2: Quantity Mismatch and Unexpected Items**, and states why manual bin recount sign-off is required.
6. **Scan an Expiry-Sensitive Item (`DEMO-SKU-004`)**: Scan `samples/barcodes/DEMO-SKU-004_8902080102037.png` and confirm observed quantity **`12`**.
   - *Expected*: Manifest expiry `2026-10-01` vs current date triggers an **`EXPIRY_ISSUE`** warning/quarantine prompt citing SOP **Section 3**, prioritized above lower-severity items.
7. **Scan an Unexpected Item**: Scan an unlisted EAN-13/QR barcode (not in `sample_manifest.csv`) and confirm observed quantity **`2`**.
   - *Expected*: Flagged cleanly as **`UNEXPECTED`** with no fabricated expected quantity.
8. **Verify Missing Inventory Calculation**: Intentionally skip `DEMO-SKU-003` (`8901725121235`) and tap **Finish Inspection**.
   - *Expected*: Engine prompts about open items/discrepancies and logs **`MISSING`** (`Expected: 6, Observed: 0`) for `DEMO-SKU-003`.
9. **Review Interactive Report**: Verify the report displays `24 / 32` verified expected units (`75.0%` coverage), `8` shortfall units, `0` excess units, `1` unexpected item, discrepancy severity bars, timeline, human confirmation summary, and active execution mode (`RULES_ONLY` or `LOCAL_LLM`).
10. **Export Offline A4 PDF**: Tap **Export PDF** or **Share PDF**.
    - *Expected*: Generates a local multi-page A4 PDF embedding expected-vs-observed breakdowns, discrepancies, cited SOP passages, evidence references, and synthetic dataset attribution.
