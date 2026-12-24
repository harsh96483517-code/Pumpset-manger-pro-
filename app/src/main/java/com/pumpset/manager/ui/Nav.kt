package com.pumpset.manager.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Stable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.navigation3.runtime.NavEntry
import com.pumpset.manager.R
import com.pumpset.manager.ui.screens.AboutScreen
import com.pumpset.manager.ui.screens.AddRecordScreen
import com.pumpset.manager.ui.screens.BackupScreen
import com.pumpset.manager.ui.screens.BillScreen
import com.pumpset.manager.ui.screens.BillsScreen
import com.pumpset.manager.ui.screens.CalculatorScreen
import com.pumpset.manager.ui.screens.CustomerFormScreen
import com.pumpset.manager.ui.screens.CustomerProfileScreen
import com.pumpset.manager.ui.screens.CustomersScreen
import com.pumpset.manager.ui.screens.ExpensesScreen
import com.pumpset.manager.ui.screens.HomeScreen
import com.pumpset.manager.ui.screens.PaymentsScreen
import com.pumpset.manager.ui.screens.ReportsScreen
import com.pumpset.manager.ui.screens.SettingsScreen
import com.pumpset.manager.ui.screens.StopConfirmScreen
import com.pumpset.manager.ui.screens.TimerScreen
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.glassBackdropSource
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarBottomMargin
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import io.github.neoruaa.glasmio.scaffold.navigation.iosPopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosPredictivePopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosTransitionSpec
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioNavigationScrollState
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import kotlinx.coroutines.delay

/** Screen names. Pushed screens carry one string argument (usually a database id). */
object Routes {
    const val HOME = "home"
    const val CUSTOMERS = "customers"
    const val TIMER = "timer"
    const val EXPENSES = "expenses"
    const val REPORTS = "reports"

    const val CUSTOMER = "customer"
    const val CUSTOMER_FORM = "customer_form"
    const val RECORD_FORM = "record_form"
    const val STOP = "stop"
    const val CALCULATOR = "calculator"
    const val BILL = "bill"
    const val BILLS = "bills"
    const val PAYMENTS = "payments"
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val ABOUT = "about"

    val tabs = listOf(HOME, CUSTOMERS, TIMER, EXPENSES, REPORTS)
}

private fun String.routeName(): String = substringBefore('#').substringBefore('|')
private fun String.routeArg(): String = substringBefore('#').substringAfter('|', "")

/**
 * Back stack of string keys "route|argument#unique". A tab switch replaces the whole stack
 * (so the transition is a fade); every other screen is pushed on top of its tab.
 */
@Stable
class Navigator internal constructor(private val stack: SnapshotStateList<String>, private val closeApp: () -> Unit) {
    var tabSwitch by mutableStateOf(false)
        private set

    private var serial = System.nanoTime()
    private fun key(route: String, arg: String) = "$route|$arg#${serial++}"

    val currentTab: String get() = stack.first().routeName()

    fun push(route: String, arg: Any = "") {
        tabSwitch = false
        stack.add(key(route, arg.toString()))
    }

    /** Swaps the top screen for another one (the stop screen becomes the bill). */
    fun replaceTop(route: String, arg: Any = "") {
        tabSwitch = false
        stack[stack.lastIndex] = key(route, arg.toString())
    }

    fun pop() {
        when {
            stack.size > 1 -> { tabSwitch = false; stack.removeAt(stack.lastIndex) }
            currentTab != Routes.HOME -> switchTab(Routes.HOME)
            else -> closeApp()
        }
    }

    fun switchTab(tab: String) {
        if (stack.size == 1 && currentTab == tab) return
        tabSwitch = true
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack[0] = key(tab, "")
    }
}

// ---- app entry --------------------------------------------------------------------------------------------

@Composable
fun PumpApp() {
    // Only the theme mode is read here (through derivedStateOf), so a database write does not recompose the whole app root.
    val snapshot = rememberSnapshot()
    val themeMode by remember { derivedStateOf { snapshot.value.settings.themeMode } }
    val loaded by rememberRepo().loaded.collectAsStateWithLifecycle()
    val perf by rememberPerfState()
    CompositionLocalProvider(LocalPerfProfile provides perf.profile) {
        PumpTheme(themeMode) {
            var splashDone by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(loaded) {
                if (loaded && !splashDone) {
                    delay(SPLASH_MIN_MS)
                    splashDone = true
                }
            }
            Crossfade(targetState = splashDone && loaded, animationSpec = tween(350), label = "splash") { ready ->
                if (ready) AppRoot() else SplashScreen()
            }
        }
    }
}

/** The brand splash stays up this long after the data has loaded (it used to be 1.3 s). */
private const val SPLASH_MIN_MS = 600L

@Composable
private fun SplashScreen() {
    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize(),
        sampledContentClipped = true,
        sampledContent = { source ->
            PumpWallpaper(
                bg = Bg.SPLASH, parallax = { 0f },
                modifier = Modifier.drawWithContent {
                    if (drawContext.graphicsLayer === source.graphicsLayer) drawContent()
                }.graphicsLayer(),
            )
        },
        overlayContent = { source ->
            Box(Modifier.fillMaxSize().drawWithContent { drawLayer(source.graphicsLayer) })
            AmbientFx(ripples = true)
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_logo_mark), contentDescription = "PumpSet Manager Pro logo",
                    contentScale = ContentScale.Fit, modifier = Modifier.size(148.dp),
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    "PumpSet Manager Pro", style = IosTypography.title1, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pump hours, bills and payments. Fully offline.", style = IosTypography.subheadline,
                    color = LocalGlassColors.current.secondaryContent, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                val pulse = if (rememberMotionEnabled()) {
                    rememberInfiniteTransition(label = "splashPulse").animateFloat(
                        0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse",
                    ).value
                } else 1f
                Text(
                    "Loading your data", style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
                    modifier = Modifier.graphicsLayer { alpha = pulse },
                )
            }
        },
    )
}

// ---- navigation host ------------------------------------------------------------------------------------------

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(save = { it.toList() }, restore = { it.toMutableStateList() }),
    ) { mutableStateListOf("${Routes.HOME}|#0") }
    val nav = remember { Navigator(stack) { (context as? Activity)?.finish() } }

    val motion = remember {
        GlasmioNavHeaderMotion(stack.last()) { _, _, pop ->
            when {
                nav.tabSwitch -> GlasmioNavigationOperation.Tab
                pop -> GlasmioNavigationOperation.Pop
                else -> GlasmioNavigationOperation.Push
            }
        }
    }

    // Scroll-linked compact bottom bar: follows whichever tab page registered its list.
    var activeScroll by remember { mutableStateOf<ScrollableState?>(null) }
    val atTabRoot = stack.size == 1
    val navScroll = rememberGlasmioNavigationScrollState(scrollState = activeScroll, enabled = atTabRoot)

    val navBackdrop = rememberLayerBackdrop()
    val bottomBackdrop = rememberSharedGlassBackdrop(navBackdrop, navBackdrop)

    val barStyle = glasmioNavigationBarStyle()
    val navInsets = WindowInsets.navigationBars
    val systemBottom = navInsets.asPaddingValues().calculateBottomPadding()
    val barMargin = glasmioNavigationBarBottomMargin(navInsets)
    val tabPadding = systemBottom + barStyle.surfaceHeight + barMargin + 12.dp
    val pagePadding = systemBottom + 16.dp

    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current.density
    val iosPush = iosTransitionSpec<String>(layoutDirection, density)
    val iosPop = iosPopTransitionSpec<String>(layoutDirection, density)
    val iosPredictive = iosPredictivePopTransitionSpec<String>(layoutDirection, density)

    val selectedTab = stack.first().routeName()
    val tabItems = listOf(
        GlasmioTabItem(Routes.HOME, "Home", if (selectedTab == Routes.HOME) SfSymbol.HouseFilled else SfSymbol.House),
        GlasmioTabItem(Routes.CUSTOMERS, "Customers", SfSymbol.PersonFilled),
        GlasmioTabItem(Routes.TIMER, "Timer", if (selectedTab == Routes.TIMER) SfSymbol.ClockFilled else SfSymbol.Clock),
        GlasmioTabItem(Routes.EXPENSES, "Expenses", SfSymbol.SquareStack),
        GlasmioTabItem(Routes.REPORTS, "Reports", SfSymbol.Waveform),
    )

    CompositionLocalProvider(LocalPageScrollSink provides { activeScroll = it }) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .glassBackdropSource(navBackdrop)
                    .trackBackdropPosition(navBackdrop)
                    .nestedScroll(navScroll.nestedScrollConnection),
            ) {
                GlasmioNavDisplay(
                    backStack = stack,
                    motion = motion,
                    modifier = Modifier.fillMaxSize(),
                    onBack = { nav.pop() },
                    transitionSpec = {
                        if (nav.tabSwitch) fadeIn(tween(240)) togetherWith fadeOut(tween(160)) else iosPush.invoke(this)
                    },
                    popTransitionSpec = {
                        if (nav.tabSwitch) fadeIn(tween(240)) togetherWith fadeOut(tween(160)) else iosPop.invoke(this)
                    },
                    predictivePopTransitionSpec = { edge -> iosPredictive.invoke(this, edge) },
                    entryProvider = { key ->
                        NavEntry(key = key, contentKey = key) {
                            val route = key.routeName()
                            val pad = if (route in Routes.tabs) tabPadding else pagePadding
                            Destination(route, key.routeArg(), nav, pad)
                        }
                    },
                )
            }
            AnimatedVisibility(
                visible = atTabRoot,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(120)),
            ) {
                GlasmioBackdropProvider(bottomBackdrop) {
                    GlasmioNavigationBar(
                        items = tabItems,
                        selectedKey = selectedTab,
                        onSelected = { nav.switchTab(it) },
                        onReselect = { nav.switchTab(it) },
                        onExpand = navScroll::expand,
                        compactProgress = navScroll.compactProgress,
                        compactSize = CompactBottomControlSize,
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = systemBottom + barMargin)
                            .glasmioNavigationScrollHint(navScroll.scrollHintProgress),
                        backdrop = bottomBackdrop,
                        style = barStyle,
                    )
                }
            }
        }
    }
}

@Composable
private fun Destination(route: String, arg: String, nav: Navigator, pad: Dp) {
    val id = arg.toLongOrNull()
    when (route) {
        Routes.HOME -> HomeScreen(nav, pad)
        Routes.CUSTOMERS -> CustomersScreen(nav, pad)
        Routes.TIMER -> TimerScreen(nav, pad)
        Routes.EXPENSES -> ExpensesScreen(nav, pad)
        Routes.REPORTS -> ReportsScreen(nav, pad)
        Routes.CUSTOMER -> CustomerProfileScreen(nav, id ?: -1L, pad)
        Routes.CUSTOMER_FORM -> CustomerFormScreen(nav, id, pad)
        Routes.RECORD_FORM -> AddRecordScreen(nav, id, pad)
        Routes.STOP -> StopConfirmScreen(nav, id ?: System.currentTimeMillis(), pad)
        Routes.CALCULATOR -> CalculatorScreen(nav, id, pad)
        Routes.BILL -> BillScreen(nav, id ?: -1L, pad)
        Routes.BILLS -> BillsScreen(nav, id, pad)
        Routes.PAYMENTS -> PaymentsScreen(nav, id, pad)
        Routes.SETTINGS -> SettingsScreen(nav, pad)
        Routes.BACKUP -> BackupScreen(nav, pad)
        Routes.ABOUT -> AboutScreen(nav, pad)
        else -> HomeScreen(nav, pad)
    }
}
