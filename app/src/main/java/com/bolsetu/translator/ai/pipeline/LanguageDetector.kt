package com.bolsetu.translator.ai.pipeline

import com.bolsetu.translator.domain.model.DetectedLanguage
import com.bolsetu.translator.domain.model.LanguageDetectionResult

/**
 * Fast, offline script & language detector distinguishing Devanagari Hindi,
 * Romanized Hinglish, Mixed Hindi+English, and English.
 */
object LanguageDetector {

    private val WORD_SPLIT = Regex("[\\s,.;:!?\"'()\\[\\]{}]+")

    // High-signal Romanized Hindi grammatical particles, pronouns, verbs & slang markers
    private val ROMAN_HINDI_MARKERS = hashSetOf(
        "hai", "hain", "hoon", "hun", "ho", "tha", "thi", "the", "hoga", "hogi", "honge",
        "kya", "kyu", "kyun", "kyunki", "kaise", "kaisa", "kaisi", "kab", "kahan", "kaun", "kitna",
        "main", "mein", "me", "hum", "tum", "aap", "tu", "mujhe", "mereko", "mujhko", "tujhe", "tereko",
        "tumhe", "tumse", "aapko", "aapse", "mera", "meri", "mere", "tera", "teri", "tere", "hamara",
        "uska", "uski", "uske", "isko", "usko", "unko", "inhe", "unhe",
        "nahi", "nahin", "nai", "na", "mat", "haan", "han", "ji",
        "kar", "karo", "karna", "karni", "karne", "karta", "karti", "karte", "kiya", "kiye",
        "raha", "rahi", "rahe", "gaya", "gayi", "gaye", "aaya", "aayi", "aaye", "ja", "jao", "jana",
        "le", "lo", "lena", "de", "do", "dena", "mil", "milte", "milna", "mili", "mila",
        "samajh", "samjha", "samjho", "baat", "bol", "bolo", "bolna", "bata", "batao",
        "aaj", "kal", "abhi", "ab", "phir", "fir", "bahut", "bohot", "bhot", "zyada", "jyada", "kam",
        "accha", "acha", "achha", "theek", "thik", "sahi", "galat", "bura", "mast", "badhiya",
        "bhai", "bro", "yaar", "dost", "behen", "bhaiya", "arre", "arey", "oy", "oye",
        "se", "ko", "ka", "ki", "ke", "par", "pe", "tak", "liye", "saath", "sath", "paas", "wala", "wali", "wale",
        "aur", "ya", "lekin", "magar", "parantu", "agar", "toh", "to", "bhi", "hi", "sirf",
        "chahiye", "chahta", "chahti", "sakhta", "sakta", "sakti", "padega", "padegi", "lag", "lagta", "lagti",
        "dekho", "dekh", "suno", "sun", "chalo", "chal", "ruko", "ruk", "bhejo", "bhej", "jagao",
        "kaam", "ghar", "waqt", "samay", "din", "raat", "subah", "shaam", "paise", "paisa"
    )

    // Common English stopwords that help differentiate pure English from code-mixed Hinglish
    private val ENGLISH_MARKERS = hashSetOf(
        "the", "is", "are", "was", "were", "am", "be", "been", "have", "has", "had",
        "will", "would", "can", "could", "should", "shall", "may", "might", "must",
        "this", "that", "these", "those", "with", "from", "into", "about", "what", "when",
        "where", "which", "who", "how", "why", "because", "please", "thank", "thanks",
        "today", "tomorrow", "meeting", "office", "morning", "evening", "need", "want"
    )

    fun detect(text: String): LanguageDetectionResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return LanguageDetectionResult(DetectedLanguage.UNKNOWN, 0f, 0f, 0)
        }

        var devanagariCount = 0
        var latinCount = 0
        for (ch in trimmed) {
            when (ch.code) {
                in 0x0900..0x097F -> devanagariCount++
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> latinCount++
            }
        }
        val letterTotal = (devanagariCount + latinCount).coerceAtLeast(1)
        val devanagariRatio = devanagariCount.toFloat() / letterTotal.toFloat()

        val words = trimmed.lowercase()
            .split(WORD_SPLIT)
            .filter { it.isNotBlank() }

        val hindiMarkerCount = words.count { it in ROMAN_HINDI_MARKERS }
        val englishMarkerCount = words.count { it in ENGLISH_MARKERS }

        return when {
            devanagariRatio >= 0.65f -> LanguageDetectionResult(
                language = DetectedLanguage.HINDI_DEVANAGARI,
                confidence = devanagariRatio.coerceIn(0.7f, 0.99f),
                devanagariRatio = devanagariRatio,
                romanHindiMarkerCount = hindiMarkerCount
            )
            devanagariCount > 0 && latinCount > 0 -> LanguageDetectionResult(
                language = DetectedLanguage.MIXED_HI_EN,
                confidence = 0.90f,
                devanagariRatio = devanagariRatio,
                romanHindiMarkerCount = hindiMarkerCount
            )
            hindiMarkerCount > 0 && englishMarkerCount >= 2 -> LanguageDetectionResult(
                language = DetectedLanguage.MIXED_HI_EN,
                confidence = 0.85f,
                devanagariRatio = 0f,
                romanHindiMarkerCount = hindiMarkerCount
            )
            hindiMarkerCount > 0 -> LanguageDetectionResult(
                language = DetectedLanguage.HINGLISH,
                confidence = (0.65f + hindiMarkerCount * 0.08f).coerceAtMost(0.98f),
                devanagariRatio = 0f,
                romanHindiMarkerCount = hindiMarkerCount
            )
            englishMarkerCount >= 2 && words.size >= 3 -> LanguageDetectionResult(
                language = DetectedLanguage.ENGLISH,
                confidence = 0.80f,
                devanagariRatio = 0f,
                romanHindiMarkerCount = 0
            )
            else -> LanguageDetectionResult(
                language = DetectedLanguage.HINGLISH,
                confidence = 0.55f,
                devanagariRatio = devanagariRatio,
                romanHindiMarkerCount = 0
            )
        }
    }
}
