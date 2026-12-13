# FieldProof AI — Round 1 Idea Proposal (iQOO Builders Cup India Edition 2026)

- **Project**: FieldProof AI — See. Verify. Act.
- **Track**: Productivity
- **Developer**: Mayank Bhashkar Pathak (`Rungta International Skills University`)
- **Repository**: https://github.com/alfacodermbp/FieldProof-AI

> **Round 1 vs MVP Clarification**: Round 1 focuses on validating the problem, mobile architecture, feasibility, and societal/business impact. Alongside this proposal, an offline-first Android MVP codebase has been implemented in Kotlin/Jetpack Compose and verified across JVM unit suites (`23/23` passing across 9 suites), `lintDebug` (`0` Fatal/Errors), and debug/release APK builds, with initial UI & Dev Lab telemetry screenshots captured on a OnePlus 9 Pro (`LE2121`). Extended physical smartphone optical label/PDF/thermal stress tests and live LiteRT-LM token generation benchmarks remain scheduled for the post-Round-1 hardware prototype phase.

---

## 1. Innovation (25 Marks)

1. **Deterministic Verification + Bounded Edge Reasoning Split**:
   Instead of letting an on-device LLM hallucinate inventory counts or override discrepancies, FieldProof AI separates factual verification (`VerificationEngine`) from language reasoning (`InspectionAgentEngine`). The LLM (optional `LiteRT-LM`) strictly operates as a bounded recommender over verified state, with an automatic `RULES_ONLY` fallback.
2. **Untrusted-Content Prompt Security for Physical World Inputs**:
   Barcodes, OCR carton labels, and imported SOP manuals are explicitly sandboxed as untrusted data (`<untrusted_data>` isolation + JSON allowlist + SKU/evidence/SOP verification in `PromptSecurityGuard`) so printed adversarial strings on a package cannot mark unverified stock as verified.
3. **Offline SQLite FTS4 SOP RAG**:
   Every discrepancy recommendation cites an actual retrieved SOP document/section rather than generic advice, functioning without internet access.

---

## 2. Mobile Relevance (25 Marks)

FieldProof AI solves a problem that strictly requires a mobile edge device:
- **Live CameraX Pipeline**: Center-bracket ROI cropping avoids noisy background shelf posters, handles Camera2 YUV strides cleanly, controls torch/autofocus for dimly lit aisles, and pauses analysis automatically during confirmation dialogs.
- **On-Device ML Kit & LiteRT-LM**: Barcode decoding (`UPC-A`, `EAN-13`, `QR`, `Code-128`), scoped Latin OCR, and optional compact local LLMs (`Qwen3-0.6B`, `Gemma 4 E2B`) execute natively on phone CPU/GPU without server round trips.
- **Thermal-Aware Resilience**: Reads `PowerManager.currentThermalStatus`, dynamically slows frame intervals, and suspends optional neural inference and UI motion under `SEVERE`+ thermal states so warehouse shifts do not fail from throttling.

---

## 3. Feasibility (25 Marks)

- **Proven Open-Source Stack**: Built entirely with production Android Jetpack libraries (`Compose`, `Room v2 + FTS4`, `CameraX`, `DataStore`), Google ML Kit offline artifacts, Android `PdfDocument`, and `litertlm-android:0.10.2`.
- **Transparent Scope Boundaries**: Rather than claiming unreliable zero-shot visual unit counting or synthetic defect detection without a domain dataset, the MVP pairs automated barcode/batch/expiry/quality checks with fast human-confirmed counts and damage flags.
- **Implemented vs Proposed Status**:
  - **Implemented & Verified**: Room v2 persistence, CSV import validation, UPC-A/EAN-13 barcode matching, deterministic discrepancy verification, FTS4 SOP search, prompt-injection defense, offline A4 PDF export/share, interactive Compose UI, and JVM unit + API 35 emulator tests.
  - **Hardware Verification Pending**: Extended physical phone optical scan tests, battery drain curves, and on-device `LiteRT-LM` latency benchmarks on target iQOO hardware.

---

## 4. Real-World Impact (25 Marks)

- **Zero-Connectivity Workplaces**: Ideal for Indian MSME warehouses, rural/semi-urban medical distributors, retail stockrooms, and metal-roofed hubs where cellular coverage drops.
- **Hardware Access without Lock-In**: Runs on any Android `8.0+` (`API 26+`) smartphone without buying ₹40,000+ proprietary handheld RF scanners or paying recurring cloud SaaS fees.
- **Auditability & Loss Reduction**: Prevents ghost inventory, catches batch mismatches and near-expiry cartons early, deduplicates accidental multi-frame barcode scans, and exports tamper-transparent offline PDFs with attached local evidence references.
