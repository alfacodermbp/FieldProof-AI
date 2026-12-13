# FieldProof AI — Model Card

Last updated: 2026-12-11

## 1. Local Vision Models (Bundled Offline in APK)

| Component | Artifact | Provenance | Offline Capability | Limitations |
|---|---|---|---|---|
| Barcode Scanner | `com.google.mlkit:barcode-scanning:17.3.0` | Google ML Kit (bundled model) | Fully offline after install | Curved/damaged/glare barcodes may fail decode; Quality checks flag missing barcodes rather than guessing |
| Latin Text OCR | `com.google.mlkit:text-recognition:16.0.1` | Google ML Kit (bundled model) | Fully offline after install | Non-Latin scripts, handwritten notes, or severe motion blur reduce extraction confidence; ambiguous dates are omitted |

---

## 2. On-Device Large Language Models (`LiteRT-LM` Runtime)

**Runtime**: `com.google.ai.edge.litertlm:litertlm-android:0.10.2`
**Storage & Distribution**: No LLM weights are committed to Git or bundled inside the APK. Users explicitly select and download one supported `.litertlm` bundle into private app storage from Dev Lab (when `Offline-Only` toggle is disabled). If unavailable, FieldProof AI transparently runs in **Rules-Only mode**.

### Evaluated Candidate Catalog (`ModelCatalog.kt`)

| Model ID | Repository | Approx Size | Min RAM | License | Backends | Role in App |
|---|---|---|---|---|---|---|
| `qwen3-0.6b-int4` *(Default)* | `litert-community/Qwen3-0.6B` | ~344 MiB | 3 GB | Apache 2.0 | CPU, GPU | Compact structured JSON corrective suggestions & concise reasoning |
| `qwen3-0.6b-int8` | `litert-community/Qwen3-0.6B` | ~614 MiB | 4 GB | Apache 2.0 | CPU, GPU | Higher-precision Qwen3 0.6B variant |
| `qwen2.5-1.5b-instruct` | `litert-community/Qwen2.5-1.5B-Instruct` | ~1.49 GiB | 6 GB | Apache 2.0 | CPU | Stronger structured reasoning on mid/upper-tier devices |
| `gemma-4-e2b-it` | `litert-community/gemma-4-E2B-it-litert-lm` | ~2.59 GiB | 6 GB | Gemma Terms of Use | CPU, GPU | Higher-capability flagship option (e.g. iQOO flagship hardware) |
| `gemma-3n-e2b-it` | `google/gemma-3n-E2B-it-litert-lm` | ~2.1 GiB | 6 GB | Gemma Terms of Use | CPU, GPU | Compact 2B effective Gemma 3n alternative |

### Ethical, Safety & Grounding Guardrails

- **No Factual Mutation**: LLM outputs cannot modify deterministic manifest expectations, observed counts, or discrepancy statuses produced by `VerificationEngine`.
- **Untrusted Input Boundary**: Scanned OCR text and SOP snippets pass through `PromptSecurityGuard`, neutralizing prompt-injection payloads.
- **Zero Fabrication Enforcement**: Output validation rejects invented SKUs, invented evidence URIs, or unretrieved SOP titles, reverting to deterministic `RULES_ONLY` proposals whenever validation fails.
- **No Generic Counting Claim**: Physical stock counts and suspected carton damage require explicit human confirmation in MVP rather than unverified vision counting models.
