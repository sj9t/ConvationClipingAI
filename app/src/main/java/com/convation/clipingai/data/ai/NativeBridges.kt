package com.convation.clipingai.data.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

fun interface WhisperProgressListener {
    fun onProgress(percent: Int)
}

@Serializable
data class NativeWhisperWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val prob: Float = 1f
)

@Serializable
data class NativeWhisperSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<NativeWhisperWord> = emptyList()
)

object NativeLibraryLoader {
    @Volatile
    private var loaded: Boolean = false

    @Volatile
    var loadError: String? = null
        private set

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return synchronized(this) {
            if (loaded) return true
            runCatching {
                System.loadLibrary("convation_ai")
                loaded = true
                true
            }.getOrElse { err ->
                loadError = err.message ?: "Unable to load native library convation_ai"
                false
            }
        }
    }
}

object WhisperNativeBridge {

    private val json = Json { ignoreUnknownKeys = true }

    fun loadModel(modelPath: String): Boolean {
        if (!NativeLibraryLoader.ensureLoaded()) return false
        return nativeLoadModel(modelPath) == 0
    }

    fun transcribe(
        pcm: FloatArray,
        language: String,
        initialPrompt: String,
        threads: Int,
        listener: WhisperProgressListener?
    ): List<NativeWhisperSegment> {
        if (!NativeLibraryLoader.ensureLoaded()) return emptyList()
        val rawJson = nativeTranscribe(pcm, language, initialPrompt, threads, listener)
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<NativeWhisperSegment>>(rawJson)
        }.getOrDefault(emptyList())
    }

    fun cancel() {
        if (NativeLibraryLoader.ensureLoaded()) {
            nativeCancel()
        }
    }

    fun unload() {
        if (NativeLibraryLoader.ensureLoaded()) {
            nativeUnload()
        }
    }

    private external fun nativeLoadModel(modelPath: String): Int

    private external fun nativeTranscribe(
        pcmFloat: FloatArray,
        language: String,
        initialPrompt: String,
        threads: Int,
        callback: WhisperProgressListener?
    ): String

    private external fun nativeCancel()

    private external fun nativeUnload()
}

object VlmNativeBridge {

    fun init(nativeLibDir: String): Boolean {
        if (!NativeLibraryLoader.ensureLoaded()) return false
        nativeInit(nativeLibDir)
        return true
    }

    fun loadModel(modelPath: String, mmprojPath: String?, nCtx: Int = 2048, threads: Int = 4): Boolean {
        if (!NativeLibraryLoader.ensureLoaded()) return false
        return nativeLoadModel(modelPath, mmprojPath, nCtx, threads) == 0
    }

    fun analyzeRgbFrames(
        rgbConcat: ByteArray,
        widths: IntArray,
        heights: IntArray,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 256,
        temperature: Float = 0.2f
    ): String {
        if (!NativeLibraryLoader.ensureLoaded()) return ""
        return nativeAnalyzeRgbFrames(
            rgbConcat,
            widths,
            heights,
            systemPrompt,
            userPrompt,
            maxTokens,
            temperature
        )
    }

    fun generateText(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 256,
        temperature: Float = 0.3f
    ): String {
        if (!NativeLibraryLoader.ensureLoaded()) return ""
        return nativeGenerateText(systemPrompt, userPrompt, maxTokens, temperature)
    }

    fun cancel() {
        if (NativeLibraryLoader.ensureLoaded()) {
            nativeCancel()
        }
    }

    fun unload() {
        if (NativeLibraryLoader.ensureLoaded()) {
            nativeUnload()
        }
    }

    private external fun nativeInit(nativeLibDir: String)

    private external fun nativeLoadModel(
        modelPath: String,
        mmprojPath: String?,
        nCtx: Int,
        threads: Int
    ): Int

    private external fun nativeAnalyzeRgbFrames(
        rgbConcat: ByteArray,
        widths: IntArray,
        heights: IntArray,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float
    ): String

    private external fun nativeGenerateText(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float
    ): String

    private external fun nativeCancel()

    private external fun nativeUnload()
}
