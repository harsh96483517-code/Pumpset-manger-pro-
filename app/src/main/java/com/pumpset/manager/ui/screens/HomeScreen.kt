package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.pumpset.manager.data.Snapshot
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
import com.pumpset.manager.ui.SessionClockText
import com.pumpset.manager.ui.WallClockText
import com.pumpset.manager.ui.WallDateText
import com.pumpset.manager.ui.rememberDerived
import com.pumpset.manager.ui.rememberToday
import com.pumpset.manager.ui.rememberSnapshot
import com.pumpset.manager.ui.tileRows
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import java.time.LocalDate

@Composable
fun HomeScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val today by rememberToday()
    val figures = rememberDerived(snapshot, today) { HomeFigures(it, LocalDate.ofEpochDay(today)) }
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
        } else if (figures != null) {
            val day = figures.day
            val month = figures.month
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
                    TileData("Pending amount", Stats.totalPending(figures.stats), TileKind.MONEY, "hourglass", Palette.red),
                    TileData("This month", month.grossRevenue, TileKind.MONEY, "calendar", Palette.blue),
                    TileData("Total sessions", snapshot.completedSessions.size.toLong(), TileKind.COUNT, "list.bullet.clipboard", Palette.green),
                ),
            )

            item(key = "label-charts") { SectionLabel("Charts") }
            item(key = "chart-daily") { ChartCard("Daily earnings", "Last 7 days") { BarChart(figures.daily, positive = Palette.blue) } }
            item(key = "chart-monthly") { ChartCard("Monthly earnings", "Last 6 months") { BarChart(figures.monthly, positive = Palette.green) } }
            item(key = "chart-oil") { ChartCard("Oil expenses", "Last 6 months") { LineChart(figures.oil, color = Palette.orange) } }
            item(key = "chart-profit") { ChartCard("Profit and loss", "Revenue minus business expenses, per month") { BarChart(figures.profit) } }
            item(key = "chart-customers") { ChartCard("Customer-wise earnings", "Top customers by service charges") { HBarChart(figures.top) } }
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

/** Everything the Dashboard's tiles and charts show, worked out together from one snapshot. */
private class HomeFigures(snapshot: Snapshot, date: LocalDate) {
    private val monthOf = java.time.YearMonth.from(date)
    val stats = Stats.customerStats(snapshot)
    val day = Stats.today(snapshot, date)
    val month = Stats.month(snapshot, monthOf)
    val daily = Stats.dailyEarnings(snapshot, 7, date)
    val monthly = Stats.monthlyEarnings(snapshot, 6, monthOf)
    val oil = Stats.monthlyOilExpenses(snapshot, 6, monthOf)
    val profit = Stats.profitAndLoss(snapshot, 6, monthOf).map { Stats.Point(it.label, it.value - it.second) }
    val top = Stats.customerEarnings(stats, 5)
}

@Composable
private fun LiveClockCard(ownerName: String) {
    // The card itself never reads the clock; WallClockText / WallDateText do, so only they recompose.
    Panel {
        Text(
            if (ownerName.isBlank()) "Hello" else "Hello, ${ownerName.trim().substringBefore(' ')}",
            style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
        )
        WallClockText(IosTypography.title1)
        WallDateText()
    }
}

@Composable
private fun RunningBanner(session: PumpSession, customerName: String, onClick: () -> Unit) {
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
        SessionClockText(session, IosTypography.title1)
        MutedText("Started ${DateFmt.dateTime(session.startAt)}. Tap to open the timer.")
    }
}
