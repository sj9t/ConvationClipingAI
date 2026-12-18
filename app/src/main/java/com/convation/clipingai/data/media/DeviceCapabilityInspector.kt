package com.convation.clipingai.data.media

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.convation.clipingai.domain.model.DeviceCapabilities
import com.convation.clipingai.domain.util.DeviceRuntimeCondition
import com.convation.clipingai.domain.util.VideoFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceCapabilityInspector(private val context: Context) {

    suspend fun inspect(): DeviceCapabilities = withContext(Dispatchers.Default) {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val abis = Build.SUPPORTED_ABIS.toList()
        val supportsArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }

        val codecInfos = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList()
        }.getOrDefault(emptyList())

        val hasHwAvcEncoder = codecInfos.any { info ->
            info.isEncoder && isHardwareCodec(info) && info.supportsMime("video/avc")
        }
        val hasHwAvcDecoder = codecInfos.any { info ->
            !info.isEncoder && isHardwareCodec(info) && info.supportsMime("video/avc")
        }
        val hasHwHevcDecoder = codecInfos.any { info ->
            !info.isEncoder && isHardwareCodec(info) && info.supportsMime("video/hevc")
        }

        DeviceCapabilities(
            totalRamBytes = memoryInfo.totalMem,
            availableRamBytes = memoryInfo.availMem,
            isLowMemoryDevice = memoryInfo.lowMemory,
            supportedAbis = abis,
            supportsArm64 = supportsArm64,
            hasHardwareAvcEncoder = hasHwAvcEncoder,
            hasHardwareAvcDecoder = hasHwAvcDecoder,
            hasHardwareHevcDecoder = hasHwHevcDecoder,
            recommendedProcessingMode = VideoFormatters.recommendProcessingMode(
                totalRamBytes = memoryInfo.totalMem,
                isLowMemoryDevice = memoryInfo.lowMemory
            )
        )
    }

    fun inspectRuntimeCondition(): DeviceRuntimeCondition {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 80
        val charging = bm?.isCharging ?: false
        val powerSave = pm?.isPowerSaveMode ?: false
        val thermalHot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        } else {
            false
        }
        return DeviceRuntimeCondition(
            batteryPercent = batteryPct,
            isCharging = charging,
            isPowerSaveOrHighThermal = powerSave || thermalHot,
            cpuCores = Runtime.getRuntime().availableProcessors()
        )
    }

    private fun isHardwareCodec(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated
        }
        val name = info.name.lowercase()
        return !name.startsWith("omx.google.") &&
            !name.startsWith("c2.android.") &&
            !name.contains(".sw.")
    }

    private fun MediaCodecInfo.supportsMime(mime: String): Boolean =
        supportedTypes.any { it.equals(mime, ignoreCase = true) }
}
