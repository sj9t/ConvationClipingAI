# Modular AI Models & License Verification

Convation Cliping AI uses modular, downloadable open-source AI models so users only store what they need and heavy models are loaded **sequentially** to stay within 8GB RAM budgets.

| Model | Role | Runtime | Approx. Size | Upstream License | Notes |
|---|---|---|---|---|---|
| Whisper Tiny Multilingual (`ggml-tiny-q8_0.bin`) | Speech ASR (Hindi, English, Hinglish) | `whisper.cpp` (`v1.9.6`) | ~44 MB | **MIT** | Lite mode default |
| Whisper Small Multilingual (`ggml-small-q5_1.bin`) | Speech ASR (Hindi, English, Hinglish) | `whisper.cpp` (`v1.9.6`) | ~190 MB | **MIT** | Higher accuracy for Hinglish |
| Qwen3-VL-2B-Instruct (`Q4_K_M` + `mmproj`) | Visual + Semantic Highlight Reasoning & Hooks | `llama.cpp` (`b13435`, `libmtmd`) | ~1.9 GB | **Apache-2.0** | Loaded sequentially after Whisper is unloaded |
| YuNet (`face_detection_yunet_2023mar.onnx`) | Face detection & 9:16 speaker tracking | ONNX Runtime Mobile `1.20.0` | ~230 KB | **MIT** | Used for smart reframing & reaction density |
| TransNetV2 (`transnetv2.onnx`, optional) | Neural shot boundary detection | ONNX Runtime Mobile `1.20.0` | ~24 MB | **MIT** | App uses histogram/luminance delta fallback if omitted |
| YAMNet (`yamnet.onnx`, optional) | Audio events (laughter, applause, cheering, shouting) | ONNX Runtime Mobile `1.20.0` | ~14 MB | **Apache-2.0** | Acoustic RMS/dB/silence profiling always runs |
| UniVTG (`univtg.onnx`, optional) | Temporal moment retrieval | ONNX Runtime Mobile `1.20.0` | ~180 MB | **MIT** | Optional advanced backend |

## Memory Management Policy (8GB Devices)

1. Audio is decoded by `AudioExtractor` to a temporary 16kHz mono 16-bit PCM file on disk so 1-hour+ videos do not hold 200+ MB float buffers in RAM.
2. `Whisper.cpp` transcribes in 5-minute chunks and is immediately unloaded (`WhisperNativeBridge.unload()`) before visual/ONNX models load.
3. ONNX sessions (`YAMNet`, `TransNetV2`, `YuNet`) are closed before `Qwen3-VL-2B-Instruct` is loaded.
4. `Qwen3-VL` evaluates sampled 336px RGB frames for top candidate moments and is immediately unloaded (`VlmNativeBridge.unload()`).
