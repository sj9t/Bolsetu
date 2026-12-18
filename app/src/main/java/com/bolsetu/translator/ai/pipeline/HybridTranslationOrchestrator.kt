package com.bolsetu.translator.ai.pipeline

import android.content.Context
import android.util.LruCache
import com.bolsetu.translator.ai.llama.LlamaRefinerEngine
import com.bolsetu.translator.ai.onnx.MarianOnnxTranslator
import com.bolsetu.translator.ai.onnx.NllbOnnxTranslator
import com.bolsetu.translator.data.local.LocalTranslatorRepository
import com.bolsetu.translator.data.local.UserPreferences
import com.bolsetu.translator.data.models.ModelPackId
import com.bolsetu.translator.data.models.ModelStorageManager
import com.bolsetu.translator.domain.model.DetectedLanguage
import com.bolsetu.translator.domain.model.EnginePreference
import com.bolsetu.translator.domain.model.TranslationAction
import com.bolsetu.translator.domain.model.TranslationProgress
import com.bolsetu.translator.domain.model.TranslationResult
import com.bolsetu.translator.domain.model.TranslationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

class NoOfflineModelInstalledException : IllegalStateException(
    "No offline translation model is installed yet. Download the recommended 114 MB QuietChip Hinglish pack in Models."
)

/**
 * Coordinates language detection, two-tier caching, memory-safe ONNX MT inference,
 * and optional llama.cpp GGUF refinement/style rewriting.
 */
class HybridTranslationOrchestrator(
    private val context: Context,
    private val storageManager: ModelStorageManager,
    private val repository: LocalTranslatorRepository,
    private val llamaEngine: LlamaRefinerEngine
) {
    private val memoryCache = LruCache<String, TranslationResult>(128)
    private val cancelFlag = AtomicBoolean(false)

    @Volatile
    private var marianTranslator: MarianOnnxTranslator? = null
    @Volatile
    private var marianConfigKey: String? = null

    @Volatile
    private var nllbTranslator: NllbOnnxTranslator? = null
    @Volatile
    private var nllbConfigKey: String? = null

    fun cancelCurrent() {
        cancelFlag.set(true)
        llamaEngine.cancel()
    }

    suspend fun translate(
        rawInput: String,
        style: TranslationStyle,
        action: TranslationAction,
        currentEnglishOutput: String?,
        prefs: UserPreferences,
        onProgress: (TranslationProgress) -> Unit
    ): TranslationResult = withContext(Dispatchers.Default) {
        cancelFlag.set(false)
        val input = rawInput.trim()
        require(input.isNotEmpty()) { "Input text cannot be empty." }

        val startedAt = System.currentTimeMillis()
        onProgress(TranslationProgress("Detecting script & language…", 0.05f))
        val detection = LanguageDetector.detect(input)

        val effectiveLowRam = prefs.lowRamMode || storageManager.getDeviceSnapshot().isLowRamDevice
        val hasQuietChip = storageManager.isPackInstalled(ModelPackId.QUIETCHIP_HINGLISH_ONNX)
        val hasNllb = storageManager.isPackInstalled(ModelPackId.NLLB_HINDI_ONNX)
        val ggufFile = storageManager.getActiveGgufFile()
        val hasGguf = ggufFile != null && llamaEngine.isSupported()

        if (!hasQuietChip && !hasNllb && !hasGguf) {
            throw NoOfflineModelInstalledException()
        }

        val cacheKey = buildCacheKey(
            input = if (action == TranslationAction.TRANSLATE) input else (currentEnglishOutput ?: input),
            style = style,
            action = action,
            enginePref = prefs.enginePreference,
            activeGguf = ggufFile?.name ?: "none"
        )

        if (prefs.cacheEnabled && action == TranslationAction.TRANSLATE) {
            memoryCache.get(cacheKey)?.let { cached ->
                return@withContext cached.copy(latencyMs = 0L, fromCache = true)
            }
            repository.getCached(cacheKey)?.let { dbHit ->
                val alts = runCatching { Json.decodeFromString<List<String>>(dbHit.alternativesJson) }
                    .getOrDefault(emptyList())
                val result = TranslationResult(
                    sourceText = input,
                    primaryTranslation = dbHit.translatedText,
                    alternatives = alts,
                    detectedLanguage = runCatching { DetectedLanguage.valueOf(dbHit.detectedLanguage) }
                        .getOrDefault(detection.language),
                    style = style,
                    engineUsed = dbHit.engineUsed,
                    latencyMs = 0L,
                    fromCache = true
                )
                memoryCache.put(cacheKey, result)
                return@withContext result
            }
        }

        // Grammar Improvement or Sentence Restructuring action
        if (action == TranslationAction.GRAMMAR_IMPROVE || action == TranslationAction.RESTRUCTURE) {
            val targetEnglish = currentEnglishOutput?.takeIf { it.isNotBlank() } ?: input
            if (hasGguf && ggufFile != null) {
                onProgress(TranslationProgress("Loading GGUF neural refiner…", 0.25f))
                if (effectiveLowRam) releaseOnnxModels()
                val loaded = llamaEngine.ensureLoaded(ggufFile, effectiveLowRam)
                if (loaded) {
                    onProgress(
                        TranslationProgress(
                            if (action == TranslationAction.GRAMMAR_IMPROVE) "Improving grammar…" else "Restructuring sentence…",
                            0.55f
                        )
                    )
                    val refined = llamaEngine.translateOrRefine(
                        sourceText = input,
                        draftEnglish = targetEnglish,
                        style = style,
                        action = action
                    )
                    if (refined.primary.isNotBlank()) {
                        val elapsed = System.currentTimeMillis() - startedAt
                        return@withContext TranslationResult(
                            sourceText = input,
                            primaryTranslation = postCleanEnglish(refined.primary),
                            alternatives = refined.alternatives.map(::postCleanEnglish),
                            detectedLanguage = detection.language,
                            style = style,
                            engineUsed = "llama.cpp GGUF Refiner",
                            latencyMs = elapsed,
                            fromCache = false
                        )
                    }
                }
            }

            // Honest fallback when GGUF refiner isn't installed
            val elapsed = System.currentTimeMillis() - startedAt
            return@withContext TranslationResult(
                sourceText = input,
                primaryTranslation = postCleanEnglish(targetEnglish),
                alternatives = emptyList(),
                detectedLanguage = detection.language,
                style = style,
                engineUsed = "Standard Formatter",
                latencyMs = elapsed,
                fromCache = false,
                note = "Install the optional 0.6B GGUF Refiner pack in Models for neural grammar rewriting and sentence restructuring."
            )
        }

        // Direct GGUF-only mode if user explicitly picked it
        if (prefs.enginePreference == EnginePreference.GGUF_REFINER && hasGguf && ggufFile != null) {
            if (effectiveLowRam) releaseOnnxModels()
            onProgress(TranslationProgress("Loading GGUF Hinglish model…", 0.2f))
            if (llamaEngine.ensureLoaded(ggufFile, effectiveLowRam)) {
                onProgress(TranslationProgress("Generating ${style.displayName} English…", 0.5f))
                val res = llamaEngine.translateOrRefine(
                    sourceText = input,
                    draftEnglish = null,
                    style = style,
                    action = TranslationAction.TRANSLATE
                )
                val finalPrimary = postCleanEnglish(res.primary)
                val finalAlts = res.alternatives.map(::postCleanEnglish)
                val elapsed = System.currentTimeMillis() - startedAt
                return@withContext finalizeAndStore(
                    cacheKey = cacheKey,
                    prefs = prefs,
                    result = TranslationResult(
                        sourceText = input,
                        primaryTranslation = finalPrimary,
                        alternatives = finalAlts,
                        detectedLanguage = detection.language,
                        style = style,
                        engineUsed = "llama.cpp GGUF",
                        latencyMs = elapsed,
                        fromCache = false
                    )
                )
            }
        }

        // Default Dedicated ONNX MT Pipeline
        var primary = ""
        var alternatives = emptyList<String>()
        var engineLabel = ""
        var infoNote: String? = null

        val useNllbForDevanagari =
            (detection.language == DetectedLanguage.HINDI_DEVANAGARI && hasNllb) ||
                (!hasQuietChip && hasNllb)

        if (useNllbForDevanagari) {
            if (effectiveLowRam) {
                llamaEngine.unload()
                releaseMarian()
            }
            onProgress(TranslationProgress("Loading NLLB-200 Hindi ONNX…", 0.18f))
            val nllb = getOrCreateNllb(prefs.useNnapiAcceleration, effectiveLowRam)
            val sentences = splitIntoSentences(input)
            val translatedParts = ArrayList<String>(sentences.size)
            val altParts = ArrayList<String>()

            sentences.forEachIndexed { idx, sentence ->
                if (cancelFlag.get()) return@forEachIndexed
                val out = nllb.translateHindiToEnglish(
                    text = sentence,
                    numBeams = if (effectiveLowRam) 2 else 3,
                    isCancelled = { cancelFlag.get() },
                    onProgress = { p ->
                        val overall = 0.25f + ((idx + p) / sentences.size.coerceAtLeast(1)) * 0.65f
                        onProgress(TranslationProgress("Translating Hindi (NLLB-200)…", overall))
                    }
                )
                translatedParts.add(out.primary)
                if (idx == 0) altParts.addAll(out.alternatives)
            }
            primary = postCleanEnglish(translatedParts.joinToString(" "))
            alternatives = if (sentences.size == 1) altParts.map(::postCleanEnglish) else emptyList()
            engineLabel = if (nllb.nnapiActive) "NLLB-200 ONNX (NNAPI)" else "NLLB-200 ONNX"
        } else if (hasQuietChip) {
            if (effectiveLowRam) {
                releaseNllb()
                if (prefs.enginePreference == EnginePreference.ONNX_ONLY) {
                    llamaEngine.unload()
                }
            }
            onProgress(TranslationProgress("Loading QuietChip Hinglish ONNX…", 0.18f))
            val marian = getOrCreateMarian(prefs.useNnapiAcceleration, effectiveLowRam)

            val normalizedForMarian = if (detection.devanagariRatio > 0f) {
                infoNote = "Devanagari converted via phonetic fallback. Download NLLB-200 in Models for native Devanagari MT."
                DevanagariTransliterator.toRoman(input)
            } else {
                input
            }

            val sentences = splitIntoSentences(normalizedForMarian)
            val translatedParts = ArrayList<String>(sentences.size)
            val altParts = ArrayList<String>()

            sentences.forEachIndexed { idx, sentence ->
                if (cancelFlag.get()) return@forEachIndexed
                val out = marian.translate(
                    text = sentence,
                    numBeams = if (effectiveLowRam) 3 else 4,
                    isCancelled = { cancelFlag.get() },
                    onProgress = { p ->
                        val overall = 0.25f + ((idx + p) / sentences.size.coerceAtLeast(1)) * 0.55f
                        onProgress(TranslationProgress("Translating Hinglish (ONNX)…", overall))
                    }
                )
                translatedParts.add(out.primary)
                if (idx == 0) altParts.addAll(out.alternatives)
            }
            primary = postCleanEnglish(translatedParts.joinToString(" "))
            alternatives = if (sentences.size == 1) altParts.map(::postCleanEnglish) else emptyList()
            engineLabel = if (marian.nnapiActive) "QuietChip ONNX (NNAPI)" else "QuietChip ONNX"
        }

        // Optional Dual-Engine Neural Style & Slang Refinement
        val needsStyleOrRefinement = style != TranslationStyle.NATURAL || primary.isBlank()
        if (prefs.enginePreference == EnginePreference.AUTO_DUAL && needsStyleOrRefinement) {
            if (hasGguf && ggufFile != null && !cancelFlag.get()) {
                if (effectiveLowRam) releaseNllb()
                onProgress(TranslationProgress("Refining ${style.displayName} tone (GGUF)…", 0.85f))
                if (llamaEngine.ensureLoaded(ggufFile, effectiveLowRam)) {
                    val refined = llamaEngine.translateOrRefine(
                        sourceText = input,
                        draftEnglish = primary.ifBlank { null },
                        style = style,
                        action = TranslationAction.TRANSLATE
                    )
                    if (refined.primary.isNotBlank()) {
                        val mergedAlts = (listOf(primary) + refined.alternatives + alternatives)
                            .map(::postCleanEnglish)
                            .filter { it.isNotBlank() && !it.equals(refined.primary, ignoreCase = true) }
                            .distinct()
                            .take(3)
                        primary = postCleanEnglish(refined.primary)
                        alternatives = mergedAlts
                        engineLabel = "$engineLabel + GGUF Refiner"
                    }
                }
            } else if (style != TranslationStyle.NATURAL) {
                infoNote = "Translated with dedicated ONNX MT. Download the optional 0.6B GGUF Refiner in Models for neural ${style.displayName} tone rewriting."
            }
        }

        if (primary.isBlank() && !cancelFlag.get()) {
            primary = input
        }

        val elapsed = System.currentTimeMillis() - startedAt
        onProgress(TranslationProgress("Done", 1f))

        return@withContext finalizeAndStore(
            cacheKey = cacheKey,
            prefs = prefs,
            result = TranslationResult(
                sourceText = input,
                primaryTranslation = primary,
                alternatives = alternatives,
                detectedLanguage = detection.language,
                style = style,
                engineUsed = engineLabel.ifBlank { "Offline AI" },
                latencyMs = elapsed,
                fromCache = false,
                note = infoNote
            )
        )
    }

    private suspend fun finalizeAndStore(
        cacheKey: String,
        prefs: UserPreferences,
        result: TranslationResult
    ): TranslationResult {
        if (prefs.cacheEnabled) {
            memoryCache.put(cacheKey, result)
            repository.putCache(
                key = cacheKey,
                sourceText = result.sourceText,
                translatedText = result.primaryTranslation,
                alternatives = result.alternatives,
                detectedLanguage = result.detectedLanguage,
                style = result.style,
                engineUsed = result.engineUsed
            )
        }
        repository.saveHistory(
            sourceText = result.sourceText,
            translatedText = result.primaryTranslation,
            alternatives = result.alternatives,
            detectedLanguage = result.detectedLanguage,
            style = result.style,
            engineUsed = result.engineUsed,
            latencyMs = result.latencyMs
        )
        return result
    }

    @Synchronized
    private fun getOrCreateMarian(useNnapi: Boolean, lowRam: Boolean): MarianOnnxTranslator {
        val key = "$useNnapi:$lowRam"
        val existing = marianTranslator
        if (existing != null && marianConfigKey == key) return existing
        existing?.close()
        val created = MarianOnnxTranslator(
            modelDir = storageManager.packDir(ModelPackId.QUIETCHIP_HINGLISH_ONNX),
            useNnapi = useNnapi,
            lowRamMode = lowRam
        )
        marianTranslator = created
        marianConfigKey = key
        return created
    }

    @Synchronized
    private fun getOrCreateNllb(useNnapi: Boolean, lowRam: Boolean): NllbOnnxTranslator {
        val key = "$useNnapi:$lowRam"
        val existing = nllbTranslator
        if (existing != null && nllbConfigKey == key) return existing
        existing?.close()
        val created = NllbOnnxTranslator(
            modelDir = storageManager.packDir(ModelPackId.NLLB_HINDI_ONNX),
            useNnapi = useNnapi,
            lowRamMode = lowRam
        )
        nllbTranslator = created
        nllbConfigKey = key
        return created
    }

    @Synchronized
    fun releaseMarian() {
        marianTranslator?.close()
        marianTranslator = null
        marianConfigKey = null
    }

    @Synchronized
    fun releaseNllb() {
        nllbTranslator?.close()
        nllbTranslator = null
        nllbConfigKey = null
    }

    fun releaseOnnxModels() {
        releaseMarian()
        releaseNllb()
    }

    suspend fun releaseAllModels() {
        releaseOnnxModels()
        llamaEngine.unload()
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    private fun splitIntoSentences(text: String): List<String> {
        val parts = text.split(SENTENCE_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (parts.isEmpty()) listOf(text) else parts
    }

    private fun postCleanEnglish(text: String): String {
        val trimmed = text.trim().replace(Regex("\\s+"), " ")
            .replace(" ,", ",")
            .replace(" .", ".")
            .replace(" ?", "?")
            .replace(" !", "!")
            .replace(" '", "'")
        if (trimmed.isEmpty()) return ""
        return trimmed.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    private fun buildCacheKey(
        input: String,
        style: TranslationStyle,
        action: TranslationAction,
        enginePref: EnginePreference,
        activeGguf: String
    ): String {
        val normalized = input.trim().replace(Regex("\\s+"), " ")
        val raw = "${action.name}|${style.name}|${enginePref.name}|$activeGguf|$normalized"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?।\\n])\\s+")
    }
}
