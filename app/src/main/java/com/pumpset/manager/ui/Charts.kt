package com.pumpset.manager.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlin.math.abs

/** Draw progress 0..1 that restarts whenever [key] changes (instant when animations are off). */
@Composable
private fun rememberGrow(key: Any): Float {
    val motion = rememberMotionEnabled()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (motion) {
            grow.snapTo(0f)
            grow.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
        } else {
            grow.snapTo(1f)
        }
    }
    return grow.value
}

@Composable
fun ChartCard(title: String, caption: String?, content: @Composable () -> Unit) {
    Panel(spacing = 10.dp) {
        Text(title, style = IosTypography.headline, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
        if (caption != null) MutedText(caption)
        content()
    }
}

@Composable
private fun ChartLabels(points: List<Stats.Point>) {
    Row(Modifier.fillMaxWidth()) {
        points.forEach {
            Text(
                it.label, style = IosTypography.caption2, color = LocalGlassColors.current.secondaryContent,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Clip,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NoData() {
    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
        MutedText("No data yet. Records will appear here.")
    }
}

/** Animated column chart; bars below zero (a loss) are drawn downwards in red. */
@Composable
fun BarChart(
    points: List<Stats.Point>,
    modifier: Modifier = Modifier,
    height: Dp = 140.dp,
    positive: Color = Palette.blue,
    negative: Color = Palette.red,
    peakLabel: (Long) -> String = { Money.format(it) },
) {
    if (points.all { it.value == 0L }) { NoData(); return }
    val grow = rememberGrow(points)
    val top = maxOf(0L, points.maxOf { it.value })
    val bottom = minOf(0L, points.minOf { it.value })
    val range = (top - bottom).coerceAtLeast(1L).toFloat()
    val guide = LocalGlassColors.current.separator
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MutedText("Peak ${peakLabel(points.maxOf { abs(it.value) })}")
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val slot = size.width / points.size
            val barW = slot * 0.56f
            val zeroY = size.height * (top / range)
            drawLine(guide, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1.dp.toPx())
            points.forEachIndexed { i, p ->
                val h = size.height * (abs(p.value) / range) * grow
                val x = i * slot + (slot - barW) / 2f
                val y = if (p.value >= 0) zeroY - h else zeroY
                if (h > 0.5f) {
                    drawRoundRect(
                        color = if (p.value >= 0) positive else negative,
                        topLeft = Offset(x, y), size = Size(barW, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                }
            }
        }
        ChartLabels(points)
    }
}

/** Animated line chart with a soft fill, used for oil spend over the last months. */
@Composable
fun LineChart(
    points: List<Stats.Point>,
    modifier: Modifier = Modifier,
    height: Dp = 130.dp,
    color: Color = Palette.orange,
    peakLabel: (Long) -> String = { Money.format(it) },
) {
    if (points.all { it.value == 0L }) { NoData(); return }
    val grow = rememberGrow(points)
    val max = points.maxOf { it.value }.coerceAtLeast(1L).toFloat()
    val guide = LocalGlassColors.current.separator
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MutedText("Peak ${peakLabel(points.maxOf { it.value })}")
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val slot = size.width / points.size
            val pad = 6.dp.toPx()
            fun px(i: Int) = i * slot + slot / 2f
            fun py(v: Long) = pad + (size.height - 2 * pad) * (1f - (v / max) * grow)
            drawLine(guide, Offset(0f, size.height - pad), Offset(size.width, size.height - pad), strokeWidth = 1.dp.toPx())
            val line = Path()
            val fill = Path()
            points.forEachIndexed { i, p ->
                if (i == 0) { line.moveTo(px(i), py(p.value)); fill.moveTo(px(i), size.height - pad); fill.lineTo(px(i), py(p.value)) }
                else { line.lineTo(px(i), py(p.value)); fill.lineTo(px(i), py(p.value)) }
            }
            fill.lineTo(px(points.lastIndex), size.height - pad)
            fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0f))))
            drawPath(line, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.forEachIndexed { i, p -> drawCircle(color, 4.5.dp.toPx(), Offset(px(i), py(p.value))) }
        }
        ChartLabels(points)
    }
}

/** Horizontal bars with a name and an amount per row (customer-wise earnings). */
@Composable
fun HBarChart(points: List<Stats.Point>, modifier: Modifier = Modifier, color: Color = Palette.green) {
    if (points.isEmpty()) { NoData(); return }
    val grow = rememberGrow(points)
    val max = points.maxOf { it.value }.coerceAtLeast(1L).toFloat()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        points.forEach { p ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        p.label, style = IosTypography.subheadline, color = LocalGlassColors.current.content,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(
                        Money.format(p.value), style = IosTypography.subheadline, fontWeight = FontWeight.SemiBold,
                        color = LocalGlassColors.current.content,
                    )
                }
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f))) {
                    Box(
                        Modifier.fillMaxWidth(((p.value / max) * grow).coerceIn(0f, 1f)).height(10.dp)
                            .clip(RoundedCornerShape(50)).background(color),
                    )
                }
            }
        }
    }
}
