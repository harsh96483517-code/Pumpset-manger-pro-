package com.pumpset.manager.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pumpset.manager.core.DeviceClass
import com.pumpset.manager.core.PerfLevel
import com.pumpset.manager.core.PerfProfile
import com.pumpset.manager.core.PerfResolver
import com.pumpset.manager.core.PerformanceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The picked mode, the phone's class and the level that results from both. */
data class PerfState(val mode: PerformanceMode, val device: DeviceClass, val level: PerfLevel) {
    val profile: PerfProfile get() = PerfProfile.of(level)
    /** What AUTO would choose right now (shown next to the Auto option in Settings). */
    val autoLevel: PerfLevel get() = PerfResolver.auto(device)
}

/**
 * Owns the "High quality / Balanced / Performance / Auto" setting.
 *
 * The choice is stored in the app's SharedPreferences, not in the business database: it belongs to this
 * phone, so it is not part of the JSON backup and restoring a backup on another phone never forces the
 * quality level of the first one onto it.
 */
class PerfController(private val app: Application) {
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(build(PerformanceMode.parse(prefs.getString(KEY_MODE, null)), probe()))
    val state: StateFlow<PerfState> = _state.asStateFlow()

    fun setMode(mode: PerformanceMode) {
        prefs.edit().putString(KEY_MODE, mode.key).apply()
        _state.value = build(mode, _state.value.device)
    }

    /** Re-reads battery saver and memory class; called whenever the app returns to the foreground. */
    fun refreshDevice() {
        val device = probe()
        if (device != _state.value.device) _state.value = build(_state.value.mode, device)
    }

    private fun build(mode: PerformanceMode, device: DeviceClass) =
        PerfState(mode, device, PerfResolver.resolve(mode, device))

    private fun probe(): DeviceClass {
        val am = app.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val power = app.getSystemService(PowerManager::class.java)
        return DeviceClass(
            totalRamMb = info.totalMem / (1024L * 1024L),
            lowRamDevice = am?.isLowRamDevice == true,
            powerSave = power?.isPowerSaveMode == true,
        )
    }

    private companion object {
        const val PREFS = "performance"
        const val KEY_MODE = "mode"
    }
}

/** The quality switches in force for the current composition (read by the theme, the wallpaper and the ambient effects). */
val LocalPerfProfile = staticCompositionLocalOf { PerfProfile.HIGH }

@Composable
fun rememberPerfState(): State<PerfState> = LocalContainer.current.perf.state.collectAsStateWithLifecycle()
