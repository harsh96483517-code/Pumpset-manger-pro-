package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.SessionAmounts
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.AppSettings
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.FinishRequest
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.PaymentMethod
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.CustomerPicker
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.DateTimeField
import com.pumpset.manager.ui.FormField
import com.pumpset.manager.ui.MoneyField
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PickerField
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot

/** Editable fields of one pump record (shared by "Stop pump" and "Add pump record"). */
@Stable
class RecordFormState {
    var customerId by mutableStateOf<Long?>(null)
    var startMs by mutableLongStateOf(0L)
    var endMs by mutableLongStateOf(0L)
    var timesEdited by mutableStateOf(false)
    var rate by mutableStateOf("")
    var oilMode by mutableStateOf(OilMode.GENERAL)
    var oilValue by mutableStateOf("")
    var other by mutableStateOf("")
    var oilMl by mutableStateOf("")
    var notes by mutableStateOf("")
    var payment by mutableStateOf("")
    var method by mutableStateOf(PaymentMethod.CASH)

    /** Fills rate and oil fields from the customer, falling back to the defaults in Settings. */
    fun applyDefaults(customer: Customer?, settings: AppSettings) {
        rate = Money.toInput(customer?.hourlyRatePaise ?: settings.defaultRatePaise)
        oilMode = customer?.oilMode ?: settings.oilMode
        val value = customer?.oilValuePaise ?: settings.oilValuePaise
        oilValue = if (value > 0) Money.toInput(value) else ""
    }
}

/** The result of reading the form: either a request that can be saved, or what is wrong. */
class RecordPreview(
    val durationMs: Long,
    val amounts: SessionAmounts?,
    val request: FinishRequest?,
    val error: String?,
    val paymentPaise: Long,
)

fun RecordFormState.preview(
    settings: AppSettings,
    sessionId: Long?,
    liveDurationMs: Long?,
): RecordPreview {
    val duration = if (liveDurationMs != null && !timesEdited) liveDurationMs else endMs - startMs
    fun fail(message: String) = RecordPreview(duration.coerceAtLeast(0L), null, null, message, 0L)

    val customer = customerId ?: return fail("Select a customer first.")
    if (endMs <= startMs) return fail("The end time must be after the start time.")
    if (duration <= 0L) return fail("The pump running time is zero.")
    val ratePaise = Money.parse(rate) ?: return fail("Enter the hourly rate.")
    val needsValue = oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR || oilMode == OilMode.MANUAL
    val oilPaise = if (needsValue && oilValue.isNotBlank()) Money.parse(oilValue) ?: return fail("The oil amount is not valid.") else 0L
    val otherPaise = if (other.isBlank()) 0L else Money.parse(other) ?: return fail("The other deduction is not valid.")
    val paymentPaise = if (payment.isBlank()) 0L else Money.parse(payment) ?: return fail("The payment amount is not valid.")
    val ml = if (settings.stockTracking && oilMl.isNotBlank()) Litres.parseToMl(oilMl) ?: return fail("The oil quantity is not valid.") else 0L

    val amounts = Billing.compute(duration, ratePaise, oilMode, oilPaise, otherPaise, settings.roundToRupee)
    Billing.validate(amounts)?.let { return RecordPreview(duration, amounts, null, it, paymentPaise) }
    if (paymentPaise > amounts.netPaise) {
        return RecordPreview(duration, amounts, null, "The payment is more than the net amount ${Money.format(amounts.netPaise)}. Record advances later from the customer's profile.", paymentPaise)
    }
    val request = FinishRequest(
        customerId = customer, sessionId = sessionId, startAt = startMs, endAt = endMs, durationMs = duration,
        ratePaise = ratePaise, oilMode = oilMode, oilValuePaise = oilPaise, otherDeductionPaise = otherPaise,
        oilMl = ml, notes = notes, paymentPaise = paymentPaise, paymentMethod = method,
    )
    return RecordPreview(duration, amounts, request, null, paymentPaise)
}

/**
 * The full form page: customer, times, billing, live bill preview, payment and notes.
 * Saving writes the record, its bill and the optional payment in one transaction, then opens the bill.
 */
@Composable
fun RecordFormPage(
    nav: Navigator,
    bottomPad: Dp,
    bg: Bg,
    title: String,
    subtitle: String?,
    state: RecordFormState,
    customers: List<Customer>,
    customerLocked: Boolean,
    session: PumpSession?,
    liveDurationMs: Long?,
    saveLabel: String,
    busy: Boolean,
    onBusy: (Boolean) -> Unit,
) {
    val snapshot by rememberSnapshot()
    val settings = snapshot.settings
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val view = state.preview(settings, session?.id, liveDurationMs)
    val customer = snapshot.customer(state.customerId)
    val modeNeedsValue = state.oilMode == OilMode.CUSTOMER || state.oilMode == OilMode.PER_HOUR || state.oilMode == OilMode.MANUAL

    PumpPage(
        bg = bg, title = title, subtitle = subtitle, onBack = { nav.pop() }, bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            ConfirmDialog(
                visible = confirmDiscard, title = "Discard this record?",
                message = "The pump time will be deleted and no bill will be made.",
                confirmLabel = "Discard", destructive = true,
                onConfirm = {
                    confirmDiscard = false
                    val id = session?.id
                    if (id != null) {
                        onBusy(true)
                        scope.launchOp<Unit>({ onBusy(false); notice = it }, { nav.pop() }) { repo.discardActiveSession(id) }
                    }
                },
                onDismiss = { confirmDiscard = false },
            )
        },
    ) {
        if (!customerLocked) {
            item(key = "customer") {
                Panel {
                    CustomerPicker("Customer", customers, state.customerId, { id ->
                        state.customerId = id
                        state.applyDefaults(snapshot.customer(id), settings)
                    })
                }
            }
        } else if (customer != null) {
            item(key = "customer-fixed") {
                Panel(spacing = 2.dp) {
                    MutedText("Customer")
                    DataRow("Name", customer.name, bold = true)
                    if (customer.village.isNotBlank()) DataRow("Village", customer.village)
                }
            }
        }

        item(key = "times") {
            Panel(spacing = 12.dp) {
                DateTimeField("Start", state.startMs, { state.startMs = it; state.timesEdited = true }, maxMs = now)
                DateTimeField("End", state.endMs, { state.endMs = it; state.timesEdited = true }, maxMs = now)
                DataRow("Running time", TimeCalc.human(view.durationMs), bold = true)
                if (liveDurationMs != null && !state.timesEdited && liveDurationMs < state.endMs - state.startMs) {
                    MutedText("Paused time is not counted.")
                }
            }
        }

        item(key = "billing") {
            Panel(spacing = 12.dp) {
                MoneyField("Rate per hour (\u20B9)", state.rate, { state.rate = it })
                PickerField("Oil deduction", state.oilMode, OilMode.entries.toList(), { state.oilMode = it }, { it.label })
                MutedText(state.oilMode.hint)
                if (modeNeedsValue) {
                    MoneyField(
                        if (state.oilMode == OilMode.PER_HOUR) "Oil amount per hour (\u20B9)" else "Oil deduction (\u20B9)",
                        state.oilValue, { state.oilValue = it },
                    )
                }
                MoneyField("Other deduction (\u20B9)", state.other, { state.other = it }, placeholder = "0")
                if (settings.stockTracking) {
                    FormField(
                        "Oil used from stock (litres)", state.oilMl, { state.oilMl = com.pumpset.manager.ui.cleanDecimal(it) },
                        placeholder = "0", keyboard = KeyboardType.Decimal,
                    )
                }
            }
        }

        item(key = "preview-label") { SectionLabel("Bill preview") }
        item(key = "preview") {
            Panel(spacing = 8.dp) {
                val a = view.amounts
                DataRow("Running time", TimeCalc.human(view.durationMs))
                DataRow("Gross amount", if (a != null) Money.format(a.grossPaise) else "-")
                DataRow("Oil deduction", if (a != null) "-" + Money.format(a.oilPaise) else "-")
                DataRow("Other deduction", if (a != null) "-" + Money.format(a.otherPaise) else "-")
                DataRow("Net payable", if (a != null) Money.format(a.netPaise) else "-", bold = true, valueColor = Palette.green)
                if (a != null && view.paymentPaise > 0L) {
                    DataRow("Received now", Money.format(view.paymentPaise))
                    DataRow("Balance", Money.format(Billing.balance(a.netPaise, view.paymentPaise)), bold = true, valueColor = Palette.orange)
                }
                if (view.error != null) {
                    MutedText(view.error)
                }
            }
        }

        item(key = "payment") {
            Panel(spacing = 12.dp) {
                MoneyField("Payment received now (\u20B9)", state.payment, { state.payment = it }, placeholder = "0 (optional)")
                Segments(PaymentMethod.entries.map { it to it.label }, state.method, { state.method = it })
                FormField("Notes (optional)", state.notes, { state.notes = it }, placeholder = "e.g. field name, crop")
            }
        }

        item(key = "save") {
            PrimaryButton(
                saveLabel, "checkmark",
                {
                    val request = view.request
                    if (request == null) {
                        notice = view.error ?: "Check the form."
                    } else {
                        onBusy(true)
                        scope.launchOp<Long>({ onBusy(false); notice = it }, { billId -> nav.replaceTop(Routes.BILL, billId) }) {
                            repo.finish(request)
                        }
                    }
                },
                Modifier.fillMaxWidth(), enabled = !busy,
            )
        }
        if (session != null) {
            item(key = "discard") {
                SoftButton("Discard record", "trash", { confirmDiscard = true }, Modifier.fillMaxWidth(), destructive = true)
            }
        }
    }
}
