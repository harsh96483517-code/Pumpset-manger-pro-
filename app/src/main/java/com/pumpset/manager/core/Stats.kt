package com.pumpset.manager.core

import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.Snapshot
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Totals of completed sessions. */
data class Totals(
    val sessions: Int = 0,
    val durationMs: Long = 0L,
    val gross: Long = 0L,
    val oil: Long = 0L,
    val other: Long = 0L,
    val net: Long = 0L,
) {
    operator fun plus(s: PumpSession) = Totals(
        sessions + 1, durationMs + s.accumulatedMs, gross + s.grossPaise,
        oil + s.oilDeductionPaise, other + s.otherDeductionPaise, net + s.netPaise,
    )
}

fun Iterable<PumpSession>.totals(): Totals = fold(Totals()) { acc, s -> acc + s }

/** Everything shown in a customer's profile header and in the customer directory. */
data class CustomerStats(
    val customer: Customer,
    val totals: Totals,
    val workingDays: Int,
    val received: Long,
    val customerExpenses: Long,
    val lastActivityAt: Long,
) {
    val pending: Long get() = Billing.balance(totals.net, received)
    /** Net earnings from this customer = net payable minus costs attributed to them. */
    val netEarnings: Long get() = totals.net - customerExpenses
}

object Stats {
    fun customerStats(snapshot: Snapshot, zone: ZoneId = ZoneId.systemDefault()): List<CustomerStats> {
        val sessionsBy = snapshot.completedSessions.groupBy { it.customerId }
        val paymentsBy = snapshot.payments.groupBy { it.customerId }
        val expensesBy = snapshot.expenses.filter { it.customerId != null }.groupBy { it.customerId }
        return snapshot.customers.map { c ->
            statsOf(c, sessionsBy[c.id].orEmpty(), paymentsBy[c.id].orEmpty(), expensesBy[c.id].orEmpty(), zone)
        }
    }

    /** One customer's figures; looks only at that customer's rows instead of building the list for everybody. */
    fun customerStats(snapshot: Snapshot, customerId: Long): CustomerStats? {
        val c = snapshot.customer(customerId) ?: return null
        return statsOf(
            c,
            snapshot.completedSessions.filter { it.customerId == customerId },
            snapshot.payments.filter { it.customerId == customerId },
            snapshot.expenses.filter { it.customerId == customerId },
            ZoneId.systemDefault(),
        )
    }

    private fun statsOf(
        c: Customer, sessions: List<PumpSession>, payments: List<Payment>, expenses: List<Expense>, zone: ZoneId,
    ): CustomerStats {
        val days = sessions.map { DateFmt.localDate(it.startAt, zone) }.toSet().size
        val last = maxOf(
            sessions.maxOfOrNull { it.endAt ?: it.startAt } ?: 0L,
            payments.maxOfOrNull { it.paidAt } ?: 0L,
            c.updatedAt,
        )
        return CustomerStats(
            customer = c,
            totals = sessions.totals(),
            workingDays = days,
            received = payments.sumOf { it.amountPaise },
            customerExpenses = expenses.sumOf { it.amountPaise },
            lastActivityAt = last,
        )
    }

    /** Paid amount of a bill = payments recorded against that bill (explicitly linked only). */
    fun billPaid(bill: Bill, payments: List<Payment>): Long =
        payments.filter { it.billId == bill.id }.sumOf { it.amountPaise }

    /**
     * Paid amount for every bill id. Payments linked to a bill count for that bill first; payments
     * not linked to any bill (and any excess of a linked one) settle the customer's oldest open
     * bills first. So a bill's paid/pending always agrees with the customer's account.
     */
    fun billPayments(snapshot: Snapshot): Map<Long, Long> {
        val result = HashMap<Long, Long>()
        val paymentsBy = snapshot.payments.groupBy { it.customerId }
        for ((customerId, bills) in snapshot.bills.groupBy { it.customerId }) {
            val ordered = bills.sortedWith(compareBy({ it.startAt }, { it.id }))
            val payments = paymentsBy[customerId].orEmpty()
            val linked = payments.filter { it.billId != null }.groupBy { it.billId }
            var pool = payments.filter { it.billId == null }.sumOf { it.amountPaise }
            for (b in ordered) {
                val own = linked[b.id].orEmpty().sumOf { it.amountPaise }
                val applied = minOf(own, b.netPaise.coerceAtLeast(0L))
                result[b.id] = applied
                pool += own - applied
            }
            for (b in ordered) {
                val due = b.netPaise.coerceAtLeast(0L) - result.getValue(b.id)
                if (due > 0L && pool > 0L) {
                    val take = minOf(due, pool)
                    result[b.id] = result.getValue(b.id) + take
                    pool -= take
                }
            }
        }
        return result
    }

    // ---------- Business figures ----------

    data class Business(
        val grossRevenue: Long,
        val businessExpenses: Long,
        val oilExpenses: Long,
        val netProfit: Long,
        val hours: Long,
        val sessions: Int,
    )

    /** Gross Revenue = service charges; Net Profit = Gross Revenue - Business Expenses (oil purchases + expenses). */
    fun business(snapshot: Snapshot, fromDay: Long, toDay: Long, zone: ZoneId = ZoneId.systemDefault()): Business {
        val sessions = snapshot.completedSessions.filter { DateFmt.epochDay(it.startAt, zone) in fromDay..toDay }
        val expenses = snapshot.expenses.filter { it.dateDay in fromDay..toDay }
        val oil = snapshot.oilPurchases.filter { it.purchaseDay in fromDay..toDay }
        val oilTotal = oil.sumOf { it.totalPaise } +
            expenses.filter { it.category == com.pumpset.manager.data.ExpenseCategory.OIL }.sumOf { it.amountPaise }
        val expenseTotal = expenses.sumOf { it.amountPaise } + oil.sumOf { it.totalPaise }
        val gross = sessions.sumOf { it.grossPaise }
        return Business(gross, expenseTotal, oilTotal, gross - expenseTotal, sessions.sumOf { it.accumulatedMs }, sessions.size)
    }

    fun today(snapshot: Snapshot, today: LocalDate = LocalDate.now()): Business =
        business(snapshot, today.toEpochDay(), today.toEpochDay())

    fun month(snapshot: Snapshot, month: YearMonth = YearMonth.now()): Business =
        business(snapshot, month.atDay(1).toEpochDay(), month.atEndOfMonth().toEpochDay())

    /** Sum of positive customer balances only (advances are not pending money). */
    fun totalPending(stats: List<CustomerStats>): Long = stats.sumOf { it.pending.coerceAtLeast(0L) }

    // ---------- Chart series ----------

    data class Point(val label: String, val value: Long, val second: Long = 0L)

    /** Gross earnings for each of the last [days] days (oldest first). */
    fun dailyEarnings(snapshot: Snapshot, days: Int = 7, today: LocalDate = LocalDate.now()): List<Point> =
        (days - 1 downTo 0).map { back ->
            val day = today.minusDays(back.toLong())
            Point(day.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, business(snapshot, day.toEpochDay(), day.toEpochDay()).grossRevenue)
        }

    fun monthlyEarnings(snapshot: Snapshot, months: Int = 6, now: YearMonth = YearMonth.now()): List<Point> =
        (months - 1 downTo 0).map { back ->
            val m = now.minusMonths(back.toLong())
            Point(m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                business(snapshot, m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay()).grossRevenue)
        }

    fun monthlyOilExpenses(snapshot: Snapshot, months: Int = 6, now: YearMonth = YearMonth.now()): List<Point> =
        (months - 1 downTo 0).map { back ->
            val m = now.minusMonths(back.toLong())
            Point(m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                business(snapshot, m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay()).oilExpenses)
        }

    /** Revenue (value) against business expenses (second) per month. */
    fun profitAndLoss(snapshot: Snapshot, months: Int = 6, now: YearMonth = YearMonth.now()): List<Point> =
        (months - 1 downTo 0).map { back ->
            val m = now.minusMonths(back.toLong())
            val b = business(snapshot, m.atDay(1).toEpochDay(), m.atEndOfMonth().toEpochDay())
            Point(m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, b.grossRevenue, b.businessExpenses)
        }

    fun customerEarnings(stats: List<CustomerStats>, top: Int = 5): List<Point> =
        stats.filter { it.totals.gross > 0 }.sortedByDescending { it.totals.gross }.take(top)
            .map { Point(it.customer.name, it.totals.gross) }

    // ---------- Oil stock ----------

    data class OilStock(val purchasedMl: Long, val usedMl: Long, val totalSpentPaise: Long, val openingMl: Long) {
        val remainingMl: Long get() = openingMl + purchasedMl - usedMl
    }

    fun oilStock(snapshot: Snapshot): OilStock = OilStock(
        purchasedMl = snapshot.oilPurchases.sumOf { it.quantityMl },
        usedMl = snapshot.completedSessions.sumOf { it.oilMl },
        totalSpentPaise = snapshot.oilPurchases.sumOf { it.totalPaise },
        openingMl = snapshot.settings.openingStockMl,
    )
}
