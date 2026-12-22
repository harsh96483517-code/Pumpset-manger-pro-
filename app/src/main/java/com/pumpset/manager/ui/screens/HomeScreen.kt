package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.BarChart
import com.pumpset.manager.ui.ChartCard
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.HBarChart
import com.pumpset.manager.ui.LineChart
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.StatusPill
import com.pumpset.manager.ui.TileData
import com.pumpset.manager.ui.TileKind
import com.pumpset.manager.ui.ToolbarIcon
import com.pumpset.manager.ui.rememberNow
import com.pumpset.manager.ui.rememberSnapshot
import com.pumpset.manager.ui.tileRows
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import java.time.LocalDate

@Composable
fun HomeScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val minuteTick by rememberNow(60_000L)
    val today = DateFmt.epochDay(minuteTick)
    val stats = remember(snapshot) { Stats.customerStats(snapshot) }
    val day = remember(snapshot, today) { Stats.today(snapshot, LocalDate.ofEpochDay(today)) }
    val month = remember(snapshot, today) { Stats.month(snapshot, java.time.YearMonth.from(LocalDate.ofEpochDay(today))) }
    val daily = remember(snapshot, today) { Stats.dailyEarnings(snapshot, 7, LocalDate.ofEpochDay(today)) }
    val monthly = remember(snapshot, today) { Stats.monthlyEarnings(snapshot, 6, java.time.YearMonth.from(LocalDate.ofEpochDay(today))) }
    val oil = remember(snapshot, today) { Stats.monthlyOilExpenses(snapshot, 6, java.time.YearMonth.from(LocalDate.ofEpochDay(today))) }
    val profit = remember(snapshot, today) {
        Stats.profitAndLoss(snapshot, 6, java.time.YearMonth.from(LocalDate.ofEpochDay(today)))
            .map { Stats.Point(it.label, it.value - it.second) }
    }
    val top = remember(stats) { Stats.customerEarnings(stats, 5) }
    val empty = snapshot.customers.isEmpty()
    val owner = snapshot.owner

    PumpPage(
        bg = if (empty) Bg.EMPTY_STATE else Bg.DASHBOARD,
        title = "Dashboard",
        subtitle = owner.businessName.ifBlank { "PumpSet Services" },
        bottomPadding = bottomPad,
        actions = { ToolbarIcon("gearshape", "Settings") { nav.push(Routes.SETTINGS) } },
    ) {
        item(key = "clock") { LiveClockCard(owner.name) }

        snapshot.activeSession?.let { running ->
            item(key = "running") {
                RunningBanner(running, snapshot.customer(running.customerId)?.name ?: "Customer") {
                    nav.switchTab(Routes.TIMER)
                }
            }
        }

        if (empty) {
            item(key = "welcome") {
                EmptyState(
                    "person.crop.circle.badge.plus", "Welcome to PumpSet Manager Pro",
                    "Add your first customer to start timing the pump, making bills and tracking payments.",
                    "Add customer",
                ) { nav.push(Routes.CUSTOMER_FORM, "new") }
            }
        } else {
            item(key = "label-today") { SectionLabel("Today") }
            tileRows(
                "today",
                listOf(
                    TileData("Pump hours", day.hours, TileKind.DURATION, "clock", Palette.blue),
                    TileData("Revenue", day.grossRevenue, TileKind.MONEY, "indianrupeesign.circle", Palette.green),
                    TileData("Expenses", day.businessExpenses, TileKind.MONEY, "fuelpump", Palette.orange),
                    TileData("Net profit", day.netProfit, TileKind.MONEY, "chart.line.uptrend.xyaxis", Palette.teal, redWhenNegative = true),
                ),
            )
            item(key = "label-overall") { SectionLabel("Business") }
            tileRows(
                "overall",
                listOf(
                    TileData("Customers", snapshot.customers.size.toLong(), TileKind.COUNT, "person.2", Palette.violet),
                    TileData("Pending amount", Stats.totalPending(stats), TileKind.MONEY, "hourglass", Palette.red),
                    TileData("This month", month.grossRevenue, TileKind.MONEY, "calendar", Palette.blue),
                    TileData("Total sessions", snapshot.completedSessions.size.toLong(), TileKind.COUNT, "list.bullet.clipboard", Palette.green),
                ),
            )

            item(key = "label-charts") { SectionLabel("Charts") }
            item(key = "chart-daily") { ChartCard("Daily earnings", "Last 7 days") { BarChart(daily, positive = Palette.blue) } }
            item(key = "chart-monthly") { ChartCard("Monthly earnings", "Last 6 months") { BarChart(monthly, positive = Palette.green) } }
            item(key = "chart-oil") { ChartCard("Oil expenses", "Last 6 months") { LineChart(oil, color = Palette.orange) } }
            item(key = "chart-profit") { ChartCard("Profit and loss", "Revenue minus business expenses, per month") { BarChart(profit) } }
            item(key = "chart-customers") { ChartCard("Customer-wise earnings", "Top customers by service charges") { HBarChart(top) } }
        }

        item(key = "label-actions") { SectionLabel("Quick actions") }
        item(key = "actions") {
            Panel(spacing = 10.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Start pump", "play.fill", { nav.switchTab(Routes.TIMER) }, Modifier.weight(1f))
                    SoftButton("Add record", "square.and.pencil", {
                        if (empty) nav.push(Routes.CUSTOMER_FORM, "new") else nav.push(Routes.RECORD_FORM, "")
                    }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Time calculator", "plusminus", { nav.push(Routes.CALCULATOR, "") }, Modifier.weight(1f))
                    SoftButton("Add customer", "person.badge.plus", { nav.push(Routes.CUSTOMER_FORM, "new") }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Bills", "doc.text", { nav.push(Routes.BILLS, "") }, Modifier.weight(1f))
                    SoftButton("Payments", "banknote", { nav.push(Routes.PAYMENTS, "") }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LiveClockCard(ownerName: String) {
    val now: State<Long> = rememberNow(1000L)
    Panel {
        Text(
            if (ownerName.isBlank()) "Hello" else "Hello, ${ownerName.trim().substringBefore(' ')}",
            style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
        )
        Text(
            DateFmt.clockSeconds(now.value),
            style = IosTypography.title1.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content,
        )
        MutedText(DateFmt.longDate(now.value))
    }
}

@Composable
private fun RunningBanner(session: PumpSession, customerName: String, onClick: () -> Unit) {
    val now by rememberNow(1000L)
    val running = session.status == SessionStatus.RUNNING
    Panel(onClick = onClick, spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (running) "Pump is running" else "Pump is paused", style = IosTypography.footnote,
                    fontWeight = FontWeight.SemiBold, color = LocalGlassColors.current.secondaryContent,
                )
                Text(
                    customerName, style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, maxLines = 1,
                )
            }
            StatusPill(if (running) "RUNNING" else "PAUSED", if (running) Palette.green else Palette.orange)
        }
        Text(
            TimeCalc.clock(session.runningMs(now)),
            style = IosTypography.title1.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content,
        )
        MutedText("Started ${DateFmt.dateTime(session.startAt)}. Tap to open the timer.")
    }
}
