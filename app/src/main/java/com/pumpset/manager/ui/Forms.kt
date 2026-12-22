package com.pumpset.manager.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseCategory
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.data.Outcome
import com.pumpset.manager.data.PaymentMethod
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Runs a repository call; a failure is reported through [onError], a success through [onDone]. */
fun <T> CoroutineScope.launchOp(
    onError: (String) -> Unit,
    onDone: (T) -> Unit = {},
    op: suspend () -> Outcome<T>,
) {
    launch {
        when (val result = op()) {
            is Outcome.Ok -> onDone(result.value)
            is Outcome.Err -> onError(result.message)
        }
    }
}

// ---- small shared controls ---------------------------------------------------------------------------------------

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    GlasmioButton(
        onClick = onClick,
        emphasis = if (selected) GlassEmphasis.Prominent else GlassEmphasis.Regular,
        size = GlasmioButtonSize.Small,
    ) {
        Text(
            text, style = IosTypography.footnote, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = if (selected) Color.White else LocalGlassColors.current.content,
        )
    }
}

/** Round glass icon button for the page toolbar. */
@Composable
fun ToolbarIcon(symbol: String, description: String, onClick: () -> Unit) {
    GlasmioIconButton(onClick = onClick) { SfIcon(symbol, description) }
}

/** A single row of chips that scrolls sideways when it is wider than the screen. */
@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

@Composable
fun CustomerPicker(
    label: String, customers: List<Customer>, selectedId: Long?, onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (customers.isEmpty()) {
        MutedText("Add a customer first.", modifier)
        return
    }
    val ids = customers.map { it.id }
    val current = if (selectedId != null && selectedId in ids) selectedId else ids.first()
    PickerField(
        label = label, selected = current, items = ids, onSelected = onSelected,
        itemLabel = { id -> customers.firstOrNull { it.id == id }?.let { c -> if (c.village.isBlank()) c.name else "${c.name} (${c.village})" } ?: "" },
        modifier = modifier,
    )
}

/** Day (epoch day) from a date field value in milliseconds. */
fun dayOf(ms: Long): Long = DateFmt.epochDay(ms)

fun dayStartMs(epochDay: Long): Long = DateFmt.startOfDayMs(LocalDate.ofEpochDay(epochDay))

// ---- payment ----------------------------------------------------------------------------------------------------

/** Quick entry for money received (cash, UPI or bank; part or full payment). Place it in a page overlay. */
@Composable
fun PaymentSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    customers: List<Customer>,
    fixedCustomerId: Long?,
    billId: Long?,
    suggestedPaise: Long,
    onSaved: () -> Unit = {},
) {
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var customerId by remember(visible, fixedCustomerId) { mutableStateOf(fixedCustomerId ?: customers.firstOrNull()?.id) }
    var amount by remember(visible, suggestedPaise) { mutableStateOf(if (suggestedPaise > 0) Money.toInput(suggestedPaise) else "") }
    var method by remember(visible) { mutableStateOf(PaymentMethod.CASH) }
    var paidAt by remember(visible) { mutableStateOf(System.currentTimeMillis()) }
    var note by remember(visible) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    PumpSheet(visible, "Add payment", onDismiss) {
        if (fixedCustomerId == null) {
            CustomerPicker("Customer", customers, customerId, { customerId = it })
        }
        MoneyField("Amount received (\u20B9)", amount, { amount = it })
        if (suggestedPaise > 0) {
            ChipRow { Chip("Full balance ${Money.format(suggestedPaise)}", false) { amount = Money.toInput(suggestedPaise) } }
        }
        Segments(PaymentMethod.entries.map { it to it.label }, method, { method = it })
        DateTimeField("Date and time", paidAt, { paidAt = it }, maxMs = System.currentTimeMillis())
        FormField("Note (optional)", note, { note = it }, placeholder = "e.g. advance, part payment")
        PrimaryButton("Save payment", "checkmark", {
            val paise = Money.parse(amount)
            val target = customerId ?: customers.firstOrNull()?.id
            when {
                target == null -> error = "Select a customer first."
                paise == null || paise <= 0L -> error = "Enter the amount received."
                else -> scope.launchOp<Long>({ error = it }, { onSaved(); onDismiss() }) {
                    repo.addPayment(target, billId, paise, method, paidAt, note)
                }
            }
        }, Modifier.fillMaxWidth())
    }
    NoticeDialog(error) { error = null }
}

// ---- expense ----------------------------------------------------------------------------------------------------

@Composable
fun ExpenseSheet(
    visible: Boolean,
    editing: Expense?,
    customers: List<Customer>,
    fixedCustomerId: Long?,
    onDismiss: () -> Unit,
) {
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var title by remember(visible, editing) { mutableStateOf(editing?.title.orEmpty()) }
    var category by remember(visible, editing) { mutableStateOf(editing?.category ?: ExpenseCategory.DIESEL) }
    var amount by remember(visible, editing) { mutableStateOf(editing?.let { Money.toInput(it.amountPaise) } ?: "") }
    var dateMs by remember(visible, editing) { mutableStateOf(editing?.let { dayStartMs(it.dateDay) } ?: System.currentTimeMillis()) }
    var scopeKind by remember(visible, editing, fixedCustomerId) {
        mutableStateOf(if (fixedCustomerId != null) ExpenseScope.CUSTOMER else editing?.scope ?: ExpenseScope.GENERAL)
    }
    var customerId by remember(visible, editing, fixedCustomerId) {
        mutableStateOf(fixedCustomerId ?: editing?.customerId ?: customers.firstOrNull()?.id)
    }
    var notes by remember(visible, editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    PumpSheet(visible, if (editing == null) "Add expense" else "Edit expense", onDismiss) {
        FormField("What was it for?", title, { title = it }, placeholder = "e.g. Diesel for pump", capitalizeWords = true)
        PickerField("Category", category, ExpenseCategory.entries.toList(), { category = it }, { it.label })
        MoneyField("Amount (\u20B9)", amount, { amount = it })
        DateTimeField("Date", dateMs, { dateMs = it }, dateOnly = true, maxMs = System.currentTimeMillis())
        if (fixedCustomerId == null) {
            Segments(ExpenseScope.entries.map { it to it.label.substringBefore(' ') }, scopeKind, { scopeKind = it })
            MutedText(if (scopeKind == ExpenseScope.GENERAL) "Counts against the whole business." else "Counts against one customer's profit.")
            if (scopeKind == ExpenseScope.CUSTOMER) CustomerPicker("Customer", customers, customerId, { customerId = it })
        }
        FormField("Notes (optional)", notes, { notes = it })
        PrimaryButton("Save expense", "checkmark", {
            val paise = Money.parse(amount)
            if (paise == null || paise <= 0L) {
                error = "Enter the expense amount."
            } else {
                val kind = if (fixedCustomerId != null) ExpenseScope.CUSTOMER else scopeKind
                val owner = if (kind == ExpenseScope.CUSTOMER) (fixedCustomerId ?: customerId ?: customers.firstOrNull()?.id) else null
                scope.launchOp<Long>({ error = it }, { onDismiss() }) {
                    repo.saveExpense(
                        Expense(
                            id = editing?.id ?: 0L, dateDay = dayOf(dateMs), category = category, title = title,
                            amountPaise = paise, scope = kind, customerId = owner, notes = notes,
                        ),
                    )
                }
            }
        }, Modifier.fillMaxWidth())
    }
    NoticeDialog(error) { error = null }
}

// ---- oil purchase -------------------------------------------------------------------------------------------------

@Composable
fun OilSheet(visible: Boolean, editing: OilPurchase?, onDismiss: () -> Unit) {
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var dateMs by remember(visible, editing) { mutableStateOf(editing?.let { dayStartMs(it.purchaseDay) } ?: System.currentTimeMillis()) }
    var type by remember(visible, editing) { mutableStateOf(editing?.oilType ?: "Engine oil") }
    var litres by remember(visible, editing) { mutableStateOf(editing?.let { Litres.toInput(it.quantityMl) } ?: "") }
    var price by remember(visible, editing) { mutableStateOf(editing?.let { Money.toInput(it.pricePerLitrePaise) } ?: "") }
    var shop by remember(visible, editing) { mutableStateOf(editing?.shop.orEmpty()) }
    var notes by remember(visible, editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    val ml = Litres.parseToMl(litres.replace(",", ""))
    val perLitre = Money.parse(price)
    val total = if (ml != null && perLitre != null) Litres.totalPaise(ml, perLitre) else null

    PumpSheet(visible, if (editing == null) "Add oil purchase" else "Edit oil purchase", onDismiss) {
        DateTimeField("Purchase date", dateMs, { dateMs = it }, dateOnly = true, maxMs = System.currentTimeMillis())
        FormField("Oil type", type, { type = it }, placeholder = "e.g. 20W-40 engine oil", capitalizeWords = true)
        FormField(
            "Quantity (litres)", litres, { litres = cleanDecimal(it) }, placeholder = "0", keyboard = KeyboardType.Decimal,
        )
        MoneyField("Price per litre (\u20B9)", price, { price = it })
        DataRow("Total", if (total != null) Money.format(total) else "-", bold = true)
        FormField("Shop (optional)", shop, { shop = it }, capitalizeWords = true)
        FormField("Notes (optional)", notes, { notes = it })
        PrimaryButton("Save purchase", "checkmark", {
            when {
                ml == null || ml <= 0L -> error = "Enter the quantity in litres."
                perLitre == null -> error = "Enter the price per litre."
                else -> scope.launchOp<Long>({ error = it }, { onDismiss() }) {
                    repo.saveOilPurchase(
                        OilPurchase(
                            id = editing?.id ?: 0L, purchaseDay = dayOf(dateMs), oilType = type, quantityMl = ml,
                            pricePerLitrePaise = perLitre, totalPaise = 0L, shop = shop, notes = notes,
                        ),
                    )
                }
            }
        }, Modifier.fillMaxWidth())
    }
    NoticeDialog(error) { error = null }
}
