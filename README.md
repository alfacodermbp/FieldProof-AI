<p align="center"><img src="docs/brand.svg" alt="FieldProof scanner checkmark" width="84"></p>
<h1 align="center">FIELDPROOF AI</h1>
<p align="center"><strong>See. Verify. Act.</strong><br>Offline-first intelligent inventory inspection for Android.</p>

[![Android CI](https://github.com/alfacodermbp/FieldProof-AI/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/alfacodermbp/FieldProof-AI/actions/workflows/android-ci.yml)
![Android 8+](https://img.shields.io/badge/Android-API_26%2B-ABED45)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7952D4)
![Storage](https://img.shields.io/badge/Room-FTS4-214332)

**iQOO Builders Cup India Edition 2026 · Productivity**

A delivery note says **10 rolls**. The receiver counts **8**. FieldProof links the shortage to the SKU, evidence photo and receiving procedure while the shipment is still on site. A supervisor can review the recount request and open a PDF without a cloud account.

[Try the demo](docs/DEMO_GUIDE.md) · [Idea proposal](docs/IDEA_PROPOSAL.md) · [Jury evidence](docs/JURY_EVALUATION.md) · [Test record](docs/TESTING.md)

## From shelf to sign-off

Android 15 emulator, synthetic stock. The camera shows a virtual room. The operator counted 001 on the manifest and assigned 002 manually after an unreadable capture. The recommendation uses local rules and procedure search.

| Dashboard | Live preview | Confirm 8 of 10 |
|:---:|:---:|:---:|
| <img src="docs/screenshots/01_dashboard.png" width="205" alt="Dashboard with inspection shortcuts"> | <img src="docs/screenshots/03_live_scanner.png" width="205" alt="CameraX virtual scene"> | <img src="docs/screenshots/04_product_verification.png" width="205" alt="Manual roll quantity confirmation"> |
| **Recount advice** | **Findings** | **Flagged report** |
| <img src="docs/screenshots/05_ai_recommendation.png" width="205" alt="Rules-only action with sample SOP"> | <img src="docs/screenshots/06_discrepancy_detection.png" width="205" alt="Open inventory discrepancies"> | <img src="docs/screenshots/07_final_report.png" width="205" alt="Report showing matched units"> |

[Manifest](docs/screenshots/02_inventory_manifest.png) · [Report details](docs/screenshots/08_report_details.png) · [Device lab](docs/screenshots/09_device_intelligence_lab.png) · [History](docs/screenshots/10_inspection_history.png)

## How it works

```mermaid
flowchart LR
    A[Import CSV or load demo] --> B[Scan label and capture evidence]
    B --> C[Confirm SKU and physical count]
    C --> D[Check stock and save findings]
    D --> E[Resume scanning]
    E --> B
    D -.-> F[Retrieve SOP and recommend action]
    E --> G[Finish and flag missing stock]
    G --> H[Review report and export PDF]
```

**What the phone decides.** Kotlin rules compare counts, batch and expiry. Repeated frames cannot add units. Matched units are capped at each line's expected quantity. Extra rolls cannot cancel a shortage of hubs. Inspectors supply counts and damage flags.

**What the agent decides.** The agent prioritises unresolved findings and searches local procedures. Optional LiteRT-LM suggestions must retain the selected action and target. Invalid references fall back to rules. The model has no inventory write access. Preview analysis skips OCR, and severe thermal load can defer model work.

## Architecture

```mermaid
flowchart TD
    UI[Compose and Material 3] --> VM[ViewModels and StateFlow]
    VM --> CAM[CameraX and bundled ML Kit]
    VM --> V[VerificationEngine]
    VM --> R[Repositories]
    CAM --> R
    R --> DB[(Room and private evidence files)]
    R --> AG[InspectionAgentEngine]
    AG --> V
    AG --> SOP[Room FTS4 procedure search]
    AG --> LM[Optional LiteRT-LM and PromptSecurityGuard]
    R --> REP[ReportBuilder and Android PdfDocument]
```

## Engineering evidence

See [verification details](docs/TESTING.md) for conditions and caveats. The CI badge tracks main independently.

| Check | Local result |
|---|---|
| JVM and Android | 29 JVM tests and 5 Android tests passed on this pass |
| Build | Debug and unsigned release built. Lint recorded 0 errors and 129 warnings |
| API 35 emulator | Manual receiving check, rules-only advice, export and restart. Cold launch took 6,413 ms under build load. See [measurements](docs/BENCHMARKS.md) |
| Still open | Physical barcode and OCR run, genuine local generation, sustained loads and iQOO 16 validation |

## Quick start

Use JDK 21, Android SDK 35, and a USB-debugging authorised Android 8+ phone. From the root on Windows, run

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
adb devices
.\gradlew.bat installDebug
```

Open **SOPs → Load Demo SOP**, then **New Inspection → Load Demo (Sample) → Start Scanning**. Display the [barcode fixtures](samples/barcodes/) on a second screen. Confirm 4 for 001 and 8 for 002. Finish without 003 and 004. Expect 12 of 32 matched units and a flagged report. [CSV](samples/sample_manifest.csv) · [Procedure](samples/sample_sop.txt) · [Extended case](samples/EXPECTED_RESULTS.md)

## Business case

Small retailers, warehouses and delivery teams could replace separate photos, paper tallies and spreadsheet reconciliation with one receiving record. A proposed free single-device workflow could support paid per-site procedure management and supervisor review. The [pilot design](docs/IDEA_PROPOSAL.md) measures time and missed discrepancies before any savings claim.

## Engineering references

[Architecture](docs/ARCHITECTURE.md) · [Feature status](docs/FEATURE_STATUS.md) · [Acceptance checks](docs/ACCEPTANCE_TESTS.md) · [Integration contract](docs/INTEGRATION_CONTRACT.md) · [Model card](docs/MODEL_CARD.md)

**Mayank Bhashkar Pathak** · Rungta International Skills University. AI assistance included code review, implementation, testing and documentation. The brand graphic uses the Android launcher paths. See [third-party notices](THIRD_PARTY_NOTICES.md) for library and model terms. No model weights are bundled.
