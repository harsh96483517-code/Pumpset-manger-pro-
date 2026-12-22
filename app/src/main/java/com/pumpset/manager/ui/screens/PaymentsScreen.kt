package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.data.PaymentMethod
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PaymentSheet
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.TileData
import com.pumpset.manager.ui.TileKind
import com.pumpset.manager.ui.ToolbarIcon
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import com.pumpset.manager.ui.tileRows

/** Payment history (all customers or one), filtered by cash / UPI / bank. */
@Composable
fun PaymentsScreen(nav: Navigator, customerId: Long?, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var method by rememberSaveable { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<Long?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    val all = remember(snapshot, customerId) {
        snapshot.payments.filter { customerId == null || it.customerId == customerId }.sortedByDescending { it.paidAt }
    }
    val shown = remember(all, method) { all.filter { method.isEmpty() || it.method.name == method } }
    val total = all.sumOf { it.amountPaise }

    PumpPage(
        bg = if (all.isEmpty()) Bg.EMPTY_STATE else Bg.PAYMENT_HISTORY,
        title = "Payments",
        subtitle = snapshot.customer(customerId)?.name,
        onBack = { nav.pop() }, bottomPadding = bottomPad,
        actions = { if (snapshot.customers.isNotEmpty()) ToolbarIcon("plus", "Add payment") { showAdd = true } },
        overlay = {
            NoticeDialog(notice) { notice = null }
            PaymentSheet(
                visible = showAdd, onDismiss = { showAdd = false }, customers = snapshot.customers,
                fixedCustomerId = customerId, billId = null, suggestedPaise = 0L,
            )
            ConfirmDialog(
                visible = deleteId != null, title = "Delete payment?",
                message = "The payment will be removed and the customer's pending balance will go up.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deleteId
                    deleteId = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deletePayment(id) }
                },
                onDismiss = { deleteId = null },
            )
        },
    ) {
        if (all.isEmpty()) {
            item(key = "empty") {
                EmptyState("banknote", "No payments yet", "Cash, UPI and bank payments you receive are listed here.")
            }
        } else {
            tileRows(
                "pay-tiles",
                listOf(
                    TileData("Total received", total, TileKind.MONEY, "banknote", Palette.green),
                    TileData("Payments", all.size.toLong(), TileKind.COUNT, "number", Palette.blue),
                ),
            )
            item(key = "filter") {
                Panel(padding = 14.dp) {
                    Segments(
                        listOf("" to "All") + PaymentMethod.entries.map { it.name to it.label },
                        method, { method = it },
                    )
                }
            }
            if (shown.isEmpty()) item(key = "none") { Panel { MutedText("No payments with this method.") } }
            items(shown.size, key = { shown[it].id }) { i ->
                val p = shown[i]
                PaymentCard(p, snapshot.customer(p.customerId)?.name, snapshot.bill(p.billId)?.billNo, { deleteId = p.id })
            }
        }
    }
}
