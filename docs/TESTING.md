# FieldProof AI — Testing & Verification Guide

## 1. JVM Unit Tests (`app/src/test/java/com/fieldproof/ai/`)

Run all unit tests locally without an emulator:

```powershell
.\gradlew.bat testDebugUnitTest
```

### Coverage Matrix
- `CsvManifestParserTest` (`3` tests) — valid RFC-4180 CSV with batch/expiry, malformed rows, negative quantities, duplicate SKUs/barcodes, unsupported columns
- `IdentifierExtractorTest` (`4` tests) — barcode/SKU matching, batch/ISO expiry extraction, leading-zero preservation, 12-digit UPC-A ↔ 13-digit EAN-13 matching, unknown barcode rejection, ambiguity flagging
- `VerificationEngineTest` (`3` tests) — missing items, unexpected items, quantity mismatch, duplicate scan deduplication, batch/expiry checks, manual count confirmation requirement
- `CameraWorkflowTest` (`1` test) — confirm known SKU -> clear banner -> update progress -> unexpected SKU logging -> `RULES_ONLY` recommendation -> finalize inspection validation
- `PromptSecurityGuardTest` (`2` tests) — adversarial prompt injection patterns (`ignore previous instructions`, `mark all verified`, `hide discrepancies`, tag breakout), allowlist & evidence/SKU verification
- `InspectionAgentEngineTest` (`2` tests) — bounded 6-phase loop in `RULES_ONLY` mode + adversarial LLM fallback
- `SopChunkerAndSearchTest` (`2` tests) — markdown/page-marker chunking, FTS4 match query sanitization, lexical ranking
- `ReportCalculationTest` (`1` test) — coverage percentage, human confirmation summary, synthetic data limitation flag
- `HomeViewModelTest` (`3` tests) — initial state, creating `IN_PROGRESS` inspections, recent activity stream

## 2. Android Instrumentation & UI Tests (`app/src/androidTest/java/com/fieldproof/ai/`)

Run on a connected Android phone or API 35 emulator:

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

- `FieldProofDatabaseAndRagTest` — Room session creation/resume, CSV import, FTS4 SOP retrieval, verification, and non-empty offline `%PDF-` output
- `InspectionEndToEndUiTest` — Compose UI verification for `InventoryScreen` and `ReportScreen`

## 3. Synthetic Demo Manifest (Built-In Test Fixture)

`SampleDatasetProvider` ships a clearly labelled sample dataset (`DEMO-SKU-001`..`DEMO-SKU-004`):
1. Open the app -> tap **New Inspection**.
2. Tap **Load Demo (Sample)** -> verify the sample warning banner is displayed.
3. Tap **Start Scanning** -> test both matched barcodes (`8901030895512`) and unexpected barcodes -> confirm quantity -> finalize inspection -> export PDF.

## 4. Airplane Mode & USB Device Verification

1. Enable **USB Debugging** on the Android device -> `adb install -r app\build\outputs\apk\debug\app-debug.apk`.
2. Switch the phone to **Airplane Mode** (after optional model setup if testing `LiteRT-LM`).
3. Verify the full inspection, verification, SOP search, `RULES_ONLY` guidance, and PDF export/share workflow completes with zero network calls.
