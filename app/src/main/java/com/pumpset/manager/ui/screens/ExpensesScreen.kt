package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.ExpenseSheet
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.OilSheet
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.TileData
import com.pumpset.manager.ui.TileKind
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import com.pumpset.manager.ui.tileRows

private fun litresText(ml: Long): String = if (ml >= 0) Litres.format(ml) else "-" + Litres.format(-ml)

/** Business expenses and oil purchases (with remaining stock when stock tracking is on). */
@Composable
fun ExpensesScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showExpense by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var showOil by remember { mutableStateOf(false) }
    var editingOil by remember { mutableStateOf<OilPurchase?>(null) }
    var deleteExpense by remember { mutableStateOf<Long?>(null) }
    var deleteOil by remember { mutableStateOf<Long?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    val expenses = remember(snapshot) { snapshot.expenses.sortedWith(compareByDescending<Expense> { it.dateDay }.thenByDescending { it.id }) }
    val purchases = remember(snapshot) { snapshot.oilPurchases.sortedWith(compareByDescending<OilPurchase> { it.purchaseDay }.thenByDescending { it.id }) }
    val stock = remember(snapshot) { Stats.oilStock(snapshot) }
    val month = remember(snapshot) { Stats.month(snapshot) }
    val currentEmpty = if (tab == 0) expenses.isEmpty() else purchases.isEmpty()

    PumpPage(
        bg = if (currentEmpty) Bg.EMPTY_STATE else Bg.OIL_EXPENSES,
        title = if (tab == 0) "Expenses" else "Oil",
        subtitle = "This month: ${Money.format(month.businessExpenses)} spent",
        bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            ExpenseSheet(
                visible = showExpense, editing = editingExpense, customers = snapshot.customers,
                fixedCustomerId = null, onDismiss = { showExpense = false },
            )
            OilSheet(visible = showOil, editing = editingOil, onDismiss = { showOil = false })
            ConfirmDialog(
                visible = deleteExpense != null, title = "Delete expense?", message = "This expense will be removed.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deleteExpense
                    deleteExpense = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deleteExpense(id) }
                },
                onDismiss = { deleteExpense = null },
            )
            ConfirmDialog(
                visible = deleteOil != null, title = "Delete oil purchase?", message = "This purchase will be removed from the stock and the expenses.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    val id = deleteOil
                    deleteOil = null
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.deleteOilPurchase(id) }
                },
                onDismiss = { deleteOil = null },
            )
        },
    ) {
        item(key = "tabs") {
            Panel(padding = 14.dp) { Segments(listOf(0 to "Expenses", 1 to "Oil"), tab, { tab = it }) }
        }
        if (tab == 0) {
            tileRows(
                "exp-tiles",
                listOf(
                    TileData("This month (all costs)", month.businessExpenses, TileKind.MONEY, "calendar", Palette.orange),
                    TileData("Expenses total", expenses.sumOf { it.amountPaise }, TileKind.MONEY, "fuelpump", Palette.red),
                ),
            )
            item(key = "exp-add") {
                PrimaryButton("Add expense", "plus", { editingExpense = null; showExpense = true }, Modifier.fillMaxWidth())
            }
            if (expenses.isEmpty()) item(key = "exp-empty") {
                EmptyState("fuelpump", "No expenses yet", "Add diesel, repairs, labour and other costs to see your real profit.")
            }
            items(expenses.size, key = { "x-${expenses[it].id}" }) { i ->
                val e = expenses[i]
                ExpenseCard(
                    e, if (e.scope == ExpenseScope.CUSTOMER) snapshot.customer(e.customerId)?.name else null,
                    { editingExpense = e; showExpense = true }, { deleteExpense = e.id },
                )
            }
        } else {
            item(key = "oil-stock") {
                Panel(spacing = 8.dp) {
                    DataRow("Oil bought", litresText(stock.purchasedMl))
                    DataRow("Total spent", Money.format(stock.totalSpentPaise))
                    if (snapshot.settings.stockTracking) {
                        DataRow("Opening stock", litresText(stock.openingMl))
                        DataRow("Used in pump records", litresText(stock.usedMl))
                        DataRow(
                            "Remaining stock", litresText(stock.remainingMl), bold = true,
                            valueColor = if (stock.remainingMl < 0) Palette.red else Palette.green,
                        )
                    } else {
                        MutedText("Turn on stock tracking in Settings to see how much oil is left.")
                    }
                }
            }
            item(key = "oil-add") {
                PrimaryButton("Add oil purchase", "plus", { editingOil = null; showOil = true }, Modifier.fillMaxWidth())
            }
            if (purchases.isEmpty()) item(key = "oil-empty") {
                EmptyState("drop", "No oil purchases", "Record every oil purchase. Its cost counts as a business expense.")
            }
            items(purchases.size, key = { "o-${purchases[it].id}" }) { i ->
                val o = purchases[i]
                OilCard(o, { editingOil = o; showOil = true }, { deleteOil = o.id })
            }
        }
    }
}
