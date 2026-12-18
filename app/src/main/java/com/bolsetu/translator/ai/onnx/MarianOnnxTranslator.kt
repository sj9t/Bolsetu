package com.bolsetu.translator.ai.onnx

import ai.onnxruntime.OrtSession
import com.bolsetu.translator.ai.tokenizer.SentencePieceUnigramTokenizer
import java.io.Closeable
import java.io.File

/**
 * Dedicated ONNX Runtime translator for `vikasghodke/quietchip-hinglish-en-onnx`
 * (fine-tuned MarianMT for direct Hinglish -> English translation).
 */
class MarianOnnxTranslator(
    modelDir: File,
    useNnapi: Boolean,
    lowRamMode: Boolean
) : Closeable {

    private val tokenizer: SentencePieceUnigramTokenizer
    private val encoderSession: OrtSession
    private val decoderSession: OrtSession
    val nnapiActive: Boolean

    init {
        val spmFile = File(modelDir, "source.spm")
        val vocabFile = File(modelDir, "vocab.json")
        val configFile = File(modelDir, "config.json")
        val encFile = File(modelDir, "encoder_model_quantized.onnx")
        val decFile = File(modelDir, "decoder_model_quantized.onnx")

        require(spmFile.exists() && vocabFile.exists() && encFile.exists() && decFile.exists()) {
            "Missing QuietChip ONNX files in ${modelDir.absolutePath}"
        }

        tokenizer = SentencePieceUnigramTokenizer(spmFile, vocabFile, configFile)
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
    fun translate(
        text: String,
        numBeams: Int = 4,
        maxNewTokens: Int = 128,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {}
    ): Output {
        val beamResult = Seq2SeqOnnxRunner.runEncoderDecoderBeamSearch(
            encoderSession = encoderSession,
            decoderSession = decoderSession,
            inputIds = tokenizer.encode(text),
            decoderPrefix = intArrayOf(tokenizer.decoderStartTokenId),
            eosTokenId = tokenizer.eosTokenId,
            padTokenId = tokenizer.padTokenId,
            badTokenIds = intArrayOf(tokenizer.padTokenId, tokenizer.unkTokenId),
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
