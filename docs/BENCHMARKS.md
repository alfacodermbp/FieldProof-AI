# FieldProof AI — Runtime Benchmarks & Methodology

Last updated: 2026-12-11

> **Zero-Fabrication Policy**: No simulated, estimated, or placeholder benchmark figures are reported in this document. Every metric displayed in the **Device Intelligence Lab** (`DevLabScreen`) is measured live on device via `PerformanceMonitor` (`—` when an operation has not yet executed).

---

## Telemetry Collected at Runtime (`PerformanceMonitor`)

| Metric Field | Measurement Mechanism |
|---|---|
| `coldStartMs` | `Process.getStartElapsedRealtime()` to first Compose frame (`markFirstFrameRendered()`) |
| `cameraFrameLatencyMs` | CameraX `ImageAnalysis` callback processing window (`SystemClock.elapsedRealtime()`) |
| `barcodeLatencyMs` | Bundled ML Kit `BarcodeScanner.process(...)` wall latency per analyzed frame |
| `ocrLatencyMs` | Bundled ML Kit `TextRecognizer.process(...)` wall latency per analyzed frame |
| `firstTokenLatencyMs` | `LiteRtLmRuntime` elapsed time from `sendMessageAsync()` call to first streamed non-empty token |
| `inferenceLatencyMs` | Total `LiteRtLmRuntime` bounded generation time (`createConversation` + token stream) |
| `availableMemoryMb` / `totalMemoryMb` | `ActivityManager.getMemoryInfo(...)` |
| `thermalStatus` | `PowerManager.currentThermalStatus` (API 29+, maps to `NONE`..`EMERGENCY`; throttles GPU/tokens at `SEVERE`+) |
| `batteryPercentDelta` / `batteryDrainMah` | `BatteryManager` capacity % and charge counter delta relative to session start |

---

## Device Measurement Log

| Device / SoC | Android / RAM | Mode | Cold Start | Barcode | OCR | LLM TTFT | LLM Total | Thermal | Status |
|---|---|---|---|---|---|---|---|---|---|
| Physical target device (e.g., iQOO / Snapdragon / MediaTek) | Pending device run | `RULES_ONLY` / `CPU` / `GPU` | — | — | — | — | — | — | **Not measured yet** (no physical device connected in build environment) |

To populate this table on hardware:
1. Build and install debug APK (`./gradlew assembleDebug`).
2. Open **Dev Lab** in FieldProof AI, scan labels during a test session, and optionally load a LiteRT-LM candidate model.
3. Tap **Run LLM Benchmark** and record the displayed telemetry fields alongside battery stats under controlled Airplane Mode conditions.
