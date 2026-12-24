package com.pumpset.manager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pumpset.manager.core.AnchoredClock
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.Repository
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.data.Snapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioCard
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerStyle
import io.github.neoruaa.glasmio.ui.GlasmioPopUpButton
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---- app state access ----------------------------------------------------------------------------------

/** Up to this many rows a derived value is computed inline (faster than a thread hop); above it, on a background thread. */
private const val INLINE_ROWS = 600

/**
 * A value derived from the data (statistics, charts, a report). Small databases compute it right in the first frame;
 * a big one computes it on [Dispatchers.Default] so scrolling and taps never wait for it, and until the new result is
 * ready the previous one stays on screen (null only before the very first result).
 */
@Composable
fun <T : Any> rememberDerived(snapshot: Snapshot, key: Any? = null, compute: (Snapshot) -> T): T? {
    if (snapshot.rowCount <= INLINE_ROWS) return remember(snapshot, key) { compute(snapshot) }
    val state = produceState<T?>(null, snapshot, key) { value = withContext(Dispatchers.Default) { compute(snapshot) } }
    return state.value
}

/** The whole database snapshot; collection stops while the app is in the background. */
@Composable
fun rememberSnapshot(): State<Snapshot> = LocalContainer.current.repo.snapshot.collectAsStateWithLifecycle()

@Composable
fun rememberRepo(): Repository = LocalContainer.current.repo

/**
 * Wall-clock time that ticks on every [intervalMs] boundary (the live clock and the pump timer).
 *
 * It only runs while the screen is RESUMED, so a pump left running in the background costs no CPU
 * wake-ups, and it is re-anchored on every resume ([AnchoredClock]). With [enabled] = false (for a
 * paused timer, say) it just holds the current time and never wakes up.
 */
@Composable
fun rememberNow(intervalMs: Long = 1000L, enabled: Boolean = true): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), intervalMs, enabled, lifecycle) {
        if (!enabled) {
            value = System.currentTimeMillis()
            return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val clock = AnchoredClock(System::currentTimeMillis, SystemClock::elapsedRealtime)
            while (true) {
                val now = clock.now()
                value = now
                delay(AnchoredClock.delayToNextTick(now, intervalMs))
            }
        }
    }
}

/** Today as an epoch day. Only changes at midnight, so reading it does not recompose a screen every minute. */
@Composable
fun rememberToday(): State<Long> {
    val minute = rememberNow(60_000L)
    return remember { derivedStateOf { DateFmt.epochDay(minute.value) } }
}

/**
 * The pump timer text. The clock is read inside this function, so only this one Text is redrawn
 * every second, not the card around it. A paused timer does not tick at all.
 */
@Composable
fun SessionClockText(session: PumpSession, style: TextStyle, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    val now by rememberNow(1000L, enabled = session.status == SessionStatus.RUNNING)
    Text(
        TimeCalc.clock(session.runningMs(now)),
        style = style.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold,
        color = LocalGlassColors.current.content, textAlign = textAlign, modifier = modifier,
    )
}

/** The Dashboard clock; same isolation as [SessionClockText]. */
@Composable
fun WallClockText(style: TextStyle, modifier: Modifier = Modifier) {
    val now by rememberNow(1000L)
    Text(
        DateFmt.clockSeconds(now),
        style = style.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold,
        color = LocalGlassColors.current.content, modifier = modifier,
    )
}

/** The long date under the Dashboard clock; ticks once a minute and only repaints when the text changes. */
@Composable
fun WallDateText() {
    val minute by rememberNow(60_000L)
    MutedText(DateFmt.longDate(minute))
}

// ---- palette -----------------------------------------------------------------------------------------------

object Palette {
    val blue = Color(0xFF3B8BFF)
    val green = Color(0xFF2FCB8B)
    val orange = Color(0xFFFFA726)
    val red = Color(0xFFFF5C6C)
    val teal = Color(0xFF22C3D6)
    val violet = Color(0xFF8B7CFF)
}

// ---- text helpers --------------------------------------------------------------------------------------------

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), style = IosTypography.footnote, fontWeight = FontWeight.SemiBold,
        color = LocalGlassColors.current.secondaryContent, modifier = modifier.padding(start = 6.dp, top = 6.dp),
    )
}

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text, style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
        modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun DataRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified, bold: Boolean = false) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, style = IosTypography.body, color = LocalGlassColors.current.secondaryContent,
            modifier = Modifier.weight(1f),
        )
        Text(
            value, style = IosTypography.body, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (valueColor == Color.Unspecified) LocalGlassColors.current.content else valueColor,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, style = IosTypography.caption1, fontWeight = FontWeight.Bold, color = color,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

// ---- cards -------------------------------------------------------------------------------------------------------

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    spacing: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlasmioCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(padding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}

enum class TileKind { MONEY, DURATION, COUNT }

/** Animated glass stat card (counter animates to its value). [value] is paise, milliseconds or a plain count. */
@Composable
fun StatTile(
    label: String,
    value: Long,
    kind: TileKind,
    symbol: String,
    modifier: Modifier = Modifier,
    tint: Color = Palette.blue,
    redWhenNegative: Boolean = false,
) {
    val shown = rememberCountUp(value)
    val text = when (kind) {
        TileKind.MONEY -> Money.format(shown)
        TileKind.DURATION -> TimeCalc.short(shown)
        TileKind.COUNT -> shown.toString()
    }
    val valueColor = if (redWhenNegative && value < 0) Palette.red else LocalGlassColors.current.content
    GlasmioCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { SfIcon(symbol, null, size = 17.dp, tint = tint) }
                Spacer(Modifier.width(8.dp))
                Text(
                    label, style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text, style = IosTypography.title3, fontWeight = FontWeight.Bold, color = valueColor,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

data class TileData(
    val label: String, val value: Long, val kind: TileKind, val symbol: String,
    val tint: Color = Palette.blue, val redWhenNegative: Boolean = false,
)

/** Lays tiles out two per row inside a lazy list. */
fun LazyListScope.tileRows(keyPrefix: String, tiles: List<TileData>) {
    tiles.chunked(2).forEachIndexed { index, pair ->
        item(key = "$keyPrefix-$index") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { t ->
                    StatTile(t.label, t.value, t.kind, t.symbol, Modifier.weight(1f), t.tint, t.redWhenNegative)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun Avatar(name: String, size: Dp = 56.dp) {
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val palette = listOf(Palette.blue, Palette.green, Palette.orange, Palette.teal, Palette.violet, Palette.red)
    val tint = palette[(name.hashCode() and 0x7fffffff) % palette.size]
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
        Text(initials, style = IosTypography.title3, fontWeight = FontWeight.Bold, color = tint)
    }
}

@Composable
fun EmptyState(symbol: String, title: String, text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Panel(padding = 28.dp, spacing = 12.dp) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SfIcon(symbol, null, size = 56.dp, tint = LocalGlassColors.current.accent)
        }
        Text(
            title, style = IosTypography.title3, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            color = LocalGlassColors.current.content, modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text, style = IosTypography.subheadline, textAlign = TextAlign.Center,
            color = LocalGlassColors.current.secondaryContent, modifier = Modifier.fillMaxWidth(),
        )
        if (actionLabel != null && onAction != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PrimaryButton(actionLabel, "plus", onAction) }
        }
    }
}

// ---- buttons -------------------------------------------------------------------------------------------------------

@Composable
fun PrimaryButton(
    text: String, symbol: String?, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, destructive: Boolean = false,
) {
    GlasmioButton(
        onClick = onClick, modifier = modifier, enabled = enabled, destructive = destructive,
        emphasis = GlassEmphasis.Prominent, size = GlasmioButtonSize.Large,
    ) {
        if (symbol != null) {
            SfIcon(symbol, null, size = 20.dp, tint = Color.White)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = IosTypography.headline, color = Color.White, maxLines = 1)
    }
}

@Composable
fun SoftButton(
    text: String, symbol: String?, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, destructive: Boolean = false,
) {
    GlasmioButton(
        onClick = onClick, modifier = modifier, enabled = enabled, destructive = destructive,
        size = GlasmioButtonSize.Medium,
    ) {
        val tint = if (destructive) LocalGlassColors.current.destructive else LocalGlassColors.current.content
        if (symbol != null) {
            SfIcon(symbol, null, size = 18.dp, tint = tint)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = IosTypography.subheadline, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
    }
}

// ---- form controls -----------------------------------------------------------------------------------------------

@Composable
fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalizeWords: Boolean = false,
    enabled: Boolean = true,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = IosTypography.footnote, fontWeight = FontWeight.SemiBold, color = LocalGlassColors.current.secondaryContent)
        GlasmioTextField(
            value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), placeholder = placeholder,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboard,
                capitalization = if (capitalizeWords) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            ),
        )
        if (error != null) Text(error, style = IosTypography.caption1, color = Palette.red)
    }
}

/** Keeps digits and one decimal point (commas are allowed while typing; Money.parse removes them). */
fun cleanDecimal(input: String): String {
    var seenDot = false
    return buildString {
        for (c in input) {
            when {
                c in '0'..'9' || c == ',' -> append(c)
                c == '.' && !seenDot -> { append(c); seenDot = true }
            }
        }
    }
}

@Composable
fun MoneyField(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = "0", error: String? = null,
) {
    FormField(label, value, { onChange(cleanDecimal(it)) }, modifier, placeholder, error, KeyboardType.Decimal)
}

@Composable
fun <T> PickerField(
    label: String, selected: T, items: List<T>, onSelected: (T) -> Unit,
    itemLabel: (T) -> String, modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = IosTypography.footnote, fontWeight = FontWeight.SemiBold, color = LocalGlassColors.current.secondaryContent)
        GlasmioPopUpButton(selected = selected, items = items, onSelected = onSelected, label = { itemLabel(it) })
    }
}

@Composable
fun <T> Segments(items: List<Pair<T, String>>, selected: T, onSelected: (T) -> Unit, modifier: Modifier = Modifier) {
    GlasmioSegmentedControl(items = items, selected = selected, onSelected = onSelected, modifier = modifier.fillMaxWidth())
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = IosTypography.body, color = LocalGlassColors.current.content)
            if (subtitle != null) MutedText(subtitle)
        }
        io.github.neoruaa.glasmio.ui.GlasmioSwitch(checked = checked, onCheckedChange = onChange)
    }
}

// ---- sheets, dialogs and pickers -----------------------------------------------------------------------------------

/** Glass bottom sheet with a scrollable column body, used for every quick-entry form. */
@Composable
fun PumpSheet(visible: Boolean, title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    GlasmioBottomSheet(onDismissRequest = onDismiss, visible = visible, title = title) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = IosTypography.title3, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun ConfirmDialog(
    visible: Boolean, title: String, message: String, confirmLabel: String,
    onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false,
) {
    GlasmioAlertDialog(
        onDismissRequest = onDismiss, title = title, message = message, visible = visible,
        buttons = listOf(
            GlasmioAlertButtonSpec("Cancel", onDismiss, role = GlasmioAlertButtonRole.Cancel),
            GlasmioAlertButtonSpec(
                confirmLabel, onConfirm,
                role = if (destructive) GlasmioAlertButtonRole.Destructive else GlasmioAlertButtonRole.Default,
            ),
        ),
    )
}

/** Shows [message] (when not null) in an alert; used for validation and database errors. */
@Composable
fun NoticeDialog(message: String?, title: String = "Please check", onDismiss: () -> Unit) {
    var last by remember { mutableStateOf("") }
    if (message != null) last = message
    GlasmioAlertDialog(
        onDismissRequest = onDismiss, title = title, message = last, visible = message != null,
        buttons = listOf(GlasmioAlertButtonSpec("OK", onDismiss)),
    )
}

/** A tappable field showing a date/time; opens a wheel picker in a sheet. */
@Composable
fun DateTimeField(
    label: String, valueMs: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier,
    dateOnly: Boolean = false, maxMs: Long? = null,
) {
    var open by remember { mutableStateOf(false) }
    var draft by remember(open, valueMs) { mutableStateOf(DateFmt.toLocal(valueMs)) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = IosTypography.footnote, fontWeight = FontWeight.SemiBold, color = LocalGlassColors.current.secondaryContent)
        GlasmioButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), size = GlasmioButtonSize.Medium) {
            SfIcon(if (dateOnly) "calendar" else "calendar.badge.clock", null, size = 18.dp, tint = LocalGlassColors.current.content)
            Spacer(Modifier.width(8.dp))
            Text(
                if (dateOnly) DateFmt.date(valueMs) else DateFmt.dateTime(valueMs),
                style = IosTypography.body, color = LocalGlassColors.current.content, maxLines = 1,
            )
        }
    }
    GlasmioBottomSheet(onDismissRequest = { open = false }, visible = open, fitContent = true, title = label) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, style = IosTypography.title3, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
            GlasmioDatePicker(
                date = draft, onDateChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                mode = if (dateOnly) GlasmioDatePickerMode.Date else GlasmioDatePickerMode.DateAndTime,
                style = GlasmioDatePickerStyle.Wheels,
            )
            PrimaryButton("Done", "checkmark", {
                var ms = DateFmt.toMillis(draft)
                if (maxMs != null && ms > maxMs) ms = maxMs
                onChange(ms)
                open = false
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }
}
