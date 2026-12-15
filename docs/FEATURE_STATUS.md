# FieldProof AI — Feature Status

Historical baseline from 14 December 2026. See [current test results and limitations](TESTING.md) for the latest run.

> **Honest Verification Legend**
> - **Implemented & Tested**: Code complete and verified via passing JVM unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), debug/release APK builds (`assembleDebug` / `assembleRelease`), and/or Android instrumentation checks.
> - **Implemented — Hardware Verification Pending**: Compiles, lints, and links cleanly; requires interactive physical device execution (live camera scan, Airplane Mode flow, or live LLM prompt output).
> - **Experimental**: Functional MVP implementation with device/model prerequisites documented cleanly.
> - **Not Implemented**: Out of MVP scope and explicitly unbuilt (never simulated).

| Module / Feature | Status | Notes |
|---|---|---|
| Local Room v2 Data Engine (9 tables + FTS4 + `MIGRATION_1_2`) | Implemented & Tested | Sample record barcode migration preserves existing user observations (`RoomInventoryRepository`) |
| RFC-4180 CSV Manifest Import & GS1 Checksum Validation | Implemented & Tested | Verified by `CsvManifestParserTest` (`5/5` passing): explicit `EAN-13`/`UPC-A` check digits validated; arbitrary SKUs/`QR`/`CODE-128` accepted |
| Synthetic Demo Dataset & Verified Barcode PNGs (`samples/`) | Implemented & Tested | Fixed EAN-13 check digits; 4 PNGs generated via GS1 bit encoding and decoded by `cv2.barcode.BarcodeDetector` |
| CameraX Integration (`CameraSessionManager`) | Implemented — Hardware Verification Pending | `70 ms` camera frame analysis observed in OnePlus 9 Pro Dev Lab; interactive multi-item live barcode/OCR pass pending USB session |
| Bundled ML Kit Vision (`BarcodeScanning` + `TextRecognition`) | Implemented — Hardware Verification Pending | `17 ms` barcode latency observed on OnePlus 9 Pro; `IdentifierExtractorTest` (`4/4`); live label OCR latency still pending (`—`) |
| Deterministic Verification Engine (`VerificationEngine`) | Implemented & Tested | Verified by `VerificationEngineTest` (`3/3` passing) + `CameraWorkflowTest` (`1/1`) |
| On-Device LLM Runtime (`LiteRT-LM`) | Experimental — Inference Output Pending | `liblitertlm_jni.so` packaged for 64-bit `arm64-v8a` & `x86_64`; `Qwen3 0.6B INT4` observed `Loaded & Ready` (`GPU`, `585 MB`) on OnePlus 9 Pro; token generation latency pending live benchmark tap |
| Local SOP RAG (`RoomSopRepository` + SQLite `FTS4`) | Implemented & Tested | Verified by `SopChunkerAndSearchTest` (`2/2` passing) & `samples/sample_sop.txt` |
| Bounded Agentic Engine (`InspectionAgentEngine`) | Implemented & Tested | Verified by `InspectionAgentEngineTest` (`3/3` passing) with deterministic priority ranking & fallback |
| Prompt Injection Defense (`PromptSecurityGuard`) | Implemented & Tested | Verified by `PromptSecurityGuardTest` (`2/2` passing) against override/hide-discrepancy payloads |
| Offline PDF Report & Share (`PdfReportExporter`) | Implemented & Tested | Verified by `ReportCalculationTest` (`1/1`); multi-page `PdfDocument` + `FileProvider` share |
| Runtime Performance & Thermal Monitor (`PerformanceMonitor`) | Implemented & Partially Observed | Observed live on OnePlus 9 Pro Dev Lab (`278 ms` cold start, memory & `NONE` thermal); `SEVERE` thermal throttling runtime observation pending heat stress |
| Visual Object Counting / Automatic Packaging Defect Classifier | Not Implemented | Explicitly requires manual inspector count confirmation and manual suspected-damage toggle |
