package com.pumpset.manager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.Csv
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Report
import com.pumpset.manager.core.ReportEngine
import com.pumpset.manager.core.ReportKind
import com.pumpset.manager.core.ReportTable
import com.pumpset.manager.data.OwnerProfile
import com.pumpset.manager.data.Snapshot
import com.pumpset.manager.export.ReportPdf
import com.pumpset.manager.export.Share
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.Chip
import com.pumpset.manager.ui.ChipRow
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.DateTimeField
import com.pumpset.manager.ui.EmptyState
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PickerField
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.Routes
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.rememberDerived
import com.pumpset.manager.ui.dayOf
import com.pumpset.manager.ui.dayStartMs
import com.pumpset.manager.ui.rememberSnapshot
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Which report is selected and for which period / customer. */
@Stable
class ReportQuery(initialKind: ReportKind, initialCustomerId: Long = -1L) {
    var kind by mutableStateOf(initialKind)
    var anchor by mutableLongStateOf(LocalDate.now().toEpochDay())
    var customFrom by mutableLongStateOf(LocalDate.now().minusDays(6).toEpochDay())
    var customTo by mutableLongStateOf(LocalDate.now().toEpochDay())
    var customerId by mutableLongStateOf(initialCustomerId)

    fun range(): Pair<LocalDate, LocalDate> =
        if (kind == ReportKind.CUSTOM) LocalDate.ofEpochDay(customFrom) to LocalDate.ofEpochDay(customTo)
        else ReportEngine.rangeFor(kind, LocalDate.ofEpochDay(anchor))

    fun shift(direction: Int) {
        val day = LocalDate.ofEpochDay(anchor)
        anchor = when (kind) {
            ReportKind.DAILY -> day.plusDays(direction.toLong())
            ReportKind.WEEKLY -> day.plusWeeks(direction.toLong())
            ReportKind.YEARLY -> day.plusYears(direction.toLong())
            else -> day.plusMonths(direction.toLong())
        }.toEpochDay()
    }

    fun build(snapshot: Snapshot): Report {
        val (from, to) = range()
        return ReportEngine.build(kind, from, to, snapshot, customerId.takeIf { it > 0 })
    }
}

/**
 * The report for [query]. A big database builds it on a background thread (see [rememberDerived]); the previous report
 * stays on screen meanwhile. Null when [enabled] is false (the report is not on screen) or before the first result.
 */
@Composable
fun rememberReport(query: ReportQuery, snapshot: Snapshot, enabled: Boolean = true): Report? {
    if (!enabled) return null
    val kind = query.kind
    val (from, to) = query.range()
    val customerId = query.customerId.takeIf { it > 0 }
    return rememberDerived(snapshot, listOf(kind, from, to, customerId)) { ReportEngine.build(kind, from, to, it, customerId) }
}

@Composable
fun ReportsScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val query = remember { ReportQuery(ReportKind.MONTHLY) }
    val report = rememberReport(query, snapshot)
    PumpPage(
        bg = Bg.REPORTS, title = "Reports", subtitle = report?.subtitle, bottomPadding = bottomPad,
    ) {
        item(key = "shortcuts") {
            Panel(spacing = 10.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Bills", "doc.text", { nav.push(Routes.BILLS, "") }, Modifier.weight(1f))
                    SoftButton("Payments", "banknote", { nav.push(Routes.PAYMENTS, "") }, Modifier.weight(1f))
                }
            }
        }
        reportControls(query, snapshot, ReportKind.entries.toList(), showCustomerFilter = true)
        if (report != null) reportContent(report, snapshot.owner, "main")
    }
}

/** Report kind chips, period navigator and (optionally) the customer filter. */
fun LazyListScope.reportControls(
    query: ReportQuery,
    snapshot: Snapshot,
    kinds: List<ReportKind>,
    showCustomerFilter: Boolean,
) {
    item(key = "report-controls") {
        Panel(spacing = 12.dp) {
            ChipRow { kinds.forEach { k -> Chip(k.label, query.kind == k) { query.kind = k } } }
            if (query.kind == ReportKind.CUSTOM) {
                DateTimeField("From", dayStartMs(query.customFrom), { query.customFrom = dayOf(it) }, dateOnly = true)
                DateTimeField("To", dayStartMs(query.customTo), { query.customTo = dayOf(it) }, dateOnly = true)
                if (query.customTo < query.customFrom) MutedText("The end date is before the start date.")
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlasmioIconButton(onClick = { query.shift(-1) }) { SfIcon("chevron.left", "Previous period") }
                    Text(
                        ReportEngine.periodText(query.range().first, query.range().second),
                        style = IosTypography.headline, fontWeight = FontWeight.SemiBold,
                        color = LocalGlassColors.current.content, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    GlasmioIconButton(onClick = { query.shift(1) }) { SfIcon("chevron.right", "Next period") }
                }
            }
            if (showCustomerFilter && snapshot.customers.isNotEmpty()) {
                val ids = listOf(-1L) + snapshot.customers.map { it.id }
                PickerField(
                    "Customer", query.customerId.takeIf { it in ids } ?: -1L, ids, { query.customerId = it },
                    { id -> if (id < 0) "All customers" else snapshot.customer(id)?.name.orEmpty() },
                )
            }
        }
    }
}

/** Summary, tables and the PDF / CSV / print actions for one report. */
fun LazyListScope.reportContent(report: Report, owner: OwnerProfile, keyPrefix: String) {
    item(key = "$keyPrefix-summary") {
        Panel(spacing = 8.dp) {
            Text(report.title, style = IosTypography.title3, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
            MutedText(report.subtitle)
            report.summary.forEach { (label, value) -> DataRow(label, value) }
        }
    }
    if (report.isEmpty) {
        item(key = "$keyPrefix-empty") {
            EmptyState("doc.text.magnifyingglass", "No records", "Nothing was recorded in this period.")
        }
    }
    report.tables.forEachIndexed { index, table ->
        if (table.rows.isNotEmpty()) {
            item(key = "$keyPrefix-table-$index") {
                Panel(spacing = 8.dp, padding = 12.dp) {
                    Text(table.title, style = IosTypography.headline, fontWeight = FontWeight.Bold, color = LocalGlassColors.current.content)
                    ReportTableView(table)
                }
            }
        }
    }
    item(key = "$keyPrefix-export") { ReportExport(report, owner) }
}

private const val MAX_TABLE_ROWS = 200
private const val TABLE_PAGE = 40

/**
 * A report table. It is not a lazy list (it sits inside a card), so only [TABLE_PAGE] rows are composed at first and
 * "Show more" adds the next page, instead of composing up to 200 rows x every column at once.
 */
@Composable
fun ReportTableView(table: ReportTable) {
    var visible by remember(table) { mutableIntStateOf(TABLE_PAGE) }
    val capped = table.rows.take(MAX_TABLE_ROWS)
    val shown = capped.take(visible)
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        TableRowView(table.columns, header = true)
        shown.forEachIndexed { i, cells -> TableRowView(cells, zebra = i % 2 == 1) }
        table.footer?.let { TableRowView(it, bold = true) }
    }
    if (shown.size < capped.size) {
        SoftButton("Show more (${shown.size} of ${capped.size})", "chevron.down", { visible += TABLE_PAGE }, Modifier.fillMaxWidth())
    }
    if (table.rows.size > capped.size) {
        MutedText("Showing the first $MAX_TABLE_ROWS of ${table.rows.size} rows. Export the report to get all of them.")
    }
}

@Composable
private fun TableRowView(cells: List<String>, header: Boolean = false, zebra: Boolean = false, bold: Boolean = false) {
    val zebraFill = if (zebra) LocalGlassColors.current.separator.copy(alpha = 0.18f) else Color.Transparent
    Row(Modifier.background(zebraFill)) {
        cells.forEachIndexed { i, cell ->
            val numeric = i > 0 && cell.isNotEmpty() && (cell[0] == '\u20B9' || cell[0] == '-' || cell[0].isDigit())
            Text(
                cell, style = IosTypography.caption1,
                fontWeight = if (header || bold) FontWeight.Bold else FontWeight.Normal,
                color = if (header) LocalGlassColors.current.secondaryContent else LocalGlassColors.current.content,
                textAlign = if (numeric) TextAlign.End else TextAlign.Start,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(if (i == 0) 118.dp else 98.dp).padding(horizontal = 6.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun ReportExport(report: Report, owner: OwnerProfile) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Panel(spacing = 10.dp) {
        SectionLabel("Export")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("PDF", "doc.richtext", {
                scope.launch {
                    val file = withContext(Dispatchers.IO) {
                        Share.cacheFile(context, ReportPdf.fileName(report)) { ReportPdf.write(report, owner, it) }
                    }
                    Share.shareFile(context, file, Share.PDF, report.title)
                }
            }, Modifier.weight(1f))
            SoftButton("CSV", "tablecells", {
                scope.launch {
                    val file = withContext(Dispatchers.IO) {
                        Share.cacheFile(context, ReportPdf.fileName(report).removeSuffix(".pdf") + ".csv") {
                            it.write(("\uFEFF" + Csv.report(report)).toByteArray(Charsets.UTF_8))
                        }
                    }
                    Share.shareFile(context, file, Share.CSV, report.title)
                }
            }, Modifier.weight(1f))
            SoftButton("Print", "printer", {
                Share.print(context, report.title) { ReportPdf.write(report, owner, it) }
            }, Modifier.weight(1f))
        }
    }
}
