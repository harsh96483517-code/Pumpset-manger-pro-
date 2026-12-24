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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.PerfLevel
import com.pumpset.manager.core.PerformanceMode
import com.pumpset.manager.core.Phone
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.ThemeMode
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.FormField
import com.pumpset.manager.ui.LocalContainer
import com.pumpset.manager.ui.MoneyField
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PickerField
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.SwitchRow
import com.pumpset.manager.ui.cleanDecimal
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberPerfState
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot

@Composable
fun SettingsScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val owner = snapshot.owner
    val s = snapshot.settings
    val perf by rememberPerfState()
    val perfController = LocalContainer.current.perf

    var name by rememberSaveable { mutableStateOf(owner.name) }
    var business by rememberSaveable { mutableStateOf(owner.businessName) }
    var address by rememberSaveable { mutableStateOf(owner.address) }
    var mobile by rememberSaveable { mutableStateOf(owner.mobile) }
    var mobileError by remember { mutableStateOf<String?>(null) }
    var rate by rememberSaveable { mutableStateOf(Money.toInput(s.defaultRatePaise)) }
    var oilModeName by rememberSaveable { mutableStateOf(s.oilMode.name) }
    var oilValue by rememberSaveable { mutableStateOf(if (s.oilValuePaise > 0) Money.toInput(s.oilValuePaise) else "") }
    var roundUp by rememberSaveable { mutableStateOf(s.roundToRupee) }
    var stock by rememberSaveable { mutableStateOf(s.stockTracking) }
    var opening by rememberSaveable { mutableStateOf(if (s.openingStockMl > 0) Litres.toInput(s.openingStockMl) else "") }
    var prefix by rememberSaveable { mutableStateOf(s.billPrefix) }
    var nextNo by rememberSaveable { mutableStateOf(s.nextBillNo.toString()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val oilMode = OilMode.parse(oilModeName)

    fun save() {
        mobileError = Phone.validate(mobile)
        if (mobileError != null) return
        val ratePaise = Money.parse(rate) ?: run { notice = "Enter a valid default hourly rate."; return }
        val needsValue = oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR
        val oilPaise = if (needsValue && oilValue.isNotBlank()) Money.parse(oilValue) ?: run { notice = "The default oil amount is not valid."; return } else 0L
        val openingMl = if (stock && opening.isNotBlank()) Litres.parseToMl(opening) ?: run { notice = "The opening stock is not valid."; return } else 0L
        val next = nextNo.toLongOrNull()?.takeIf { it >= 1 } ?: run { notice = "The next bill number must be 1 or more."; return }
        scope.launchOp<Unit>({ notice = it }, {
            scope.launchOp<Unit>({ notice = it }, { info = "Your settings were saved." }) {
                repo.updateSettings {
                    it.copy(
                        defaultRatePaise = ratePaise, oilMode = oilMode, oilValuePaise = oilPaise, roundToRupee = roundUp,
                        stockTracking = stock, openingStockMl = openingMl, billPrefix = prefix, nextBillNo = next,
                    )
                }
            }
        }) { repo.updateOwner { it.copy(name = name, businessName = business, address = address, mobile = mobile) } }
    }

    PumpPage(
        bg = Bg.SETTINGS, title = "Settings", onBack = { nav.pop() }, bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            NoticeDialog(info, "Saved") { info = null }
            ConfirmDialog(
                visible = confirmClear, title = "Delete all business data?",
                message = "All customers, pump records, bills, payments, expenses and oil purchases will be deleted. Your settings stay. A safety copy is kept inside the app first.",
                confirmLabel = "Delete everything", destructive = true,
                onConfirm = {
                    confirmClear = false
                    scope.launchOp<Unit>({ notice = it }, { info = "All business data was deleted." }) { repo.clearBusinessData() }
                },
                onDismiss = { confirmClear = false },
            )
        },
    ) {
        item(key = "owner-label") { SectionLabel("Owner and business") }
        item(key = "owner") {
            Panel(spacing = 12.dp) {
                FormField("Your name", name, { name = it }, capitalizeWords = true)
                FormField("Business name", business, { business = it }, placeholder = "Shown on bills", capitalizeWords = true)
                FormField("Address", address, { address = it }, capitalizeWords = true)
                FormField(
                    "Mobile number", mobile, { mobile = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(15); mobileError = null },
                    error = mobileError, keyboard = KeyboardType.Phone,
                )
            }
        }

        item(key = "billing-label") { SectionLabel("Billing") }
        item(key = "billing") {
            Panel(spacing = 12.dp) {
                MoneyField("Default hourly rate (\u20B9)", rate, { rate = it })
                SwitchRow("Round bills to whole rupees", "Amounts are rounded to the nearest rupee.", roundUp) { roundUp = it }
                PickerField("Default oil deduction", oilMode, OilMode.entries.toList(), { oilModeName = it.name }, { it.label })
                MutedText(oilMode.hint)
                if (oilMode == OilMode.CUSTOMER || oilMode == OilMode.PER_HOUR) {
                    MoneyField(
                        if (oilMode == OilMode.CUSTOMER) "Oil amount per session (\u20B9)" else "Oil amount per hour (\u20B9)",
                        oilValue, { oilValue = it },
                    )
                }
                FormField("Bill number prefix", prefix, { prefix = it.take(12) })
                FormField("Next bill number", nextNo, { nextNo = it.filter { c -> c.isDigit() }.take(9) }, keyboard = KeyboardType.Number)
            }
        }

        item(key = "stock-label") { SectionLabel("Oil stock") }
        item(key = "stock") {
            Panel(spacing = 12.dp) {
                SwitchRow("Track oil stock", "Shows how much oil is left. Enter the oil used in every pump record.", stock) { stock = it }
                if (stock) {
                    FormField(
                        "Opening stock (litres)", opening, { opening = cleanDecimal(it) },
                        placeholder = "0", keyboard = KeyboardType.Decimal,
                    )
                }
            }
        }

        item(key = "save") { PrimaryButton("Save settings", "checkmark", ::save, Modifier.fillMaxWidth()) }

        item(key = "theme-label") { SectionLabel("Appearance") }
        item(key = "theme") {
            Panel(spacing = 10.dp) {
                Segments(
                    ThemeMode.entries.map { it to it.label }, s.themeMode,
                    { mode -> scope.launchOp<Unit>({ notice = it }) { repo.updateSettings { it.copy(themeMode = mode) } } },
                )
                MutedText("The theme changes immediately.")
            }
        }

        item(key = "perf-label") { SectionLabel("Performance") }
        item(key = "perf") {
            Panel(spacing = 10.dp) {
                PickerField(
                    "Visual quality", perf.mode, PerformanceMode.entries.toList(), { perfController.setMode(it) },
                    { if (it == PerformanceMode.AUTO) "Auto (${perf.autoLevel.label})" else it.label },
                )
                MutedText(
                    when (perf.mode) {
                        PerformanceMode.AUTO -> {
                            val gb = (perf.device.totalRamMb + 512L) / 1024L
                            "Chosen for this phone: ${perf.autoLevel.label} ($gb GB memory${if (perf.device.powerSave) ", battery saver on" else ""})."
                        }
                        PerformanceMode.HIGH -> levelHint(PerfLevel.HIGH)
                        PerformanceMode.BALANCED -> levelHint(PerfLevel.BALANCED)
                        PerformanceMode.PERFORMANCE -> levelHint(PerfLevel.PERFORMANCE)
                    },
                )
                MutedText("It only changes how the app looks and animates. Your data is never affected. It applies at once on this phone and is not part of a backup.")
            }
        }

        item(key = "data-label") { SectionLabel("Data") }
        item(key = "data") {
            Panel(spacing = 10.dp) {
                SoftButton("Backup and restore", "externaldrive", { nav.push(Routes.BACKUP, "") }, Modifier.fillMaxWidth())
                SoftButton("About PumpSet Manager Pro", "info.circle", { nav.push(Routes.ABOUT, "") }, Modifier.fillMaxWidth())
                SoftButton("Delete all business data", "trash", { confirmClear = true }, Modifier.fillMaxWidth(), destructive = true)
            }
        }
    }
}

private fun levelHint(level: PerfLevel): String = when (level) {
    PerfLevel.HIGH -> "Full Liquid Glass: refraction, blur, moving wallpaper and animated bubbles. Best on fast phones; uses the most battery."
    PerfLevel.BALANCED -> "Blurred glass without the refraction effect, lighter animation and a still wallpaper. A good middle for most phones."
    PerfLevel.PERFORMANCE -> "Solid panels, no blur and no background animation, and lighter wallpaper images. Smoothest on older and low-memory phones."
}
