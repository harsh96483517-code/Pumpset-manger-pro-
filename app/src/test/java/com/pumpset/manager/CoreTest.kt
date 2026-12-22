package com.pumpset.manager

import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.Csv
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.ReportEngine
import com.pumpset.manager.core.ReportKind
import com.pumpset.manager.core.SessionAmounts
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.AppSettings
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseCategory
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PaymentMethod
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class CoreTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun hours(h: Int, m: Int = 0, s: Int = 0) = ((h * 3600L) + m * 60L + s) * 1000L

    @Test fun specExampleBill() {
        // Running time 5h30m, rate 150/h => gross 825, oil 100, other 25, net 700, received 500, remaining 200
        val amounts = Billing.compute(hours(5, 30), 15_000L, OilMode.CUSTOMER, 10_000L, 2_500L, true)
        assertEquals(82_500L, amounts.grossPaise)
        assertEquals(10_000L, amounts.oilPaise)
        assertEquals(2_500L, amounts.otherPaise)
        assertEquals(70_000L, amounts.netPaise)
        assertEquals(20_000L, Billing.balance(amounts.netPaise, 50_000L))
        assertNull(Billing.validate(amounts))
    }

    @Test fun perHourOilAndRounding() {
        // 1h 20m at 100/h = 133.33 -> rounded to 133 when rounding to rupee, 133.33 otherwise
        assertEquals(13_300L, Billing.amountForDuration(hours(1, 20), 10_000L, true))
        assertEquals(13_333L, Billing.amountForDuration(hours(1, 20), 10_000L, false))
        assertEquals(0L, Billing.amountForDuration(0, 10_000L, true))
        assertEquals(0L, Billing.amountForDuration(hours(2), 0L, true))
        // oil 20/h for 2h30m = 50
        assertEquals(5_000L, Billing.oilDeduction(OilMode.PER_HOUR, 2_000L, hours(2, 30), true))
        assertEquals(0L, Billing.oilDeduction(OilMode.GENERAL, 9_999L, hours(2), true))
        assertEquals(7_500L, Billing.oilDeduction(OilMode.MANUAL, 7_500L, hours(2), true))
    }

    @Test fun validationRejectsOverDeduction() {
        assertNotNull(Billing.validate(SessionAmounts(10_000L, 8_000L, 3_000L)))
        assertNull(Billing.validate(SessionAmounts(10_000L, 8_000L, 2_000L)))
    }

    @Test fun timeCalculatorExampleAndOvernight() {
        val a = LocalDateTime.of(2026, 12, 20, 8, 15)
        val b = LocalDateTime.of(2026, 12, 20, 12, 45)
        val ms = TimeCalc.millisBetween(a, b, ist)
        assertEquals("4 hours 30 minutes", TimeCalc.human(ms))
        assertEquals(270L, TimeCalc.totalMinutes(ms))
        assertEquals(16_200L, TimeCalc.totalSeconds(ms))
        assertEquals("04:30:00", TimeCalc.clock(ms))
        // overnight and multi-day
        val night = TimeCalc.millisBetween(LocalDateTime.of(2026, 12, 20, 22, 0), LocalDateTime.of(2026, 12, 21, 6, 30), ist)
        assertEquals("8 hours 30 minutes", TimeCalc.human(night))
        val days = TimeCalc.millisBetween(LocalDateTime.of(2026, 12, 20, 22, 0), LocalDateTime.of(2026, 12, 23, 6, 0), ist)
        assertEquals("56 hours", TimeCalc.human(days))
        assertEquals("56:00:00", TimeCalc.clock(days))
        assertEquals("1 hour", TimeCalc.human(hours(1)))
        assertEquals("30 seconds", TimeCalc.human(30_000))
        assertEquals("5h 30m", TimeCalc.short(hours(5, 30)))
    }

    @Test fun moneyParseAndFormat() {
        assertEquals(15_000L, Money.parse("150"))
        assertEquals(125_050L, Money.parse("1,250.5"))
        assertEquals(9_999L, Money.parse("\u20B9 99.99"))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse(""))
        assertEquals("\u20B9825", Money.format(82_500L))
        assertEquals("\u20B91,23,456.50", Money.format(12_345_650L))
        assertEquals("\u20B912,34,56,789", Money.format(123_456_789L * 100))
        assertEquals("-\u20B9200", Money.format(-20_000L))
        assertEquals("\u20B90", Money.format(0))
        assertEquals("150.5", Money.toInput(15_050L))
        assertEquals("150", Money.toInput(15_000L))
        assertEquals("150.55", Money.toInput(15_055L))
    }

    @Test fun litres() {
        assertEquals(12_500L, Litres.parseToMl("12.5"))
        assertEquals("12.5 L", Litres.format(12_500L))
        assertEquals("3 L", Litres.format(3_000L))
        // 12.5 L at 90/L = 1125
        assertEquals(112_500L, Litres.totalPaise(12_500L, 9_000L))
    }

    private fun session(id: Long, customer: Long, day: LocalDate, startH: Int, durH: Int, rate: Long = 10_000L, oil: Long = 0L): PumpSession {
        val start = DateFmt.toMillis(day.atTime(startH, 0), ist)
        val dur = hours(durH)
        val gross = Billing.amountForDuration(dur, rate, true)
        return PumpSession(id = id, customerId = customer, status = SessionStatus.COMPLETED, startAt = start, endAt = start + dur,
            accumulatedMs = dur, ratePaise = rate, grossPaise = gross, oilDeductionPaise = oil, netPaise = gross - oil)
    }

    private fun snapshot(): Snapshot {
        val day = LocalDate.of(2026, 12, 20)
        return Snapshot(
            settings = AppSettings(),
            customers = listOf(Customer(1, "Ramesh Kumar", village = "Rampur"), Customer(2, "Sita Devi", village = "Rampur"), Customer(3, "Mohan")),
            sessions = listOf(
                session(1, 1, day, 8, 4, oil = 5_000L),
                session(2, 1, day.minusDays(1), 9, 2),
                session(3, 2, day, 14, 3),
                PumpSession(id = 4, customerId = 3, status = SessionStatus.RUNNING, startAt = 1L, lastResumeAt = 1L),
            ),
            payments = listOf(
                Payment(1, 1, null, 20_000L, PaymentMethod.CASH, DateFmt.toMillis(day.atTime(18, 0), ist)),
                Payment(2, 2, null, 40_000L, PaymentMethod.UPI, DateFmt.toMillis(day.atTime(19, 0), ist)),
            ),
            expenses = listOf(Expense(1, day.toEpochDay(), ExpenseCategory.REPAIR, "Belt", 15_000L)),
            oilPurchases = listOf(OilPurchase(1, day.toEpochDay(), "Diesel", 10_000L, 9_000L, 90_000L, "Raju")),
        )
    }

    @Test fun customerStatsAreSeparatedPerCustomer() {
        val stats = Stats.customerStats(snapshot()).associateBy { it.customer.id }
        val ramesh = stats.getValue(1L)
        assertEquals(2, ramesh.totals.sessions)
        assertEquals(2, ramesh.workingDays)
        assertEquals(hours(6), ramesh.totals.durationMs)
        assertEquals(60_000L, ramesh.totals.gross)
        assertEquals(55_000L, ramesh.totals.net)
        assertEquals(20_000L, ramesh.received)
        assertEquals(35_000L, ramesh.pending)
        val sita = stats.getValue(2L)
        assertEquals(30_000L, sita.totals.gross)
        assertEquals(40_000L, sita.received)
        assertEquals(-10_000L, sita.pending) // paid in advance
        assertEquals(0, stats.getValue(3L).totals.sessions) // running session is not counted
        assertEquals(35_000L, Stats.totalPending(stats.values.toList())) // advance is not pending money
    }

    @Test fun businessFigures() {
        val day = LocalDate.of(2026, 12, 20)
        val b = Stats.business(snapshot(), day.toEpochDay(), day.toEpochDay())
        assertEquals(70_000L, b.grossRevenue)            // 4h + 3h at 100/h
        assertEquals(105_000L, b.businessExpenses)       // belt 150 + diesel 900
        assertEquals(-35_000L, b.netProfit)
        assertEquals(2, b.sessions)
    }

    @Test fun oilStock() {
        val s = snapshot().let { it.copy(settings = it.settings.copy(openingStockMl = 5_000L), sessions = it.sessions.map { x -> if (x.id == 1L) x.copy(oilMl = 2_000L) else x }) }
        val stock = Stats.oilStock(s)
        assertEquals(10_000L, stock.purchasedMl)
        assertEquals(2_000L, stock.usedMl)
        assertEquals(13_000L, stock.remainingMl)
    }

    @Test fun reportsAndCsv() {
        val day = LocalDate.of(2026, 12, 20)
        val daily = ReportEngine.build(ReportKind.DAILY, day, day, snapshot())
        assertEquals("2", daily.summary.first { it.first == "Pump sessions" }.second)
        assertEquals("\u20B9700", daily.summary.first { it.first == "Gross revenue" }.second)
        assertEquals(2, daily.tables.first().rows.size)
        val monthly = ReportEngine.build(ReportKind.MONTHLY, day.withDayOfMonth(1), day.withDayOfMonth(31), snapshot())
        assertEquals("3", monthly.summary.first { it.first == "Pump sessions" }.second)
        val perCustomer = ReportEngine.build(ReportKind.CUSTOMER, day.minusDays(5), day, snapshot(), customerId = 1)
        assertTrue(perCustomer.title.endsWith("Ramesh Kumar"))
        assertEquals("2", perCustomer.summary.first { it.first == "Pump sessions" }.second)
        val csv = Csv.report(daily)
        assertTrue(csv.contains("Ramesh Kumar"))
        assertEquals("\"a,b\"", Csv.escape("a,b"))
        assertEquals("\"he said \"\"hi\"\"\"", Csv.escape("he said \"hi\""))
        val (from, to) = ReportEngine.rangeFor(ReportKind.WEEKLY, LocalDate.of(2026, 12, 20)) // a Sunday
        assertEquals(LocalDate.of(2026, 12, 14), from)
        assertEquals(LocalDate.of(2026, 12, 20), to)
    }

    @Test fun runningTimeSurvivesPauseAndRestart() {
        val s = PumpSession(1, 1, SessionStatus.RUNNING, startAt = 1_000L, lastResumeAt = 1_000L, accumulatedMs = 0L)
        assertEquals(5_000L, s.runningMs(6_000L))
        val paused = s.copy(status = SessionStatus.PAUSED, accumulatedMs = 5_000L, lastResumeAt = null)
        assertEquals(5_000L, paused.runningMs(999_999L)) // paused time does not count
        val resumed = paused.copy(status = SessionStatus.RUNNING, lastResumeAt = 100_000L)
        assertEquals(8_000L, resumed.runningMs(103_000L))
        assertEquals("PSM-000042", Billing.billNumber("PSM-", 42))
    }
}
