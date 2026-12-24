package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Phone
import com.pumpset.manager.core.ReportKind
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.export.Share
import com.pumpset.manager.ui.Avatar
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.Chip
import com.pumpset.manager.ui.ChipRow
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.ExpenseSheet
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PaymentSheet
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.TileData
import com.pumpset.manager.ui.TileKind
import com.pumpset.manager.ui.ToolbarIcon
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import com.pumpset.manager.ui.tileRows
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors

private val sections = listOf("Overview", "Pump History", "Payments", "Expenses", "Bills", "Reports")

@Composable
fun CustomerProfileScreen(nav: Navigator, customerId: Long, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val customer = snapshot.customer(customerId)
    if (customer == null) {
        LaunchedEffect(Unit) { nav.pop() }
        PumpPage(bg = Bg.CUSTOMER_PROFILE, title = "Customer", onBack = { nav.pop() }, bottomPadding = bottomPad) {}
        return
    }
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val stats = remember(snapshot, customerId) { Stats.customerStats(snapshot, customerId) }
    val billPaid = remember(snapshot) { Stats.billPayments(snapshot) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showPayment by remember { mutableStateOf(false) }
    var showExpense by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var deleteSession by remember { mutableStateOf<Long?>(null) }
    var deletePayment by remember { mutableStateOf<Long?>(null) }
    var deleteExpense by remember { mutableStateOf<Long?>(null) }
    val query = remember(customerId) { ReportQuery(ReportKind.MONTHLY, customerId) }
    // Only built while the Reports tab of the profile is open.
    val customerReport = rememberReport(query, snapshot, enabled = section !in 0..4)

    val sessions = remember(snapshot, customerId) {
        snapshot.completedSessions.filter { it.customerId == customerId }.sortedByDescending { it.startAt }
    }
    val payments = remember(snapshot, customerId) {
        snapshot.payments.filter { it.customerId == customerId }.sortedByDescending { it.paidAt }
    }
    val expenses = remember(snapshot, customerId) {
        snapshot.expenses.filter { it.customerId == customerId }.sortedByDescending { it.dateDay }
    }
    val bills = remember(snapshot, customerId) {
        snapshot.bills.filter { it.customerId == customerId }.sortedByDescending { it.startAt }
    }
    val pending = stats?.pending ?: 0L

    PumpPage(
        bg = Bg.CUSTOMER_PROFILE,
        title = customer.name,
        subtitle = listOf(customer.village, if (customer.mobile.isBlank()) "" else Phone.pretty(customer.mobile))
            .filter { it.isNotBlank() }.joinToString("  |  ").ifEmpty { null },
        onBack = { nav.pop() },
        bottomPadding = bottomPad,
        actions = { ToolbarIcon("pencil", "Edit customer") { nav.push(Routes.CUSTOMER_FORM, customer.id) } },
        overlay = {
            NoticeDialog(notice) { notice = null }
            PaymentSheet(
                visible = showPayment, onDismiss = { showPayment = false }, customers = snapshot.customers,
                fixedCustomerId = customer.id, billId = null, suggestedPaise = pending.coerceAtLeast(0L),
            )
            ExpenseSheet(
                visible = showExpense, editing = editingExpense, customers = snapshot.customers,
                fixedCustomerId = customer.id, onDismiss = { showExpense = false },
            )
            ConfirmDialog(
                visible = deleteSession != null, title = "Delete pump record?",
                message = "The record and its bill will be deleted. Payments stay on the customer's account.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deleteSession
                    deleteSession = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deleteSession(id) }
                },
                onDismiss = { deleteSession = null },
            )
            ConfirmDialog(
                visible = deletePayment != null, title = "Delete payment?",
                message = "The payment will be removed and the pending balance will go up.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deletePayment
                    deletePayment = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deletePayment(id) }
                },
                onDismiss = { deletePayment = null },
            )
            ConfirmDialog(
                visible = deleteExpense != null, title = "Delete expense?", message = "This expense will be removed.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deleteExpense
                    deleteExpense = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deleteExpense(id) }
                },
                onDismiss = { deleteExpense = null },
            )
        },
    ) {
        item(key = "header") {
            Panel(spacing = 12.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(customer.name, 64.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(
                            customer.name, style = IosTypography.title3, fontWeight = FontWeight.Bold,
                            color = LocalGlassColors.current.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        MutedText(customer.village.ifBlank { "Village not set" })
                        MutedText(if (customer.mobile.isBlank()) "Mobile not set" else Phone.pretty(customer.mobile))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Edit", "pencil", { nav.push(Routes.CUSTOMER_FORM, customer.id) }, Modifier.weight(1f))
                    SoftButton("Call", "phone", {
                        if (!Share.dial(context, customer.mobile)) notice = "This customer has no valid mobile number."
                    }, Modifier.weight(1f), enabled = customer.mobile.isNotBlank())
                    SoftButton("WhatsApp", "message", {
                        val text = "Hello ${customer.name}, " + if (pending > 0) "your pending balance is ${Money.format(pending)}." else "thank you."
                        if (!Share.openWhatsAppChat(context, customer.mobile, text)) notice = "WhatsApp could not be opened for this number."
                    }, Modifier.weight(1f), enabled = customer.mobile.isNotBlank())
                }
            }
        }

        stats?.let { s ->
            tileRows(
                "stats",
                listOf(
                    TileData("Total hours", s.totals.durationMs, TileKind.DURATION, "clock", Palette.blue),
                    TileData("Working days", s.workingDays.toLong(), TileKind.COUNT, "calendar", Palette.violet),
                    TileData("Service charges", s.totals.gross, TileKind.MONEY, "indianrupeesign.circle", Palette.green),
                    TileData("Payments received", s.received, TileKind.MONEY, "banknote", Palette.teal),
                    TileData("Oil deductions", s.totals.oil, TileKind.MONEY, "drop", Palette.orange),
                    TileData("Pending balance", s.pending, TileKind.MONEY, "hourglass", Palette.red),
                    TileData("Net earnings", s.netEarnings, TileKind.MONEY, "chart.line.uptrend.xyaxis", Palette.green, redWhenNegative = true),
                ),
            )
        }

        item(key = "sections") {
            ChipRow { sections.forEachIndexed { i, name -> Chip(name, section == i) { section = i } } }
        }

        when (section) {
            0 -> overviewSection(
                customer, snapshot.settings.defaultRatePaise, snapshot.settings.oilMode, sessions.take(3), pending,
                onStart = {
                    scope.launchOp<Long>({ notice = it }, { nav.switchTab(Routes.TIMER) }) {
                        repo.startSession(customer.id, System.currentTimeMillis())
                    }
                },
                onAddRecord = { nav.push(Routes.RECORD_FORM, customer.id) },
                onAddPayment = { showPayment = true },
                running = snapshot.activeSession?.takeIf { it.customerId == customer.id }?.status,
                onOpenTimer = { nav.switchTab(Routes.TIMER) },
                billNoOf = { id -> bills.firstOrNull { it.sessionId == id }?.billNo },
                onOpenBill = { id -> bills.firstOrNull { it.sessionId == id }?.let { nav.push(Routes.BILL, it.id) } },
            )
            1 -> {
                if (sessions.isEmpty()) item(key = "h-empty") {
                    EmptyState("clock.arrow.circlepath", "No pump records", "Start the pump or add a record to build this history.", "Add record") {
                        nav.push(Routes.RECORD_FORM, customer.id)
                    }
                }
                items(sessions.size, key = { "h-${sessions[it].id}" }) { i ->
                    val s = sessions[i]
                    val bill = bills.firstOrNull { it.sessionId == s.id }
                    SessionCard(s, null, bill?.billNo, bill?.let { b -> { nav.push(Routes.BILL, b.id) } }, { deleteSession = s.id })
                }
            }
            2 -> {
                item(key = "p-add") { PrimaryButton("Add payment", "plus", { showPayment = true }, Modifier.fillMaxWidth()) }
                if (payments.isEmpty()) item(key = "p-empty") {
                    EmptyState("banknote", "No payments yet", "Payments you receive from this customer are listed here.")
                }
                items(payments.size, key = { "p-${payments[it].id}" }) { i ->
                    val p = payments[i]
                    PaymentCard(p, null, snapshot.bill(p.billId)?.billNo, { deletePayment = p.id })
                }
            }
            3 -> {
                item(key = "e-add") {
                    PrimaryButton("Add expense", "plus", { editingExpense = null; showExpense = true }, Modifier.fillMaxWidth())
                }
                if (expenses.isEmpty()) item(key = "e-empty") {
                    EmptyState("fuelpump", "No expenses", "Costs that belong only to this customer are listed here.")
                }
                items(expenses.size, key = { "e-${expenses[it].id}" }) { i ->
                    val e = expenses[i]
                    ExpenseCard(e, null, { editingExpense = e; showExpense = true }, { deleteExpense = e.id })
                }
            }
            4 -> {
                if (bills.isEmpty()) item(key = "b-empty") {
                    EmptyState("doc.text", "No bills yet", "A bill is made automatically every time a pump run is saved.")
                }
                items(bills.size, key = { "b-${bills[it].id}" }) { i ->
                    val b = bills[i]
                    BillCard(b, null, billPaid[b.id] ?: 0L) { nav.push(Routes.BILL, b.id) }
                }
            }
            else -> {
                reportControls(
                    query, snapshot,
                    listOf(ReportKind.WEEKLY, ReportKind.MONTHLY, ReportKind.YEARLY, ReportKind.CUSTOM, ReportKind.PAYMENT, ReportKind.EXPENSE),
                    showCustomerFilter = false,
                )
                if (customerReport != null) reportContent(customerReport, snapshot.owner, "cust")
            }
        }
    }
}

private fun LazyListScope.overviewSection(
    customer: Customer,
    defaultRate: Long,
    defaultOil: OilMode,
    recent: List<com.pumpset.manager.data.PumpSession>,
    pending: Long,
    onStart: () -> Unit,
    onAddRecord: () -> Unit,
    onAddPayment: () -> Unit,
    running: SessionStatus?,
    onOpenTimer: () -> Unit,
    billNoOf: (Long) -> String?,
    onOpenBill: (Long) -> Unit,
) {
    item(key = "o-actions") {
        Panel(spacing = 10.dp) {
            if (running != null) {
                MutedText("This customer's pump is ${if (running == SessionStatus.RUNNING) "running" else "paused"} now.")
                PrimaryButton("Open timer", "clock", onOpenTimer, Modifier.fillMaxWidth())
            } else {
                PrimaryButton("Start pump", "play.fill", onStart, Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Add record", "square.and.pencil", onAddRecord, Modifier.weight(1f))
                SoftButton("Add payment", "banknote", onAddPayment, Modifier.weight(1f))
            }
        }
    }
    item(key = "o-details") {
        Panel(spacing = 8.dp) {
            DataRow("Hourly rate", Money.format(customer.hourlyRatePaise ?: defaultRate) + if (customer.hourlyRatePaise == null) " (default)" else "")
            DataRow("Oil deduction", (customer.oilMode ?: defaultOil).label + if (customer.oilMode == null) " (default)" else "")
            DataRow(
                "Balance", if (pending < 0) Money.format(-pending) + " advance" else Money.format(pending),
                bold = true, valueColor = if (pending > 0) Palette.red else Palette.green,
            )
            if (customer.address.isNotBlank()) DataRow("Address", customer.address)
            if (customer.notes.isNotBlank()) DataRow("Notes", customer.notes)
            DataRow("Added on", DateFmt.date(customer.createdAt))
        }
    }
    if (recent.isNotEmpty()) {
        item(key = "o-recent-label") { SectionLabel("Recent work") }
        items(recent.size, key = { "o-${recent[it].id}" }) { i ->
            val s = recent[i]
            Panel(onClick = if (billNoOf(s.id) != null) ({ onOpenBill(s.id) }) else null, spacing = 4.dp) {
                DataRow(DateFmt.date(s.startAt), Money.format(s.netPaise), bold = true)
                MutedText("${DateFmt.time(s.startAt)} - ${DateFmt.time(s.endAt ?: s.startAt)}  |  ${TimeCalc.short(s.accumulatedMs)}  |  ${billNoOf(s.id) ?: ""}")
            }
        }
    }
}
