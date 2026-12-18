package com.convation.clipingai.data.ai

import android.content.Context
import android.net.Uri
import com.convation.clipingai.data.local.InstalledModelEntity
import com.convation.clipingai.data.local.ModelInstallDao
import com.convation.clipingai.domain.model.AiModelSpec
import com.convation.clipingai.domain.model.ModelCatalog
import com.convation.clipingai.domain.model.ModelRole
import com.convation.clipingai.domain.model.ModelRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

data class ModelDownloadProgress(
    val modelId: String,
    val progress: Float,
    val bytesDownloaded: Long,
    val totalBytes: Long
)

data class ModelCompatibilityResult(
    val modelId: String,
    val passed: Boolean,
    val summary: String
)

class ModelManagerRepository(
    private val context: Context,
    private val modelInstallDao: ModelInstallDao
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _downloadProgress = MutableStateFlow<ModelDownloadProgress?>(null)
    val downloadProgress: StateFlow<ModelDownloadProgress?> = _downloadProgress.asStateFlow()

    @Volatile
    private var cancelDownloadFlag = false

    fun observeInstalledModels(): Flow<List<InstalledModelEntity>> = modelInstallDao.observeAll()

    suspend fun getInstalledMap(): Map<String, InstalledModelEntity> =
        modelInstallDao.getAll().associateBy { it.modelId }

    fun cancelActiveDownload() {
        cancelDownloadFlag = true
    }

    suspend fun downloadModel(spec: AiModelSpec): Result<InstalledModelEntity> = withContext(Dispatchers.IO) {
        if (spec.downloadUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("This optional model has no hosted download; tap Import Local File instead.")
            )
        }
        cancelDownloadFlag = false
        val modelsDir = File(context.filesDir, "ai_models/${spec.id}").apply { mkdirs() }
        val primaryFile = File(modelsDir, spec.fileName)
        val auxFile = spec.auxiliaryFileName?.let { File(modelsDir, it) }

        runCatching {
            val primarySha = downloadSingleFile(
                modelId = spec.id,
                url = spec.downloadUrl,
                targetFile = primaryFile,
                progressBase = 0f,
                progressSpan = if (spec.auxiliaryDownloadUrl != null) 0.72f else 1.0f
            )

            var auxSize = 0L
            if (spec.auxiliaryDownloadUrl != null && auxFile != null) {
                downloadSingleFile(
                    modelId = spec.id,
                    url = spec.auxiliaryDownloadUrl,
                    targetFile = auxFile,
                    progressBase = 0.65f,
                    progressSpan = 0.25f
                )
                auxSize += auxFile.length()
            }

            spec.extraDownloads.forEachIndexed { idx, (extraName, extraUrl) ->
                val extraFile = File(modelsDir, extraName)
                downloadSingleFile(
                    modelId = spec.id,
                    url = extraUrl,
                    targetFile = extraFile,
                    progressBase = 0.90f + (idx * 0.05f),
                    progressSpan = 0.05f
                )
                auxSize += extraFile.length()
            }

            // Activate this model for its role if none active yet
            val existingSameRole = ModelCatalog.allModels
                .filter { it.role == spec.role }
                .mapNotNull { modelInstallDao.getById(it.id) }
            val entity = InstalledModelEntity(
                modelId = spec.id,
                primaryPath = primaryFile.absolutePath,
                auxiliaryPath = auxFile?.absolutePath,
                fileSizeBytes = primaryFile.length() + auxSize,
                sha256 = primarySha,
                installedAtEpochMs = System.currentTimeMillis(),
                isActiveForRole = existingSameRole.none { it.isActiveForRole }
            )
            modelInstallDao.upsert(entity)
            _downloadProgress.value = null
            entity
        }.onFailure {
            _downloadProgress.value = null
            if (it is CancellationException || cancelDownloadFlag) {
                primaryFile.delete()
                auxFile?.delete()
            }
        }
    }

    suspend fun activateModelForRole(spec: AiModelSpec) {
        val all = modelInstallDao.getAll()
        val sameRoleIds = ModelCatalog.allModels.filter { it.role == spec.role }.map { it.id }.toSet()
        all.filter { it.modelId in sameRoleIds }.forEach { installed ->
            modelInstallDao.upsert(installed.copy(isActiveForRole = installed.modelId == spec.id))
        }
    }

    suspend fun importLocalModel(spec: AiModelSpec, uri: Uri): Result<InstalledModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val modelsDir = File(context.filesDir, "ai_models/${spec.id}").apply { mkdirs() }
            val targetFile = File(modelsDir, spec.fileName)
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                    }
                }
            } ?: error("Unable to open selected model file.")
            if (targetFile.length() < 1024L) {
                targetFile.delete()
                error("Selected file is empty or too small.")
            }

            val existingSameRole = ModelCatalog.allModels
                .filter { it.role == spec.role }
                .mapNotNull { modelInstallDao.getById(it.id) }
            val entity = InstalledModelEntity(
                modelId = spec.id,
                primaryPath = targetFile.absolutePath,
                auxiliaryPath = null,
                fileSizeBytes = targetFile.length(),
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                installedAtEpochMs = System.currentTimeMillis(),
                isActiveForRole = existingSameRole.none { it.isActiveForRole }
            )
            modelInstallDao.upsert(entity)
            entity
        }
    }

    suspend fun deleteModel(spec: AiModelSpec) = withContext(Dispatchers.IO) {
        modelInstallDao.deleteById(spec.id)
        File(context.filesDir, "ai_models/${spec.id}").deleteRecursively()
    }

    /**
     * Loads and immediately unloads the installed model to verify ABI, runtime, and file integrity.
     */
    suspend fun testModelCompatibility(spec: AiModelSpec): ModelCompatibilityResult = withContext(Dispatchers.IO) {
        val installed = modelInstallDao.getById(spec.id)
            ?: return@withContext ModelCompatibilityResult(spec.id, false, "Model not installed.")
        val primary = File(installed.primaryPath)
        if (!primary.exists() || primary.length() < 1024L) {
            return@withContext ModelCompatibilityResult(spec.id, false, "Model file missing or corrupted.")
        }

        val startMs = System.currentTimeMillis()
        val ok = when (spec.runtime) {
            ModelRuntime.WHISPER_CPP -> {
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                val loaded = WhisperNativeBridge.loadModel(primary.absolutePath)
                WhisperNativeBridge.unload()
                loaded
            }
            ModelRuntime.SHERPA_ONNX -> {
                if (spec.role == ModelRole.VOICE_ACTIVITY) {
                    val cfg = com.k2fsa.sherpa.onnx.VadModelConfig(
                        sileroVadModelConfig = com.k2fsa.sherpa.onnx.SileroVadModelConfig(model = primary.absolutePath)
                    )
                    runCatching {
                        val vad = com.k2fsa.sherpa.onnx.Vad(assetManager = null, config = cfg)
                        vad.release()
                        true
                    }.getOrDefault(false)
                } else {
                    val tokens = File(primary.parentFile, "tiny-tokens.txt")
                    val dec = installed.auxiliaryPath?.let { File(it) }
                    if (!primary.exists() || dec?.exists() != true || !tokens.exists()) {
                        false
                    } else {
                        val modelCfg = com.k2fsa.sherpa.onnx.OfflineModelConfig(
                            whisper = com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig(
                                encoder = primary.absolutePath,
                                decoder = dec.absolutePath,
                                language = "",
                                task = "transcribe"
                            ),
                            tokens = tokens.absolutePath,
                            numThreads = 2,
                            provider = "cpu",
                            modelType = "whisper"
                        )
                        runCatching {
                            val rec = com.k2fsa.sherpa.onnx.OfflineRecognizer(
                                assetManager = null,
                                config = com.k2fsa.sherpa.onnx.OfflineRecognizerConfig(modelConfig = modelCfg)
                            )
                            rec.release()
                            true
                        }.getOrDefault(false)
                    }
                }
            }
            ModelRuntime.MEDIAPIPE_LITERT -> {
                if (primary.name.endsWith(".gguf", true)) {
                    VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                    val loaded = VlmNativeBridge.loadModel(primary.absolutePath, null, 1024, 2)
                    VlmNativeBridge.unload()
                    loaded
                } else {
                    MediaPipeGenAiEngine(context).verifyLiteRtModel(primary)
                }
            }
            ModelRuntime.LLAMA_CPP_MTMD -> {
                VlmNativeBridge.init(context.applicationInfo.nativeLibraryDir)
                val loaded = VlmNativeBridge.loadModel(
                    modelPath = primary.absolutePath,
                    mmprojPath = installed.auxiliaryPath,
                    nCtx = 1024,
                    threads = 2
                )
                VlmNativeBridge.unload()
                loaded
            }
            ModelRuntime.ONNX_RUNTIME -> {
                val runner = OnnxModelRunner()
                val session = runner.createSession(primary)
                val valid = session != null
                session?.close()
                valid
            }
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        if (ok) {
            ModelCompatibilityResult(spec.id, true, "Passed load check in ${elapsedMs}ms.")
        } else {
            val nativeErr = NativeLibraryLoader.loadError?.let { " ($it)" }.orEmpty()
            ModelCompatibilityResult(spec.id, false, "Runtime failed to initialize model$nativeErr.")
        }
    }

    suspend fun findActiveModelPath(role: ModelRole): InstalledModelEntity? {
        val roleIds = ModelCatalog.allModels.filter { it.role == role }.map { it.id }.toSet()
        val installed = modelInstallDao.getAll().filter { it.modelId in roleIds }
        return installed.firstOrNull { it.isActiveForRole } ?: installed.firstOrNull()
    }

    suspend fun findPreferredFastWhisperModel(): InstalledModelEntity? {
        val active = findActiveModelPath(ModelRole.SPEECH_ASR)
        if (active != null && (active.modelId == "whisper_tiny_q8" || active.modelId == "sherpa_whisper_tiny_int8")) {
            return active
        }
        val tiny = modelInstallDao.getById("whisper_tiny_q8")
        if (tiny != null && File(tiny.primaryPath).exists()) return tiny
        return active
    }

    suspend fun findPreferredWhisperCppModel(): InstalledModelEntity? {
        val ggmlIds = ModelCatalog.allModels
            .filter { it.role == ModelRole.SPEECH_ASR && it.runtime == ModelRuntime.WHISPER_CPP }
            .map { it.id }
            .toSet()
        val installed = modelInstallDao.getAll().filter { it.modelId in ggmlIds && File(it.primaryPath).exists() }
        return installed.firstOrNull { it.isActiveForRole } ?: installed.firstOrNull()
    }

    private fun downloadSingleFile(
        modelId: String,
        url: String,
        targetFile: File,
        progressBase: Float,
        progressSpan: Float
    ): String {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        val request = Request.Builder().url(url).build()
        val digest = MessageDigest.getInstance("SHA-256")

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed (${response.code}) for ${targetFile.name}")
                }
                val body = response.body ?: error("Empty response body for ${targetFile.name}")
                val contentLen = body.contentLength()
                var totalRead = 0L
                val buffer = ByteArray(64 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            if (cancelDownloadFlag) {
                                throw CancellationException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            totalRead += read

                            val frac = if (contentLen > 0L) {
                                (totalRead.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            _downloadProgress.value = ModelDownloadProgress(
                                modelId = modelId,
                                progress = (progressBase + frac * progressSpan).coerceIn(0f, 1f),
                                bytesDownloaded = totalRead,
                                totalBytes = contentLen
                            )
                        }
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                error("Failed to finalize downloaded file ${targetFile.name}")
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }
}
