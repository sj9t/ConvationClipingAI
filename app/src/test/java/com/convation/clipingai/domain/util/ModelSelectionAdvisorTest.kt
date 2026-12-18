package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.DeviceCapabilities
import com.convation.clipingai.domain.model.LicenseRegistry
import com.convation.clipingai.domain.model.ProcessingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSelectionAdvisorTest {

    private fun caps(totalGb: Long, availGb: Long): DeviceCapabilities {
        val gb = 1024L * 1024L * 1024L
        return DeviceCapabilities(
            totalRamBytes = totalGb * gb,
            availableRamBytes = availGb * gb,
            isLowMemoryDevice = totalGb <= 4,
            supportedAbis = listOf("arm64-v8a"),
            supportsArm64 = true,
            hasHardwareAvcEncoder = true,
            hasHardwareAvcDecoder = true,
            hasHardwareHevcDecoder = true,
            recommendedProcessingMode = ProcessingMode.BALANCED
        )
    }

    @Test
    fun `low battery or thermal throttling downgrades to LITE and disables vision`() {
        val plan = ModelSelectionAdvisor.selectOptimalPlan(
            capabilities = caps(8, 4),
            condition = DeviceRuntimeCondition(batteryPercent = 14, isCharging = false),
            requestedMode = ProcessingMode.QUALITY
        )
        assertEquals(ProcessingMode.LITE, plan.recommendedProcessingMode)
        assertEquals("sherpa_whisper_tiny_int8", plan.recommendedAsrId)
        assertFalse(plan.enableVisionModel)
    }

    @Test
    fun `healthy 8GB device honors QUALITY or BALANCED selection`() {
        val plan = ModelSelectionAdvisor.selectOptimalPlan(
            capabilities = caps(8, 4),
            condition = DeviceRuntimeCondition(batteryPercent = 80, isCharging = true),
            requestedMode = ProcessingMode.QUALITY
        )
        assertEquals(ProcessingMode.QUALITY, plan.recommendedProcessingMode)
        assertEquals("whisper_small_q5", plan.recommendedAsrId)
        assertEquals("qwen2_5_1_5b", plan.recommendedTextLlmId)
        assertTrue(plan.enableVisionModel)
    }

    @Test
    fun `license registry documents all required fields without blanks`() {
        assertTrue(LicenseRegistry.entries.size >= 15)
        LicenseRegistry.entries.forEach { entry ->
            assertTrue(entry.name.isNotBlank())
            assertTrue(entry.author.isNotBlank())
            assertTrue(entry.version.isNotBlank())
            assertTrue(entry.sourceUrl.startsWith("https://"))
            assertTrue(entry.license.isNotBlank())
            assertTrue(entry.attributionRequirement.isNotBlank())
            assertTrue(entry.redistributionNote.isNotBlank())
            assertTrue(entry.commercialUseNote.isNotBlank())
        }
    }
}
