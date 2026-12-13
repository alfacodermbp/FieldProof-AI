# Sample Verification Scenario & Expected Deterministic Outcomes

> **Synthetic Dataset Notice**: All SKUs, GS1 EAN-13 codes, batch numbers, and SOP clauses in `samples/` are synthetic demonstration fixtures only and do not represent commercial customer data.

## 1. Validated EAN-13 Sample Manifest (`samples/sample_manifest.csv`)

| SKU | Product Name | EAN-13 Barcode | Check Digit Valid | Expected Qty | Batch | Expiry |
|---|---|---|---|---:|---|---|
| `DEMO-SKU-001` | Wireless Inspection Scanner (Sample) | `8901030895517` | Verified (`cv2` EAN-13) | 4 | `BATCH-S01` | `2027-08-30` |
| `DEMO-SKU-002` | Industrial Thermal Label Roll (Sample) | `8901491101837` | Verified (`cv2` EAN-13) | 10 | `BATCH-S02` | `2027-12-31` |
| `DEMO-SKU-003` | USB-C Calibration Hub (Sample) | `8901725121235` | Verified (`cv2` EAN-13) | 6 | `BATCH-S03` | `—` |
| `DEMO-SKU-004` | Protective Packaging Seal Pack (Sample) | `8902080102037` | Verified (`cv2` EAN-13) | 12 | `BATCH-S04` | `2026-10-01` |

Total expected line items: **4 SKUs**, **32 total expected units**.

## 2. Reproducible Verification Walkthrough & Expected Math

Run this exact walkthrough on-device using `Load Demo` (or by importing `samples/sample_manifest.csv`) and `samples/sample_sop.txt`:

1. Scan `barcodes/DEMO-SKU-001_8901030895517.png`: confirm observed quantity **`4`**, undamaged.
   - Outcome: Verified (`4 / 4`).
2. Scan `barcodes/DEMO-SKU-002_8901491101837.png`: confirm observed quantity **`8`** (short by 2), undamaged.
   - Outcome: `QUANTITY_MISMATCH` (`HIGH` severity) for `DEMO-SKU-002`: Expected `10`, Observed `8`.
3. Scan an arbitrary unlisted retail barcode (e.g., `5901234123457` EAN-13) and confirm observed quantity **`2`**.
   - Outcome: `UNEXPECTED_ITEM` (`MEDIUM` severity), clearly marked **Unexpected**, never assigned a fabricated expected quantity.
4. Do **not** scan `DEMO-SKU-003` (`8901725121235`).
5. Scan `barcodes/DEMO-SKU-004_8902080102037.png` on a date after `2026-10-01` (or with observed quantity **`12`**):
   - Outcome: Expired date against `2026-10-01` triggers `EXPIRED_ITEM` (`CRITICAL` severity) if readable expiry falls past inspection date; otherwise verified `12 / 12`.
6. Finish Inspection:
   - Missing item reported for `DEMO-SKU-003`: `MISSING_ITEM` (`HIGH` severity), Expected `6`, Observed `0`.
   - Deterministic verification coverage: `3 / 4` expected SKUs observed (`75.0%`), `24` expected units matched (`4 + 8 + 0 + 12 = 24`) vs `32` manifest expected (`75.0%` unit match ratio before unexpected items), plus `2` unexpected units (`DEMO` unknown item).
   - Exported PDF report reflects the exact observed values, evidence image filenames, matched SOP section citations (e.g., `Section 2`), and current `RULES_ONLY` or `LLM` execution mode without altering any deterministic counts.
