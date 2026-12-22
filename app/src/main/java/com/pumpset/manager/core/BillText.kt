package com.pumpset.manager.core

import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.OwnerProfile

/** Plain-text bill used as the WhatsApp / share message (the PDF carries the full layout). */
object BillText {
    fun message(owner: OwnerProfile, customer: Customer?, bill: Bill, paidPaise: Long): String = buildString {
        append("*").append(owner.businessName.ifBlank { "PumpSet Services" }).append("*\n")
        append("Bill ").append(bill.billNo).append(" | ").append(DateFmt.date(bill.startAt)).append("\n")
        if (customer != null) append("Customer: ").append(customer.name).append("\n")
        append("Time: ").append(DateFmt.time(bill.startAt)).append(" - ").append(DateFmt.time(bill.endAt)).append("\n")
        append("Running time: ").append(TimeCalc.human(bill.durationMs)).append("\n")
        append("Rate: ").append(Money.format(bill.ratePaise)).append(" per hour\n")
        append("Amount: ").append(Money.format(bill.grossPaise)).append("\n")
        if (bill.oilPaise > 0) append("Oil deduction: -").append(Money.format(bill.oilPaise)).append("\n")
        if (bill.otherPaise > 0) append("Other deduction: -").append(Money.format(bill.otherPaise)).append("\n")
        append("*Net payable: ").append(Money.format(bill.netPaise)).append("*\n")
        append("Received: ").append(Money.format(paidPaise)).append("\n")
        append("*Balance: ").append(Money.format(Billing.balance(bill.netPaise, paidPaise))).append("*")
        if (owner.mobile.isNotBlank()) append("\nContact: ").append(owner.mobile)
    }

    /** "PAID", "PARTIAL" or "PENDING". */
    fun status(netPaise: Long, paidPaise: Long): String = when {
        netPaise <= 0L || paidPaise >= netPaise -> "PAID"
        paidPaise > 0L -> "PARTIAL"
        else -> "PENDING"
    }
}
