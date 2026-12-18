package com.convation.clipingai.data.ai

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.GaussianBlurWithFrameOverlaid
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.convation.clipingai.domain.model.CaptionStyleConfig
import com.convation.clipingai.domain.model.EditorClipItem
import com.convation.clipingai.domain.model.ExportConfig
import com.convation.clipingai.domain.model.ExportResolution
import com.convation.clipingai.domain.model.ReframeMode
import com.convation.clipingai.domain.model.TextOverlayConfig
import com.convation.clipingai.domain.model.TranscriptSegment
import com.convation.clipingai.domain.util.SubtitleFormatter
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

data class ExportOutcome(
    val internalFile: File,
    val galleryUri: Uri?,
    val shareUri: Uri
)

@OptIn(UnstableApi::class)
class VideoExportEngine(private val context: Context) {

    suspend fun exportTimeline(
        clips: List<EditorClipItem>,
        sourceWidth: Int,
        sourceHeight: Int,
        transcriptSegments: List<TranscriptSegment>,
        captionStyle: CaptionStyleConfig,
        textOverlays: List<TextOverlayConfig>,
        exportConfig: ExportConfig,
        visualTelemetry: List<FrameVisualTelemetry>,
        outputBaseName: String,
        onProgress: (Int) -> Unit
    ): Result<ExportOutcome> = runCatching {
        require(clips.isNotEmpty()) { "Timeline has no clips to export." }

        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = outputBaseName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "clip" }
        val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.mp4")

        val editedClips = buildEditedClips(
            clips = clips,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            transcriptSegments = transcriptSegments,
            captionStyle = captionStyle,
            textOverlays = textOverlays,
            exportConfig = exportConfig,
            visualTelemetry = visualTelemetry
        )

        val videoSequence = EditedMediaItemSequence(editedClips)
        val sequences = mutableListOf(videoSequence)

        if (!exportConfig.musicUri.isNullOrBlank()) {
            val totalDurationMs = clips.sumOf { (it.durationMs / it.speed).toLong() }
            val musicItem = MediaItem.Builder()
                .setUri(Uri.parse(exportConfig.musicUri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs(totalDurationMs.coerceAtLeast(1000L))
                        .build()
                )
                .build()
            val editedMusic = EditedMediaItem.Builder(musicItem)
                .setRemoveVideo(true)
                .build()
            sequences.add(EditedMediaItemSequence(listOf(editedMusic)))
        }

        val composition = Composition.Builder(sequences).build()
        StudioBackgroundService.updateProgress(context, "Exporting Video", "Rendering MP4…", 0)

        try {
            runTransformerOnMain(composition, outFile.absolutePath, onProgress)
            val galleryUri = saveToGallery(outFile)
            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            ExportOutcome(outFile, galleryUri, shareUri)
        } finally {
            StudioBackgroundService.stop(context)
        }
    }

    fun buildShareIntent(shareUri: Uri, title: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    private fun buildEditedClips(
        clips: List<EditorClipItem>,
        sourceWidth: Int,
        sourceHeight: Int,
        transcriptSegments: List<TranscriptSegment>,
        captionStyle: CaptionStyleConfig,
        textOverlays: List<TextOverlayConfig>,
        exportConfig: ExportConfig,
        visualTelemetry: List<FrameVisualTelemetry>
    ): List<EditedMediaItem> {
        var timelineOffsetMs = 0L

        return clips.map { clip ->
            val clipStartOnTimeline = timelineOffsetMs
            val effectiveDuration = (clip.durationMs / clip.speed).toLong().coerceAtLeast(500L)
            timelineOffsetMs += effectiveDuration

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.sourceUri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.startMs)
                        .setEndPositionMs(clip.endMs)
                        .build()
                )
                .build()

            val videoEffects = mutableListOf<Effect>()
            val cropRect = SmartReframer.computeSmoothedCropRegion(
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                targetAspect = exportConfig.aspectRatio,
                reframeMode = exportConfig.reframeMode,
                manualHorizontalOffset = exportConfig.manualHorizontalOffset,
                telemetryInRange = visualTelemetry.filter { it.timestampMs in clip.startMs..clip.endMs }
            )

            if (cropRect.left > 0.01f || cropRect.right < 0.99f || cropRect.top > 0.01f || cropRect.bottom < 0.99f) {
                videoEffects.add(
                    Crop(
                        cropRect.left * 2f - 1f,
                        cropRect.right * 2f - 1f,
                        1f - cropRect.bottom * 2f,
                        1f - cropRect.top * 2f
                    )
                )
            }

            if (exportConfig.reframeMode == ReframeMode.BLUR_BACKGROUND) {
                videoEffects.add(GaussianBlurWithFrameOverlaid(22f, 2f, 0.90f, 0.90f))
            }

            val presentationLayout = if (exportConfig.reframeMode == ReframeMode.BLUR_BACKGROUND ||
                exportConfig.reframeMode == ReframeMode.ORIGINAL
            ) {
                Presentation.LAYOUT_SCALE_TO_FIT
            } else {
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            }

            val targetShortSide = exportConfig.resolution.targetShortSidePx
            val aspect = exportConfig.aspectRatio.aspectFloat
            if (targetShortSide != null && exportConfig.resolution != ExportResolution.ORIGINAL) {
                val (w, h) = if (aspect < 1f) {
                    targetShortSide to (targetShortSide / aspect).toInt()
                } else {
                    (targetShortSide * aspect).toInt() to targetShortSide
                }
                videoEffects.add(Presentation.createForWidthAndHeight(w, h, presentationLayout))
            } else {
                videoEffects.add(Presentation.createForAspectRatio(aspect, presentationLayout))
            }

            val needsCanvasOverlay = (exportConfig.includeCaptions && captionStyle.enabled && transcriptSegments.isNotEmpty()) ||
                textOverlays.isNotEmpty() ||
                exportConfig.watermarkText.isNotBlank()

            if (needsCanvasOverlay) {
                val overlay = StudioCanvasOverlay(
                    clipSourceStartMs = clip.startMs,
                    clipTimelineStartMs = clipStartOnTimeline,
                    clipSpeed = clip.speed,
                    segments = transcriptSegments,
                    captionStyle = captionStyle,
                    textOverlays = textOverlays,
                    watermarkText = exportConfig.watermarkText
                )
                videoEffects.add(OverlayEffect(ImmutableList.of<TextureOverlay>(overlay)))
            }

            val audioProcessors = mutableListOf<AudioProcessor>()
            if (abs(clip.speed - 1.0f) > 0.02f) {
                val sonic = SonicAudioProcessor().apply {
                    setSpeed(clip.speed)
                    setPitch(1.0f)
                }
                audioProcessors.add(sonic)
            }

            EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(ImmutableList.copyOf(audioProcessors), ImmutableList.copyOf(videoEffects)))
                .build()
        }
    }

    private suspend fun runTransformerOnMain(
        composition: Composition,
        outputPath: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main) {
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .build()

        val progressHolder = ProgressHolder()

        suspendCancellableCoroutine<Unit> { cont ->
            var pollJob: Job? = null

            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    pollJob?.cancel()
                    onProgress(100)
                    if (cont.isActive) cont.resume(Unit)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    pollJob?.cancel()
                    if (cont.isActive) cont.resumeWithException(exportException)
                }
            })

            transformer.start(composition, outputPath)

            pollJob = CoroutineScope(Dispatchers.Main).launch {
                while (isActive && cont.isActive) {
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                        StudioBackgroundService.updateProgress(
                            context,
                            "Exporting Video",
                            "Rendering MP4 (${progressHolder.progress}%)…",
                            progressHolder.progress
                        )
                    }
                    delay(250L)
                }
            }

            cont.invokeOnCancellation {
                pollJob?.cancel()
                runCatching { transformer.cancel() }
            }
        }
    }

    private suspend fun saveToGallery(file: File): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/ConvationClipingAI")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching null

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input -> input.copyTo(out) }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrNull()
    }
}

@UnstableApi
private class StudioCanvasOverlay(
    private val clipSourceStartMs: Long,
    private val clipTimelineStartMs: Long,
    private val clipSpeed: Float,
    private val segments: List<TranscriptSegment>,
    private val captionStyle: CaptionStyleConfig,
    private val textOverlays: List<TextOverlayConfig>,
    private val watermarkText: String
) : BitmapOverlay() {

    private var backingBitmap: Bitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
    private var backingCanvas: Canvas = Canvas(backingBitmap)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        val w = videoSize.width.coerceAtLeast(16)
        val h = videoSize.height.coerceAtLeast(16)
        if (backingBitmap.width != w || backingBitmap.height != h) {
            backingBitmap.recycle()
            backingBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            backingCanvas = Canvas(backingBitmap)
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        onDraw(backingCanvas, presentationTimeUs)
        return backingBitmap
    }

    private fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        if (width <= 0f || height <= 0f) return

        val timelineMs = presentationTimeUs / 1000L
        val sourceTimeMs = clipSourceStartMs + ((timelineMs - clipTimelineStartMs).coerceAtLeast(0L) * clipSpeed).toLong()

        // 1. Captions
        if (captionStyle.enabled) {
            val activeSeg = segments.firstOrNull { sourceTimeMs in it.startMs..it.endMs }
            if (activeSeg != null) {
                drawAnimatedCaption(canvas, width, height, activeSeg, sourceTimeMs)
            }
        }

        // 2. Text Overlays
        textOverlays.filter { timelineMs in it.startMs..it.endMs }.forEach { overlay ->
            fillPaint.textSize = height * 0.042f
            fillPaint.color = overlay.colorArgb
            strokePaint.textSize = fillPaint.textSize
            strokePaint.color = android.graphics.Color.BLACK
            strokePaint.strokeWidth = 6f
            val y = height * overlay.verticalPositionFraction
            canvas.drawText(overlay.text, width / 2f, y, strokePaint)
            canvas.drawText(overlay.text, width / 2f, y, fillPaint)
        }

        // 3. Optional Watermark
        if (watermarkText.isNotBlank()) {
            fillPaint.textSize = height * 0.025f
            fillPaint.color = android.graphics.Color.argb(175, 255, 255, 255)
            canvas.drawText(watermarkText, width / 2f, height * 0.06f, fillPaint)
        }
    }

    private fun drawAnimatedCaption(
        canvas: Canvas,
        width: Float,
        height: Float,
        segment: TranscriptSegment,
        sourceTimeMs: Long
    ) {
        val rawText = if (captionStyle.template.uppercase) segment.text.uppercase() else segment.text
        val lines = SubtitleFormatter.wrapLines(rawText, maxCharsPerLine = 22).take(2)
        if (lines.isEmpty()) return

        val scale = (height / 1920f).coerceAtLeast(0.5f)
        val textSize = captionStyle.fontSizeSp * 2.4f * scale
        fillPaint.textSize = textSize
        strokePaint.textSize = textSize
        strokePaint.color = captionStyle.outlineColorArgb
        strokePaint.strokeWidth = captionStyle.outlineWidthPx * scale
        fillPaint.setShadowLayer(captionStyle.shadowRadiusPx * scale, 0f, 3f, android.graphics.Color.BLACK)

        val lineHeight = textSize * 1.25f
        val baseY = height * captionStyle.verticalPositionFraction

        if (captionStyle.template.defaultBgColor != 0) {
            val maxLineWidth = lines.maxOf { fillPaint.measureText(it) }
            val padX = 26f * scale
            val padY = 16f * scale
            val rect = RectF(
                width / 2f - maxLineWidth / 2f - padX,
                baseY - textSize - padY,
                width / 2f + maxLineWidth / 2f + padX,
                baseY + (lines.size - 1) * lineHeight + padY
            )
            bgPaint.color = captionStyle.template.defaultBgColor
            canvas.drawRoundRect(rect, 18f * scale, 18f * scale, bgPaint)
        }

        val activeWord = if (captionStyle.karaokeWordHighlight && segment.words.isNotEmpty()) {
            segment.words.firstOrNull { sourceTimeMs in it.startMs..it.endMs }?.text
        } else {
            null
        }

        lines.forEachIndexed { lineIdx, line ->
            val y = baseY + lineIdx * lineHeight
            if (activeWord != null && line.contains(activeWord, ignoreCase = true)) {
                val wordsInLine = line.split(" ")
                val totalW = fillPaint.measureText(line)
                var cursorX = width / 2f - totalW / 2f
                val spaceW = fillPaint.measureText(" ")
                fillPaint.textAlign = Paint.Align.LEFT
                strokePaint.textAlign = Paint.Align.LEFT
                for (w in wordsInLine) {
                    val isHot = w.equals(activeWord, ignoreCase = true) ||
                        w.trim('.', ',', '!', '?').equals(activeWord.trim('.', ',', '!', '?'), ignoreCase = true)
                    fillPaint.color = if (isHot) captionStyle.highlightColorArgb else captionStyle.textColorArgb
                    canvas.drawText(w, cursorX, y, strokePaint)
                    canvas.drawText(w, cursorX, y, fillPaint)
                    cursorX += fillPaint.measureText(w) + spaceW
                }
                fillPaint.textAlign = Paint.Align.CENTER
                strokePaint.textAlign = Paint.Align.CENTER
            } else {
                fillPaint.color = captionStyle.textColorArgb
                canvas.drawText(line, width / 2f, y, strokePaint)
                canvas.drawText(line, width / 2f, y, fillPaint)
            }
        }
    }
}
