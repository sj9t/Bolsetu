package com.bolsetu.translator.ai.llama

import android.util.Log

interface LlamaTokenCallback {
    fun onToken(piece: String)
}

/**
 * JNI bridge into native `bolsetu_llama` (llama.cpp b13435).
 * Gracefully degrades if native library is unavailable on a given build/ABI.
 */
object LlamaNativeBridge {
    private const val TAG = "LlamaNativeBridge"

    val isNativeAvailable: Boolean by lazy {
        try {
            System.loadLibrary("bolsetu_llama")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "Native llama.cpp library not loaded: ${e.message}")
            false
        }
    }

    external fun nativeInit(nativeLibDir: String)
    external fun nativeLoadModel(modelPath: String, nCtx: Int, requestedThreads: Int): Int
    external fun nativeGenerate(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: LlamaTokenCallback?
    ): String
    external fun nativeCancel()
    external fun nativeUnload()
    external fun nativeShutdown()
    external fun nativeSystemInfo(): String
}
