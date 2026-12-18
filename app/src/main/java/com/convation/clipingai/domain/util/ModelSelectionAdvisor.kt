package com.convation.clipingai.domain.util

import com.convation.clipingai.domain.model.DeviceCapabilities
import com.convation.clipingai.domain.model.ProcessingMode
import java.util.Locale

data class DeviceRuntimeCondition(
    val batteryPercent: Int = 80,
    val isCharging: Boolean = false,
    val isPowerSaveOrHighThermal: Boolean = false,
    val cpuCores: Int = 8
)

data class RecommendedModelPlan(
    val recommendedProcessingMode: ProcessingMode,
    val recommendedAsrId: String,
    val recommendedTextLlmId: String?,
    val enableVisionModel: Boolean,
    val rationale: String
)

object ModelSelectionAdvisor {

    /**
     * Automatically selects optimal open-source models based on available RAM, processor/ABI,
     * GPU/codec hardware, battery level, thermal state, and requested processing mode.
     */
    fun selectOptimalPlan(
        capabilities: DeviceCapabilities?,
        condition: DeviceRuntimeCondition,
        requestedMode: ProcessingMode
    ): RecommendedModelPlan {
        val availRamGb = capabilities?.availableRamGb ?: 4.0
        val totalRamGb = capabilities?.totalRamGb ?: 6.0
        val arm64 = capabilities?.supportsArm64 ?: true

        val lowBattery = !condition.isCharging && condition.batteryPercent < 20
        val constrained = lowBattery || condition.isPowerSaveOrHighThermal || availRamGb < 2.2 || totalRamGb < 5.5

        val effectiveMode = when {
            constrained -> ProcessingMode.LITE
            requestedMode == ProcessingMode.QUALITY && (availRamGb < 3.5 || !arm64) -> ProcessingMode.BALANCED
            else -> requestedMode
        }

        val asrId = when (effectiveMode) {
            ProcessingMode.LITE -> "sherpa_whisper_tiny_int8"
            ProcessingMode.BALANCED -> "whisper_tiny_q8"
            ProcessingMode.QUALITY -> "whisper_small_q5"
        }

        val textLlmId = when {
            effectiveMode == ProcessingMode.LITE && availRamGb < 1.8 -> null
            effectiveMode == ProcessingMode.LITE -> "qwen2_5_0_5b"
            effectiveMode == ProcessingMode.BALANCED -> "qwen2_5_0_5b"
            else -> "qwen2_5_1_5b"
        }

        val enableVision = effectiveMode != ProcessingMode.LITE && availRamGb >= 2.8 && arm64

        val reason = buildString {
            append("Selected ${effectiveMode.displayName} plan")
            append(String.format(Locale.US, " (Avail RAM %.1f GB, Battery %d%%", availRamGb, condition.batteryPercent))
            if (condition.isPowerSaveOrHighThermal) append(", thermal/power-save cap")
            append("): ASR=$asrId")
            if (textLlmId != null) append(", LLM=$textLlmId")
            if (enableVision) append(", Vision=Qwen3-VL-2B")
        }

        return RecommendedModelPlan(
            recommendedProcessingMode = effectiveMode,
            recommendedAsrId = asrId,
            recommendedTextLlmId = textLlmId,
            enableVisionModel = enableVision,
            rationale = reason
        )
    }
}
