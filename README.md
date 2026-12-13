# FieldProof AI — See. Verify. Act.

**Offline-first, evidence-grounded Android inspection assistant transforming an Android smartphone into an autonomous inventory audit terminal.**

Submitted for **iQOO Builders Cup India Edition 2026 — Productivity Track**.

> **CI Status**: Workflow defined in [.github/workflows/android-ci.yml](.github/workflows/android-ci.yml) (`testDebugUnitTest`, `lintDebug`, `assembleDebug`). Awaits initial remote GitHub Actions execution on push to `main`.

---

## Evaluator Quick Summary

- **Problem**: Small warehouses, retail backrooms, and pharmacy stockists face unreliable basements/dead zones where cloud SaaS scanners drop out and manual spreadsheets lose photographic proof, batch/expiry checks, and SOP compliance.
- **Solution**: FieldProof AI turns an Android `8.0+` smartphone into an offline inspection terminal uniting CameraX ROI barcode/OCR capture, deterministic Kotlin discrepancy verification, SQLite FTS4 SOP citation retrieval, optional on-device `LiteRT-LM` reasoning, and local multi-page PDF audit reports.
- **Three Key Differentiators**:
  1. **Deterministic Inventory Truth + Bounded AI**: Pure Kotlin rules (`VerificationEngine`) calculate missing, unexpected, quantity-mismatch, batch, and expiry discrepancies independently; the optional LLM cannot alter verified counts or override facts.
  2. **Physical-World Prompt Security (`PromptSecurityGuard`)**: Scanned OCR label text and imported SOP chunks are wrapped inside `<untrusted_data>` isolation bounds and validated against strict SKU, evidence-ID, and `AgentActionType` allowlists.
  3. **Explicit Execution Modes & Thermal Resilience**: Clearly distinguishes downloaded vs loaded vs `RULES_ONLY` modes, dynamically dropping frame rate and suspending optional LLM inference / animations under `SEVERE`+ `PowerManager` thermal states.
- **Mobile Hardware Utilisation**: CameraX (`Preview`, `ImageCapture`, `ImageAnalysis` with ROI crop, torch, tap-to-focus, and `ON_PAUSE` release), bundled ML Kit Barcode `17.3.0` + Latin OCR `16.0.1`, `LiteRT-LM` (`0.10.2`) GPU/CPU execution on 64-bit (`arm64-v8a` / `x86_64`), and `PdfDocument` + `FileProvider` offline export.
- **Verified Implementation Status (Current Audit)**:
  - `23 / 23` JVM unit tests passing across 9 suites (`0` failures, `0` errors, `0` skipped)
  - `lintDebug`: `0` Fatal, `0` Errors (`128` Warnings, `3` Info)
  - `assembleDebug`: **PASS** (`126.47 MB`) | `assembleRelease`: **PASS** (`107.60 MB`, R8 minified with `proguard-rules.pro`)
  - **Physical Hardware Note**: Core dashboard, History, SOP Library, Settings, and Dev Lab model load (`Qwen3 0.6B INT4`, GPU backend, `278 ms` cold start, `17 ms` barcode latency, `70 ms` camera analysis) were observed on **OnePlus 9 Pro (`LE2121`)**; full end-to-end physical optical scan, OCR timing, and generated LLM text inference remain pending on-device interactive capture in the current workspace.
- **Quick-Start & Sample Fixtures**: Use [samples/sample_manifest.csv](samples/sample_manifest.csv), machine-verified EAN-13 barcode PNGs in [samples/barcodes/](samples/barcodes/), [samples/sample_sop.txt](samples/sample_sop.txt), and expected calculations in [samples/EXPECTED_RESULTS.md](samples/EXPECTED_RESULTS.md).
- **Core Documentation**: [Idea Proposal (Round 1)](docs/IDEA_PROPOSAL.md) · [Architecture](docs/ARCHITECTURE.md) · [Testing & Evidence](docs/TESTING.md) · [Feature Status](docs/FEATURE_STATUS.md) · [Benchmarks](docs/BENCHMARKS.md)

---

## 1. Competitive Comparison (Sourced)

| Capability | Commercial Mobile Scanners (e.g., **Sortly**, **Orca Scan**) | **FieldProof AI** |
|---|---|---|
| **Offline Operation** | Offline barcode caching on device with automatic cloud sync upon reconnect ([Sortly](https://www.sortly.com/), [Orca Scan](https://orcascan.com/)) | 100% local Room + FTS4 + bundled ML Kit + local `LiteRT-LM` + offline PDF export — zero cloud account or sync required after optional setup |
| **Inventory Discrepancy & SOP Citations** | Stock lists, QR/barcode counts, CSV/sheet export, API/webhooks | Deterministic rule engine (`10` discrepancy types) linked to offline FTS4 SOP clause retrieval per anomaly |
| **On-Device AI & Prompt Safety** | Primarily rule/template/workflow automation without sandboxed local LLM inspection agents | Optional `LiteRT-LM` bounded proposal agent + explicit `<untrusted_data>` OCR/SOP injection guard + `RULES_ONLY` fallback |
| **Pricing Model** | Freemium with recurring SaaS tiers (~$20–$299/mo by users/items/rows) | Open-source standalone APK (`Apache-2.0` codebase + user-controlled weights) with no recurring license fee |

---

## 2. Actual Application Screenshots (OnePlus 9 Pro Hardware)

Captured from an installed build on **OnePlus 9 Pro (`LE2121`)** (with status bar clutter trimmed):

| Inspection Hub (`01_dashboard.png`) | SOP Library (`02_sop_library.png`) | Device Intelligence Lab (`03_device_intelligence_lab.png`) | History (`04_history.png`) | Settings (`05_settings.png`) |
|---|---|---|---|---|
| ![Dashboard](docs/screenshots/01_dashboard.png) | ![SOP Library](docs/screenshots/02_sop_library.png) | ![Dev Lab](docs/screenshots/03_device_intelligence_lab.png) | ![History](docs/screenshots/04_history.png) | ![Settings](docs/screenshots/05_settings.png) |

> Camera live scan, confirmation sheet, and PDF report screens await interactive optical captures on a connected physical device.

---

## 3. System Architecture & Inspection Workflow

```mermaid
flowchart TB
    UI["Jetpack Compose UI (Dark Industrial + Compose Motion)"]
    VM["ViewModels (StateFlow + Lifecycle Collection)"]
    DOM["Domain Layer (VerificationEngine, InspectionAgentEngine, PromptSecurityGuard, ReportBuilder)"]
    DATA["Data Layer (Room v2 + FTS4, CameraX, ML Kit, LiteRT-LM, PdfDocument, DataStore)"]
    HW["Device Hardware (Camera, Torch, Storage, PowerManager Thermal & Memory APIs)"]

    UI --> VM --> DOM --> DATA --> HW
```

```mermaid
flowchart LR
    Start["1. New / Resume Inspection"] --> Manifest["2. Import CSV or Demo Manifest"]
    Manifest --> Scan["3. CameraX Barcode + ROI OCR"]
    Scan --> Match["4. Match SKU & Expected Qty"]
    Match --> Confirm["5. Confirm Physical Qty & Damage"]
    Confirm --> Save["6. Save Room Evidence & Verify"]
    Save --> Next["7. Clear Scan State & Resume Next Item"]
    Next --> Finish["8. Validate & Finalize Inspection"]
    Finish --> Report["9. Charts, Timeline, Offline PDF & Share"]
```

---

## 4. Technology Stack & Verified Compatibility Matrix

| Component | Verified Version / Requirement | Notes |
|---|---|---|
| Language & Kotlin Compiler | Kotlin `2.2.21` / Compose BOM `2024.09.00` | KSP `2.2.21-2.0.5` (`room-compiler`) |
| Android Gradle Plugin / Wrapper | AGP `8.7.3` / Gradle `8.9` | Officially supports `compileSdk 35`; minor harmless R8 metadata warnings on Kotlin 2.2 release minify |
| Android SDK & JVM | `minSdk 26` (Android 8.0) · `compileSdk 35` · `targetSdk 35` · JDK `21` | `litertlm-android:0.10.2` compiles against JVM 21 bytecode |
| Persistence & Settings | Room `2.7.1` (SQLite FTS4 + `MIGRATION_1_2`) · DataStore `1.1.1` | 9 entities + FTS4 virtual table |
| Camera & Offline Vision | CameraX `1.3.4` · ML Kit Barcode `17.3.0` · ML Kit OCR `16.0.1` | ABIs packaged: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| On-Device LLM | `com.google.ai.edge.litertlm:litertlm-android:0.10.2` | Native `liblitertlm_jni.so` supports 64-bit **`arm64-v8a` & `x86_64`** only (`RULES_ONLY` works on all ABIs) |

Supported LiteRT-LM candidates (optional download in Dev Lab; weights stay out of Git and APK): `qwen3-0.6b-int4` (default), `qwen3-0.6b-int8`, `qwen2.5-1.5b-instruct`, `gemma-4-e2b-it`, and `gemma-3n-e2b-it`.

---

## 5. Build, Test, and Installation Instructions

### Prerequisites
- **JDK 21** (`JAVA_HOME` configured)
- **Android SDK** (`platforms;android-35`, `build-tools;35.0.0`, `platform-tools`)

### CLI Build & Verification Commands (Windows PowerShell)
```powershell
.\gradlew.bat --version
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
```

### APK Availability & USB Phone Installation
- **Debug APK Output**: `app/build/outputs/apk/debug/app-debug.apk` (`126.47 MB`)
- **Release APK Output (unsigned, R8-minified)**: `app/build/outputs/apk/release/app-release-unsigned.apk` (`107.60 MB`)
- Binary `.apk` and `.litertlm` files stay out of Git history via [.gitignore](.gitignore). Distribute tested builds through **GitHub Releases**.
- **USB Install (Preserving App Data)**:
```powershell
adb install -r "app\build\outputs\apk\debug\app-debug.apk"
adb shell am start -n com.fieldproof.ai/.MainActivity
```

---

## 6. Known Limitations & Future Roadmap

- **Current MVP Scope Limits**: Physical quantity counts and damaged-carton classification require explicit inspector confirmation rather than zero-shot visual counting; PDF SOP ingestion reads selectable text streams (image-only scanned PDFs require `.txt`/`.md`); optional `.litertlm` downloads require one-time internet unless sideloaded into private filesDir.
- **Next Milestones**: Extended physical phone optical scan + live `.litertlm` prompt latency capture (including Airplane Mode LLM evaluation) and GitHub Releases APK publication when Round 2 permits binary submission.

---

## 7. Developer, Licenses & AI Disclosure

- **Developer**: Mayank Bhashkar Pathak — Rungta International Skills University (`Track: Productivity — iQOO Builders Cup India Edition 2026`)
- **Repository**: https://github.com/alfacodermbp/FieldProof-AI
- **Licenses & Notices**: See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [docs/MODEL_CARD.md](docs/MODEL_CARD.md).
- **AI Assistance Disclosure**: Engineering assistance was used for architecture refactoring, test authoring, and documentation review under full author oversight and build verification.
