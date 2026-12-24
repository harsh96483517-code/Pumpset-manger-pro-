package com.pumpset.manager.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlin.math.PI
import kotlin.math.sin

/** False when the user turned animations off in the system (Remove animations / animator scale 0). */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

private class Bubble(
    val x: Float, val cycles: Int, val phase: Float, val radiusDp: Float, val sway: Float,
)

private fun frac(v: Float): Float = v - kotlin.math.floor(v)

/**
 * Ambient background life, drawn in the draw phase only (no recomposition per frame):
 * floating bubbles, water ripple rings and a slow light reflection.
 *
 * How much of it runs depends on the performance level ([LocalPerfProfile]): High animates every frame,
 * Balanced redraws at about 30 fps with fewer bubbles and no light sweep, Performance draws one still frame
 * and never wakes the GPU. It is also still when the system's "remove animations" is on, and it stops
 * completely while the app is not on screen.
 */
@Composable
fun AmbientFx(
    modifier: Modifier = Modifier,
    bubbles: Boolean = true,
    ripples: Boolean = false,
    sweep: Boolean = true,
) {
    val perf = LocalPerfProfile.current
    val motion = rememberMotionEnabled() && perf.ambientFps >= 0
    val dark = LocalGlassColors.current.isDark
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock = remember { mutableFloatStateOf(STILL_FRAME) }
    LaunchedEffect(motion, perf.ambientFps, lifecycle) {
        if (!motion) {
            clock.floatValue = STILL_FRAME
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val gapMs = if (perf.ambientFps > 0) 1000L / perf.ambientFps else 0L
            var startNs = -1L
            while (true) {
                withFrameNanos { ns ->
                    if (startNs < 0L) startNs = ns
                    clock.floatValue = (((ns - startNs) / 1_000_000L) % CYCLE_MS).toFloat() / CYCLE_MS
                }
                if (gapMs > 0L) delay(gapMs)
            }
        }
    }
    val seeds = remember {
        val rnd = java.util.Random(42)
        List(MAX_BUBBLES) {
            Bubble(rnd.nextFloat(), 1 + rnd.nextInt(3), rnd.nextFloat(), 2f + rnd.nextFloat() * 5f, 0.01f + rnd.nextFloat() * 0.03f)
        }
    }
    val bubbleCount = perf.bubbleCount.coerceAtMost(MAX_BUBBLES)
    val showSweep = sweep && perf.lightSweep
    val tint = if (dark) Color.White else Color(0xFF2B7DE9)
    Canvas(modifier.fillMaxSize()) {
        val t = clock.floatValue
        val w = size.width
        val h = size.height
        if (showSweep) {
            val p = frac(t * 4f)
            val x = -0.5f * w + p * 2f * w
            val band = Brush.linearGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = if (dark) 0.09f else 0.16f), Color.Transparent),
                start = Offset(x, 0f), end = Offset(x + w * 0.45f, h * 0.30f),
            )
            drawRect(band, size = Size(w, h * 0.45f))
        }
        if (bubbles) {
            for (i in 0 until bubbleCount) {
                val b = seeds[i]
                val p = frac(t * b.cycles + b.phase)
                val fade = sin(PI.toFloat() * p)
                val cx = (b.x + sin((t * b.cycles + b.phase) * 2f * PI.toFloat()) * b.sway) * w
                val cy = (1.05f - p * 1.1f) * h
                val r = b.radiusDp.dp.toPx()
                drawCircle(tint.copy(alpha = 0.10f * fade), r, Offset(cx, cy))
                drawCircle(tint.copy(alpha = 0.28f * fade), r, Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
            }
        }
        if (ripples) {
            val center = Offset(w * 0.5f, h * 0.30f)
            val maxR = w * 0.62f
            for (k in 0 until 3) {
                val p = frac(t * 12f + k / 3f)
                drawCircle(
                    tint.copy(alpha = (1f - p) * 0.22f), maxR * p, center,
                    style = Stroke(width = 2.dp.toPx() * (1f - p * 0.5f)),
                )
            }
        }
    }
}

private const val CYCLE_MS = 36_000L
private const val STILL_FRAME = 0.3f
private const val MAX_BUBBLES = 20

/**
 * Animated counter for money and counts. The final frame is always the exact value (math is done
 * in Double so large paise amounts are not rounded by Float precision).
 */
@Composable
fun rememberCountUp(target: Long): Long {
    val motion = rememberMotionEnabled()
    val progress = remember { Animatable(0f) }
    var from by remember { mutableLongStateOf(0L) }
    var to by remember { mutableLongStateOf(target) }
    LaunchedEffect(target) {
        val shown = from + ((to - from).toDouble() * progress.value).toLong()
        from = if (motion) shown else target
        to = target
        progress.snapTo(0f)
        if (motion) progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) else progress.snapTo(1f)
    }
    return from + ((to - from).toDouble() * progress.value).toLong()
}
