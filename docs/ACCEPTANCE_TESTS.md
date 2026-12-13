# FieldProof AI — Acceptance Tests & Execution Status

Last updated: 2026-12-11

## Latest Executed Test & Build Results (`BUILD SUCCESSFUL`)

- **JVM Unit Tests (`./gradlew.bat testDebugUnitTest`)**: **18 passed, 0 failed, 0 skipped** across 8 suites:
  - `CsvManifestParserTest` (`3/3`)
  - `HomeViewModelTest` (`3/3`)
  - `IdentifierExtractorTest` (`2/2`)
  - `InspectionAgentEngineTest` (`2/2`)
  - `PromptSecurityGuardTest` (`2/2`)
  - `ReportCalculationTest` (`1/1`)
  - `SopChunkerAndSearchTest` (`2/2`)
  - `VerificationEngineTest` (`3/3`)
- **Android Instrumentation & UI Tests (`./gradlew.bat connectedDebugAndroidTest` on `FieldProof_API35(AVD) - 15`)**: **3 passed, 0 failed, 0 skipped**:
  - `FieldProofDatabaseAndRagTest#startResumeInspection_importManifest_searchSopFts_andGenerateOfflinePdf`
  - `InspectionEndToEndUiTest#inventoryScreen_rendersRealRoomManifestItems`
  - `InspectionEndToEndUiTest#reportScreen_rendersOfflinePdfControls`
- **Lint (`./gradlew.bat lintDebug`)**: Passed (0 errors) after final code/resource fixes (`MainActivity.kt` verified afterward with `testDebugUnitTest` + `installDebug` + live emulator launch).
- **Debug APK (`./gradlew.bat assembleDebug`)**: Generated `app/build/outputs/apk/debug/app-debug.apk` (`126.58 MB`).

## Pending Physical Phone Verification

1. Live CameraX barcode + OCR scanning against physical warehouse cartons and reflective labels on target iQOO / Android hardware.
2. Downloading a `.litertlm` model in Dev Lab and measuring real on-device `LiteRT-LM` TTFT, total latency, RAM, thermal status, and battery drain in Airplane Mode.
