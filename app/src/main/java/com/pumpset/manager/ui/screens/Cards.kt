package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.BillText
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.StatusPill
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

@Composable
fun DeleteButton(label: String, onClick: () -> Unit) {
    GlasmioIconButton(onClick = onClick, size = 38.dp) {
        SfIcon("trash", label, size = 18.dp, tint = LocalGlassColors.current.destructive)
    }
}

fun statusColor(status: String): Color = when (status) {
    "PAID" -> Palette.green
    "PARTIAL" -> Palette.orange
    else -> Palette.red
}

@Composable
fun BillCard(bill: Bill, customerName: String?, paid: Long, onClick: () -> Unit) {
    val status = BillText.status(bill.netPaise, paid)
    Panel(onClick = onClick, spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(bill.billNo, style = IosTypography.headline, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
                MutedText(listOfNotNull(customerName, DateFmt.date(bill.startAt)).joinToString("  |  "), maxLines = 1)
            }
            StatusPill(status, statusColor(status))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Time", TimeCalc.short(bill.durationMs), Modifier.weight(1f))
            MiniStat("Net", Money.format(bill.netPaise), Modifier.weight(1f))
            MiniStat("Pending", Money.format((Billing.balance(bill.netPaise, paid)).coerceAtLeast(0L)), Modifier.weight(1f))
        }
    }
}

@Composable
fun SessionCard(session: PumpSession, customerName: String?, billNo: String?, onOpenBill: (() -> Unit)?, onDelete: () -> Unit) {
    Panel(onClick = onOpenBill, spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    DateFmt.date(session.startAt), style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content,
                )
                MutedText(
                    listOfNotNull(customerName, "${DateFmt.time(session.startAt)} - ${DateFmt.time(session.endAt ?: session.startAt)}")
                        .joinToString("  |  "),
                    maxLines = 1,
                )
            }
            if (billNo != null) StatusPill(billNo, Palette.blue)
            DeleteButton("Delete record", onDelete)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Time", TimeCalc.short(session.accumulatedMs), Modifier.weight(1f))
            MiniStat("Gross", Money.format(session.grossPaise), Modifier.weight(1f))
            MiniStat("Net", Money.format(session.netPaise), Modifier.weight(1f))
        }
    }
}

@Composable
fun PaymentCard(payment: Payment, customerName: String?, billNo: String?, onDelete: () -> Unit) {
    Panel(spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SfIcon(payment.method.symbol, payment.method.label, size = 26.dp, tint = Palette.green)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    Money.format(payment.amountPaise), style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content,
                )
                MutedText(
                    listOfNotNull(customerName, payment.method.label, billNo).joinToString("  |  "),
                    maxLines = 1,
                )
            }
            DeleteButton("Delete payment", onDelete)
        }
        MutedText(DateFmt.dateTime(payment.paidAt) + if (payment.note.isBlank()) "" else "  |  " + payment.note, maxLines = 2)
    }
}

@Composable
fun ExpenseCard(expense: Expense, customerName: String?, onClick: () -> Unit, onDelete: () -> Unit) {
    Panel(onClick = onClick, spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SfIcon(expense.category.symbol, expense.category.label, size = 26.dp, tint = Palette.orange)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    expense.title, style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                MutedText(
                    listOfNotNull(
                        DateFmt.dateFromEpochDay(expense.dateDay), expense.category.label,
                        if (expense.scope == ExpenseScope.CUSTOMER) customerName else null,
                    ).joinToString("  |  "),
                    maxLines = 1,
                )
            }
            Text(
                Money.format(expense.amountPaise), style = IosTypography.headline, fontWeight = FontWeight.Bold,
                color = LocalGlassColors.current.content,
            )
            DeleteButton("Delete expense", onDelete)
        }
        if (expense.notes.isNotBlank()) MutedText(expense.notes, maxLines = 2)
    }
}

@Composable
fun OilCard(oil: OilPurchase, onClick: () -> Unit, onDelete: () -> Unit) {
    Panel(onClick = onClick, spacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SfIcon("drop", "Oil", size = 26.dp, tint = Palette.orange)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    oil.oilType, style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                MutedText(
                    listOf(DateFmt.dateFromEpochDay(oil.purchaseDay), oil.shop).filter { it.isNotBlank() }.joinToString("  |  "),
                    maxLines = 1,
                )
            }
            Text(
                Money.format(oil.totalPaise), style = IosTypography.headline, fontWeight = FontWeight.Bold,
                color = LocalGlassColors.current.content,
            )
            DeleteButton("Delete oil purchase", onDelete)
        }
        MutedText("${Litres.format(oil.quantityMl)} at ${Money.format(oil.pricePerLitrePaise)} per litre", maxLines = 1)
    }
}
