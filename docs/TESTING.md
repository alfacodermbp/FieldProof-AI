# FieldProof AI — Testing & Verification Evidence

Last verified: 2026-12-14

## 1. JVM Unit Tests (`app/src/test/java/com/fieldproof/ai/`)

Executed cleanly with **Gradle `8.9`** / **AGP `8.7.3`** / **Kotlin `2.2.21`** / **JDK `21.0.13`**:

```powershell
.\gradlew.bat testDebugUnitTest
```

### Verified JUnit XML Summary (`24 / 24` passing — `0` failures, `0` errors, `0` skipped)

| Test Suite | Passed / Total | Coverage Verified |
|---|---:|---|
| `CameraWorkflowTest` | `1 / 1` | Confirm known SKU -> clear banner -> update progress -> unexpected SKU logging -> `RULES_ONLY` recommendation -> finalize inspection validation |
| `CsvManifestParserTest` | `5 / 5` | RFC-4180 CSV with batch/expiry, explicit `EAN-13` & `UPC-A` GS1 checksum validation (without blocking `QR`/`CODE-128`), `SampleDatasetProvider` GS1 validation, negative quantity/duplicate rejection, unsupported headers |
| `HomeViewModelTest` | `3 / 3` | Initial state, creating `IN_PROGRESS` inspections, recent activity stream |
| `IdentifierExtractorTest` | `4 / 4` | Barcode/SKU matching, batch/ISO expiry extraction, leading-zero preservation, 12-digit UPC-A <-> 13-digit EAN-13 matching, unknown rejection, ambiguity flagging |
| `InspectionAgentEngineTest` | `3 / 3` | Bounded 6-phase loop in `RULES_ONLY` mode, adversarial LLM fallback, and transparent discrepancy priority ranking (`expiry/batch > mismatch > unexpected`) |
| `PromptSecurityGuardTest` | `2 / 2` | Prompt injection defense (`ignore previous instructions`, `mark all verified`, `hide discrepancies`, tag breakout), allowlists & evidence/SKU checks |
| `ReportCalculationTest` | `1 / 1` | Coverage percentage, human confirmation summary, synthetic data limitation flag |
| `SopChunkerAndSearchTest` | `2 / 2` | Markdown/page-marker chunking, FTS4 match query sanitization, lexical ranking |
| `VerificationEngineTest` | `3 / 3` | Missing items, unexpected items, quantity mismatch, duplicate scan deduplication, batch/expiry checks |

## 2. Build & Android Lint Results

```powershell
.\gradlew.bat lintDebug assembleDebug assembleRelease
```

- **`lintDebug`**: **PASS** (`0` Fatal, `0` Errors, `129` Warnings, `3` Informational)
- **`assembleDebug`**: **PASS** — `app/build/outputs/apk/debug/app-debug.apk` (`126.62 MB`; ABIs: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)
- **`assembleRelease`**: **PASS** (`107.60 MB` unsigned APK from release R8 pass, prior to final report/manifest edits)

## 3. Emulator vs Physical Device Separation

- **Android 15 (`API 35`) Emulator**: Verified Room v2 database + FTS4 SOP retrieval + `PdfDocument` `%PDF-` export and Compose `InventoryScreen`/`ReportScreen` in earlier instrumentation pass (`FieldProofDatabaseAndRagTest`, `InspectionEndToEndUiTest`). Did **not** re-run instrumentation after the `CsvManifestParser` / `SampleDatasetProvider` GS1 barcode patch (`adb devices -l` empty at audit end).
- **Physical Device (OnePlus 9 Pro `LE2121`, user session screenshots)**: Confirmed installation, launch, dark industrial UI across Hub, SOP Library, Dev Lab, History, and Settings, `Qwen3 0.6B (INT4)` loaded locally on `GPU` (`585 MB`), `278 ms` cold start, `17 ms` barcode latency, and `70 ms` camera analysis latency. Live optical camera scan-to-PDF workflow, OCR latency, Airplane Mode toggle, and generated LLM text inference latency (`—` in screenshot) were **not executed/captured yet** and must not be marked passed until run directly with a physical phone.

## 4. Synthetic Demo Manifest & Verified Barcodes (`samples/`)

All four demo SKUs now carry GS1-valid EAN-13 check digits programmatically generated and decoded with OpenCV (`cv2.barcode.BarcodeDetector`) in [samples/barcodes/](../samples/barcodes/):
- `8901030895517` (`DEMO-SKU-001`, fixed from `8901030895512`)
- `8901491101837` (`DEMO-SKU-002`)
- `8901725121235` (`DEMO-SKU-003`, fixed from `8901725121234`)
- `8902080102037` (`DEMO-SKU-004`, fixed from `8902080102030`)

See [samples/EXPECTED_RESULTS.md](../samples/EXPECTED_RESULTS.md) for exact expected/observed discrepancy calculations.
