package com.convation.clipingai.domain.model

data class ThirdPartyLicenseEntry(
    val name: String,
    val author: String,
    val version: String,
    val sourceUrl: String,
    val license: String,
    val category: String,
    val attributionRequirement: String,
    val redistributionNote: String,
    val commercialUseNote: String
)

object LicenseRegistry {

    val entries: List<ThirdPartyLicenseEntry> = listOf(
        ThirdPartyLicenseEntry(
            name = "AndroidX Media3 (ExoPlayer, Transformer, Effect)",
            author = "Google / AOSP",
            version = "1.5.1",
            sourceUrl = "https://github.com/androidx/media",
            license = "Apache-2.0",
            category = "Software Library",
            attributionRequirement = "Include Apache-2.0 license notice and NOTICE file.",
            redistributionNote = "Permitted in source or binary form.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "whisper.cpp",
            author = "Georgi Gerganov & contributors",
            version = "v1.9.6",
            sourceUrl = "https://github.com/ggml-org/whisper.cpp",
            license = "MIT",
            category = "Software Library",
            attributionRequirement = "Retain MIT copyright and permission notice.",
            redistributionNote = "Permitted; model weights downloaded separately under their own licenses.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "llama.cpp (with libmtmd)",
            author = "Georgi Gerganov & contributors",
            version = "b13435",
            sourceUrl = "https://github.com/ggml-org/llama.cpp",
            license = "MIT",
            category = "Software Library",
            attributionRequirement = "Retain MIT copyright and permission notice.",
            redistributionNote = "Permitted; model checkpoints licensed separately.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Sherpa-ONNX",
            author = "k2-fsa contributors",
            version = "v2.0.4",
            sourceUrl = "https://github.com/k2-fsa/sherpa-onnx",
            license = "Apache-2.0",
            category = "Software Library",
            attributionRequirement = "Include Apache-2.0 notice.",
            redistributionNote = "Permitted; ASR/VAD models downloaded separately.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Silero VAD (silero_vad.onnx)",
            author = "Silero Team",
            version = "v5",
            sourceUrl = "https://github.com/snakers4/silero-vad",
            license = "MIT",
            category = "Model & Software",
            attributionRequirement = "Include MIT copyright and permission notice.",
            redistributionNote = "Permitted under MIT; downloaded on demand.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Whisper Tiny / Small Multilingual Weights",
            author = "OpenAI / ggerganov / k2-fsa",
            version = "ggml & int8-onnx",
            sourceUrl = "https://huggingface.co/ggerganov/whisper.cpp",
            license = "MIT",
            category = "Model Weights",
            attributionRequirement = "Retain MIT notice.",
            redistributionNote = "User-initiated download from Hugging Face / GitHub.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Google MediaPipe Tasks GenAI",
            author = "Google AI Edge",
            version = "0.10.27",
            sourceUrl = "https://github.com/google-ai-edge/mediapipe",
            license = "Apache-2.0",
            category = "Software Library",
            attributionRequirement = "Include Apache-2.0 notice.",
            redistributionNote = "Permitted.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Google AI Edge LiteRT",
            author = "Google AI Edge",
            version = "2.4.1",
            sourceUrl = "https://github.com/google-ai-edge/LiteRT",
            license = "Apache-2.0",
            category = "Software Library",
            attributionRequirement = "Include Apache-2.0 notice.",
            redistributionNote = "Permitted.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "ONNX Runtime Mobile",
            author = "Microsoft",
            version = "1.20.0",
            sourceUrl = "https://github.com/microsoft/onnxruntime",
            license = "MIT",
            category = "Software Library",
            attributionRequirement = "Retain MIT copyright notice.",
            redistributionNote = "Permitted.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "Chaquopy",
            author = "Chaquo Ltd",
            version = "16.1.0",
            sourceUrl = "https://github.com/chaquo/chaquopy",
            license = "MIT",
            category = "Build & Runtime Plugin",
            attributionRequirement = "Retain MIT notice.",
            redistributionNote = "Permitted; Python packages keep their respective licenses.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "yt-dlp",
            author = "yt-dlp contributors",
            version = "PyPI latest",
            sourceUrl = "https://github.com/yt-dlp/yt-dlp",
            license = "Unlicense",
            category = "Python Library",
            attributionRequirement = "Public domain (Unlicense).",
            redistributionNote = "Permitted; app restricts usage to non-DRM, permitted URLs only.",
            commercialUseNote = "Permitted; users must comply with target site ToS and copyright."
        ),
        ThirdPartyLicenseEntry(
            name = "Qwen3-VL-2B-Instruct",
            author = "Qwen / Alibaba Cloud",
            version = "2B-Q4_K_M",
            sourceUrl = "https://huggingface.co/Qwen/Qwen3-VL-2B-Instruct-GGUF",
            license = "Apache-2.0",
            category = "Model Weights",
            attributionRequirement = "Include Apache-2.0 notice for model weights.",
            redistributionNote = "Downloaded on demand; verify exact HF repo card before rebundling.",
            commercialUseNote = "Permitted under Apache-2.0."
        ),
        ThirdPartyLicenseEntry(
            name = "Qwen2.5-0.5B-Instruct & Qwen2.5-1.5B-Instruct",
            author = "Qwen / Alibaba Cloud",
            version = "Q4_K_M",
            sourceUrl = "https://huggingface.co/Qwen",
            license = "Apache-2.0",
            category = "Model Weights",
            attributionRequirement = "Include Apache-2.0 notice for model weights.",
            redistributionNote = "Downloaded on demand; not bundled in APK.",
            commercialUseNote = "Permitted under Apache-2.0."
        ),
        ThirdPartyLicenseEntry(
            name = "YuNet Face Detector",
            author = "OpenCV Zoo / Shiqi Yu",
            version = "2023mar",
            sourceUrl = "https://github.com/opencv/opencv_zoo",
            license = "MIT",
            category = "Model Weights",
            attributionRequirement = "Retain MIT notice.",
            redistributionNote = "Permitted under MIT.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "TransNetV2",
            author = "Tomáš Souček & Jakub Lokoč",
            version = "v2",
            sourceUrl = "https://github.com/soCzech/TransNetV2",
            license = "MIT",
            category = "Model & Software",
            attributionRequirement = "Retain MIT notice.",
            redistributionNote = "Optional download; verify ONNX conversion notice.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "YAMNet",
            author = "Google / TensorFlow",
            version = "AudioSet v1",
            sourceUrl = "https://github.com/tensorflow/models/tree/master/research/audioset/yamnet",
            license = "Apache-2.0",
            category = "Model & Software",
            attributionRequirement = "Include Apache-2.0 notice.",
            redistributionNote = "Optional download.",
            commercialUseNote = "Permitted."
        ),
        ThirdPartyLicenseEntry(
            name = "UniVTG (Optional)",
            author = "Show Lab",
            version = "ICCV 2023",
            sourceUrl = "https://github.com/showlab/UniVTG",
            license = "MIT (code)",
            category = "Optional Research Backend",
            attributionRequirement = "Retain MIT notice; verify checkpoint terms separately.",
            redistributionNote = "Optional only; do not bundle weights without verifying checkpoint license.",
            commercialUseNote = "Verify upstream checkpoint terms before commercial redistribution."
        )
    )
}
