package com.fieldproof.ai.data.ai.litert

import com.fieldproof.ai.domain.model.ModelCandidate

/**
 * Curated catalog of supported LiteRT-LM (.litertlm) on-device models with licensing,
 * minimum device RAM guidance, and official upstream repository references.
 * Weights are never bundled in APK or Git; users install one explicitly when desired.
 */
object ModelCatalog {

    val candidates: List<ModelCandidate> = listOf(
        ModelCandidate(
            id = "qwen3-0.6b-int4",
            displayName = "Qwen3 0.6B (INT4, Default)",
            artifactFileName = "Qwen3-0.6B.litertlm",
            huggingFaceRepo = "litert-community/Qwen3-0.6B",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm",
            expectedSizeBytes = 360_000_000L, // ~344 MiB
            expectedSha256 = null,
            minRamMb = 3072L,
            licenseName = "Apache 2.0",
            supportedBackends = listOf("CPU", "GPU"),
            description = "Compact Apache-2.0 instruction model for mid-range smartphones; lowest thermal & RAM footprint."
        ),
        ModelCandidate(
            id = "qwen3-0.6b-int8",
            displayName = "Qwen3 0.6B (INT8)",
            artifactFileName = "Qwen3-0.6B-int8.litertlm",
            huggingFaceRepo = "litert-community/Qwen3-0.6B",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B-int8.litertlm",
            expectedSizeBytes = 640_000_000L, // ~614 MiB
            expectedSha256 = null,
            minRamMb = 4096L,
            licenseName = "Apache 2.0",
            supportedBackends = listOf("CPU", "GPU"),
            description = "Higher-precision INT8 Qwen3 0.6B variant for structured JSON proposals."
        ),
        ModelCandidate(
            id = "qwen2.5-1.5b-instruct",
            displayName = "Qwen2.5 1.5B Instruct (Q8)",
            artifactFileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.litertlm",
            huggingFaceRepo = "litert-community/Qwen2.5-1.5B-Instruct",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.litertlm",
            expectedSizeBytes = 1_560_000_000L, // ~1.49 GiB
            expectedSha256 = null,
            minRamMb = 6144L,
            licenseName = "Apache 2.0",
            supportedBackends = listOf("CPU"),
            description = "Stronger Apache-2.0 structured instruction following for 6 GB+ RAM devices."
        ),
        ModelCandidate(
            id = "gemma-4-e2b-it",
            displayName = "Gemma 4 E2B IT (Flagship)",
            artifactFileName = "gemma-4-E2B-it.litertlm",
            huggingFaceRepo = "litert-community/gemma-4-E2B-it-litert-lm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            expectedSizeBytes = 2_780_000_000L, // ~2.59 GiB
            expectedSha256 = null,
            minRamMb = 6144L,
            licenseName = "Gemma Terms of Use",
            supportedBackends = listOf("CPU", "GPU"),
            description = "Higher-capability Gemma 4 edge model suited for flagship iQOO / Snapdragon 8-series devices."
        ),
        ModelCandidate(
            id = "gemma-3n-e2b-it",
            displayName = "Gemma 3n E2B IT",
            artifactFileName = "gemma-3n-E2B-it-int4.litertlm",
            huggingFaceRepo = "google/gemma-3n-E2B-it-litert-lm",
            downloadUrl = "https://huggingface.co/google/gemma-3n-E2B-it-litert-lm/resolve/main/gemma-3n-E2B-it-int4.litertlm",
            expectedSizeBytes = 2_200_000_000L,
            expectedSha256 = null,
            minRamMb = 6144L,
            licenseName = "Gemma Terms of Use",
            supportedBackends = listOf("CPU", "GPU"),
            description = "Compact Gemma 3n 2B effective edge checkpoint for 6 GB+ RAM devices."
        )
    )

    fun findById(id: String): ModelCandidate =
        candidates.firstOrNull { it.id == id } ?: candidates.first()
}
