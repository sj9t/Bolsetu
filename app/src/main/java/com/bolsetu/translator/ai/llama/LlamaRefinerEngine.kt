package com.bolsetu.translator.ai.llama

import android.content.Context
import com.bolsetu.translator.domain.model.TranslationAction
import com.bolsetu.translator.domain.model.TranslationStyle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Manages the optional on-device llama.cpp GGUF model for:
 * - Deep Hinglish slang & idiom translation
 * - Style rewriting (Natural / Casual / Formal / Professional)
 * - One-tap grammar improvement & sentence restructuring
 */
class LlamaRefinerEngine(private val appContext: Context) {

    private val mutex = Mutex()
    private var loadedModelPath: String? = null
    private var initialized = false

    fun isSupported(): Boolean = LlamaNativeBridge.isNativeAvailable

    suspend fun ensureLoaded(modelFile: File, lowRamMode: Boolean): Boolean = mutex.withLock {
        if (!LlamaNativeBridge.isNativeAvailable) return false
        if (!modelFile.exists()) return false

        if (!initialized) {
            LlamaNativeBridge.nativeInit(appContext.applicationInfo.nativeLibraryDir)
            initialized = true
        }
        if (loadedModelPath == modelFile.absolutePath) return true

        val nCtx = if (lowRamMode) 1024 else 2048
        val threads = if (lowRamMode) 2 else 0 // 0 = auto
        val rc = LlamaNativeBridge.nativeLoadModel(modelFile.absolutePath, nCtx, threads)
        if (rc == 0) {
            loadedModelPath = modelFile.absolutePath
            true
        } else {
            loadedModelPath = null
            false
        }
    }

    suspend fun translateOrRefine(
        sourceText: String,
        draftEnglish: String?,
        style: TranslationStyle,
        action: TranslationAction,
        onPartial: (String) -> Unit = {}
    ): Result = mutex.withLock {
        if (!LlamaNativeBridge.isNativeAvailable || loadedModelPath == null) {
            return Result(primary = draftEnglish.orEmpty(), alternatives = emptyList())
        }

        val (sysPrompt, userPrompt) = buildPrompts(sourceText, draftEnglish, style, action)
        val sb = StringBuilder()

        val raw = LlamaNativeBridge.nativeGenerate(
            systemPrompt = sysPrompt,
            userPrompt = userPrompt,
            maxTokens = 192,
            temperature = if (action == TranslationAction.TRANSLATE && style == TranslationStyle.NATURAL) 0.1f else 0.25f,
            callback = object : LlamaTokenCallback {
                override fun onToken(piece: String) {
                    sb.append(piece)
                    onPartial(cleanModelOutput(sb.toString()))
                }
            }
        )

        val cleaned = cleanModelOutput(raw.ifBlank { sb.toString() })
        return parsePrimaryAndAlternatives(cleaned)
    }

    fun cancel() {
        if (LlamaNativeBridge.isNativeAvailable) {
            LlamaNativeBridge.nativeCancel()
        }
    }

    suspend fun unload() = mutex.withLock {
        if (LlamaNativeBridge.isNativeAvailable && loadedModelPath != null) {
            LlamaNativeBridge.nativeUnload()
            loadedModelPath = null
        }
    }

    data class Result(
        val primary: String,
        val alternatives: List<String>
    )

    private fun buildPrompts(
        sourceText: String,
        draftEnglish: String?,
        style: TranslationStyle,
        action: TranslationAction
    ): Pair<String, String> {
        return when (action) {
            TranslationAction.TRANSLATE -> {
                val sys = "You are an expert Hindi and Hinglish to English translator. " +
                    "Convert the user's message into ${style.promptInstruction}. " +
                    "Understand informal Romanized Hindi, Indian slang (like bhai, yaar, mereko, tereko, scene, jugad, mood), and mixed Hindi-English naturally. " +
                    "Correct spelling/grammar silently, preserve names, numbers, and emotion. " +
                    "Reply with ONLY the final English translation on the first line, optionally followed by 'ALT:' lines for up to 2 short alternatives."
                val usr = if (!draftEnglish.isNullOrBlank()) {
                    "Original Hindi/Hinglish: $sourceText\nDraft translation: $draftEnglish\nFinal ${style.displayName} English:"
                } else {
                    "Translate to ${style.displayName} English:\n$sourceText"
                }
                sys to usr
            }

            TranslationAction.GRAMMAR_IMPROVE -> {
                val sys = "You are an English editor. Improve the grammar, spelling, punctuation, and naturalness of the English sentence while keeping the exact meaning and ${style.displayName.lowercase()} tone. Reply with ONLY the corrected sentence."
                val usr = "Original context: $sourceText\nEnglish text to polish: ${draftEnglish ?: sourceText}"
                sys to usr
            }

            TranslationAction.RESTRUCTURE -> {
                val sys = "You are an English writing assistant. Restructure the sentence for better clarity, flow, and impact in a ${style.displayName.lowercase()} tone, without changing its meaning. Provide the best version on line 1, and up to 2 'ALT:' rewrites."
                val usr = "Source context: $sourceText\nSentence to restructure: ${draftEnglish ?: sourceText}"
                sys to usr
            }
        }
    }

    private fun cleanModelOutput(raw: String): String {
        return raw
            .replace(THINK_BLOCK_REGEX, "")
            .replace(Regex("^(Translation:|English:|Output:|Final.*?:)\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun parsePrimaryAndAlternatives(text: String): Result {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return Result("", emptyList())

        val primary = lines.first().removePrefix("- ").trim().trim('"')
        val alts = lines.drop(1)
            .map { line ->
                line.replace(Regex("^(ALT\\s*:|\\d+\\.|-)\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .trim('"')
            }
            .filter { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
            .distinct()
            .take(3)

        return Result(primary = primary, alternatives = alts)
    }

    companion object {
        private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
    }
}
