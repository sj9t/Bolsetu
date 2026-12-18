package com.bolsetu.translator.data.models

enum class ModelEngineType {
    ONNX_MARIAN_HINGLISH,
    ONNX_NLLB_HINDI,
    GGUF_REFINER
}

enum class ModelPackId(val folderName: String) {
    QUIETCHIP_HINGLISH_ONNX("quietchip-hinglish-en"),
    NLLB_HINDI_ONNX("nllb-200-distilled-600m"),
    HINGLISH_REFINER_06B_GGUF("hinglish-refiner-0.6b-gguf"),
    RLM_HINGLISH_2B_GGUF("rlm-hinglish-2b-gguf"),
    CUSTOM_LOCAL_GGUF("custom-local-gguf")
}

data class ModelFileSpec(
    val fileName: String,
    val downloadUrl: String,
    val expectedBytes: Long
)

data class ModelPackSpec(
    val id: ModelPackId,
    val title: String,
    val subtitle: String,
    val description: String,
    val engineType: ModelEngineType,
    val minRamGb: Int,
    val estimatedRamMb: Int,
    val isRecommendedDefault: Boolean,
    val files: List<ModelFileSpec>,
    val sourceRepo: String
) {
    val totalBytes: Long get() = files.sumOf { it.expectedBytes }
}

object ModelCatalog {

    val packs: List<ModelPackSpec> = listOf(
        ModelPackSpec(
            id = ModelPackId.QUIETCHIP_HINGLISH_ONNX,
            title = "QuietChip Hinglish MT (Default)",
            subtitle = "Dedicated ONNX Seq2Seq • ~114 MB",
            description = "Fast, dedicated MarianMT translation model fine-tuned on 189k Hinglish-to-English pairs. Ideal default for everyday Romanized Hindi and code-mixed sentences.",
            engineType = ModelEngineType.ONNX_MARIAN_HINGLISH,
            minRamGb = 4,
            estimatedRamMb = 260,
            isRecommendedDefault = true,
            sourceRepo = "vikasghodke/quietchip-hinglish-en-onnx",
            files = listOf(
                ModelFileSpec(
                    fileName = "encoder_model_quantized.onnx",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/onnx/encoder_model_quantized.onnx",
                    expectedBytes = 52_296_969L
                ),
                ModelFileSpec(
                    fileName = "decoder_model_quantized.onnx",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/onnx/decoder_model_quantized.onnx",
                    expectedBytes = 59_132_071L
                ),
                ModelFileSpec(
                    fileName = "source.spm",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/source.spm",
                    expectedBytes = 706_917L
                ),
                ModelFileSpec(
                    fileName = "vocab.json",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/vocab.json",
                    expectedBytes = 1_552_293L
                ),
                ModelFileSpec(
                    fileName = "config.json",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/config.json",
                    expectedBytes = 1_311L
                ),
                ModelFileSpec(
                    fileName = "generation_config.json",
                    downloadUrl = "https://huggingface.co/vikasghodke/quietchip-hinglish-en-onnx/resolve/main/translator/generation_config.json",
                    expectedBytes = 288L
                )
            )
        ),
        ModelPackSpec(
            id = ModelPackId.NLLB_HINDI_ONNX,
            title = "NLLB-200 Hindi (Devanagari) MT",
            subtitle = "Dedicated ONNX Quantized • ~865 MB",
            description = "Meta's 600M distilled multilingual translation model in quantized ONNX format. Best accuracy for pure Devanagari Hindi and formal Hindi passages.",
            engineType = ModelEngineType.ONNX_NLLB_HINDI,
            minRamGb = 6,
            estimatedRamMb = 1150,
            isRecommendedDefault = false,
            sourceRepo = "Xenova/nllb-200-distilled-600M",
            files = listOf(
                ModelFileSpec(
                    fileName = "encoder_model_quantized.onnx",
                    downloadUrl = "https://huggingface.co/Xenova/nllb-200-distilled-600M/resolve/main/onnx/encoder_model_quantized.onnx",
                    expectedBytes = 419_120_483L
                ),
                ModelFileSpec(
                    fileName = "decoder_model_quantized.onnx",
                    downloadUrl = "https://huggingface.co/Xenova/nllb-200-distilled-600M/resolve/main/onnx/decoder_model_quantized.onnx",
                    expectedBytes = 470_533_055L
                ),
                ModelFileSpec(
                    fileName = "tokenizer.json",
                    downloadUrl = "https://huggingface.co/Xenova/nllb-200-distilled-600M/resolve/main/tokenizer.json",
                    expectedBytes = 17_331_224L
                ),
                ModelFileSpec(
                    fileName = "config.json",
                    downloadUrl = "https://huggingface.co/Xenova/nllb-200-distilled-600M/resolve/main/config.json",
                    expectedBytes = 873L
                ),
                ModelFileSpec(
                    fileName = "generation_config.json",
                    downloadUrl = "https://huggingface.co/Xenova/nllb-200-distilled-600M/resolve/main/generation_config.json",
                    expectedBytes = 189L
                )
            )
        ),
        ModelPackSpec(
            id = ModelPackId.HINGLISH_REFINER_06B_GGUF,
            title = "Hinglish Style & Slang Refiner 0.6B",
            subtitle = "llama.cpp GGUF Q8_0 • ~610 MB",
            description = "Optional compact GGUF model for Casual / Formal / Professional styles, one-tap grammar improvement, sentence restructuring, and deep Indian slang.",
            engineType = ModelEngineType.GGUF_REFINER,
            minRamGb = 6,
            estimatedRamMb = 900,
            isRecommendedDefault = false,
            sourceRepo = "altslate/hinglish-translator-0.6b-GGUF",
            files = listOf(
                ModelFileSpec(
                    fileName = "model.gguf",
                    downloadUrl = "https://huggingface.co/altslate/hinglish-translator-0.6b-GGUF/resolve/main/hinglish-translator-0.6b-Q8_0.gguf",
                    expectedBytes = 639_446_976L
                )
            )
        ),
        ModelPackSpec(
            id = ModelPackId.RLM_HINGLISH_2B_GGUF,
            title = "RLM Hinglish Pro Refiner 2B",
            subtitle = "llama.cpp GGUF Q4_K_M • ~1.52 GB",
            description = "High-capacity Gemma-2B Hinglish translator & style refiner for 8 GB+ RAM devices.",
            engineType = ModelEngineType.GGUF_REFINER,
            minRamGb = 8,
            estimatedRamMb = 2100,
            isRecommendedDefault = false,
            sourceRepo = "mradermacher/RLM-hinglish-translator-GGUF",
            files = listOf(
                ModelFileSpec(
                    fileName = "model.gguf",
                    downloadUrl = "https://huggingface.co/mradermacher/RLM-hinglish-translator-GGUF/resolve/main/RLM-hinglish-translator.Q4_K_M.gguf",
                    expectedBytes = 1_630_263_424L
                )
            )
        ),
        ModelPackSpec(
            id = ModelPackId.CUSTOM_LOCAL_GGUF,
            title = "Custom Local GGUF Model",
            subtitle = "Imported from phone storage",
            description = "Bring your own quantized .gguf model file from Downloads or SD card without using mobile data.",
            engineType = ModelEngineType.GGUF_REFINER,
            minRamGb = 6,
            estimatedRamMb = 1200,
            isRecommendedDefault = false,
            sourceRepo = "Local Storage",
            files = emptyList()
        )
    )

    fun byId(id: ModelPackId): ModelPackSpec = packs.first { it.id == id }
}
