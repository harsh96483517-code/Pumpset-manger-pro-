package com.pumpset.manager

import com.pumpset.manager.core.BillText
import com.pumpset.manager.core.Phone
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.OwnerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {
    @Test fun phoneNumbers() {
        assertEquals("9876543210", Phone.digits("+91 98765-43210"))
        assertEquals("9876543210", Phone.digits("09876543210"))
        assertNull(Phone.validate(""))
        assertNull(Phone.validate("98765 43210"))
        assertTrue(Phone.validate("12345") != null)
        assertTrue(Phone.validate("5876543210") != null)
        assertEquals("919876543210", Phone.international("9876543210"))
        assertNull(Phone.international("123"))
        assertEquals("98765 43210", Phone.pretty("+919876543210"))
    }

    @Test fun billMessageAndStatus() {
        val bill = Bill(1, "PSM-000001", 1, 1, 1_700_000_000_000L, 1_700_019_800_000L, 19_800_000L, 15_000L, 82_500L, 10_000L, 2_500L, 70_000L, "", 1L)
        val text = BillText.message(OwnerProfile("Harsh", "PumpSet Services", mobile = "9999999999"), Customer(1, "Ramesh"), bill, 50_000L)
        assertTrue(text, text.contains("Net payable: \u20B9700"))
        assertTrue(text, text.contains("Received: \u20B9500"))
        assertTrue(text, text.contains("Balance: \u20B9200"))
        assertTrue(text, text.contains("Running time: 5 hours 30 minutes"))
        assertEquals("PAID", BillText.status(70_000L, 70_000L))
        assertEquals("PARTIAL", BillText.status(70_000L, 50_000L))
        assertEquals("PENDING", BillText.status(70_000L, 0L))
    }
}

class BillPaymentTest {
    private fun bill(id: Long, customer: Long, day: Long, net: Long) =
        Bill(id, "PSM-%06d".format(id), customer, null, day, day + 1, 1, 1, net, 0, 0, net, "", day)
    private fun pay(id: Long, customer: Long, bill: Long?, amount: Long) =
        com.pumpset.manager.data.Payment(id, customer, bill, amount, com.pumpset.manager.data.PaymentMethod.CASH, id, "", id)

    @Test fun unlinkedPaymentsSettleOldestBillsFirst() {
        val snap = com.pumpset.manager.data.Snapshot(
            customers = listOf(Customer(1, "A"), Customer(2, "B")),
            bills = listOf(bill(1, 1, 10, 70_000), bill(2, 1, 20, 50_000), bill(3, 2, 15, 30_000)),
            payments = listOf(
                pay(1, 1, null, 80_000),   // settles bill 1 fully, 100 rupees of bill 2
                pay(2, 1, 2, 10_000),      // explicitly for bill 2
                pay(3, 2, 3, 40_000),      // more than bill 3's net: the extra is not lost, there is nothing else open
            ),
        )
        val paid = com.pumpset.manager.core.Stats.billPayments(snap)
        assertEquals(70_000L, paid[1])
        assertEquals(20_000L, paid[2])  // 10_000 linked + 10_000 left over from the unlinked payment
        assertEquals(30_000L, paid[3])  // capped at the bill's net
    }
}
