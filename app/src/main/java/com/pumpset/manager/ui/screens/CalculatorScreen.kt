package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.FinishRequest
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.CustomerPicker
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.DateTimeField
import com.pumpset.manager.ui.MoneyField
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.StatTile
import com.pumpset.manager.ui.TileKind
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors

/** Time calculator: start and end date/time (overnight and multi-day work), result cards, one-tap save to a customer. */
@Composable
fun CalculatorScreen(nav: Navigator, customerId: Long?, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val minute = 60_000L
    val nowMs = System.currentTimeMillis() / minute * minute
    var startMs by remember { mutableLongStateOf(nowMs - 60 * minute) }
    var endMs by remember { mutableLongStateOf(nowMs) }
    var picked by remember { mutableStateOf(customerId?.takeIf { snapshot.customer(it) != null } ?: snapshot.customers.firstOrNull()?.id) }
    val customer = snapshot.customer(picked)
    var rate by remember(picked) {
        mutableStateOf(Money.toInput(customer?.hourlyRatePaise ?: snapshot.settings.defaultRatePaise))
    }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val valid = endMs > startMs
    val duration = if (valid) endMs - startMs else 0L
    val ratePaise = Money.parse(rate)
    val amount = if (ratePaise != null) Billing.amountForDuration(duration, ratePaise, snapshot.settings.roundToRupee) else null

    PumpPage(
        bg = Bg.TIME_CALCULATOR, title = "Time Calculator",
        subtitle = "Works across midnight and several days",
        onBack = { nav.pop() }, bottomPadding = bottomPad,
        overlay = { NoticeDialog(notice) { notice = null } },
    ) {
        item(key = "inputs") {
            Panel(spacing = 12.dp) {
                DateTimeField("Start", startMs, { startMs = it })
                DateTimeField("End", endMs, { endMs = it })
                if (!valid) MutedText("The end must be after the start.")
            }
        }
        item(key = "result") {
            Panel(spacing = 4.dp, padding = 20.dp) {
                MutedText("Total time", Modifier.fillMaxWidth())
                Text(
                    if (valid) TimeCalc.human(duration) else "-",
                    style = IosTypography.title1, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                if (valid) {
                    MutedText(
                        String.format(java.util.Locale.ROOT, "%.2f hours", TimeCalc.decimalHours(duration)),
                        Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item(key = "tiles") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Duration", duration, TileKind.DURATION, "clock", Modifier.weight(1f), Palette.blue)
                StatTile("Total minutes", TimeCalc.totalMinutes(duration), TileKind.COUNT, "timer", Modifier.weight(1f), Palette.violet)
            }
        }
        item(key = "amount-label") { SectionLabel("Amount") }
        item(key = "amount") {
            Panel(spacing = 12.dp) {
                MoneyField("Rate per hour (\u20B9)", rate, { rate = it })
                DataRow("Gross amount", if (amount != null) Money.format(amount) else "-", bold = true, valueColor = Palette.green)
            }
        }
        item(key = "save") {
            Panel(spacing = 12.dp) {
                MutedText("Save this time as a pump record in a customer's profile. A bill is made with the oil deduction set for that customer.")
                CustomerPicker("Customer", snapshot.customers, picked, { picked = it })
                PrimaryButton("Save to customer profile", "square.and.arrow.down", {
                    val target = picked
                    when {
                        target == null -> notice = "Add a customer first."
                        !valid -> notice = "The end must be after the start."
                        ratePaise == null -> notice = "Enter the hourly rate."
                        else -> {
                            val c = snapshot.customer(target)
                            val mode = c?.oilMode ?: snapshot.settings.oilMode
                            val oilValue = c?.oilValuePaise ?: snapshot.settings.oilValuePaise
                            busy = true
                            scope.launchOp<Long>({ busy = false; notice = it }, { id -> nav.replaceTop(Routes.BILL, id) }) {
                                repo.finish(
                                    FinishRequest(
                                        customerId = target, sessionId = null, startAt = startMs, endAt = endMs,
                                        durationMs = duration, ratePaise = ratePaise, oilMode = mode,
                                        oilValuePaise = if (mode == com.pumpset.manager.data.OilMode.MANUAL) 0L else oilValue,
                                        otherDeductionPaise = 0L,
                                    ),
                                )
                            }
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !busy && snapshot.customers.isNotEmpty())
            }
        }
    }
}
