# Convation Cliping AI

An open-source, offline-first Android video clipping studio built with **Kotlin**, **Jetpack Compose**, **Media3 (ExoPlayer + Transformer)**, **whisper.cpp**, **llama.cpp (`libmtmd` + Qwen3-VL)**, and **ONNX Runtime Mobile**.

## Features Implemented in Source

1. **Video Import, Storage & Media3 Playback (`Phase 1`)**
   - SAF video importing with persistable URI permissions, `MediaMetadataRetriever` stream inspection (resolution, rotation, FPS, bitrate, audio stream), scaled local thumbnails, Room project persistence, and Media3 ExoPlayer playback.
2. **Offline Multilingual Transcription & Subtitles (`Phase 2`)**
   - `AudioExtractor` (`MediaExtractor` + `MediaCodec`) decodes audio tracks to disk-backed 16kHz mono PCM + per-second acoustic energy/silence telemetry.
   - `whisper_jni.cpp` (`ggml-org/whisper.cpp` `v1.9.6`) transcribes Hindi, English, and Hinglish in bounded chunks with word-level timestamps, inline segment editing, and `.srt` export.
3. **Multimodal Visual & Audio Analysis (`Phase 3`)**
   - `OnnxModelRunner` executes **YAMNet** audio event classification, **TransNetV2** shot boundary detection (with deterministic histogram/luminance fallback), and **YuNet** face detection.
   - `vlm_jni.cpp` (`ggml-org/llama.cpp` `b13435` + `libmtmd`) runs **Qwen3-VL-2B-Instruct** on sampled RGB frames sequentially after unloading Whisper.
4. **Weighted Highlight Detection & Boundary Refinement (`Phases 4–5`)**
   - `HighlightDetectionEngine` evaluates 7 configurable factors (`Semantic 25%`, `Emotional 15%`, `Audio 15%`, `Visual 15%`, `Standalone 15%`, `Hook 10%`, `Scene 5%`), suppresses duplicates/silence/intro boilerplate, and refines sentence-complete start/end boundaries (`15s`–`120s`, custom, or AI ideal) via `BoundaryRefiner`.
   - Interactive **AI Moment Finder** timeline with playback preview, multi-select, reject, `-1s`/`+1s` boundary tweaks, score/timeline sorting, and regeneration.
5. **Animated Captions, Smart Vertical Reframing & Hooks (`Phases 6–7`)**
   - 7 caption templates (**Bold Viral**, **Minimal**, **Gaming**, **Cinematic**, **Neon**, **Modern Podcast**, **Classic Subtitle**) with word-by-word karaoke highlighting, custom size/position, and burned-in rendering via Media3 `CanvasOverlay`.
   - `SmartReframer` smooths YuNet face coordinates for `9:16`, `16:9`, `1:1`, and `4:5` export (`Smart Face Track`, `Center Speaker`, `Blur Background`, `Original`, `Manual`).
   - `HookTitleGenerator` creates transcript-grounded opening hooks, titles, descriptions, Shorts/Reels captions, and hashtags.
6. **Integrated Editor, Hardware Export & Model Manager (`Phases 8–9`)**
   - Multi-clip timeline (split, trim, reorder, speed `0.5x`–`2.0x`), text overlays, background music import, transitions, optional watermark, and hardware-accelerated H.264/AAC MP4 export (`720p`, `1080p`, `Original`) saved to Gallery + Share sheet.
   - Modular **AI Model Manager** (`ModelManagerRepository`) with OkHttp downloads, SHA-256 verification, delete/switch, and compatibility self-testing. See [MODELS.md](MODELS.md).
7. **YouTube Clipper, YouTube Live Clipper & Publishing (`Sections 16–19`)**
   - **YouTube Clipper** (`YouTubeMetadataService` + `YouTubeClipperScreen`): reads official YouTube oEmbed / optional YouTube Data API v3 metadata (title, channel, thumbnail, duration, chapters, live status), strictly respects YouTube ToS/DRM (attaching authorized local exports or permitted `.m3u8`/`.mp4` streams), and provides searchable transcripts, video summaries, Shorts presets (`15s`, `30s`, `60s`, `3m`), thumbnail extraction, YouTube Share intent, and explicit user-approved OAuth Data API v3 resumable upload.
   - **YouTube Live Clipper** (`YouTubeLiveEngine` + `YouTubeLiveScreen`): connects to permitted unencrypted HLS (`.m3u8`) live streams with a configurable rolling ring buffer (`30s`, `60s`, `90s`, `120s`, custom), continuous live analysis (`Whisper.cpp` + acoustic/visual scoring), Manual / Assisted / Automatic modes (`60+` / `75+` / `90+` thresholds), and automatic stream reconnection recovery.

## Building & Testing

### GitHub Actions CI
Push to `main` or `master` to run `.github/workflows/build.yml`:
```bash
gradle testDebugUnitTest --no-daemon
gradle assembleDebug --no-daemon
```
CI installs Android NDK `27.0.12077973` + CMake `3.22.1`, compiles `libconvation_ai.so` (`llama.cpp` `b13435` + `whisper.cpp` `v1.9.6`), runs JVM unit tests, and uploads `ConvationClipingAI-debug-apk`.

### On-Device Real-Video Verification Checklist (Phase 10)
Before publishing a release build, install the compiled APK on an Android device (`arm64-v8a`, 8GB+ RAM recommended) and validate:
- Long English, Hindi, and Hinglish podcasts/interviews
- Gaming & rapid-cut entertainment clips
- Videos with background music, multiple speakers, or low speech
- Highlight accuracy, sentence completeness, caption sync, 9:16 face framing, memory stability, and MP4 export quality

## License & Privacy

- App source code: **Apache License 2.0** ([LICENSE](LICENSE))
- Contributions welcome: [CONTRIBUTING.md](CONTRIBUTING.md)
- Zero ads, zero accounts, zero telemetry; `INTERNET` permission is used solely for optional user-triggered AI model downloads.
