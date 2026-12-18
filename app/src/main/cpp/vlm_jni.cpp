#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "llama.h"
#include "logging.h"
#include "mtmd-helper.h"
#include "mtmd.h"
#include "sampling.h"

namespace {

constexpr int VLM_BATCH_SIZE = 256;

std::mutex g_vlm_mutex;
std::atomic<bool> g_vlm_cancel{false};
bool g_vlm_backend_init = false;

llama_model * g_vlm_model = nullptr;
llama_context * g_vlm_ctx = nullptr;
mtmd_context * g_mtmd_ctx = nullptr;
common_chat_templates_ptr g_vlm_templates;
int g_vlm_n_ctx = 2048;
int g_vlm_threads = 4;

bool is_valid_utf8(const char * string) {
    if (!string) return true;
    const auto * bytes = reinterpret_cast<const unsigned char *>(string);
    int num = 0;
    while (*bytes != 0x00) {
        if ((*bytes & 0x80) == 0x00) num = 1;
        else if ((*bytes & 0xE0) == 0xC0) num = 2;
        else if ((*bytes & 0xF0) == 0xE0) num = 3;
        else if ((*bytes & 0xF8) == 0xF0) num = 4;
        else return false;
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) return false;
            bytes += 1;
        }
    }
    return true;
}

void free_vlm_resources() {
    g_vlm_templates.reset();
    if (g_mtmd_ctx) {
        mtmd_free(g_mtmd_ctx);
        g_mtmd_ctx = nullptr;
    }
    if (g_vlm_ctx) {
        llama_free(g_vlm_ctx);
        g_vlm_ctx = nullptr;
    }
    if (g_vlm_model) {
        llama_model_free(g_vlm_model);
        g_vlm_model = nullptr;
    }
}

std::string format_chat_prompt(const std::string & sys_str, const std::string & usr_str) {
    if (g_vlm_templates && common_chat_templates_was_explicit(g_vlm_templates.get())) {
        std::vector<common_chat_msg> msgs;
        std::string out;
        if (!sys_str.empty()) {
            common_chat_msg sys_msg;
            sys_msg.role = "system";
            sys_msg.content = sys_str;
            out += common_chat_format_single(g_vlm_templates.get(), msgs, sys_msg, false, false);
            msgs.push_back(sys_msg);
        }
        common_chat_msg usr_msg;
        usr_msg.role = "user";
        usr_msg.content = usr_str;
        out += common_chat_format_single(g_vlm_templates.get(), msgs, usr_msg, true, false);
        return out;
    }
    return sys_str.empty() ? usr_str : (sys_str + "\n\n" + usr_str + "\n");
}

std::string sample_from_kv(llama_pos start_pos, int max_tokens, float temperature) {
    common_params_sampling sparams;
    sparams.temp = temperature;
    common_sampler * sampler = common_sampler_init(g_vlm_model, sparams);
    if (!sampler) return "";

    common_batch batch(g_vlm_ctx);
    llama_pos cur_pos = start_pos;
    const llama_pos stop_pos = std::min(static_cast<llama_pos>(g_vlm_n_ctx - 4),
                                        cur_pos + static_cast<llama_pos>(max_tokens));
    const llama_vocab * vocab = llama_model_get_vocab(g_vlm_model);

    std::string cached_utf8;
    std::ostringstream out;

    while (cur_pos < stop_pos && !g_vlm_cancel.load()) {
        const llama_token next_id = common_sampler_sample(sampler, g_vlm_ctx, -1);
        common_sampler_accept(sampler, next_id, true);

        if (llama_vocab_is_eog(vocab, next_id)) {
            break;
        }

        batch.clear();
        batch.add(next_id, cur_pos, 0, true);
        if (llama_process(g_vlm_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGe("llama_process failed during VLM sampling");
            break;
        }
        cur_pos++;

        cached_utf8 += common_token_to_piece(g_vlm_ctx, next_id);
        if (is_valid_utf8(cached_utf8.c_str())) {
            out << cached_utf8;
            cached_utf8.clear();
        }
    }

    common_sampler_free(sampler);
    return out.str();
}

} // namespace

extern "C"
JNIEXPORT void JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeInit(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_native_lib_dir
) {
    std::lock_guard<std::mutex> lock(g_vlm_mutex);
    if (g_vlm_backend_init) return;

    llama_log_set(convation_ggml_log_callback, nullptr);
    if (j_native_lib_dir) {
        const char * path = env->GetStringUTFChars(j_native_lib_dir, nullptr);
        if (path) {
            ggml_backend_load_all_from_path(path);
            env->ReleaseStringUTFChars(j_native_lib_dir, path);
        }
    }
    llama_backend_init();
    g_vlm_backend_init = true;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_model_path,
        jstring j_mmproj_path,
        jint n_ctx,
        jint requested_threads
) {
    std::lock_guard<std::mutex> lock(g_vlm_mutex);
    free_vlm_resources();

    const char * model_path = env->GetStringUTFChars(j_model_path, nullptr);
    if (!model_path) return 1;

    llama_model_params mparams = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(model_path, mparams);
    env->ReleaseStringUTFChars(j_model_path, model_path);
    if (!model) {
        LOGe("Failed to load VLM GGUF model");
        return 1;
    }

    const int online_cpus = static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN));
    const int auto_threads = std::max(2, std::min(4, online_cpus - 2));
    g_vlm_threads = requested_threads > 0 ? requested_threads : auto_threads;

    const int trained_ctx = llama_model_n_ctx_train(model);
    g_vlm_n_ctx = std::min(static_cast<int>(n_ctx), std::max(512, trained_ctx));

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = g_vlm_n_ctx;
    cparams.n_batch = VLM_BATCH_SIZE;
    cparams.n_ubatch = VLM_BATCH_SIZE;
    cparams.n_threads = g_vlm_threads;
    cparams.n_threads_batch = g_vlm_threads;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (!ctx) {
        llama_model_free(model);
        LOGe("Failed to create VLM llama_context");
        return 2;
    }

    mtmd_context * mtmd_ctx = nullptr;
    if (j_mmproj_path) {
        const char * mmproj_path = env->GetStringUTFChars(j_mmproj_path, nullptr);
        if (mmproj_path && std::strlen(mmproj_path) > 0) {
            mtmd_context_params mtmd_params = mtmd_context_params_default();
            mtmd_params.use_gpu = false;
            mtmd_params.n_threads = g_vlm_threads;
            mtmd_params.print_timings = false;
            mtmd_params.warmup = false;
            mtmd_ctx = mtmd_init_from_file(mmproj_path, model, mtmd_params);
            if (!mtmd_ctx) {
                LOGw("mmproj failed to initialize; falling back to text-only VLM mode");
            }
        }
        if (mmproj_path) env->ReleaseStringUTFChars(j_mmproj_path, mmproj_path);
    }

    g_vlm_model = model;
    g_vlm_ctx = ctx;
    g_mtmd_ctx = mtmd_ctx;
    g_vlm_templates = common_chat_templates_init(g_vlm_model, "");
    LOGi("Loaded VLM model (vision=%s, n_ctx=%d)", mtmd_ctx ? "yes" : "no", g_vlm_n_ctx);
    return 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeAnalyzeRgbFrames(
        JNIEnv * env,
        jobject /*thiz*/,
        jbyteArray j_rgb_concat,
        jintArray j_widths,
        jintArray j_heights,
        jstring j_system_prompt,
        jstring j_user_prompt,
        jint max_tokens,
        jfloat temperature
) {
    std::lock_guard<std::mutex> lock(g_vlm_mutex);
    if (!g_vlm_model || !g_vlm_ctx || !g_mtmd_ctx || !j_rgb_concat || !j_widths || !j_heights) {
        return env->NewStringUTF("");
    }

    g_vlm_cancel.store(false);
    llama_memory_clear(llama_get_memory(g_vlm_ctx), false);

    const jsize n_frames = env->GetArrayLength(j_widths);
    if (n_frames <= 0 || env->GetArrayLength(j_heights) != n_frames) {
        return env->NewStringUTF("");
    }

    std::vector<jint> widths(static_cast<size_t>(n_frames));
    std::vector<jint> heights(static_cast<size_t>(n_frames));
    env->GetIntArrayRegion(j_widths, 0, n_frames, widths.data());
    env->GetIntArrayRegion(j_heights, 0, n_frames, heights.data());

    const jsize total_bytes = env->GetArrayLength(j_rgb_concat);
    std::vector<unsigned char> rgb_all(static_cast<size_t>(total_bytes));
    env->GetByteArrayRegion(j_rgb_concat, 0, total_bytes, reinterpret_cast<jbyte *>(rgb_all.data()));

    std::vector<mtmd_bitmap *> bitmaps;
    bitmaps.reserve(static_cast<size_t>(n_frames));

    size_t offset = 0;
    const char * marker = mtmd_get_marker(g_mtmd_ctx);
    std::ostringstream markers_prefix;

    for (jsize i = 0; i < n_frames; ++i) {
        const size_t frame_bytes = static_cast<size_t>(widths[i]) * static_cast<size_t>(heights[i]) * 3;
        if (offset + frame_bytes > rgb_all.size()) {
            break;
        }
        mtmd_bitmap * bmp = mtmd_bitmap_init(
                static_cast<uint32_t>(widths[i]),
                static_cast<uint32_t>(heights[i]),
                rgb_all.data() + offset
        );
        if (bmp) {
            if (n_frames > 1) {
                mtmd_bitmap_set_mergeable(bmp, true);
                mtmd_bitmap_set_is_video(bmp, true);
            }
            bitmaps.push_back(bmp);
            markers_prefix << (marker ? marker : mtmd_default_marker()) << " ";
        }
        offset += frame_bytes;
    }

    if (bitmaps.empty()) {
        return env->NewStringUTF("");
    }

    const char * sys_cstr = j_system_prompt ? env->GetStringUTFChars(j_system_prompt, nullptr) : nullptr;
    const char * usr_cstr = j_user_prompt ? env->GetStringUTFChars(j_user_prompt, nullptr) : nullptr;
    const std::string sys_str = sys_cstr ? sys_cstr : "";
    const std::string usr_str = markers_prefix.str() + "\n" + (usr_cstr ? usr_cstr : "");
    if (sys_cstr) env->ReleaseStringUTFChars(j_system_prompt, sys_cstr);
    if (usr_cstr) env->ReleaseStringUTFChars(j_user_prompt, usr_cstr);

    const std::string formatted = format_chat_prompt(sys_str, usr_str);

    mtmd_input_text input_text{};
    input_text.text = formatted.c_str();
    input_text.text_len = formatted.size();
    input_text.add_special = true;
    input_text.parse_special = true;

    mtmd_input_chunks * chunks = mtmd_input_chunks_init();
    const int32_t tok_rc = mtmd_tokenize(
            g_mtmd_ctx,
            chunks,
            &input_text,
            const_cast<const mtmd_bitmap * const *>(bitmaps.data()),
            bitmaps.size()
    );

    for (mtmd_bitmap * bmp : bitmaps) {
        mtmd_bitmap_free(bmp);
    }

    if (tok_rc != 0) {
        mtmd_input_chunks_free(chunks);
        LOGe("mtmd_tokenize failed with code %d", tok_rc);
        return env->NewStringUTF("");
    }

    llama_pos new_n_past = 0;
    const int32_t eval_rc = mtmd_helper_eval_chunks(
            g_mtmd_ctx,
            g_vlm_ctx,
            chunks,
            0,
            0,
            VLM_BATCH_SIZE,
            true,
            &new_n_past
    );
    mtmd_input_chunks_free(chunks);

    if (eval_rc != 0) {
        LOGe("mtmd_helper_eval_chunks failed with code %d", eval_rc);
        return env->NewStringUTF("");
    }

    const std::string reply = sample_from_kv(new_n_past, max_tokens, temperature);
    return env->NewStringUTF(reply.c_str());
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeGenerateText(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_system_prompt,
        jstring j_user_prompt,
        jint max_tokens,
        jfloat temperature
) {
    std::lock_guard<std::mutex> lock(g_vlm_mutex);
    if (!g_vlm_model || !g_vlm_ctx) {
        return env->NewStringUTF("");
    }

    g_vlm_cancel.store(false);
    llama_memory_clear(llama_get_memory(g_vlm_ctx), false);

    const char * sys_cstr = j_system_prompt ? env->GetStringUTFChars(j_system_prompt, nullptr) : nullptr;
    const char * usr_cstr = j_user_prompt ? env->GetStringUTFChars(j_user_prompt, nullptr) : nullptr;
    const std::string sys_str = sys_cstr ? sys_cstr : "";
    const std::string usr_str = usr_cstr ? usr_cstr : "";
    if (sys_cstr) env->ReleaseStringUTFChars(j_system_prompt, sys_cstr);
    if (usr_cstr) env->ReleaseStringUTFChars(j_user_prompt, usr_cstr);

    const std::string formatted = format_chat_prompt(sys_str, usr_str);
    auto prompt_tokens = common_tokenize(g_vlm_ctx, formatted, true, true);
    const int max_prompt_tokens = g_vlm_n_ctx - 64;
    if (static_cast<int>(prompt_tokens.size()) > max_prompt_tokens) {
        prompt_tokens.resize(max_prompt_tokens);
    }

    common_batch batch(g_vlm_ctx);
    for (int i = 0; i < static_cast<int>(prompt_tokens.size()); i += VLM_BATCH_SIZE) {
        if (g_vlm_cancel.load()) return env->NewStringUTF("");
        const int cur = std::min(static_cast<int>(prompt_tokens.size()) - i, VLM_BATCH_SIZE);
        batch.clear();
        for (int j = 0; j < cur; ++j) {
            const bool want_logit = (i + j == static_cast<int>(prompt_tokens.size()) - 1);
            batch.add(prompt_tokens[i + j], i + j, 0, want_logit);
        }
        if (llama_process(g_vlm_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            return env->NewStringUTF("");
        }
    }

    const std::string reply = sample_from_kv(static_cast<llama_pos>(prompt_tokens.size()), max_tokens, temperature);
    return env->NewStringUTF(reply.c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeCancel(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    g_vlm_cancel.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_convation_clipingai_data_ai_VlmNativeBridge_nativeUnload(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_vlm_mutex);
    free_vlm_resources();
}
