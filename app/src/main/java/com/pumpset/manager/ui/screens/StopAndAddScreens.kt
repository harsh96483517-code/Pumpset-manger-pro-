package com.pumpset.manager.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.rememberSnapshot

/**
 * Confirmation screen after "Stop". The end time is frozen when Stop was tapped; the running
 * session stays in the database until the bill is saved, so backing out loses nothing.
 */
@Composable
fun StopConfirmScreen(nav: Navigator, endMs: Long, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val session = snapshot.activeSession
    var busy by remember { mutableStateOf(false) }

    if (session == null) {
        // The session is gone (saved elsewhere or discarded). While a save of our own is in flight, wait for it.
        LaunchedEffect(busy) { if (!busy) nav.pop() }
        PumpPage(bg = Bg.ADD_PUMP_RECORD, title = "Stop pump", onBack = { nav.pop() }, bottomPadding = bottomPad) {}
        return
    }

    val frozenEnd = remember(session.id) { minOf(endMs, System.currentTimeMillis()).coerceAtLeast(session.startAt + 1000L) }
    val state = remember(session.id) {
        RecordFormState().also {
            it.customerId = session.customerId
            it.startMs = session.startAt
            it.endMs = frozenEnd
            it.applyDefaults(snapshot.customer(session.customerId), snapshot.settings)
        }
    }
    val live = session.runningMs(state.endMs)

    RecordFormPage(
        nav = nav, bottomPad = bottomPad, bg = Bg.ADD_PUMP_RECORD, title = "Stop pump",
        subtitle = "${snapshot.customer(session.customerId)?.name.orEmpty()}, started ${DateFmt.dateTime(session.startAt)}",
        state = state, customers = snapshot.customers, customerLocked = true, session = session,
        liveDurationMs = live, saveLabel = "Save and make bill", busy = busy, onBusy = { busy = it },
    )
}

/** Manual pump record for work that was not timed live. */
@Composable
fun AddRecordScreen(nav: Navigator, customerId: Long?, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    var busy by remember { mutableStateOf(false) }
    if (snapshot.customers.isEmpty()) {
        PumpPage(bg = Bg.EMPTY_STATE, title = "Add pump record", onBack = { nav.pop() }, bottomPadding = bottomPad) {
            item(key = "empty") {
                EmptyState("person.crop.circle.badge.plus", "Add a customer first", "A pump record always belongs to a customer.", "Add customer") {
                    nav.replaceTop(Routes.CUSTOMER_FORM, "new")
                }
            }
        }
        return
    }
    val state = remember {
        RecordFormState().also {
            val firstId = if (customerId != null && snapshot.customer(customerId) != null) customerId else snapshot.customers.first().id
            val end = System.currentTimeMillis() / 60_000L * 60_000L
            it.customerId = firstId
            it.endMs = end
            it.startMs = end - 60L * 60_000L
            it.timesEdited = true
            it.applyDefaults(snapshot.customer(firstId), snapshot.settings)
        }
    }
    RecordFormPage(
        nav = nav, bottomPad = bottomPad, bg = Bg.ADD_PUMP_RECORD, title = "Add pump record",
        subtitle = "Duration " + TimeCalc.human((state.endMs - state.startMs).coerceAtLeast(0L)),
        state = state, customers = snapshot.customers, customerLocked = false, session = null,
        liveDurationMs = null, saveLabel = "Save record and make bill", busy = busy, onBusy = { busy = it },
    )
}
