package com.bolsetu.translator.ai.onnx

import ai.onnxruntime.OrtSession
import com.bolsetu.translator.ai.tokenizer.NllbBpeTokenizer
import java.io.Closeable
import java.io.File

/**
 * Dedicated ONNX Runtime translator for `Xenova/nllb-200-distilled-600M`
 * (Devanagari Hindi `hin_Deva` -> English `eng_Latn`).
 */
class NllbOnnxTranslator(
    modelDir: File,
    useNnapi: Boolean,
    lowRamMode: Boolean
) : Closeable {

    private val tokenizer: NllbBpeTokenizer
    private val encoderSession: OrtSession
    private val decoderSession: OrtSession
    val nnapiActive: Boolean

    init {
        val tokFile = File(modelDir, "tokenizer.json")
        val encFile = File(modelDir, "encoder_model_quantized.onnx")
        val decFile = File(modelDir, "decoder_model_quantized.onnx")

        require(tokFile.exists() && encFile.exists() && decFile.exists()) {
            "Missing NLLB-200 ONNX files in ${modelDir.absolutePath}"
        }

        tokenizer = NllbBpeTokenizer(tokFile)
        val (enc, encNnapi) = OnnxSessionFactory.createSession(encFile, useNnapi, lowRamMode)
        val (dec, decNnapi) = OnnxSessionFactory.createSession(decFile, useNnapi, lowRamMode)
        encoderSession = enc
        decoderSession = dec
        nnapiActive = encNnapi || decNnapi
    }

    data class Output(
        val primary: String,
        val alternatives: List<String>
    )

    @Synchronized
    fun translateHindiToEnglish(
        text: String,
        numBeams: Int = 3,
        maxNewTokens: Int = 128,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {}
    ): Output {
        val beamResult = Seq2SeqOnnxRunner.runEncoderDecoderBeamSearch(
            encoderSession = encoderSession,
            decoderSession = decoderSession,
            inputIds = tokenizer.encode(text, tokenizer.hinDevaTokenId),
            decoderPrefix = intArrayOf(tokenizer.eosTokenId, tokenizer.engLatnTokenId),
            eosTokenId = tokenizer.eosTokenId,
            padTokenId = tokenizer.padTokenId,
            badTokenIds = intArrayOf(tokenizer.padTokenId, tokenizer.unkTokenId, tokenizer.bosTokenId),
            numBeams = numBeams,
            maxNewTokens = maxNewTokens,
            isCancelled = isCancelled,
            onProgress = onProgress
        )

        val primary = tokenizer.decode(beamResult.primaryTokens)
        val alternatives = beamResult.alternativeTokens
            .map { tokenizer.decode(it) }
            .filter { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
            .distinct()

        return Output(primary = primary, alternatives = alternatives)
    }

    override fun close() {
        runCatching { encoderSession.close() }
        runCatching { decoderSession.close() }
    }
}
