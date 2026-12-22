package com.pumpset.manager.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.BillText
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.export.BillPdf
import com.pumpset.manager.export.Share
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.DataRow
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
import com.pumpset.manager.ui.StatusPill
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bill / invoice: preview, PDF share, WhatsApp, print, save, payments and delete. */
@Composable
fun BillScreen(nav: Navigator, billId: Long, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val bill = snapshot.bill(billId)
    if (bill == null) {
        LaunchedEffect(Unit) { nav.pop() }
        PumpPage(bg = Bg.BILL_INVOICE, title = "Bill", onBack = { nav.pop() }, bottomPadding = bottomPad) {}
        return
    }
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val customer = snapshot.customer(bill.customerId)
    val paid = remember(snapshot) { Stats.billPayments(snapshot)[bill.id] ?: 0L }
    val balance = Billing.balance(bill.netPaise, paid)
    val status = BillText.status(bill.netPaise, paid)
    val linked = remember(snapshot, billId) { snapshot.payments.filter { it.billId == billId }.sortedBy { it.paidAt } }
    var notice by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showPayment by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Share.PDF)) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        Share.writeToUri(context, uri) { BillPdf.write(snapshot, bill.id, it) }
                    } catch (e: Exception) {
                        false
                    }
                }
                if (ok) info = "The bill PDF was saved." else notice = "The bill PDF could not be saved."
            }
        }
    }

    fun makePdf() = Share.cacheFile(context, BillPdf.fileName(bill, customer)) { BillPdf.write(snapshot, bill.id, it) }
    val message = BillText.message(snapshot.owner, customer, bill, paid)

    PumpPage(
        bg = Bg.BILL_INVOICE, title = bill.billNo, subtitle = customer?.name,
        onBack = { nav.pop() }, bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            NoticeDialog(info, "Done") { info = null }
            PaymentSheet(
                visible = showPayment, onDismiss = { showPayment = false }, customers = snapshot.customers,
                fixedCustomerId = bill.customerId, billId = bill.id, suggestedPaise = balance.coerceAtLeast(0L),
            )
            ConfirmDialog(
                visible = confirmDelete, title = "Delete this bill?",
                message = "The pump record and this bill will be deleted. Payments stay on the customer's account.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    confirmDelete = false
                    val sessionId = bill.sessionId
                    if (sessionId == null) notice = "This bill has no pump record to delete."
                    else scope.launchOp<Unit>({ notice = it }, { nav.pop() }) { repo.deleteSession(sessionId) }
                },
                onDismiss = { confirmDelete = false },
            )
        },
    ) {
        item(key = "invoice") {
            Panel(spacing = 10.dp, padding = 18.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            snapshot.owner.businessName.ifBlank { "PumpSet Services" }, style = IosTypography.title3,
                            fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content,
                        )
                        val contact = listOf(snapshot.owner.address, snapshot.owner.mobile).filter { it.isNotBlank() }.joinToString("  |  ")
                        if (contact.isNotEmpty()) MutedText(contact)
                    }
                    StatusPill(status, statusColor(status))
                }
                MutedText("Bill ${bill.billNo}  |  ${DateFmt.date(bill.startAt)}")
                DataRow("Customer", customer?.name ?: "Deleted customer", bold = true)
                if (!customer?.village.isNullOrBlank()) DataRow("Village", customer?.village.orEmpty())
                DataRow("Start", DateFmt.dateTime(bill.startAt))
                DataRow("End", DateFmt.dateTime(bill.endAt))
                DataRow("Running time", TimeCalc.human(bill.durationMs))
                DataRow("Rate per hour", Money.format(bill.ratePaise))
                DataRow("Gross amount", Money.format(bill.grossPaise))
                if (bill.oilPaise > 0) DataRow("Oil deduction", "-" + Money.format(bill.oilPaise))
                if (bill.otherPaise > 0) DataRow("Other deduction", "-" + Money.format(bill.otherPaise))
                DataRow("Net payable", Money.format(bill.netPaise), bold = true, valueColor = Palette.green)
                DataRow("Amount received", Money.format(paid))
                DataRow(
                    "Remaining balance", Money.format(balance.coerceAtLeast(0L)), bold = true,
                    valueColor = if (balance > 0) Palette.red else Palette.green,
                )
                if (bill.notes.isNotBlank()) MutedText("Notes: ${bill.notes}")
            }
        }
        if (linked.isNotEmpty()) {
            item(key = "pay-label") { SectionLabel("Payments on this bill") }
            item(key = "pay-list") {
                Panel(spacing = 8.dp) {
                    linked.forEach { p ->
                        DataRow("${DateFmt.dateTime(p.paidAt)}  ${p.method.label}", Money.format(p.amountPaise))
                    }
                }
            }
        }
        item(key = "actions") {
            Panel(spacing = 10.dp) {
                if (balance > 0) {
                    PrimaryButton("Add payment", "banknote", { showPayment = true }, Modifier.fillMaxWidth())
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Share PDF", "square.and.arrow.up", {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) { makePdf() }
                                    Share.shareFile(context, file, Share.PDF, "Bill ${bill.billNo}", message)
                                } catch (e: Exception) {
                                    notice = "The PDF could not be created."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }, Modifier.weight(1f))
                    SoftButton("WhatsApp", "message", {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) { makePdf() }
                                    if (!Share.sendToWhatsApp(context, file, Share.PDF, message, customer?.mobile)) {
                                        Share.shareFile(context, file, Share.PDF, "Bill ${bill.billNo}", message)
                                    }
                                } catch (e: Exception) {
                                    notice = "The PDF could not be created."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Print", "printer", {
                        Share.print(context, bill.billNo) { BillPdf.write(snapshot, bill.id, it) }
                    }, Modifier.weight(1f))
                    SoftButton("Save PDF", "arrow.down.doc", { saveLauncher.launch(BillPdf.fileName(bill, customer)) }, Modifier.weight(1f))
                }
                if (customer != null) {
                    SoftButton("Open customer profile", "person.crop.circle", { nav.push(Routes.CUSTOMER, customer.id) }, Modifier.fillMaxWidth())
                }
                SoftButton("Delete bill", "trash", { confirmDelete = true }, Modifier.fillMaxWidth(), destructive = true)
            }
        }
    }
}
