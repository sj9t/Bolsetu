#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "llama.h"
#include "logging.h"
#include "sampling.h"

namespace {

constexpr int DEFAULT_BATCH_SIZE = 256;
constexpr int N_THREADS_MIN = 2;
constexpr int N_THREADS_MAX = 4;
constexpr int N_THREADS_HEADROOM = 2;

std::mutex g_engine_mutex;
std::atomic<bool> g_cancel_requested{false};
bool g_backend_initialized = false;

llama_model * g_model = nullptr;
llama_context * g_context = nullptr;
common_chat_templates_ptr g_chat_templates;
int g_n_ctx = 2048;

bool is_valid_utf8(const char * string) {
    if (!string) return true;
    const auto * bytes = reinterpret_cast<const unsigned char *>(string);
    int num = 0;
    while (*bytes != 0x00) {
        if ((*bytes & 0x80) == 0x00) {
            num = 1;
        } else if ((*bytes & 0xE0) == 0xC0) {
            num = 2;
        } else if ((*bytes & 0xF0) == 0xE0) {
            num = 3;
        } else if ((*bytes & 0xF8) == 0xF0) {
            num = 4;
        } else {
            return false;
        }
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) {
                return false;
            }
            bytes += 1;
        }
    }
    return true;
}

void free_model_resources() {
    g_chat_templates.reset();
    if (g_context) {
        llama_free(g_context);
        g_context = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
}

int decode_tokens_in_batches(
        llama_context * ctx,
        common_batch & batch,
        const llama_tokens & tokens,
        const llama_pos start_pos,
        const bool compute_last_logit
) {
    for (int i = 0; i < static_cast<int>(tokens.size()); i += DEFAULT_BATCH_SIZE) {
        if (g_cancel_requested.load()) {
            return 2;
        }
        const int cur_batch_size = std::min(static_cast<int>(tokens.size()) - i, DEFAULT_BATCH_SIZE);
        batch.clear();
        for (int j = 0; j < cur_batch_size; j++) {
            const bool want_logit = compute_last_logit && (i + j == static_cast<int>(tokens.size()) - 1);
            batch.add(tokens[i + j], start_pos + i + j, 0, want_logit);
        }
        if (llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGe("%s: llama_process failed", __func__);
            return 1;
        }
    }
    return 0;
}

} // namespace

extern "C"
JNIEXPORT void JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeInit(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring native_lib_dir
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (g_backend_initialized) return;

    llama_log_set(bolsetu_android_log_callback, nullptr);
    const char * path = env->GetStringUTFChars(native_lib_dir, nullptr);
    if (path) {
        LOGi("Loading GGML backends from %s", path);
        ggml_backend_load_all_from_path(path);
        env->ReleaseStringUTFChars(native_lib_dir, path);
    }
    llama_backend_init();
    g_backend_initialized = true;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_model_path,
        jint n_ctx,
        jint requested_threads
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    free_model_resources();

    const char * model_path = env->GetStringUTFChars(j_model_path, nullptr);
    if (!model_path) return 1;

    llama_model_params mparams = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(model_path, mparams);
    env->ReleaseStringUTFChars(j_model_path, model_path);

    if (!model) {
        LOGe("Failed to load GGUF model");
        return 1;
    }

    const int online_cpus = static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN));
    const int auto_threads = std::max(N_THREADS_MIN, std::min(N_THREADS_MAX, online_cpus - N_THREADS_HEADROOM));
    const int n_threads = requested_threads > 0 ? requested_threads : auto_threads;

    llama_context_params cparams = llama_context_default_params();
    const int trained_ctx = llama_model_n_ctx_train(model);
    g_n_ctx = std::min(static_cast<int>(n_ctx), std::max(512, trained_ctx));
    cparams.n_ctx = g_n_ctx;
    cparams.n_batch = DEFAULT_BATCH_SIZE;
    cparams.n_ubatch = DEFAULT_BATCH_SIZE;
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (!ctx) {
        LOGe("Failed to create llama_context");
        llama_model_free(model);
        return 2;
    }

    g_model = model;
    g_context = ctx;
    g_chat_templates = common_chat_templates_init(g_model, "");
    LOGi("Loaded GGUF model with n_ctx=%d, threads=%d", g_n_ctx, n_threads);
    return 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeGenerate(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_system_prompt,
        jstring j_user_prompt,
        jint max_tokens,
        jfloat temperature,
        jobject callback
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!g_model || !g_context) {
        return env->NewStringUTF("");
    }

    g_cancel_requested.store(false);
    llama_memory_clear(llama_get_memory(g_context), false);

    const char * sys_cstr = env->GetStringUTFChars(j_system_prompt, nullptr);
    const char * usr_cstr = env->GetStringUTFChars(j_user_prompt, nullptr);
    const std::string sys_str = sys_cstr ? sys_cstr : "";
    const std::string usr_str = usr_cstr ? usr_cstr : "";
    if (sys_cstr) env->ReleaseStringUTFChars(j_system_prompt, sys_cstr);
    if (usr_cstr) env->ReleaseStringUTFChars(j_user_prompt, usr_cstr);

    std::string formatted_prompt;
    const bool has_template = g_chat_templates && common_chat_templates_was_explicit(g_chat_templates.get());
    if (has_template) {
        std::vector<common_chat_msg> msgs;
        if (!sys_str.empty()) {
            common_chat_msg sys_msg;
            sys_msg.role = "system";
            sys_msg.content = sys_str;
            formatted_prompt += common_chat_format_single(g_chat_templates.get(), msgs, sys_msg, false, false);
            msgs.push_back(sys_msg);
        }
        common_chat_msg usr_msg;
        usr_msg.role = "user";
        usr_msg.content = usr_str;
        formatted_prompt += common_chat_format_single(g_chat_templates.get(), msgs, usr_msg, true, false);
    } else {
        formatted_prompt = sys_str.empty() ? usr_str : (sys_str + "\n\n" + usr_str + "\n");
    }

    auto prompt_tokens = common_tokenize(g_context, formatted_prompt, has_template, has_template);
    const int max_prompt_tokens = g_n_ctx - 32;
    if (static_cast<int>(prompt_tokens.size()) > max_prompt_tokens) {
        prompt_tokens.resize(max_prompt_tokens);
    }

    common_batch batch(g_context);
    const int dec_rc = decode_tokens_in_batches(g_context, batch, prompt_tokens, 0, true);
    if (dec_rc != 0) {
        return env->NewStringUTF("");
    }

    common_params_sampling sparams;
    sparams.temp = temperature;
    common_sampler * sampler = common_sampler_init(g_model, sparams);
    if (!sampler) {
        return env->NewStringUTF("");
    }

    jmethodID on_token_method = nullptr;
    if (callback) {
        jclass cls = env->GetObjectClass(callback);
        if (cls) {
            on_token_method = env->GetMethodID(cls, "onToken", "(Ljava/lang/String;)V");
            env->DeleteLocalRef(cls);
        }
    }

    llama_pos cur_pos = static_cast<llama_pos>(prompt_tokens.size());
    const llama_pos stop_pos = std::min(static_cast<llama_pos>(g_n_ctx - 4), cur_pos + static_cast<llama_pos>(max_tokens));
    const llama_vocab * vocab = llama_model_get_vocab(g_model);

    std::string cached_utf8;
    std::ostringstream full_output;

    while (cur_pos < stop_pos && !g_cancel_requested.load()) {
        const llama_token next_id = common_sampler_sample(sampler, g_context, -1);
        common_sampler_accept(sampler, next_id, true);

        if (llama_vocab_is_eog(vocab, next_id)) {
            break;
        }

        batch.clear();
        batch.add(next_id, cur_pos, 0, true);
        if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGe("llama_process failed during generation");
            break;
        }
        cur_pos++;

        cached_utf8 += common_token_to_piece(g_context, next_id);
        if (is_valid_utf8(cached_utf8.c_str())) {
            full_output << cached_utf8;
            if (callback && on_token_method) {
                jstring j_piece = env->NewStringUTF(cached_utf8.c_str());
                env->CallVoidMethod(callback, on_token_method, j_piece);
                env->DeleteLocalRef(j_piece);
            }
            cached_utf8.clear();
        }
    }

    common_sampler_free(sampler);
    return env->NewStringUTF(full_output.str().c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeCancel(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    g_cancel_requested.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeUnload(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    free_model_resources();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeShutdown(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    free_model_resources();
    if (g_backend_initialized) {
        llama_backend_free();
        g_backend_initialized = false;
    }
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_bolsetu_translator_ai_llama_LlamaNativeBridge_nativeSystemInfo(
        JNIEnv * env,
        jobject /*thiz*/
) {
    return env->NewStringUTF(llama_print_system_info());
}
