package com.pumpset.manager.core

import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.Snapshot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class ReportKind(val label: String, val symbol: String) {
    DAILY("Daily", "sun.max"),
    WEEKLY("Weekly", "calendar"),
    MONTHLY("Monthly", "calendar.badge.clock"),
    YEARLY("Yearly", "calendar.circle"),
    CUSTOMER("Customer-wise", "person.2"),
    EXPENSE("Expenses", "fuelpump"),
    PAYMENT("Payments", "indianrupeesign.circle"),
    CUSTOM("Custom range", "slider.horizontal.3");
}

data class ReportTable(
    val title: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val footer: List<String>? = null,
)

data class Report(
    val kind: ReportKind,
    val title: String,
    val subtitle: String,
    val from: LocalDate,
    val to: LocalDate,
    val summary: List<Pair<String, String>>,
    val tables: List<ReportTable>,
) {
    val isEmpty: Boolean get() = tables.all { it.rows.isEmpty() }
}

object ReportEngine {

    /** The natural period of [kind] containing [anchor]. */
    fun rangeFor(kind: ReportKind, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (kind) {
        ReportKind.DAILY -> anchor to anchor
        ReportKind.WEEKLY -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
        ReportKind.MONTHLY, ReportKind.CUSTOMER, ReportKind.EXPENSE, ReportKind.PAYMENT ->
            YearMonth.from(anchor).let { it.atDay(1) to it.atEndOfMonth() }
        ReportKind.YEARLY -> LocalDate.of(anchor.year, 1, 1) to LocalDate.of(anchor.year, 12, 31)
        ReportKind.CUSTOM -> anchor to anchor
    }

    fun title(kind: ReportKind, from: LocalDate, to: LocalDate): String = when (kind) {
        ReportKind.DAILY -> "Daily report"
        ReportKind.WEEKLY -> "Weekly report"
        ReportKind.MONTHLY -> "Monthly report"
        ReportKind.YEARLY -> "Yearly report"
        ReportKind.CUSTOMER -> "Customer-wise report"
        ReportKind.EXPENSE -> "Expense report"
        ReportKind.PAYMENT -> "Payment report"
        ReportKind.CUSTOM -> "Report ${DateFmt.dayMonth(from)} - ${DateFmt.dayMonth(to)}"
    }

    fun periodText(from: LocalDate, to: LocalDate): String =
        if (from == to) DateFmt.date(from) else "${DateFmt.date(from)} to ${DateFmt.date(to)}"

    fun build(kind: ReportKind, from: LocalDate, to: LocalDate, snapshot: Snapshot, customerId: Long? = null): Report {
        val fromDay = from.toEpochDay()
        val toDay = to.toEpochDay()
        val zone = DateFmt.zone()
        val sessions = snapshot.completedSessions
            .filter { DateFmt.epochDay(it.startAt, zone) in fromDay..toDay && (customerId == null || it.customerId == customerId) }
            .sortedBy { it.startAt }
        val payments = snapshot.payments
            .filter { DateFmt.epochDay(it.paidAt, zone) in fromDay..toDay && (customerId == null || it.customerId == customerId) }
            .sortedBy { it.paidAt }
        val expenses = snapshot.expenses
            .filter { it.dateDay in fromDay..toDay && (customerId == null || it.customerId == customerId) }
            .sortedBy { it.dateDay }
        val oil = if (customerId == null) snapshot.oilPurchases.filter { it.purchaseDay in fromDay..toDay }.sortedBy { it.purchaseDay }
        else emptyList()
        fun name(id: Long) = snapshot.customer(id)?.name ?: "Deleted customer"

        val totals = sessions.totals()
        val received = payments.sumOf { it.amountPaise }
        val expenseTotal = expenses.sumOf { it.amountPaise } + oil.sumOf { it.totalPaise }
        val summary = listOf(
            "Pump sessions" to totals.sessions.toString(),
            "Running time" to TimeCalc.human(totals.durationMs),
            "Gross revenue" to Money.format(totals.gross),
            "Oil + other deductions" to Money.format(totals.oil + totals.other),
            "Net payable" to Money.format(totals.net),
            "Payments received" to Money.format(received),
            "Business expenses" to Money.format(expenseTotal),
            "Net profit" to Money.format(totals.gross - expenseTotal),
        )

        val tables = ArrayList<ReportTable>()
        fun sessionsTable(title: String) = ReportTable(
            title, listOf("Date", "Customer", "Start", "End", "Time", "Gross", "Deductions", "Net"),
            sessions.map { s ->
                listOf(DateFmt.date(s.startAt), name(s.customerId), DateFmt.time(s.startAt),
                    DateFmt.time(s.endAt ?: s.startAt), TimeCalc.short(s.accumulatedMs), Money.format(s.grossPaise),
                    Money.format(s.oilDeductionPaise + s.otherDeductionPaise), Money.format(s.netPaise))
            },
            if (sessions.isEmpty()) null else listOf("Total", "", "", "", TimeCalc.short(totals.durationMs),
                Money.format(totals.gross), Money.format(totals.oil + totals.other), Money.format(totals.net)),
        )
        fun paymentsTable(title: String) = ReportTable(
            title, listOf("Date", "Customer", "Method", "Note", "Amount"),
            payments.map { p -> listOf(DateFmt.dateTime(p.paidAt), name(p.customerId), p.method.label, p.note, Money.format(p.amountPaise)) },
            if (payments.isEmpty()) null else listOf("Total", "", "", "", Money.format(received)),
        )
        fun customerTable(title: String): ReportTable {
            val rows = snapshot.customers
                .filter { customerId == null || it.id == customerId }
                .map { c -> customerRow(c, sessions.filter { it.customerId == c.id }, payments.filter { it.customerId == c.id }) }
                .filter { it.sessions > 0 || it.received > 0 }
                .sortedByDescending { it.gross }
            return ReportTable(
                title, listOf("Customer", "Village", "Sessions", "Hours", "Gross", "Net", "Received", "Balance"),
                rows.map { r ->
                    listOf(r.customer.name, r.customer.village, r.sessions.toString(), TimeCalc.short(r.durationMs),
                        Money.format(r.gross), Money.format(r.net), Money.format(r.received), Money.format(r.net - r.received))
                },
                if (rows.isEmpty()) null else listOf("Total", "", rows.sumOf { it.sessions }.toString(),
                    TimeCalc.short(rows.sumOf { it.durationMs }), Money.format(rows.sumOf { it.gross }),
                    Money.format(rows.sumOf { it.net }), Money.format(rows.sumOf { it.received }),
                    Money.format(rows.sumOf { it.net - it.received })),
            )
        }
        fun dayWise(title: String): ReportTable {
            val days = ChronoUnit.DAYS.between(from, to).toInt() + 1
            val rows = (0 until days).map { from.plusDays(it.toLong()) }.mapNotNull { day ->
                val ds = sessions.filter { DateFmt.epochDay(it.startAt, zone) == day.toEpochDay() }
                val dp = payments.filter { DateFmt.epochDay(it.paidAt, zone) == day.toEpochDay() }
                val de = expenses.filter { it.dateDay == day.toEpochDay() }.sumOf { it.amountPaise } +
                    oil.filter { it.purchaseDay == day.toEpochDay() }.sumOf { it.totalPaise }
                if (ds.isEmpty() && dp.isEmpty() && de == 0L) null else {
                    val t = ds.totals()
                    listOf(DateFmt.weekday(day), t.sessions.toString(), TimeCalc.short(t.durationMs), Money.format(t.gross),
                        Money.format(t.net), Money.format(dp.sumOf { it.amountPaise }), Money.format(de))
                }
            }
            return ReportTable(title, listOf("Day", "Sessions", "Hours", "Gross", "Net", "Received", "Expenses"), rows,
                if (rows.isEmpty()) null else listOf("Total", totals.sessions.toString(), TimeCalc.short(totals.durationMs),
                    Money.format(totals.gross), Money.format(totals.net), Money.format(received), Money.format(expenseTotal)))
        }
        fun monthWise(title: String): ReportTable {
            val months = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(to) }.toList()
            val rows = months.mapNotNull { m ->
                val a = m.atDay(1).toEpochDay()
                val b = m.atEndOfMonth().toEpochDay()
                val ms = sessions.filter { DateFmt.epochDay(it.startAt, zone) in a..b }
                val mp = payments.filter { DateFmt.epochDay(it.paidAt, zone) in a..b }
                val me = expenses.filter { it.dateDay in a..b }.sumOf { it.amountPaise } +
                    oil.filter { it.purchaseDay in a..b }.sumOf { it.totalPaise }
                if (ms.isEmpty() && mp.isEmpty() && me == 0L) null else {
                    val t = ms.totals()
                    listOf(DateFmt.monthYear(m.atDay(1)), t.sessions.toString(), TimeCalc.short(t.durationMs), Money.format(t.gross),
                        Money.format(t.net), Money.format(mp.sumOf { it.amountPaise }), Money.format(me))
                }
            }
            return ReportTable(title, listOf("Month", "Sessions", "Hours", "Gross", "Net", "Received", "Expenses"), rows,
                if (rows.isEmpty()) null else listOf("Total", totals.sessions.toString(), TimeCalc.short(totals.durationMs),
                    Money.format(totals.gross), Money.format(totals.net), Money.format(received), Money.format(expenseTotal)))
        }
        fun expensesTable(title: String) = ReportTable(
            title, listOf("Date", "Item", "Category", "For", "Amount"),
            expenses.map { e ->
                listOf(DateFmt.dateFromEpochDay(e.dateDay), e.title, e.category.label,
                    if (e.scope == ExpenseScope.CUSTOMER && e.customerId != null) name(e.customerId) else "Business",
                    Money.format(e.amountPaise))
            },
            if (expenses.isEmpty()) null else listOf("Total", "", "", "", Money.format(expenses.sumOf { it.amountPaise })),
        )
        fun oilTable(title: String) = ReportTable(
            title, listOf("Date", "Oil type", "Litres", "Rate / L", "Shop", "Total"),
            oil.map { o ->
                listOf(DateFmt.dateFromEpochDay(o.purchaseDay), o.oilType, Litres.format(o.quantityMl),
                    Money.format(o.pricePerLitrePaise), o.shop, Money.format(o.totalPaise))
            },
            if (oil.isEmpty()) null else listOf("Total", "", Litres.format(oil.sumOf { it.quantityMl }), "", "",
                Money.format(oil.sumOf { it.totalPaise })),
        )

        when (kind) {
            ReportKind.DAILY -> {
                tables += sessionsTable("Pump sessions")
                tables += paymentsTable("Payments received")
                if (expenses.isNotEmpty()) tables += expensesTable("Expenses")
                if (oil.isNotEmpty()) tables += oilTable("Oil purchases")
            }
            ReportKind.WEEKLY, ReportKind.MONTHLY -> {
                tables += dayWise("Day-wise summary")
                tables += customerTable("Customer-wise summary")
            }
            ReportKind.YEARLY -> {
                tables += monthWise("Month-wise summary")
                tables += customerTable("Customer-wise summary")
            }
            ReportKind.CUSTOMER -> {
                tables += customerTable("Customer-wise summary")
                if (customerId != null) {
                    tables += sessionsTable("Pump sessions")
                    tables += paymentsTable("Payments received")
                }
            }
            ReportKind.EXPENSE -> {
                tables += expensesTable("Expenses")
                tables += oilTable("Oil purchases")
                val byCategory = expenses.groupBy { it.category }
                    .map { (c, list) -> listOf(c.label, Money.format(list.sumOf { it.amountPaise })) } +
                    (if (oil.isEmpty()) emptyList() else listOf(listOf("Oil purchases", Money.format(oil.sumOf { it.totalPaise }))))
                tables += ReportTable("By category", listOf("Category", "Amount"), byCategory,
                    if (byCategory.isEmpty()) null else listOf("Total", Money.format(expenseTotal)))
            }
            ReportKind.PAYMENT -> {
                tables += paymentsTable("Payments received")
                val byMethod = payments.groupBy { it.method }
                    .map { (m, list) -> listOf(m.label, list.size.toString(), Money.format(list.sumOf { it.amountPaise })) }
                tables += ReportTable("By payment method", listOf("Method", "Count", "Amount"), byMethod,
                    if (byMethod.isEmpty()) null else listOf("Total", payments.size.toString(), Money.format(received)))
            }
            ReportKind.CUSTOM -> {
                val span = ChronoUnit.DAYS.between(from, to)
                if (span == 0L) {
                    tables += sessionsTable("Pump sessions")
                    tables += paymentsTable("Payments received")
                } else {
                    tables += if (span <= 92) dayWise("Day-wise summary") else monthWise("Month-wise summary")
                    tables += customerTable("Customer-wise summary")
                }
                if (expenses.isNotEmpty()) tables += expensesTable("Expenses")
                if (oil.isNotEmpty()) tables += oilTable("Oil purchases")
            }
        }

        val customerName = customerId?.let { name(it) }
        return Report(
            kind = kind,
            title = title(kind, from, to) + (customerName?.let { " - $it" } ?: ""),
            subtitle = periodText(from, to),
            from = from, to = to, summary = summary, tables = tables,
        )
    }

    private data class Row(val customer: Customer, val sessions: Int, val durationMs: Long, val gross: Long, val net: Long, val received: Long)

    private fun customerRow(
        c: Customer,
        sessions: List<com.pumpset.manager.data.PumpSession>,
        payments: List<com.pumpset.manager.data.Payment>,
    ): Row {
        val t = sessions.totals()
        return Row(c, t.sessions, t.durationMs, t.gross, t.net, payments.sumOf { it.amountPaise })
    }
}

/** RFC-4180 style CSV writing for reports and data exports. */
object Csv {
    fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + value.replace("\"", "\"\"") + "\"" else value

    fun line(cells: List<String>): String = cells.joinToString(",") { escape(it) }

    fun table(columns: List<String>, rows: List<List<String>>): String =
        (listOf(line(columns)) + rows.map { line(it) }).joinToString("\r\n") + "\r\n"

    /** A whole report: title, period, summary, then each table separated by a blank line. */
    fun report(report: Report): String = buildString {
        append(line(listOf(report.title))).append("\r\n")
        append(line(listOf("Period", report.subtitle))).append("\r\n\r\n")
        append(line(listOf("Summary", "Value"))).append("\r\n")
        report.summary.forEach { append(line(listOf(it.first, it.second))).append("\r\n") }
        report.tables.forEach { t ->
            append("\r\n").append(line(listOf(t.title))).append("\r\n")
            append(line(t.columns)).append("\r\n")
            t.rows.forEach { append(line(it)).append("\r\n") }
            t.footer?.let { append(line(it)).append("\r\n") }
        }
    }
}
