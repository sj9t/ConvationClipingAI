#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "logging.h"
#include "whisper.h"

namespace {

std::mutex g_whisper_mutex;
std::atomic<bool> g_whisper_cancel{false};
whisper_context * g_whisper_ctx = nullptr;

struct ProgressContext {
    JNIEnv * env;
    jobject callback;
    jmethodID on_progress_method;
};

bool whisper_abort_cb(void * /*user_data*/) {
    return g_whisper_cancel.load();
}

void whisper_progress_cb(
        struct whisper_context * /*ctx*/,
        struct whisper_state * /*state*/,
        int progress,
        void * user_data
) {
    auto * pctx = static_cast<ProgressContext *>(user_data);
    if (!pctx || !pctx->env || !pctx->callback || !pctx->on_progress_method) return;
    pctx->env->CallVoidMethod(pctx->callback, pctx->on_progress_method, static_cast<jint>(progress));
}

std::string json_escape(const char * input) {
    if (!input) return "";
    std::string out;
    for (const unsigned char * p = reinterpret_cast<const unsigned char *>(input); *p; ++p) {
        switch (*p) {
            case '\"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (*p < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", *p);
                    out += buf;
                } else {
                    out += static_cast<char>(*p);
                }
        }
    }
    return out;
}

void free_whisper_ctx() {
    if (g_whisper_ctx) {
        whisper_free(g_whisper_ctx);
        g_whisper_ctx = nullptr;
    }
}

} // namespace

extern "C"
JNIEXPORT jint JNICALL
Java_com_convation_clipingai_data_ai_WhisperNativeBridge_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_model_path
) {
    std::lock_guard<std::mutex> lock(g_whisper_mutex);
    free_whisper_ctx();

    const char * model_path = env->GetStringUTFChars(j_model_path, nullptr);
    if (!model_path) return 1;

    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context * ctx = whisper_init_from_file_with_params(model_path, cparams);
    env->ReleaseStringUTFChars(j_model_path, model_path);

    if (!ctx) {
        LOGe("Failed to load whisper model");
        return 2;
    }
    g_whisper_ctx = ctx;
    LOGi("Loaded whisper.cpp model");
    return 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_convation_clipingai_data_ai_WhisperNativeBridge_nativeTranscribe(
        JNIEnv * env,
        jobject /*thiz*/,
        jfloatArray j_pcm,
        jstring j_language,
        jstring j_initial_prompt,
        jint requested_threads,
        jobject callback
) {
    std::lock_guard<std::mutex> lock(g_whisper_mutex);
    if (!g_whisper_ctx || !j_pcm) {
        return env->NewStringUTF("[]");
    }

    g_whisper_cancel.store(false);

    const jsize pcm_len = env->GetArrayLength(j_pcm);
    if (pcm_len <= 0) {
        return env->NewStringUTF("[]");
    }

    std::vector<float> pcm(static_cast<size_t>(pcm_len));
    env->GetFloatArrayRegion(j_pcm, 0, pcm_len, pcm.data());

    const char * lang_cstr = j_language ? env->GetStringUTFChars(j_language, nullptr) : nullptr;
    const char * prompt_cstr = j_initial_prompt ? env->GetStringUTFChars(j_initial_prompt, nullptr) : nullptr;
    const std::string lang_str = lang_cstr ? lang_cstr : "auto";
    const std::string prompt_str = prompt_cstr ? prompt_cstr : "";
    if (lang_cstr) env->ReleaseStringUTFChars(j_language, lang_cstr);
    if (prompt_cstr) env->ReleaseStringUTFChars(j_initial_prompt, prompt_cstr);

    const int online_cpus = static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN));
    const int auto_threads = std::max(2, std::min(4, online_cpus - 2));
    const int n_threads = requested_threads > 0 ? requested_threads : auto_threads;

    whisper_full_params wparams = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wparams.n_threads = n_threads;
    wparams.translate = false;
    wparams.print_progress = false;
    wparams.print_realtime = false;
    wparams.print_timestamps = false;
    wparams.print_special = false;
    wparams.token_timestamps = true;
    wparams.language = lang_str.c_str();
    wparams.detect_language = (lang_str == "auto");
    if (!prompt_str.empty()) {
        wparams.initial_prompt = prompt_str.c_str();
    }
    wparams.abort_callback = whisper_abort_cb;
    wparams.abort_callback_user_data = nullptr;

    jmethodID on_progress = nullptr;
    if (callback) {
        jclass cls = env->GetObjectClass(callback);
        if (cls) {
            on_progress = env->GetMethodID(cls, "onProgress", "(I)V");
            env->DeleteLocalRef(cls);
        }
    }

    ProgressContext pctx{env, callback, on_progress};
    if (on_progress) {
        wparams.progress_callback = whisper_progress_cb;
        wparams.progress_callback_user_data = &pctx;
    }

    if (whisper_full(g_whisper_ctx, wparams, pcm.data(), static_cast<int>(pcm.size())) != 0) {
        LOGe("whisper_full failed or cancelled");
        return env->NewStringUTF("[]");
    }

    std::ostringstream json;
    json << "[";
    const int n_segments = whisper_full_n_segments(g_whisper_ctx);
    for (int i = 0; i < n_segments; ++i) {
        if (i > 0) json << ",";
        const int64_t t0_ms = whisper_full_get_segment_t0(g_whisper_ctx, i) * 10;
        const int64_t t1_ms = whisper_full_get_segment_t1(g_whisper_ctx, i) * 10;
        const char * seg_text = whisper_full_get_segment_text(g_whisper_ctx, i);

        json << "{"
             << "\"startMs\":" << t0_ms << ","
             << "\"endMs\":" << t1_ms << ","
             << "\"text\":\"" << json_escape(seg_text) << "\","
             << "\"words\":[";

        const int n_tokens = whisper_full_n_tokens(g_whisper_ctx, i);
        bool first_tok = true;
        for (int t = 0; t < n_tokens; ++t) {
            const whisper_token_data tdata = whisper_full_get_token_data(g_whisper_ctx, i, t);
            const char * tok_text = whisper_full_get_token_text(g_whisper_ctx, i, t);
            if (!tok_text || tok_text[0] == '\0' || tok_text[0] == '[') continue;
            if (!first_tok) json << ",";
            first_tok = false;
            json << "{"
                 << "\"text\":\"" << json_escape(tok_text) << "\","
                 << "\"startMs\":" << (tdata.t0 * 10) << ","
                 << "\"endMs\":" << (tdata.t1 * 10) << ","
                 << "\"prob\":" << tdata.p
                 << "}";
        }
        json << "]}";
    }
    json << "]";

    return env->NewStringUTF(json.str().c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_convation_clipingai_data_ai_WhisperNativeBridge_nativeCancel(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    g_whisper_cancel.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_convation_clipingai_data_ai_WhisperNativeBridge_nativeUnload(
        JNIEnv * /*env*/,
        jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_whisper_mutex);
    free_whisper_ctx();
}
