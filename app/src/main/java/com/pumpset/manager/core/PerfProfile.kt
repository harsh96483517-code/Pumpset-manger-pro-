package com.pumpset.manager.core

/** What the user picked in Settings. AUTO lets the app decide from the phone's capability. */
enum class PerformanceMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    HIGH("high", "High quality"),
    BALANCED("balanced", "Balanced"),
    PERFORMANCE("performance", "Performance");

    companion object {
        fun parse(key: String?): PerformanceMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** The quality level that is actually applied. */
enum class PerfLevel(val label: String) {
    HIGH("High quality"), BALANCED("Balanced"), PERFORMANCE("Performance");

    fun lower(): PerfLevel = when (this) {
        HIGH -> BALANCED
        BALANCED, PERFORMANCE -> PERFORMANCE
    }
}

/** What the phone can do; read once at start and again whenever the app comes back to the foreground. */
data class DeviceClass(
    val totalRamMb: Long,
    val lowRamDevice: Boolean,
    val powerSave: Boolean,
)

/**
 * The concrete switches for one [PerfLevel]. Everything is a visual cost knob; no feature depends on it
 * and no data is affected.
 *
 *  - [liquidGlass]: Glasmio's refraction shaders (the most expensive part of the glass look).
 *  - [translucency]: blurred see-through glass. Off means solid, opaque panels.
 *  - [ambientFps]: redraw rate of the bubbles / light sweep. 0 = every frame, -1 = not animated.
 *  - [parallax]: wallpaper moves while scrolling (forces the glass to re-sample the wallpaper every frame).
 *  - [lowMemoryImages]: backgrounds are decoded as RGB_565 (half the memory).
 */
data class PerfProfile(
    val level: PerfLevel,
    val liquidGlass: Boolean,
    val translucency: Boolean,
    val ambientFps: Int,
    val bubbleCount: Int,
    val lightSweep: Boolean,
    val parallax: Boolean,
    val lowMemoryImages: Boolean,
) {
    companion object {
        val HIGH = PerfProfile(PerfLevel.HIGH, liquidGlass = true, translucency = true, ambientFps = 0, bubbleCount = 20, lightSweep = true, parallax = true, lowMemoryImages = false)
        val BALANCED = PerfProfile(PerfLevel.BALANCED, liquidGlass = false, translucency = true, ambientFps = 30, bubbleCount = 10, lightSweep = false, parallax = false, lowMemoryImages = false)
        val PERFORMANCE = PerfProfile(PerfLevel.PERFORMANCE, liquidGlass = false, translucency = false, ambientFps = -1, bubbleCount = 10, lightSweep = false, parallax = false, lowMemoryImages = true)

        fun of(level: PerfLevel): PerfProfile = when (level) {
            PerfLevel.HIGH -> HIGH
            PerfLevel.BALANCED -> BALANCED
            PerfLevel.PERFORMANCE -> PERFORMANCE
        }
    }
}

object PerfResolver {
    /** Reported RAM is a little below the sticker size (a "4 GB" phone reports about 3.7 GB), so these are not round numbers. */
    const val PERFORMANCE_BELOW_MB = 3_300L
    const val HIGH_FROM_MB = 6_600L

    /** The level AUTO picks for this phone. Battery saver lowers it one step. */
    fun auto(device: DeviceClass): PerfLevel {
        val byRam = when {
            device.lowRamDevice || device.totalRamMb < PERFORMANCE_BELOW_MB -> PerfLevel.PERFORMANCE
            device.totalRamMb < HIGH_FROM_MB -> PerfLevel.BALANCED
            else -> PerfLevel.HIGH
        }
        return if (device.powerSave) byRam.lower() else byRam
    }

    /** A manual choice is always honoured as it is; only AUTO looks at the device. */
    fun resolve(mode: PerformanceMode, device: DeviceClass): PerfLevel = when (mode) {
        PerformanceMode.AUTO -> auto(device)
        PerformanceMode.HIGH -> PerfLevel.HIGH
        PerformanceMode.BALANCED -> PerfLevel.BALANCED
        PerformanceMode.PERFORMANCE -> PerfLevel.PERFORMANCE
    }
}
