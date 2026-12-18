package com.convation.clipingai.data.ai

import com.convation.clipingai.domain.model.AspectRatioFormat
import com.convation.clipingai.domain.model.ClippingMode
import com.convation.clipingai.domain.model.HighlightCategory
import com.convation.clipingai.domain.model.ReframeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartReframerAndHooksTest {

    @Test
    fun `smart face tracking centers 9 to 16 crop around detected speaker`() {
        val telemetry = listOf(
            FrameVisualTelemetry(
                timestampMs = 1000L,
                sceneCutScore = 0.1,
                motionScore = 0.2,
                faces = listOf(FaceBox(centerXNorm = 0.72f, centerYNorm = 0.40f, widthNorm = 0.15f, heightNorm = 0.25f, confidence = 0.95f))
            )
        )
        val crop = SmartReframer.computeSmoothedCropRegion(
            sourceWidth = 1920,
            sourceHeight = 1080,
            targetAspect = AspectRatioFormat.RATIO_9_16,
            reframeMode = ReframeMode.SMART_FACE_TRACK,
            manualHorizontalOffset = 0f,
            telemetryInRange = telemetry
        )
        // Speaker is on right side (x=0.72), so crop window must shift right of 0.5
        val center = (crop.left + crop.right) / 2f
        assertTrue(center > 0.65f)
        assertEquals(0f, crop.top, 0.001f)
        assertEquals(1f, crop.bottom, 0.001f)
    }

    @Test
    fun `hookTitleGenerator produces grounded titles and hashtags from transcript`() {
        val generator = HookTitleGenerator()
        val hooks = generator.generate(
            transcript = "Most creators ignore audio clarity even though bad microphones ruin viewer retention.",
            category = HighlightCategory.EDUCATIONAL_INSIGHT,
            clippingMode = ClippingMode.PODCAST,
            useLoadedVlm = false
        )
        assertTrue(hooks.openingHooks.isNotEmpty())
        assertTrue(hooks.videoTitles.isNotEmpty())
        assertTrue(hooks.hashtags.contains("#podcast"))
        assertTrue(hooks.youtubeShortsTitle.contains("#shorts"))
    }
}
