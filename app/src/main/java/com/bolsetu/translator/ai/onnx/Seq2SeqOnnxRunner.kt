package com.bolsetu.translator.ai.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/**
 * Shared encoder-decoder ONNX Runtime execution helper for seq2seq translation models
 * (MarianMT and NLLB-200) using BeamSearchHelper.
 */
object Seq2SeqOnnxRunner {

    fun runEncoderDecoderBeamSearch(
        encoderSession: OrtSession,
        decoderSession: OrtSession,
        inputIds: IntArray,
        decoderPrefix: IntArray,
        eosTokenId: Int,
        padTokenId: Int,
        badTokenIds: IntArray,
        numBeams: Int,
        maxNewTokens: Int,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): BeamSearchHelper.BeamResult {
        val env = OnnxSessionFactory.env
        val seqLen = inputIds.size.toLong()
        val idsLong = LongArray(inputIds.size) { inputIds[it].toLong() }
        val maskLong = LongArray(inputIds.size) { 1L }

        val encIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(idsLong), longArrayOf(1, seqLen))
        val encMaskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(maskLong), longArrayOf(1, seqLen))

        var encoderOutResult: OrtSession.Result? = null
        try {
            encoderOutResult = encoderSession.run(
                mapOf(
                    "input_ids" to encIdsTensor,
                    "attention_mask" to encMaskTensor
                )
            )
            val encoderHiddenTensor = encoderOutResult[0] as OnnxTensor
            val estMax = (inputIds.size * 2 + 12).coerceIn(24, maxNewTokens)

            val result = BeamSearchHelper.runBeamSearch(
                initialPrefix = decoderPrefix,
                eosTokenId = eosTokenId,
                padTokenId = padTokenId,
                badTokenIds = badTokenIds,
                maxNewTokens = estMax,
                numBeams = numBeams,
                lengthPenalty = 1.0f,
                repetitionPenalty = 1.15f,
                isCancelled = isCancelled,
                onStepProgress = { step, total ->
                    onProgress((step.toFloat() / total.toFloat()).coerceIn(0f, 0.98f))
                },
                nextLogits = { decTokens ->
                    val decLong = LongArray(decTokens.size) { decTokens[it].toLong() }
                    val decTensor = OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(decLong),
                        longArrayOf(1, decLong.size.toLong())
                    )
                    try {
                        decoderSession.run(
                            mapOf(
                                "input_ids" to decTensor,
                                "encoder_hidden_states" to encoderHiddenTensor,
                                "encoder_attention_mask" to encMaskTensor
                            )
                        ).use { decResult ->
                            @Suppress("UNCHECKED_CAST")
                            val logits3d = decResult[0].value as Array<Array<FloatArray>>
                            logits3d[0][decTokens.size - 1]
                        }
                    } finally {
                        decTensor.close()
                    }
                }
            )
            onProgress(1f)
            return result
        } finally {
            encoderOutResult?.close()
            encIdsTensor.close()
            encMaskTensor.close()
        }
    }
}
