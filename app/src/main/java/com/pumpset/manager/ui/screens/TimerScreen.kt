package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.CustomerPicker
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.DateTimeField
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.StatusPill
import com.pumpset.manager.ui.SwitchRow
import com.pumpset.manager.ui.launchOp
import com.pumpset.manager.ui.rememberNow
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors

/** Live pump timer: select a customer, start, pause, resume and stop. State lives in the database, so it survives restarts. */
@Composable
fun TimerScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val active = snapshot.activeSession
    var chosen by rememberSaveable { mutableLongStateOf(-1L) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var manualStart by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    PumpPage(
        bg = Bg.LIVE_TIMER,
        title = "Pump Timer",
        subtitle = if (active != null) "Pump is ${if (active.status == SessionStatus.RUNNING) "running" else "paused"}" else "Ready to start",
        bottomPadding = bottomPad,
        ripples = active?.status == SessionStatus.RUNNING,
        overlay = {
            NoticeDialog(notice) { notice = null }
            ConfirmDialog(
                visible = confirmDiscard, title = "Discard this run?",
                message = "The timer will be deleted and no bill will be made.",
                confirmLabel = "Discard", destructive = true,
                onConfirm = {
                    confirmDiscard = false
                    val id = active?.id
                    if (id != null) scope.launchOp<Unit>({ notice = it }) { repo.discardActiveSession(id) }
                },
                onDismiss = { confirmDiscard = false },
            )
        },
    ) {
        when {
            snapshot.customers.isEmpty() -> item(key = "empty") {
                EmptyState(
                    "person.crop.circle.badge.plus", "Add a customer first",
                    "The pump timer always runs for one customer, so their hours and bill stay in their profile.",
                    "Add customer",
                ) { nav.push(Routes.CUSTOMER_FORM, "new") }
            }
            active != null -> {
                val customer = snapshot.customer(active.customerId)
                item(key = "live") { LiveTimerCard(active, customer?.name ?: "Customer") }
                item(key = "details") {
                    Panel(spacing = 8.dp) {
                        DataRow("Customer", customer?.name ?: "-", bold = true)
                        DataRow("Started", DateFmt.dateTime(active.startAt))
                        val rate = customer?.hourlyRatePaise ?: snapshot.settings.defaultRatePaise
                        DataRow("Rate", Money.format(rate) + " per hour")
                    }
                }
                item(key = "controls") {
                    Panel(spacing = 10.dp) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (active.status == SessionStatus.RUNNING) {
                                SoftButton("Pause", "pause.fill", {
                                    scope.launchOp<Unit>({ notice = it }) { repo.pauseSession(active.id) }
                                }, Modifier.weight(1f))
                            } else {
                                SoftButton("Resume", "play.fill", {
                                    scope.launchOp<Unit>({ notice = it }) { repo.resumeSession(active.id) }
                                }, Modifier.weight(1f))
                            }
                            SoftButton("Discard", "trash", { confirmDiscard = true }, Modifier.weight(1f), destructive = true)
                        }
                        PrimaryButton("Stop pump", "stop.fill", {
                            nav.push(Routes.STOP, System.currentTimeMillis())
                        }, Modifier.fillMaxWidth())
                        MutedText("Stop opens a confirmation where you can check the time, rate and deductions before the bill is made.")
                    }
                }
            }
            else -> {
                item(key = "start") {
                    Panel(spacing = 12.dp) {
                        CustomerPicker("Customer", snapshot.customers, chosen.takeIf { it > 0 }, { chosen = it })
                        SwitchRow(
                            "Set start time manually", "Use this when the pump was already started earlier.",
                            manual,
                        ) { on ->
                            manual = on
                            if (on) manualStart = System.currentTimeMillis()
                        }
                        if (manual) {
                            DateTimeField("Started at", manualStart, { manualStart = it }, maxMs = System.currentTimeMillis())
                        }
                        PrimaryButton("Start pump", "play.fill", {
                            val id = chosen.takeIf { it > 0 && snapshot.customer(it) != null } ?: snapshot.customers.first().id
                            val startAt = if (manual) manualStart else System.currentTimeMillis()
                            scope.launchOp<Long>({ notice = it }) { repo.startSession(id, startAt) }
                        }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        item(key = "tools") {
            Panel(spacing = 10.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Time calculator", "plusminus", { nav.push(Routes.CALCULATOR, chosen.takeIf { it > 0 } ?: "") }, Modifier.weight(1f))
                    SoftButton("Add record", "square.and.pencil", { nav.push(Routes.RECORD_FORM, chosen.takeIf { it > 0 } ?: "") }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LiveTimerCard(session: PumpSession, customerName: String) {
    val now by rememberNow(1000L)
    val running = session.status == SessionStatus.RUNNING
    Panel(spacing = 10.dp, padding = 22.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                customerName, style = IosTypography.headline, fontWeight = FontWeight.Bold,
                color = LocalGlassColors.current.content, maxLines = 1, modifier = Modifier.weight(1f),
            )
            StatusPill(if (running) "RUNNING" else "PAUSED", if (running) Palette.green else Palette.orange)
        }
        Text(
            TimeCalc.clock(session.runningMs(now)),
            style = IosTypography.largeTitle.copy(fontSize = 52.sp, fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        MutedText(
            "Started ${DateFmt.dateTime(session.startAt)}",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
