package com.pumpset.manager

import com.pumpset.manager.core.Stats
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The statistics and lookups on a database ten times bigger than a pump operator will ever have. */
class ScaleTest {
    private val day = 86_400_000L

    private fun bigSnapshot(customers: Int = 300, sessionsEach: Int = 60): Snapshot {
        val rnd = Random(7)
        val base = 1_650_000_000_000L
        val cs = List(customers) { Customer(it + 1L, "Customer ${it + 1}", village = "Village ${it % 25}", updatedAt = base) }
        val sessions = ArrayList<PumpSession>()
        val bills = ArrayList<Bill>()
        val payments = ArrayList<Payment>()
        val expenses = ArrayList<Expense>()
        var id = 1L
        for (c in cs) {
            repeat(sessionsEach) { k ->
                val start = base + (k * 3L + rnd.nextInt(3)) * day
                val dur = (1 + rnd.nextInt(6)) * 3_600_000L
                val net = dur / 3_600_000L * 15_000L
                sessions += PumpSession(
                    id, c.id, SessionStatus.COMPLETED, startAt = start, endAt = start + dur, accumulatedMs = dur,
                    ratePaise = 15_000L, grossPaise = net, netPaise = net,
                )
                bills += Bill(id, "PSM-$id", c.id, id, start, start + dur, dur, 15_000L, net, 0L, 0L, net)
                if (k % 2 == 0) payments += Payment(id, c.id, if (k % 4 == 0) id else null, net, paidAt = start + dur + 1_000L)
                if (k % 10 == 0) expenses += Expense(id, start / day, title = "Repair", amountPaise = 5_000L, scope = ExpenseScope.CUSTOMER, customerId = c.id)
                id++
            }
        }
        return Snapshot(
            customers = cs, sessions = sessions.sortedByDescending { it.startAt }, bills = bills,
            payments = payments, expenses = expenses,
        )
    }

    @Test fun singleCustomerStatsEqualTheFullListEntry() {
        val s = bigSnapshot(40, 25)
        val all = Stats.customerStats(s).associateBy { it.customer.id }
        for (id in listOf(1L, 7L, 23L, 40L)) {
            val one = Stats.customerStats(s, id)
            assertNotNull(one)
            val full = all.getValue(id)
            assertEquals(full.totals, one!!.totals)
            assertEquals(full.received, one.received)
            assertEquals(full.customerExpenses, one.customerExpenses)
            assertEquals(full.workingDays, one.workingDays)
            assertEquals(full.lastActivityAt, one.lastActivityAt)
            assertEquals(full.pending, one.pending)
        }
        assertNull(Stats.customerStats(s, 9_999L))
    }

    @Test fun lookupsMatchALinearScan() {
        val s = bigSnapshot(60, 20)
        for (c in s.customers) assertEquals(c, s.customer(c.id))
        for (b in s.bills.take(200)) assertEquals(b, s.bill(b.id))
        assertNull(s.customer(0L))
        assertNull(s.customer(null))
        assertNull(s.bill(123_456_789L))
        assertEquals(s.sessions.count { it.status != SessionStatus.COMPLETED }, if (s.activeSession == null) 0 else 1)
    }

    @Test fun statsOnALargeDatabaseStayFast() {
        val s = bigSnapshot(300, 60)   // 18,000 sessions and bills, 9,000 payments
        assertEquals(18_000, s.sessions.size)
        // warm up the JIT once, then time it
        Stats.customerStats(s); Stats.billPayments(s)
        val t0 = System.nanoTime()
        val stats = Stats.customerStats(s)
        val paid = Stats.billPayments(s)
        Stats.dailyEarnings(s); Stats.monthlyEarnings(s); Stats.month(s)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("   [scale] stats for 18,000 records took $ms ms")
        assertEquals(300, stats.size)
        assertEquals(18_000, paid.size)
        assertTrue("took $ms ms", ms < 3_000)
        // the per-row lookups the lists do (one customer lookup per bill card) are O(1) now
        val t1 = System.nanoTime()
        var hits = 0
        for (b in s.bills) if (s.customer(b.customerId) != null) hits++
        val lookupMs = (System.nanoTime() - t1) / 1_000_000
        println("   [scale] 18,000 customer lookups took $lookupMs ms")
        assertEquals(18_000, hits)
        assertTrue("took $lookupMs ms", lookupMs < 500)
    }
}
