# A two-minute receiving check

**Set up before the pitch.** On a camera-equipped Android phone, grant camera permission, open SOPs and load the demo SOP. Use the [synthetic barcode images](../samples/barcodes/) on another display or printed at high contrast. Prepare four sample scanner units and eight rolls. Enable airplane mode after setup. Check Device Intelligence Lab and state the actual mode. Use a fresh inspection.

| Time | Show | What to say or verify |
|---|---|---|
| 0–15 s | Dashboard | “A shipment lists ten label rolls. We count eight. Can we show the supervisor which carton needs attention before sign-off?” |
| 15–30 s | New Inspection → Load Demo (Sample) → Start Scanning | Four synthetic SKUs, 32 expected units. No account or remote stock lookup. |
| 30–55 s | [Scanner label](../samples/barcodes/DEMO-SKU-001_8901030895517.png) · 8901030895517 | Centre the code, tap the shutter for evidence, check SKU 001 and physically count **4**. Confirm & Verify. Show 1/4 and automatic return to scanning. |
| 55–85 s | [Roll label](../samples/barcodes/DEMO-SKU-002_8901491101837.png) · 8901491101837 | Capture, change 10 to **8**, leave damage off and confirm. Show a shortage of two and 2/4 counted. Repeated preview frames must leave that count unchanged. |
| 85–110 s | Inspection Agent, then discrepancies | Show the target, evidence filename and recount advice. Open the [sample procedure](../samples/sample_sop.txt) at Section 2 if the citation is absent. Acknowledge only what was reviewed. |
| 110–135 s | Leave 003 and 004 unscanned. Finish inspection and confirm. | Two missing lines, six and twelve expected units. **12/32 matched units, 37.5%** (38% rounded), two counted SKUs and one exact quantity. Session is flagged. Additional evidence warnings depend on photo quality. |
| 135–155 s | Export PDF, reopen via History | Show the discrepancy and next step. Explain that quantity and damage are human inputs. A rules-only recommendation demonstrates local verification and retrieval. Claim model inference only with actual generated output. |

If recognition fails, show the failure, select Manual and assign the SKU. Describe the result as manual. A poor photo can correctly trigger a rescan recommendation. For an extended run including unexpected stock and expiry, use [the separate fixture](../samples/EXPECTED_RESULTS.md).
