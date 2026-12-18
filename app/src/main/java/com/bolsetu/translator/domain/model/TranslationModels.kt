package com.bolsetu.translator.domain.model

enum class DetectedLanguage(val displayName: String, val shortTag: String) {
    HINGLISH("Hinglish (Roman Hindi)", "Hinglish"),
    HINDI_DEVANAGARI("Hindi (Devanagari)", "Hindi"),
    MIXED_HI_EN("Mixed Hindi + English", "Mixed HI+EN"),
    ENGLISH("English", "English"),
    UNKNOWN("Auto-Detect", "Auto")
}

enum class TranslationStyle(
    val displayName: String,
    val description: String,
    val promptInstruction: String
) {
    NATURAL(
        displayName = "Natural",
        description = "Fluent, idiomatic everyday English",
        promptInstruction = "natural, fluent everyday English that preserves the exact meaning and emotion"
    ),
    CASUAL(
        displayName = "Casual",
        description = "Friendly, relaxed conversational tone",
        promptInstruction = "casual, friendly conversational English suitable for texting or chatting"
    ),
    FORMAL(
        displayName = "Formal",
        description = "Polite, respectful, grammatically polished",
        promptInstruction = "polite, formal, grammatically refined English"
    ),
    PROFESSIONAL(
        displayName = "Professional",
        description = "Clear, concise workplace communication",
        promptInstruction = "clear, concise, professional workplace English"
    )
}

enum class EnginePreference(val displayName: String, val subtitle: String) {
    AUTO_DUAL(
        displayName = "Auto (Dedicated MT + Refiner)",
        subtitle = "Uses dedicated ONNX translation by default; upgrades styles & slang via GGUF if installed"
    ),
    ONNX_ONLY(
        displayName = "ONNX Dedicated MT Only",
        subtitle = "Fastest inference and lowest RAM usage (~250–900 MB)"
    ),
    GGUF_REFINER(
        displayName = "GGUF Neural Refiner",
        subtitle = "Uses downloaded llama.cpp GGUF model for deep slang, tone & rewriting"
    )
}

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class TranslationAction {
    TRANSLATE,
    GRAMMAR_IMPROVE,
    RESTRUCTURE
}

data class LanguageDetectionResult(
    val language: DetectedLanguage,
    val confidence: Float,
    val devanagariRatio: Float,
    val romanHindiMarkerCount: Int
)

data class TranslationResult(
    val sourceText: String,
    val primaryTranslation: String,
    val alternatives: List<String>,
    val detectedLanguage: DetectedLanguage,
    val style: TranslationStyle,
    val engineUsed: String,
    val latencyMs: Long,
    val fromCache: Boolean,
    val note: String? = null
)

data class TranslationProgress(
    val stage: String,
    val fraction: Float? = null
)

data class TranslationHistoryItem(
    val id: Long = 0,
    val sourceText: String,
    val translatedText: String,
    val alternatives: List<String>,
    val detectedLanguage: DetectedLanguage,
    val style: TranslationStyle,
    val engineUsed: String,
    val isFavorite: Boolean = false,
    val latencyMs: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)
