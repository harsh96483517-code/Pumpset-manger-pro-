package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Phone
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.FormField
import com.pumpset.manager.ui.MoneyField
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PickerField
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot

/** Add (id == null) or edit a customer profile. */
@Composable
fun CustomerFormScreen(nav: Navigator, customerId: Long?, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val existing = remember(customerId, snapshot.customers.size) { snapshot.customer(customerId) }

    var name by rememberSaveable(customerId) { mutableStateOf(existing?.name.orEmpty()) }
    var mobile by rememberSaveable(customerId) { mutableStateOf(existing?.mobile.orEmpty()) }
    var village by rememberSaveable(customerId) { mutableStateOf(existing?.village.orEmpty()) }
    var address by rememberSaveable(customerId) { mutableStateOf(existing?.address.orEmpty()) }
    var notes by rememberSaveable(customerId) { mutableStateOf(existing?.notes.orEmpty()) }
    var rate by rememberSaveable(customerId) { mutableStateOf(existing?.hourlyRatePaise?.let { Money.toInput(it) }.orEmpty()) }
    var oilName by rememberSaveable(customerId) { mutableStateOf(existing?.oilMode?.name.orEmpty()) }
    var oilValue by rememberSaveable(customerId) { mutableStateOf(existing?.oilValuePaise?.let { Money.toInput(it) }.orEmpty()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var mobileError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val oilMode = OilMode.parseOrNull(oilName.ifEmpty { null })
    val rateHint = "Default ${Money.format(snapshot.settings.defaultRatePaise)} per hour"

    fun save() {
        nameError = if (name.isBlank()) "Enter the customer's name." else null
        mobileError = Phone.validate(mobile)
        if (nameError != null || mobileError != null) return
        val ratePaise = if (rate.isBlank()) null else Money.parse(rate)
        if (rate.isNotBlank() && ratePaise == null) { notice = "The hourly rate is not a valid amount."; return }
        val oilPaise = if (oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR) {
            if (oilValue.isBlank()) 0L else Money.parse(oilValue)
        } else null
        if (oilValue.isNotBlank() && (oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR) && oilPaise == null) {
            notice = "The oil amount is not a valid amount."; return
        }
        val customer = Customer(
            id = existing?.id ?: 0L, name = name, mobile = mobile, village = village, address = address, notes = notes,
            hourlyRatePaise = ratePaise, oilMode = oilMode, oilValuePaise = oilPaise,
            createdAt = existing?.createdAt ?: 0L,
        )
        scope.launchOp<Long>({ notice = it }, { id ->
            if (existing == null) nav.replaceTop(Routes.CUSTOMER, id) else nav.pop()
        }) { repo.saveCustomer(customer) }
    }

    PumpPage(
        bg = Bg.ADD_CUSTOMER,
        title = if (existing == null) "Add customer" else "Edit customer",
        onBack = { nav.pop() },
        bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            ConfirmDialog(
                visible = confirmDelete, title = "Delete customer?",
                message = "${existing?.name.orEmpty()} and all their pump records, bills, payments and expenses will be deleted. This cannot be undone.",
                confirmLabel = "Delete", destructive = true,
                onConfirm = {
                    confirmDelete = false
                    val id = existing?.id
                    if (id != null) scope.launchOp<Unit>({ notice = it }, { nav.pop() }) { repo.deleteCustomer(id) }
                },
                onDismiss = { confirmDelete = false },
            )
        },
    ) {
        item(key = "basic") {
            Panel(spacing = 12.dp) {
                FormField("Name", name, { name = it; nameError = null }, placeholder = "Customer name", error = nameError, capitalizeWords = true)
                FormField(
                    "Mobile number", mobile, { mobile = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(15); mobileError = null },
                    placeholder = "10-digit mobile", error = mobileError, keyboard = KeyboardType.Phone,
                )
                FormField("Village", village, { village = it }, placeholder = "Village or area", capitalizeWords = true)
                FormField("Address (optional)", address, { address = it }, capitalizeWords = true)
                FormField("Notes (optional)", notes, { notes = it })
            }
        }
        item(key = "billing") {
            Panel(spacing = 12.dp) {
                MoneyField("Hourly rate for this customer (\u20B9)", rate, { rate = it }, placeholder = "Leave empty to use the default")
                MutedText(rateHint)
                PickerField(
                    "Oil deduction", oilMode, listOf<OilMode?>(null) + OilMode.entries, { oilName = it?.name.orEmpty() },
                    { it?.label ?: "Use default (Settings)" },
                )
                MutedText(oilMode?.hint ?: "The default from Settings is used for this customer's pump records.")
                if (oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR) {
                    MoneyField(
                        if (oilMode == OilMode.CUSTOMER) "Oil amount per session (\u20B9)" else "Oil amount per hour (\u20B9)",
                        oilValue, { oilValue = it },
                    )
                }
            }
        }
        item(key = "save") {
            PrimaryButton("Save customer", "checkmark", ::save, Modifier.fillMaxWidth())
        }
        if (existing != null) {
            item(key = "delete") {
                SoftButton("Delete customer", "trash", { confirmDelete = true }, Modifier.fillMaxWidth(), destructive = true)
            }
        }
        item(key = "space") { Spacer(Modifier.height(8.dp)) }
    }
}
