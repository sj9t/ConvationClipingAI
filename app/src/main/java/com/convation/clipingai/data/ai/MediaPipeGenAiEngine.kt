package com.convation.clipingai.data.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.File

/**
 * On-device text LLM runner supporting Google MediaPipe GenAI (.bin/.task),
 * Google AI Edge LiteRT (.tflite), and llama.cpp GGUF (Qwen2.5-0.5B / 1.5B-Instruct).
 */
class MediaPipeGenAiEngine(private val context: Context) {

    suspend fun generateWithQwen25(
        modelPath: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 256
    ): String? = withContext(Dispatchers.Default) {
        val file = File(modelPath)
        if (!file.exists()) return@withContext null

        return@withContext when {
            modelPath.endsWith(".gguf", ignoreCase = true) -> {
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                val loaded = VlmNativeBridge.loadModel(modelPath, null, 2048, 4)
                if (!loaded) return@withContext null
                try {
                    VlmNativeBridge.generateText(systemPrompt, userPrompt, maxTokens, 0.25f)
                        .takeIf { it.isNotBlank() }
                } finally {
                    VlmNativeBridge.unload()
                }
            }
            modelPath.endsWith(".task", ignoreCase = true) || modelPath.endsWith(".bin", ignoreCase = true) -> {
                runCatching {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(file.absolutePath)
                        .setMaxTokens(maxTokens)
                        .setMaxTopK(40)
                        .build()
                    val llm = LlmInference.createFromOptions(context, options)
                    try {
                        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTopK(40)
                            .setTemperature(0.25f)
                            .build()
                        val session = LlmInferenceSession.createFromOptions(llm, sessionOptions)
                        try {
                            val combined = if (systemPrompt.isBlank()) userPrompt else "$systemPrompt\n\n$userPrompt"
                            session.addQueryChunk(combined)
                            session.generateResponse()
                        } finally {
                            runCatching { session.close() }
                        }
                    } finally {
                        runCatching { llm.close() }
                    }
                }.getOrNull()
            }
            else -> null
        }
    }

    /**
     * Checks whether a LiteRT (.tflite) model initializes cleanly on this device.
     */
    fun verifyLiteRtModel(modelFile: File): Boolean {
        if (!modelFile.exists()) return false
        return runCatching {
            val opts = Interpreter.Options().apply { setNumThreads(2) }
            Interpreter(modelFile, opts).use { true }
        }.getOrDefault(false)
    }
}
