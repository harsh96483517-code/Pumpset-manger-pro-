package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.BillText
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.ui.GlasmioTextField

/** All bills (or one customer's), with search and a paid / pending filter. */
@Composable
fun BillsScreen(nav: Navigator, customerId: Long?, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(0) }
    val paidMap = remember(snapshot) { Stats.billPayments(snapshot) }
    val all = remember(snapshot, customerId) {
        snapshot.bills.filter { customerId == null || it.customerId == customerId }.sortedWith(compareByDescending<com.pumpset.manager.data.Bill> { it.startAt }.thenByDescending { it.id })
    }
    val shown = remember(all, paidMap, query, filter) {
        val q = query.trim().lowercase()
        all.filter { b ->
            val paid = paidMap[b.id] ?: 0L
            val status = BillText.status(b.netPaise, paid)
            (filter == 0 || (filter == 1 && status != "PAID") || (filter == 2 && status == "PAID")) &&
                (q.isEmpty() || b.billNo.lowercase().contains(q) || (snapshot.customer(b.customerId)?.name ?: "").lowercase().contains(q))
        }
    }
    val pendingTotal = all.sumOf { (it.netPaise - (paidMap[it.id] ?: 0L)).coerceAtLeast(0L) }

    PumpPage(
        bg = if (all.isEmpty()) Bg.EMPTY_STATE else Bg.BILL_INVOICE,
        title = "Bills",
        subtitle = if (all.isEmpty()) null else "${all.size} bills, pending ${Money.format(pendingTotal)}",
        onBack = { nav.pop() }, bottomPadding = bottomPad,
    ) {
        if (all.isEmpty()) {
            item(key = "empty") {
                EmptyState("doc.text", "No bills yet", "A bill is made every time you stop the pump or add a pump record.")
            }
        } else {
            item(key = "filters") {
                Panel(spacing = 10.dp, padding = 14.dp) {
                    GlasmioTextField(
                        value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = "Search bill number or customer",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                    Segments(listOf(0 to "All", 1 to "Pending", 2 to "Paid"), filter, { filter = it })
                }
            }
            if (shown.isEmpty()) item(key = "none") { Panel { MutedText("No bill matches.") } }
            items(shown.size, key = { shown[it].id }) { i ->
                val b = shown[i]
                BillCard(b, snapshot.customer(b.customerId)?.name, paidMap[b.id] ?: 0L) { nav.push(Routes.BILL, b.id) }
            }
        }
    }
}
