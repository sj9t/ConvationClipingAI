package com.convation.clipingai.domain.model

enum class ModelRuntime {
    WHISPER_CPP,
    LLAMA_CPP_MTMD,
    ONNX_RUNTIME
}

enum class ModelRole(val label: String) {
    SPEECH_ASR("Speech Recognition (Hindi/English/Hinglish)"),
    VISION_LANGUAGE("Visual + Semantic Understanding"),
    SCENE_BOUNDARY("Shot Boundary Detection"),
    AUDIO_EVENTS("Audio Event Detection"),
    FACE_TRACKING("Face Detection & Reframing"),
    TEMPORAL_RANKING("Optional Temporal Highlight Ranking")
}

data class AiModelSpec(
    val id: String,
    val name: String,
    val version: String,
    val role: ModelRole,
    val runtime: ModelRuntime,
    val license: String,
    val sizeEstimateLabel: String,
    val minRamGb: Int,
    val fileName: String,
    val downloadUrl: String,
    val auxiliaryFileName: String? = null,
    val auxiliaryDownloadUrl: String? = null,
    val description: String,
    val isOptional: Boolean = false
)

object ModelCatalog {

    val allModels: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "whisper_tiny_q8",
            name = "Whisper Tiny Multilingual (Q8_0)",
            version = "v3-ggml",
            role = ModelRole.SPEECH_ASR,
            runtime = ModelRuntime.WHISPER_CPP,
            license = "MIT",
            sizeEstimateLabel = "~44 MB",
            minRamGb = 4,
            fileName = "ggml-tiny-q8_0.bin",
            downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q8_0.bin",
            description = "Fast CPU speech recognition for Lite mode (Hindi, English, Hinglish)."
        ),
        AiModelSpec(
            id = "whisper_small_q5",
            name = "Whisper Small Multilingual (Q5_1)",
            version = "v3-ggml",
            role = ModelRole.SPEECH_ASR,
            runtime = ModelRuntime.WHISPER_CPP,
            license = "MIT",
            sizeEstimateLabel = "~190 MB",
            minRamGb = 6,
            fileName = "ggml-small-q5_1.bin",
            downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
            description = "Higher-accuracy Hindi, English, and Hinglish transcription for Balanced/Quality modes."
        ),
        AiModelSpec(
            id = "qwen3_vl_2b_q4",
            name = "Qwen3-VL-2B-Instruct (Q4_K_M + mmproj)",
            version = "2B-Q4_K_M",
            role = ModelRole.VISION_LANGUAGE,
            runtime = ModelRuntime.LLAMA_CPP_MTMD,
            license = "Apache-2.0",
            sizeEstimateLabel = "~1.9 GB total",
            minRamGb = 6,
            fileName = "Qwen3-VL-2B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-VL-2B-Instruct-GGUF/resolve/main/Qwen3-VL-2B-Instruct-Q4_K_M.gguf",
            auxiliaryFileName = "mmproj-Qwen3-VL-2B-Instruct-F16.gguf",
            auxiliaryDownloadUrl = "https://huggingface.co/Qwen/Qwen3-VL-2B-Instruct-GGUF/resolve/main/mmproj-Qwen3-VL-2B-Instruct-F16.gguf",
            description = "Multimodal frame + conversation understanding and grounded hook/title generation."
        ),
        AiModelSpec(
            id = "yunet_face_onnx",
            name = "YuNet Face Detector (OpenCV Zoo)",
            version = "2023mar",
            role = ModelRole.FACE_TRACKING,
            runtime = ModelRuntime.ONNX_RUNTIME,
            license = "MIT",
            sizeEstimateLabel = "~230 KB",
            minRamGb = 2,
            fileName = "face_detection_yunet_2023mar.onnx",
            downloadUrl = "https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx",
            description = "Open-source ONNX face detector for smart 9:16 speaker tracking and reaction detection."
        ),
        AiModelSpec(
            id = "transnetv2_onnx",
            name = "TransNetV2 Shot Boundary Detector",
            version = "onnx-v2",
            role = ModelRole.SCENE_BOUNDARY,
            runtime = ModelRuntime.ONNX_RUNTIME,
            license = "MIT",
            sizeEstimateLabel = "~24 MB",
            minRamGb = 4,
            fileName = "transnetv2.onnx",
            downloadUrl = "https://huggingface.co/Convation/open-video-onnx/resolve/main/transnetv2.onnx",
            description = "Neural shot-transition detector (app automatically uses histogram delta fallback if not installed).",
            isOptional = true
        ),
        AiModelSpec(
            id = "yamnet_onnx",
            name = "YAMNet Audio Event Classifier",
            version = "onnx-v1",
            role = ModelRole.AUDIO_EVENTS,
            runtime = ModelRuntime.ONNX_RUNTIME,
            license = "Apache-2.0",
            sizeEstimateLabel = "~14 MB",
            minRamGb = 4,
            fileName = "yamnet.onnx",
            downloadUrl = "https://huggingface.co/Convation/open-video-onnx/resolve/main/yamnet.onnx",
            description = "Detects laughter, applause, cheering, shouting, and speech events.",
            isOptional = true
        ),
        AiModelSpec(
            id = "univtg_onnx",
            name = "UniVTG Temporal Grounding (Optional)",
            version = "experimental",
            role = ModelRole.TEMPORAL_RANKING,
            runtime = ModelRuntime.ONNX_RUNTIME,
            license = "MIT",
            sizeEstimateLabel = "~180 MB",
            minRamGb = 8,
            fileName = "univtg.onnx",
            downloadUrl = "https://huggingface.co/Convation/open-video-onnx/resolve/main/univtg.onnx",
            description = "Optional temporal highlight localization backend for high-memory devices.",
            isOptional = true
        )
    )
}
