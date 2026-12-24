package com.pumpset.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.CustomerStats
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Phone
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.ui.Avatar
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.Palette
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PickerField
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.Segments
import com.pumpset.manager.ui.StatusPill
import com.pumpset.manager.ui.ToolbarIcon
import com.pumpset.manager.ui.rememberDerived
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioTextField

@Composable
fun CustomersScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    var query by rememberSaveable { mutableStateOf("") }
    var village by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }

    val statsOrNull = rememberDerived(snapshot) { Stats.customerStats(it) }
    val stats = statsOrNull ?: emptyList()
    val villages = remember(snapshot) {
        snapshot.customers.map { it.village.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }
    }
    if (village.isNotEmpty() && village !in villages) village = ""

    val shown = remember(stats, query, village, sort) {
        val q = query.trim().lowercase()
        val qDigits = query.filter { it.isDigit() }
        stats.filter { s ->
            val c = s.customer
            (village.isEmpty() || c.village.trim() == village) &&
                (q.isEmpty() || c.name.lowercase().contains(q) || c.village.lowercase().contains(q) ||
                    (qDigits.length >= 3 && Phone.digits(c.mobile).contains(qDigits)))
        }.let { list ->
            when (sort) {
                1 -> list.sortedByDescending { it.pending }
                2 -> list.sortedByDescending { it.lastActivityAt }
                else -> list.sortedBy { it.customer.name.lowercase() }
            }
        }
    }
    val empty = snapshot.customers.isEmpty()

    PumpPage(
        bg = if (empty) Bg.EMPTY_STATE else Bg.CUSTOMER_LIST,
        title = "Customers",
        subtitle = if (empty) null else if (statsOrNull == null) "${snapshot.customers.size} customers" else
            "${snapshot.customers.size} customers, pending ${Money.format(Stats.totalPending(stats))}",
        bottomPadding = bottomPad,
        actions = { ToolbarIcon("plus", "Add customer") { nav.push(Routes.CUSTOMER_FORM, "new") } },
    ) {
        if (empty) {
            item(key = "empty") {
                EmptyState(
                    "person.2", "No customers yet",
                    "Add the farmers or people you run the pump for. Every pump record, bill and payment is kept under their own profile.",
                    "Add customer",
                ) { nav.push(Routes.CUSTOMER_FORM, "new") }
            }
        } else {
            item(key = "filters") {
                Panel(spacing = 10.dp, padding = 14.dp) {
                    GlasmioTextField(
                        value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = "Search name, village or mobile",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                    if (villages.isNotEmpty()) {
                        PickerField(
                            "Village", village, listOf("") + villages, { village = it },
                            { if (it.isEmpty()) "All villages" else it },
                        )
                    }
                    Segments(listOf(0 to "Name", 1 to "Pending", 2 to "Recent"), sort, { sort = it })
                }
            }
            if (shown.isEmpty() && statsOrNull != null) {
                item(key = "none") { Panel { MutedText("No customer matches your search.") } }
            }
            items(shown.size, key = { shown[it].customer.id }) { index ->
                CustomerCard(shown[index]) { nav.push(Routes.CUSTOMER, shown[index].customer.id) }
            }
        }
    }
}

@Composable
private fun CustomerCard(s: CustomerStats, onClick: () -> Unit) {
    val c = s.customer
    Panel(onClick = onClick, spacing = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.name, 48.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    c.name, style = IosTypography.headline, fontWeight = FontWeight.Bold,
                    color = LocalGlassColors.current.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                MutedText(
                    listOf(c.village, if (c.mobile.isBlank()) "" else Phone.pretty(c.mobile)).filter { it.isNotBlank() }
                        .joinToString("  |  ").ifEmpty { "No village or mobile" },
                    maxLines = 1,
                )
            }
            val pending = s.pending
            when {
                pending > 0 -> StatusPill("Due ${Money.format(pending)}", Palette.red)
                s.totals.sessions > 0 -> StatusPill(if (pending < 0) "Advance" else "Settled", Palette.green)
                else -> StatusPill("New", Palette.blue)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Hours", TimeCalc.short(s.totals.durationMs), Modifier.weight(1f))
            MiniStat("Amount", Money.format(s.totals.net), Modifier.weight(1f))
            MiniStat("Received", Money.format(s.received), Modifier.weight(1f))
        }
    }
}

@Composable
fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = IosTypography.caption1, color = LocalGlassColors.current.secondaryContent)
        Text(
            value, style = IosTypography.subheadline, fontWeight = FontWeight.SemiBold,
            color = LocalGlassColors.current.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
