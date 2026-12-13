# FieldProof AI — Architecture

## Overview

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                             UI Layer (Compose)                          │
│  Onboarding · Home · Inventory · Camera · Agent · Discrepancy · Report │
│  SopLibrary · History · DevLab · Settings                               │
└──────────────────────────────────┬──────────────────────────────────────┘
                                   │ StateFlow + collectAsStateWithLifecycle()
┌──────────────────────────────────▼──────────────────────────────────────┐
│                           Domain Layer (Pure Kotlin)                    │
│  Models · Repository Interfaces · VerificationEngine                    │
│  PromptSecurityGuard · InspectionAgentEngine · ReportBuilder            │
└──────────────────────────────────┬──────────────────────────────────────┘
                                   │ Implemented by
┌──────────────────────────────────▼──────────────────────────────────────┐
│                              Data Layer                                 │
│  Room (9 entities + SOP FTS4, MIGRATION_1_2) · PrivateEvidenceStorage   │
│  DataStoreSettingsRepository · CsvManifestParser                        │
│  CameraSessionManager (CameraX) · MlKitVisionProcessor                  │
│  RoomSopRepository · HybridAiEngineRepository (LiteRT-LM + Rules-Only)  │
│  PdfReportExporter · PerformanceMonitor · ConnectivityMonitor           │
└─────────────────────────────────────────────────────────────────────────┘
```

## Key Architectural Guarantees

1. **Deterministic Verification is Source of Truth**:
   `VerificationEngine` operates strictly in Kotlin over expected manifest items, deduplicated barcode scans, OCR/extracted fields, and explicit human confirmations (`confirmedQty`, `suspectedDamage`). Neither the on-device LLM nor repeated camera frames can mutate verified stock quantities or erase discrepancies.
2. **Scoped Agent Workflow**:
   `InspectionAgentEngine` runs `Observe -> Verify -> Retrieve -> Reason -> Plan -> Confirm`, enforcing a recent-step loop cap, `AgentActionType` allowlist validation, and persistence of `AgentActionLog` audit entries in Room.
3. **Strict Untrusted-Data Boundary**:
   `PromptSecurityGuard` encloses OCR text, barcode payloads, and SOP snippets in `<untrusted_data>` tags, strips breakout tags, flags adversarial prompt patterns, and validates that every LLM-proposed SKU, evidence ID, and SOP citation actually exists in the current session context.
4. **Offline-First Private Storage**:
   Captured JPEGs (`evidence/`), ingested SOP text snapshots (`sops/`), offline audit PDFs (`reports/`), and optional model bundles (`models/`) live exclusively inside `Context.filesDir` under `PrivateEvidenceStorage`. Sharing PDFs grants temporary read URI permission via `FileProvider`.
5. **Lifecycle-Safe Camera & Thermal Guardrails**:
   `CameraSessionManager` throttles preview analysis via `STRATEGY_KEEP_ONLY_LATEST`, unbinds cleanly on `ON_PAUSE`, closes every `ImageProxy`, and releases executors on dispose. `PerformanceMonitor` checks `PowerManager.currentThermalStatus` and switches `LiteRtLmRuntime` to lighter context windows or `RULES_ONLY` fallback on `SEVERE`+ thermal states.

## Database Schema (Room v2)

Tables in `FieldProofDatabase`:
- `manifests`
- `inventory_items`
- `inspections`
- `scan_observations`
- `evidence_metadata`
- `discrepancies`
- `sop_documents`
- `sop_chunks` + `sop_chunks_fts` (`@Fts4`)
- `agent_actions`
- `reports`

Explicit `MIGRATION_1_2` handles upgrades from schema v1 without destructive data loss.
