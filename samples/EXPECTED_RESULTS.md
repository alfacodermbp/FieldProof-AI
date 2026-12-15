# Extended synthetic receiving check

Start a fresh inspection with Load Demo or [the equivalent CSV](sample_manifest.csv). Load [the sample SOP](sample_sop.txt). Use [the four EAN-13 images](barcodes/). These are expected results, separate from the shorter [pitch run](../docs/DEMO_GUIDE.md).

| SKU suffix | EAN-13 | Expected | Enter | Finding |
|---|---|---:|---:|---|
| 001 | 8901030895517 | 4 | 4 | Exact count |
| 002 | 8901491101837 | 10 | 8 | QUANTITY_MISMATCH, critical, two short |
| 003 | 8901725121235 | 6 | Leave unscanned | MISSING, critical at finish |
| 004 | 8902080102037 | 12 | 12 | Exact count. EXPIRY_ISSUE, critical after 2026-10-01 using manifest expiry if no other date is extracted |
| Unlisted | 5901234123457 | — | 2 | UNEXPECTED, warning. Supply this additional label separately |

Assume undamaged items, no conflicting OCR and readable photos. Before finishing, 003 is unresolved. After finishing, the inspection is flagged. Three of four manifest rows were counted, two quantities match exactly and 24 of 32 expected units match (75%). The two unexpected units cannot offset a shortage. Inspect the evidence and confirm the second count under Section 2. Check the PDF against these values. Review any extra warnings from actual capture conditions separately.
