package com.bolsetu.translator.ai.tokenizer

import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.text.Normalizer

/**
 * Low-RAM streaming parser and BPE encoder/decoder for Hugging Face `tokenizer.json`
 * used by `Xenova/nllb-200-distilled-600M`.
 */
class NllbBpeTokenizer(tokenizerJsonFile: File) {

    private val vocab = HashMap<String, Int>(260000)
    private val addedTokens = HashMap<String, Int>(256)
    private val idToToken = HashMap<Int, String>(260000)
    private val specialIds = HashSet<Int>(256)
    private val bpeRanks = HashMap<String, Int>(520000)

    val bosTokenId: Int
    val padTokenId: Int
    val eosTokenId: Int
    val unkTokenId: Int
    val hinDevaTokenId: Int
    val engLatnTokenId: Int

    init {
        BufferedReader(InputStreamReader(FileInputStream(tokenizerJsonFile), Charsets.UTF_8), 65536).use { br ->
            JsonReader(br).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "added_tokens" -> readAddedTokens(reader)
                        "model" -> readModel(reader)
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
        }

        bosTokenId = addedTokens["<s>"] ?: vocab["<s>"] ?: 0
        padTokenId = addedTokens["<pad>"] ?: vocab["<pad>"] ?: 1
        eosTokenId = addedTokens["</s>"] ?: vocab["</s>"] ?: 2
        unkTokenId = addedTokens["<unk>"] ?: vocab["<unk>"] ?: 3
        hinDevaTokenId = addedTokens["hin_Deva"] ?: 256068
        engLatnTokenId = addedTokens["eng_Latn"] ?: 256047
    }

    fun encode(text: String, sourceLangTokenId: Int = hinDevaTokenId, maxTokens: Int = 250): IntArray {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            .trim()
            .replace(MULTI_SPACE_REGEX, " ")
        if (normalized.isEmpty()) return intArrayOf(sourceLangTokenId, eosTokenId)

        // SentencePiece-style Metaspace pre-tokenization: leading '▁' and space -> '▁'
        val preTokenized = "$WHITESPACE_MARKER${normalized.replace(' ', WHITESPACE_MARKER)}"
        val pieces = applyBpe(preTokenized)

        val limit = minOf(pieces.size, maxTokens - 2)
        val out = IntArray(limit + 2)
        out[0] = sourceLangTokenId
        for (i in 0 until limit) {
            out[i + 1] = vocab[pieces[i]] ?: unkTokenId
        }
        out[limit + 1] = eosTokenId
        return out
    }

    fun decode(tokenIds: IntArray): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == bosTokenId || id == padTokenId || id == eosTokenId || specialIds.contains(id)) {
                continue
            }
            val token = idToToken[id] ?: continue
            if (token != "<unk>") {
                sb.append(token)
            }
        }
        return sb.toString()
            .replace(WHITESPACE_MARKER, ' ')
            .trim()
    }

    private fun applyBpe(word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        if (word.length == 1) return listOf(word)

        var symbols = word.map { it.toString() }.toMutableList()
        while (symbols.size > 1) {
            var bestPairIdx = -1
            var bestRank = Int.MAX_VALUE
            for (i in 0 until symbols.size - 1) {
                val key = "${symbols[i]}\u0000${symbols[i + 1]}"
                val rank = bpeRanks[key]
                if (rank != null && rank < bestRank) {
                    bestRank = rank
                    bestPairIdx = i
                }
            }
            if (bestPairIdx == -1) break

            val first = symbols[bestPairIdx]
            val second = symbols[bestPairIdx + 1]
            val merged = first + second
            val next = ArrayList<String>(symbols.size - 1)
            var i = 0
            while (i < symbols.size) {
                if (i < symbols.size - 1 && symbols[i] == first && symbols[i + 1] == second) {
                    next.add(merged)
                    i += 2
                } else {
                    next.add(symbols[i])
                    i += 1
                }
            }
            symbols = next
        }
        return symbols
    }

    private fun readAddedTokens(reader: JsonReader) {
        reader.beginArray()
        while (reader.hasNext()) {
            reader.beginObject()
            var id = -1
            var content = ""
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id" -> id = reader.nextInt()
                    "content" -> content = reader.nextString()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (id >= 0 && content.isNotEmpty()) {
                addedTokens[content] = id
                idToToken[id] = content
                specialIds.add(id)
            }
        }
        reader.endArray()
    }

    private fun readModel(reader: JsonReader) {
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "vocab" -> {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val token = reader.nextName()
                        val id = reader.nextInt()
                        vocab[token] = id
                        idToToken.putIfAbsent(id, token)
                    }
                    reader.endObject()
                }
                "merges" -> {
                    var rank = 0
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonToken.STRING) {
                            val pair = reader.nextString()
                            val spaceIdx = pair.indexOf(' ')
                            if (spaceIdx > 0 && spaceIdx < pair.length - 1) {
                                val a = pair.substring(0, spaceIdx)
                                val b = pair.substring(spaceIdx + 1)
                                bpeRanks["$a\u0000$b"] = rank++
                            }
                        } else if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                            reader.beginArray()
                            val a = if (reader.hasNext()) reader.nextString() else ""
                            val b = if (reader.hasNext()) reader.nextString() else ""
                            while (reader.hasNext()) reader.skipValue()
                            reader.endArray()
                            if (a.isNotEmpty() && b.isNotEmpty()) {
                                bpeRanks["$a\u0000$b"] = rank++
                            }
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
    }

    companion object {
        private const val WHITESPACE_MARKER = '\u2581'
        private val MULTI_SPACE_REGEX = Regex("\\s+")
    }
}
