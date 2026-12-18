package com.convation.clipingai.data.ai

import com.convation.clipingai.domain.model.AspectRatioFormat
import com.convation.clipingai.domain.model.ReframeMode
import kotlin.math.max
import kotlin.math.min

data class CropWindowNormalized(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

object SmartReframer {

    /**
     * Computes a Media3-compatible normalized crop rectangle [-1..1] or [0..1] center-smoothed
     * from face detections so faces/speakers remain centered in vertical/square reframing.
     */
    fun computeSmoothedCropRegion(
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspect: AspectRatioFormat,
        reframeMode: ReframeMode,
        manualHorizontalOffset: Float,
        telemetryInRange: List<FrameVisualTelemetry>
    ): CropWindowNormalized {
        if (sourceWidth <= 0 || sourceHeight <= 0 || reframeMode == ReframeMode.ORIGINAL || reframeMode == ReframeMode.BLUR_BACKGROUND) {
            return CropWindowNormalized(0f, 0f, 1f, 1f)
        }

        val srcAspect = sourceWidth.toFloat() / sourceHeight.toFloat()
        val dstAspect = targetAspect.aspectFloat
        if (kotlin.math.abs(srcAspect - dstAspect) < 0.02f) {
            return CropWindowNormalized(0f, 0f, 1f, 1f)
        }

        val detectedCenters = telemetryInRange.mapNotNull { frame ->
            frame.faces.maxByOrNull { it.widthNorm * it.heightNorm * it.confidence }
        }

        val targetCenterX = when (reframeMode) {
            ReframeMode.MANUAL -> (0.5f + manualHorizontalOffset.coerceIn(-0.45f, 0.45f))
            ReframeMode.SPEAKER_CENTER,
            ReframeMode.SMART_FACE_TRACK -> {
                if (detectedCenters.isNotEmpty()) {
                    detectedCenters.map { it.centerXNorm }.average().toFloat().coerceIn(0.15f, 0.85f)
                } else {
                    0.5f
                }
            }
            else -> 0.5f
        }

        val targetCenterY = if (detectedCenters.isNotEmpty() && reframeMode == ReframeMode.SMART_FACE_TRACK) {
            detectedCenters.map { it.centerYNorm }.average().toFloat().coerceIn(0.2f, 0.8f)
        } else {
            0.5f
        }

        return if (srcAspect > dstAspect) {
            // Source is wider than target (e.g. 16:9 -> 9:16): crop horizontally
            val cropW = (dstAspect / srcAspect).coerceIn(0.1f, 1f)
            val left = (targetCenterX - cropW / 2f).coerceIn(0f, max(0f, 1f - cropW))
            CropWindowNormalized(left = left, top = 0f, right = min(1f, left + cropW), bottom = 1f)
        } else {
            // Source is taller than target: crop vertically
            val cropH = (srcAspect / dstAspect).coerceIn(0.1f, 1f)
            val top = (targetCenterY - cropH / 2f).coerceIn(0f, max(0f, 1f - cropH))
            CropWindowNormalized(left = 0f, top = top, right = 1f, bottom = min(1f, top + cropH))
        }
    }
}
