#pragma once

#include <android/log.h>
#include "ggml.h"

#define CONVATION_LOG_TAG "ConvationNative"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO, CONVATION_LOG_TAG, __VA_ARGS__)
#define LOGw(...) __android_log_print(ANDROID_LOG_WARN, CONVATION_LOG_TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, CONVATION_LOG_TAG, __VA_ARGS__)

inline void convation_ggml_log_callback(ggml_log_level level, const char * text, void * /*user_data*/) {
    if (!text) return;
    int prio = ANDROID_LOG_INFO;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    __android_log_print(prio, CONVATION_LOG_TAG, "%s", text);
}
