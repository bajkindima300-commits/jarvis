package com.openjarvis.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Runtime hardware snapshot; capability decisions never depend on a phone whitelist. */
data class DeviceProfile(
    val manufacturer: String,
    val model: String,
    val androidSdk: Int,
    val totalMemoryMb: Long,
    val availableMemoryMb: Long,
    val isLowRamDevice: Boolean,
    val supportsArm64: Boolean,
    val performanceTier: PerformanceTier,
    val recommendedMaxModelMb: Long
) {
    enum class PerformanceTier { ENTRY, BALANCED, HIGH }

    companion object {
        fun detect(context: Context): DeviceProfile {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(memory)

            val totalMb = memory.totalMem / (1024L * 1024L)
            val availableMb = memory.availMem / (1024L * 1024L)
            val lowRam = manager.isLowRamDevice
            val arm64 = Build.SUPPORTED_64_BIT_ABIS.any { it.startsWith("arm64") }

            val tier = when {
                lowRam || totalMb < 4_000L || !arm64 -> PerformanceTier.ENTRY
                totalMb < 7_000L -> PerformanceTier.BALANCED
                else -> PerformanceTier.HIGH
            }
            val modelBudget = when (tier) {
                PerformanceTier.ENTRY -> 500L
                PerformanceTier.BALANCED -> 1_500L
                PerformanceTier.HIGH -> 3_000L
            }

            return DeviceProfile(
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                androidSdk = Build.VERSION.SDK_INT,
                totalMemoryMb = totalMb,
                availableMemoryMb = availableMb,
                isLowRamDevice = lowRam,
                supportsArm64 = arm64,
                performanceTier = tier,
                recommendedMaxModelMb = minOf(modelBudget, (availableMb * 0.45).toLong())
            )
        }
    }
}
