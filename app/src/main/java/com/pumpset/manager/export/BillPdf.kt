package com.pumpset.manager.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.BillText
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Phone
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.OwnerProfile
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.Snapshot
import java.io.OutputStream

/** A4 rupee bill / invoice as a PDF (one page). */
object BillPdf {
    private const val W = 595
    private const val H = 842
    private const val M = 40f

    /** Writes the bill as a PDF into [out]. Returns false when the bill does not exist. */
    fun write(snapshot: Snapshot, billId: Long, out: OutputStream): Boolean {
        val bill = snapshot.bill(billId) ?: return false
        val paid = Stats.billPayments(snapshot)[bill.id] ?: 0L
        val linked = snapshot.payments.filter { it.billId == bill.id }.sortedBy { it.paidAt }
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
            draw(page.canvas, snapshot.owner, snapshot.customer(bill.customerId), bill, paid, linked)
            doc.finishPage(page)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        return true
    }

    fun fileName(bill: Bill, customer: Customer?): String =
        PdfStyle.safeName("${bill.billNo} ${customer?.name ?: "Bill"}") + ".pdf"

    private fun draw(c: Canvas, owner: OwnerProfile, customer: Customer?, bill: Bill, paid: Long, linked: List<Payment>) {
        val right = W - M
        // ---- header band ----
        c.drawRect(0f, 0f, W.toFloat(), 118f, PdfStyle.fill(PdfStyle.brand))
        c.drawText(PdfStyle.fit(owner.businessName.ifBlank { "PumpSet Services" }, PdfStyle.paint(22f, PdfStyle.white, true), 330f), M, 50f, PdfStyle.paint(22f, PdfStyle.white, true))
        val sub = listOf(owner.address, if (owner.mobile.isNotBlank()) "Mobile: ${Phone.pretty(owner.mobile)}" else "").filter { it.isNotBlank() }
        var sy = 72f
        sub.take(2).forEach {
            c.drawText(PdfStyle.fit(it, PdfStyle.paint(10f, PdfStyle.white), 330f), M, sy, PdfStyle.paint(10f, PdfStyle.white))
            sy += 14f
        }
        c.drawText("BILL", right, 48f, PdfStyle.paint(28f, PdfStyle.white, true, Paint.Align.RIGHT))
        c.drawText(bill.billNo, right, 70f, PdfStyle.paint(12f, PdfStyle.white, true, Paint.Align.RIGHT))
        c.drawText("Date: ${DateFmt.date(bill.startAt)}", right, 88f, PdfStyle.paint(10f, PdfStyle.white, false, Paint.Align.RIGHT))

        // ---- billed to + status ----
        var y = 148f
        c.drawText("BILLED TO", M, y, PdfStyle.paint(9f, PdfStyle.muted, true))
        y += 20f
        c.drawText(PdfStyle.fit(customer?.name ?: "Customer", PdfStyle.paint(16f, bold = true), 330f), M, y, PdfStyle.paint(16f, bold = true))
        val contact = listOfNotNull(
            customer?.mobile?.takeIf { it.isNotBlank() }?.let { Phone.pretty(it) },
            customer?.village?.takeIf { it.isNotBlank() },
        ).joinToString("  |  ")
        if (contact.isNotEmpty()) { y += 16f; c.drawText(contact, M, y, PdfStyle.paint(10.5f, PdfStyle.muted)) }
        customer?.address?.takeIf { it.isNotBlank() }?.let {
            y += 14f
            c.drawText(PdfStyle.fit(it, PdfStyle.paint(10.5f, PdfStyle.muted), 330f), M, y, PdfStyle.paint(10.5f, PdfStyle.muted))
        }
        val status = BillText.status(bill.netPaise, paid)
        val statusColor = when (status) { "PAID" -> PdfStyle.accent; "PARTIAL" -> PdfStyle.warn; else -> PdfStyle.danger }
        val badge = RectF(right - 110f, 138f, right, 176f)
        c.drawRoundRect(badge, 8f, 8f, PdfStyle.stroke(statusColor, 2f))
        c.drawText(status, badge.centerX(), badge.centerY() + 6f, PdfStyle.paint(16f, statusColor, true, Paint.Align.CENTER))

        // ---- work details ----
        y = 214f
        y = section(c, "WORK DETAILS", y)
        y = row(c, "Work date", DateFmt.date(bill.startAt), y)
        y = row(c, "Start time", DateFmt.dateTime(bill.startAt), y)
        y = row(c, "End time", DateFmt.dateTime(bill.endAt), y)
        y = row(c, "Running time", TimeCalc.human(bill.durationMs) + "  (" + TimeCalc.clock(bill.durationMs) + ")", y)
        y = row(c, "Rate per hour", Money.format(bill.ratePaise), y)

        // ---- amounts ----
        y += 16f
        y = section(c, "AMOUNT", y)
        y = row(c, "Gross amount", Money.format(bill.grossPaise), y)
        if (bill.oilPaise > 0) y = row(c, "Less: oil deduction", "- " + Money.format(bill.oilPaise), y, valueColor = PdfStyle.danger)
        if (bill.otherPaise > 0) y = row(c, "Less: other deduction", "- " + Money.format(bill.otherPaise), y, valueColor = PdfStyle.danger)
        y += 6f
        c.drawRoundRect(RectF(M, y - 4f, right, y + 30f), 8f, 8f, PdfStyle.fill(PdfStyle.tint))
        c.drawText("Net payable", M + 12f, y + 18f, PdfStyle.paint(13f, bold = true))
        c.drawText(Money.format(bill.netPaise), right - 12f, y + 18f, PdfStyle.paint(15f, PdfStyle.brand, true, Paint.Align.RIGHT))
        y += 46f
        y = row(c, "Amount received", Money.format(paid), y, valueColor = PdfStyle.accent)
        val balance = Billing.balance(bill.netPaise, paid)
        c.drawLine(M, y + 4f, right, y + 4f, PdfStyle.stroke(PdfStyle.line))
        y += 24f
        c.drawText("Remaining balance", M, y, PdfStyle.paint(14f, bold = true))
        c.drawText(Money.format(balance), right, y, PdfStyle.paint(16f, if (balance > 0) PdfStyle.danger else PdfStyle.accent, true, Paint.Align.RIGHT))
        y += 28f

        // ---- payments against this bill ----
        if (linked.isNotEmpty()) {
            y = section(c, "PAYMENTS RECEIVED", y + 4f)
            linked.take(6).forEach {
                y = row(c, "${DateFmt.dateTime(it.paidAt)}  |  ${it.method.label}", Money.format(it.amountPaise), y)
            }
            if (linked.size > 6) y = row(c, "+ ${linked.size - 6} more payments", "", y)
        }
        if (bill.notes.isNotBlank()) {
            y = section(c, "NOTES", y + 10f)
            c.drawText(PdfStyle.fit(bill.notes, PdfStyle.paint(10.5f), right - M), M, y, PdfStyle.paint(10.5f))
        }

        // ---- footer ----
        c.drawLine(M, H - 72f, right, H - 72f, PdfStyle.stroke(PdfStyle.line))
        c.drawText("Thank you for your business.", M, H - 52f, PdfStyle.paint(11f, PdfStyle.ink, true))
        c.drawText("Generated by PumpSet Manager Pro", M, H - 36f, PdfStyle.paint(9f, PdfStyle.muted))
        c.drawText("Authorised signature", right, H - 36f, PdfStyle.paint(9f, PdfStyle.muted, false, Paint.Align.RIGHT))
    }

    private fun section(c: Canvas, title: String, y: Float): Float {
        c.drawText(title, M, y, PdfStyle.paint(9f, PdfStyle.muted, true))
        c.drawLine(M, y + 6f, W - M, y + 6f, PdfStyle.stroke(PdfStyle.line))
        return y + 26f
    }

    private fun row(c: Canvas, label: String, value: String, y: Float, valueColor: Int = PdfStyle.ink): Float {
        c.drawText(PdfStyle.fit(label, PdfStyle.paint(11.5f, PdfStyle.muted), 300f), M, y, PdfStyle.paint(11.5f, PdfStyle.muted))
        c.drawText(value, W - M, y, PdfStyle.paint(11.5f, valueColor, true, Paint.Align.RIGHT))
        return y + 22f
    }
}
