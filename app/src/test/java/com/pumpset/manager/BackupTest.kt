package com.pumpset.manager

import com.pumpset.manager.core.Json
import com.pumpset.manager.core.JsonException
import com.pumpset.manager.data.AppSettings
import com.pumpset.manager.data.BackupCodec
import com.pumpset.manager.data.BackupException
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseCategory
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.data.OwnerProfile
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PaymentMethod
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private fun sample(): Snapshot {
        val c1 = Customer(1, "Ramesh \"Bhai\" Patel", "9876543210", "Rampur", "Near temple\nMain road", "gold \u20B9 customer", 15_000L, OilMode.CUSTOMER, 10_000L, 10L, 20L)
        val c2 = Customer(2, "Sita Devi", village = "Shivpur", createdAt = 11L, updatedAt = 11L)
        val done = PumpSession(
            id = 1, customerId = 1, status = SessionStatus.COMPLETED, startAt = 1_000L, endAt = 19_801_000L,
            accumulatedMs = 19_800_000L, ratePaise = 15_000L, grossPaise = 82_500L, oilMode = OilMode.CUSTOMER,
            oilDeductionPaise = 10_000L, otherDeductionPaise = 2_500L, netPaise = 70_000L, oilMl = 500L,
            notes = "ok", createdAt = 5L,
        )
        val live = PumpSession(id = 2, customerId = 2, status = SessionStatus.RUNNING, startAt = 30_000_000L, lastResumeAt = 30_000_000L, createdAt = 6L)
        val bill = Bill(1, "PSM-000001", 1, 1, 1_000L, 19_801_000L, 19_800_000L, 15_000L, 82_500L, 10_000L, 2_500L, 70_000L, "", 7L)
        val pay = Payment(1, 1, 1, 50_000L, PaymentMethod.UPI, 8L, "advance", 8L)
        val exp = Expense(1, 20_000L, ExpenseCategory.REPAIR, "Belt", 30_000L, ExpenseScope.CUSTOMER, 1, "n", 9L)
        val oil = OilPurchase(1, 20_000L, "20W-40", 5_000L, 40_000L, 200_000L, "Shop", "", 9L)
        return Snapshot(
            OwnerProfile("Harsh", "PumpSet Services", "Village road", "9999999999"),
            AppSettings(nextBillNo = 2L, stockTracking = true, openingStockMl = 1_000L),
            listOf(c1, c2), listOf(live, done), listOf(pay), listOf(exp), listOf(oil), listOf(bill),
        )
    }

    @Test fun jsonRoundTripAndErrors() {
        val value = linkedMapOf("a" to listOf(1L, 2.5, "x\ny\"\\z \u00e9 \u20B9", null, true), "b" to emptyMap<String, Any?>())
        val text = Json.write(value)
        assertEquals(value, Json.parse(text))
        assertEquals(value, Json.parse(Json.write(value, pretty = true)))
        for (broken in listOf("", "{", "[1,]x", "{\"a\":}", "nul", "{\"a\":1} extra", "\"open")) {
            var failed = false
            try { Json.parse(broken) } catch (e: JsonException) { failed = true }
            assertTrue("should fail: $broken", failed)
        }
        assertEquals(listOf(1L, -3L, 2.5e3), Json.parse(" [1, -3, 2.5e3] "))
        assertEquals("\u00e9", Json.parse("\"\\u00e9\""))
    }

    @Test fun backupRoundTripKeepsEveryRecord() {
        val s = sample()
        val text = BackupCodec.encode(s, 123L)
        val back = BackupCodec.decode(text)
        assertEquals(s.owner, back.owner)
        assertEquals(s.settings, back.settings)
        assertEquals(s.customers, back.customers)
        assertEquals(s.sessions, back.sessions)
        assertEquals(s.bills, back.bills)
        assertEquals(s.payments, back.payments)
        assertEquals(s.expenses, back.expenses)
        assertEquals(s.oilPurchases, back.oilPurchases)
        assertEquals(2L, back.activeSession?.customerId)
    }

    @Test fun restoreRejectsBadFiles() {
        fun rejected(text: String): Boolean = try { BackupCodec.decode(text); false } catch (e: BackupException) { true }
        assertTrue(rejected("not json"))
        assertTrue(rejected("[]"))
        assertTrue(rejected("{\"app\":\"Other\",\"format\":1}"))
        assertTrue(rejected("{\"app\":\"PumpSetManagerPro\",\"format\":99}"))
        val good = BackupCodec.encode(sample(), 1L)
        // a payment pointing at a customer that does not exist
        assertTrue(rejected(good.replace("\"customerId\": 1,\n      \"billId\"", "\"customerId\": 77,\n      \"billId\"")))
        // a customer missing from the file leaves orphans behind
        val s = sample()
        assertTrue(rejected(BackupCodec.encode(s.copy(customers = s.customers.drop(1)), 1L)))
        // two running pumps
        val twoLive = s.sessions + s.sessions.first { it.status == SessionStatus.RUNNING }.copy(id = 9, customerId = 1)
        assertTrue(rejected(BackupCodec.encode(s.copy(sessions = twoLive), 1L)))
    }

    @Test fun csvFilesHaveHeadersAndRows() {
        val files = BackupCodec.csvFiles(sample()).toMap()
        assertEquals(setOf("customers.csv", "pump_history.csv", "bills.csv", "payments.csv", "expenses.csv", "oil_purchases.csv"), files.keys)
        val bills = files.getValue("bills.csv").trim().lines()
        assertEquals(2, bills.size)
        // net 700, paid 500, pending 200
        assertTrue(bills[1], bills[1].startsWith("PSM-000001,"))
        assertTrue(bills[1], bills[1].endsWith(",700,500,200"))
        // the name contains quotes so it must be escaped
        assertTrue(files.getValue("customers.csv").contains("\"Ramesh \"\"Bhai\"\" Patel\""))
        assertEquals(1, files.getValue("pump_history.csv").trim().lines().size - 1)
    }
}
