package com.pumpset.manager.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pumpset.manager.AppContainer
import com.pumpset.manager.data.ThemeMode
import androidx.compose.runtime.remember
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer is not provided") }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Light / dark / automatic theme (from Settings) on top of Glasmio's Liquid Glass theme. */
@Composable
fun PumpTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val perf = LocalPerfProfile.current
    // High keeps the full Liquid Glass look; Balanced drops the refraction shaders; Performance uses solid panels.
    val appearance = remember(perf) {
        GlassAppearance(liquidGlassEnabled = perf.liquidGlass, reduceTransparency = !perf.translucency)
    }
    val system = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.AUTO -> system
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    GlasmioTheme(isDark = dark, appearance = appearance) { content() }
}
