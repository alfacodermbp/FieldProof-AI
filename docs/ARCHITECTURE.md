# FieldProof AI — Architecture & Technical Specifications

## System Layers

```text
┌──────────────────────────────────────────────────────────────────────────┐
│                        UI Layer (Jetpack Compose)                        │
│  Onboarding · Home · Inventory · Camera · Agent · Discrepancy · Report  │
│  SopLibrary · History · DevLab · Settings                                │
│  - Dark Industrial Material 3 theme (#090D0B / #141C17 / #B6F34A)        │
│  - Lightweight Canvas 3D wireframe core & spring press feedback          │
│  - Reduced-motion and SEVERE thermal animation suspension                │
└───────────────────────────────────┬──────────────────────────────────────┘
                                    │ StateFlow + collectAsStateWithLifecycle()
┌───────────────────────────────────▼──────────────────────────────────────┐
│                         Domain Layer (Pure Kotlin)                       │
│  Models · Repository Interfaces · VerificationEngine                     │
│  PromptSecurityGuard · InspectionAgentEngine · ReportBuilder             │
└───────────────────────────────────┬──────────────────────────────────────┘
                                    │ Implemented by Data Layer (DI: AppContainer)
┌───────────────────────────────────▼──────────────────────────────────────┐
│                               Data Layer                                 │
│  Room v2 (9 tables + FTS4 + MIGRATION_1_2) · PrivateEvidenceStorage      │
│  CsvManifestParser (RFC-4180, leading-zero strings, 2 MB / 5000 cap)     │
│  CameraSessionManager (ROI-cropped CameraX + stride-safe YUV + pause)    │
│  MlKitVisionProcessor (Barcode + ROI-scoped OCR + IdentifierExtractor)   │
│  RoomSopRepository (FTS4 + lexical RAG) · PdfReportExporter (A4 PDF)     │
│  HybridAiEngineRepository (LiteRT-LM + Rules-Only fallback)              │
│  PerformanceMonitor (Runtime telemetry & thermal guardrails)             │
└──────────────────────────────────────────────────────────────────────────┘
```

## Functional & Non-Functional Requirements

| ID | Requirement | Architectural Enforcement |
|---|---|---|
| **FR-01 / NFR-01** | Offline-first operation | Room, ML Kit bundled models, FTS4, and `PdfDocument` work in Airplane Mode |
| **FR-02** | Strict manifest validation | `CsvManifestParser` validates headers, negative qtys, duplicate SKUs/barcodes |
| **FR-03** | Barcode matching & deduplication | String-based leading-zero preservation + UPC-A/EAN-13 equivalence; repeat scans never inflate counts |
| **FR-04** | Quality checks over guessing | Laplacian blur & luma evaluation flag poor evidence rather than fabricating values |
| **FR-05** | Deterministic verification | `VerificationEngine` flags all 10 `DiscrepancyType`s independent of AI |
| **FR-06 / NFR-02** | Prompt-injection safety | `PromptSecurityGuard` isolates OCR/SOP inputs in `<untrusted_data>` tags and enforces allowlists |
| **FR-07** | Bounded agent loop | `Observe -> Verify -> Retrieve -> Reason -> Plan -> Confirm` with repeat cap and audit log |
| **FR-08 / NFR-03** | Thermal & memory efficiency | Throttled CameraX frames, preview OCR disabled, optional LLM/motion paused on `SEVERE` thermal |
| **FR-09** | Offline PDF export & sharing | Multi-page A4 `PdfDocument` exported via SAF or shared via `FileProvider` `ClipData` grants |

## Room v2 Schema (`FieldProofDatabase`)

- `manifests`, `inventory_items`
- `inspections`
- `scan_observations`, `evidence_metadata`
- `discrepancies`
- `sop_documents`, `sop_chunks`, `sop_chunks_fts` (`@Fts4`)
- `agent_actions`
- `reports`

Schema evolution from v1 to v2 is handled via non-destructive `MIGRATION_1_2`.
