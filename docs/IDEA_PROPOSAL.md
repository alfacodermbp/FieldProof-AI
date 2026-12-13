# FieldProof AI — Round 1 Idea Proposal (iQOO Builders Cup India Edition 2026)

- **Project**: FieldProof AI — See. Verify. Act.
- **Track**: Productivity
- **Developer**: Mayank Bhashkar Pathak (`Rungta International Skills University`)
- **Repository**: https://github.com/alfacodermbp/FieldProof-AI

> **Round 1 vs MVP Clarification**: Round 1 evaluates problem relevance, mobile architecture, feasibility, and societal/business impact. Alongside this proposal, an offline-first Android MVP codebase exists in Kotlin/Jetpack Compose (`24/24` passing JVM unit tests across 9 suites, `lintDebug` passing with zero errors, debug/release APKs building cleanly), with hardware screenshots captured on a OnePlus 9 Pro (`LE2121`). Extended hardware benchmarks remain explicitly separated from proposed roadmap items.

---

## 1. Innovation (25 Marks)

1. **Deterministic Verification + Bounded Edge Reasoning Split**:
   Instead of letting an on-device LLM hallucinate stock counts or override discrepancies, FieldProof AI separates factual verification (`VerificationEngine`) from bounded reasoning (`InspectionAgentEngine`). The optional local LLM only proposes grounded actions and corrective explanations within an explicit `AgentActionType` allowlist.
2. **Physical-World Prompt-Injection Security**:
   Scanned OCR label text and imported SOP documents are wrapped in `<untrusted_data>` isolation tags and verified against active manifest SKUs, captured evidence IDs, and retrieved SOP section headers in `PromptSecurityGuard`.
3. **Offline SQLite FTS4 SOP RAG + Deterministic Prioritisation**:
   Unresolved anomalies (expiry/batch risk > missing/quantity discrepancy > unexpected stock > incomplete evidence) are deterministically prioritized and paired with local SOP citations.

---

## 2. Mobile Relevance (25 Marks)

- **CameraX ROI Pipeline**: Center-bracket cropping focuses OCR on the relevant carton label, manages Camera2 YUV strides safely, toggles torch/tap-to-focus in low-light aisles, and pauses analysis automatically during confirmation dialogs.
- **On-Device ML Kit & LiteRT-LM**: Bundled Barcode (`17.3.0`) & OCR (`16.0.1`) models plus optional 64-bit `LiteRT-LM` weights (`Qwen3 0.6B`, `Gemma 4 E2B`, `Gemma 3n E2B`) operate directly on the smartphone without server round trips.
- **Thermal & Power Awareness**: `PowerManager.currentThermalStatus` scales analysis intervals and suspends heavy neural inference or non-essential UI animations at `SEVERE`+ thermal states while preserving deterministic inventory counting.

---

## 3. Feasibility & Business Viability (25 Marks)

### Target Customers
- **Small Retailers** managing backroom stock and incoming vendor deliveries.
- **Warehouses & Receiving Docks** running spot-checks and cycle audits in shielded aisles.
- **Inventory Managers** needing photo-verified discrepancy logs and SOP accountability.
- **Delivery Verification Teams** reconciling multi-box dispatches on location.
- **Small and Medium-Sized Businesses (SMBs)** replacing paper clipboards without dedicated RF hardware.

### Value Proposition
- **Reduce manual stock-verification effort** through fast barcode matching and auto-filled expected counts.
- **Identify discrepancies earlier** (quantity variances, unexpected cartons, batch/expiry risks) at receiving time.
- **Improve inspection traceability** with immutable local evidence images, timestamps, and cited SOP clauses.
- **Reduce dependence on specialised scanning equipment** by using an existing Android `8.0+` smartphone.
- **Enable inspections in low-connectivity environments** with full offline execution (`RULES_ONLY` or local weights).

### Proposed Business Model *(Proposed Concept — Not Existing Revenue or Validated Demand)*
- **Core Individual Tier (Free / Open-Source)**: Single-device offline CSV import, camera barcode/OCR verification, local SOP retrieval, `RULES_ONLY`/local LLM execution, and PDF audit export with no account lock-in.
- **Optional Advanced Business Tier (Proposed)**: Multi-device team sync, central manifest distribution, supervisor exception dashboards, ERP/accounting webhooks, and centralized SOP version control for multi-site SMB teams.

### Sourced Competitor Comparison
Commercial mobile barcode apps such as **Sortly** and **Orca Scan** also support smartphone scanning with offline local caching and cloud sync on reconnect, scaling via recurring monthly per-seat/row SaaS pricing (~$20–$299/mo per published vendor tiers). **FieldProof AI** complements and differentiates itself in offline audit workflows by combining deterministic discrepancy rules (`10` variance classes), offline FTS4 SOP retrieval, bounded local LLM explanations with `<untrusted_data>` security guards, and local evidence-embedded PDFs with zero mandatory cloud dependency. *(No claim of being the "world's first" or exclusive solution is made.)*

---

## 4. Real-World Impact (25 Marks)

- **Zero-Connectivity Resilience**: Designed for basements, rural pharmacies, metal-roofed godowns, and field checkpoints where network drops block cloud tools.
- **Lower Hardware Barrier**: Replaces ₹40,000+ proprietary handheld terminals for micro-businesses using existing Android smartphones (`minSdk 26`).
- **Audit Integrity**: Prevents accidental double-counting from repeated barcode frames and enforces explicit human confirmation for physical quantities and suspected carton damage.
