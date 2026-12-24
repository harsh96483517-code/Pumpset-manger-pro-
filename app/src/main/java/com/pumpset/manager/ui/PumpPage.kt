package com.pumpset.manager.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior

/** Lets the navigation host follow the scroll position of whichever tab page is showing. */
val LocalPageScrollSink = staticCompositionLocalOf<((ScrollableState) -> Unit)?> { null }

/**
 * One screen: its own wallpaper hosted by Glasmio (so every glass control refracts it), a pinned
 * glass toolbar with a collapsing large title, ambient effects, and a scrolling list body.
 *
 * The wallpaper is recorded once into the host's layer and replayed behind the page. A readability
 * scrim adapts to light/dark theme. Parallax follows the list scroll; bubbles, ripples and the light
 * sweep are drawn above the wallpaper and below the content.
 */
@Composable
fun PumpPage(
    bg: Bg,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    bottomPadding: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    actions: @Composable RowScope.() -> Unit = {},
    ripples: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    overlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val collapse = rememberGlasmioHeaderCollapseState(listState)
    val edge = rememberGlasmioHeaderScrollEdgeState(listState)
    val scrollSink = LocalPageScrollSink.current
    SideEffect { scrollSink?.invoke(listState) }
    // Parallax makes the glass re-sample a moving wallpaper on every scroll frame, so only the High level has it.
    val parallaxOn = LocalPerfProfile.current.parallax
    GlasmioBackdropHost(
        modifier = modifier.fillMaxSize(),
        sampledContentClipped = true,
        sampledContent = { source ->
            PumpWallpaper(
                bg = bg,
                parallax = if (parallaxOn) {
                    { ((listState.firstVisibleItemIndex * 600 + listState.firstVisibleItemScrollOffset) / 2400f).coerceIn(0f, 1f) }
                } else {
                    NO_PARALLAX
                },
                modifier = Modifier.drawWithContent {
                    if (drawContext.graphicsLayer === source.graphicsLayer) drawContent()
                }.graphicsLayer(),
            )
        },
        overlayContent = { source ->
            GlasmioPinnedPage(
                title = title,
                scrollBarState = listState,
                subtitle = subtitle,
                bottomPadding = bottomPadding,
                onNavigateBack = onBack,
                actions = actions,
                collapseProgressProvider = { collapse.value },
                topBarBlurProgressProvider = { edge.value },
                background = {
                    Box(Modifier.fillMaxSize().drawWithContent { drawLayer(source.graphicsLayer) })
                    AmbientFx(ripples = ripples)
                },
            ) { padding ->
                LazyColumn(
                    state = listState,
                    flingBehavior = rememberGlasmioFlingBehavior(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "pump-large-title") { LargeTitle(title, subtitle) { collapse.value } }
                    content()
                }
            }
            overlay()
        },
    )
}

@Composable
private fun LargeTitle(title: String, subtitle: String?, collapse: () -> Float) {
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val c = collapse().coerceIn(0f, 1f)
                alpha = 1f - c
                val s = 1f - 0.04f * c
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .offset(y = (-10).dp)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(title, style = IosTypography.largeTitle, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
        if (subtitle != null) {
            Text(
                subtitle, style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

private val NO_PARALLAX: () -> Float = { 0f }

/** Edge-to-edge wallpaper with an optional scroll-linked parallax and an adaptive dark/light readability scrim. */
@Composable
fun PumpWallpaper(bg: Bg, parallax: () -> Float, modifier: Modifier = Modifier) {
    val bitmap by rememberBackground(bg)
    // The 8% over-scale is only headroom for the parallax movement.
    val overscale = if (parallax === NO_PARALLAX || LocalPerfProfile.current.parallax.not()) 1f else 1.08f
    val dark = LocalGlassColors.current.isDark
    val appear by animateFloatAsState(if (bitmap != null) 1f else 0f, tween(400), label = "wallpaperAppear")
    val scrim = if (dark) {
        Brush.verticalGradient(listOf(Color(0x59020B1E), Color(0x99020B1E)))
    } else {
        Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0xA6FFFFFF)))
    }
    val fallback = if (dark) {
        Brush.verticalGradient(listOf(Color(0xFF0B2A5B), Color(0xFF041226)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFDCEBFF), Color(0xFFF4F8FF)))
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(fallback))
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = appear
                    scaleX = overscale
                    scaleY = overscale
                    if (overscale != 1f) translationY = -parallax() * size.height * 0.035f
                },
            )
        }
        Box(Modifier.fillMaxSize().background(scrim))
    }
}
