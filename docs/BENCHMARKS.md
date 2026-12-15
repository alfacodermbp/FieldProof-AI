# FieldProof AI — Runtime Benchmarks & Methodology

## 15 December 2026 · Diagnostic run

One Android 15 x86_64 emulator, 432 × 960 at 160 dpi, debug APK, airplane mode, virtual camera, synthetic manual counts and RULES_ONLY. The host was also building the release. These single samples do not predict phone performance.

| Measurement | Observation |
|---|---|
| Cold launch, adb am start -W | 6,413 ms. Restart later took 5,152 ms |
| App cold start marker | 3,389 ms. This marker and Activity Manager use different endpoints |
| Camera analysis / barcode / OCR | 216 / 852 / 4,521 ms. Last displayed timings from different operations on the virtual room. No readable code or label |
| Process memory after report, dumpsys meminfo | 193,567 KiB PSS |
| App frames, dumpsys gfxinfo | 880 of 2,535 janky (34.71%). 90th percentile 101 ms |
| Model first token and total inference | Unmeasured. No local weights installed |

[Device Intelligence Lab screenshot](screenshots/09_device_intelligence_lab.png). Frame pacing warrants a controlled device trace before performance claims. No iQOO 16 or HackTracker measurements.

## Historical notes from 14 December 2026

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
| `thermalStatus` | `PowerManager.currentThermalStatus` (API 29+, maps to `NONE`..`EMERGENCY`; suspends GPU/tokens & non-essential animations at `SEVERE`+) |
| `batteryPercentDelta` / `batteryDrainMah` | `BatteryManager` capacity % and charge counter delta relative to session start |

---

## Device Measurement Log

| Device / Environment | RAM / Model Loaded | Mode | Cold Start | Barcode | Camera Frame | OCR | LLM TTFT | LLM Total | Thermal | Verification Source |
|---|---|---|---|---|---|---|---|---|---|---|
| **OnePlus 9 Pro (`LE2121`)** | `2544 MB` free / `11243 MB` total · `Qwen3 0.6B INT4` (`585 MB`) | `GPU` (`Local LLM Loaded & Ready`) | `278 ms` | `17 ms` | `70 ms` | `—` | `—` | `—` | `NONE` | Observed in Dev Lab device screenshot ([historical capture](screenshots/historical/03_device_intelligence_lab.png)) |
| **Extended Airplane Mode & Thermal Stress** | Pending interactive device run | `RULES_ONLY` / `GPU` | Pending | Pending | Pending | Pending | Pending | Pending | Pending | Not executed yet in current audit session |

> Note: `ocrLatencyMs`, `firstTokenLatencyMs`, and `inferenceLatencyMs` show `—` in the captured OnePlus 9 Pro screenshot because live OCR label capture and **Run LLM Benchmark** had not been executed before that screenshot was taken.
