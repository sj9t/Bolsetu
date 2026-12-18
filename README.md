# BolSetu — Offline AI Hindi & Hinglish → English Translator

Native Android (Kotlin + Jetpack Compose + Material 3) translator that converts **Devanagari Hindi**, **Romanized Hinglish**, and **Mixed Hindi + English** into natural, fluent English **100% offline** after model download.

## Dual-Engine Offline Architecture

1. **Default Dedicated ONNX Translation Engine (`onnxruntime-android`)**:
   - **QuietChip Hinglish MT (`vikasghodke/quietchip-hinglish-en-onnx`, ~114 MB)**: Quantized MarianMT encoder/decoder trained specifically on 189k Hinglish → English pairs, paired with a pure-Kotlin SentencePiece Unigram Viterbi tokenizer (`SentencePieceUnigramTokenizer`) and beam search (`BeamSearchHelper`) generating primary + alternative translations.
   - **NLLB-200 Hindi Devanagari MT (`Xenova/nllb-200-distilled-600M`, ~865 MB)**: Quantized ONNX encoder/decoder (`hin_Deva → eng_Latn`) with streaming low-RAM `tokenizer.json` BPE parser (`NllbBpeTokenizer`).
   - Supports Android **NNAPI** acceleration with safe automatic CPU/XNNPACK fallback.
2. **Optional Neural Refiner Engine (`llama.cpp` JNI, tag `b13435`)**:
   - Supports **`altslate/hinglish-translator-0.6b-GGUF`** (~610 MB Q8_0), **`mradermacher/RLM-hinglish-translator-GGUF`** (~1.52 GB Q4_K_M), or **any local `.gguf` file** imported from device storage.
   - Unlocks **Casual / Formal / Professional** tone rewriting, **One-tap Grammar Improvement**, **Sentence Restructuring**, and deep slang nuances.
3. **Low-RAM Discipline (6 GB–8 GB Devices)**:
   - Automatic `onTrimMemory` unloading, Low-RAM Mode option, and mutually exclusive heavy model loading so NLLB-200 and GGUF never compete for memory.
4. **Offline Persistence & Privacy**:
   - Room database for searchable **Translation History** + persistent **Translation Cache** (with in-memory LRU cache for 0 ms repeat hits).
   - Zero ads, zero accounts, zero cloud translation APIs — works completely in Airplane Mode.

## Building in Android Studio

1. Open the `BolSetu/` folder in **Android Studio (Ladybug / Meerkat or newer)** with Android SDK 35 and Android NDK installed.
2. On first Gradle sync, CMake (`app/src/main/cpp/CMakeLists.txt`) automatically fetches `ggml-org/llama.cpp` (`b13435`) via `FetchContent` (or uses `app/src/main/cpp/third_party/llama.cpp` if placed locally).
3. Build and run on an `arm64-v8a` Android device (6 GB–8 GB RAM recommended) or `x86_64` emulator.
4. Open the **Models** tab on first launch and download the recommended **114 MB QuietChip Hinglish MT** pack (or import local model files).
