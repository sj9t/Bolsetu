package com.bolsetu.translator.ai.onnx

import com.bolsetu.translator.ai.tokenizer.SentencePieceUnigramTokenizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamSearchAndTokenizerTest {

    @Test
    fun unigramViterbiPicksHighestScoringSegmentation() {
        val scores = mapOf(
            "\u2581bhai" to -1.2f,
            "\u2581kya" to -1.5f,
            "\u2581bh" to -4.0f,
            "ai" to -4.0f,
            "\u2581k" to -5.0f,
            "ya" to -5.0f
        )
        val vocab = mapOf(
            "</s>" to 0,
            "<unk>" to 1,
            "\u2581bhai" to 10,
            "\u2581kya" to 11
        )
        val ids = SentencePieceUnigramTokenizer.encodeFromPieceScores("bhai kya", scores, vocab)
        assertArrayEquals(intArrayOf(10, 11, 0), ids)
    }

    @Test
    fun beamSearchReturnsPrimaryAndAlternatives() {
        // Toy 2-step logits favoring token 5 -> 6 and alternative 7 -> 8
        val result = BeamSearchHelper.runBeamSearch(
            initialPrefix = intArrayOf(99),
            eosTokenId = 0,
            padTokenId = 99,
            badTokenIds = intArrayOf(99),
            maxNewTokens = 3,
            numBeams = 2,
            isCancelled = { false },
            onStepProgress = { _, _ -> },
            nextLogits = { prefix ->
                val logits = FloatArray(10) { -20f }
                when {
                    prefix.contentEquals(intArrayOf(99)) -> {
                        logits[5] = 5f
                        logits[7] = 4f
                    }
                    prefix.last() == 5 -> logits[0] = 6f
                    prefix.last() == 7 -> logits[0] = 6f
                }
                logits
            }
        )
        assertEquals(5, result.primaryTokens.first())
        assertTrue(result.alternativeTokens.any { it.first() == 7 })
    }
}
