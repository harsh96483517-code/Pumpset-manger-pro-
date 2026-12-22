package com.pumpset.manager.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.data.BackupCodec
import com.pumpset.manager.data.Outcome
import com.pumpset.manager.export.Share
import com.pumpset.manager.ui.Bg
import com.pumpset.manager.ui.ConfirmDialog
import com.pumpset.manager.ui.DataRow
import com.pumpset.manager.ui.MutedText
import com.pumpset.manager.ui.Navigator
import com.pumpset.manager.ui.NoticeDialog
import com.pumpset.manager.ui.Panel
import com.pumpset.manager.ui.PrimaryButton
import com.pumpset.manager.ui.PumpPage
import com.pumpset.manager.ui.SectionLabel
import com.pumpset.manager.ui.SoftButton
import com.pumpset.manager.ui.rememberRepo
import com.pumpset.manager.ui.rememberSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun stamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))

/** JSON backup and restore through the system file picker, plus CSV export. Everything stays offline. */
@Composable
fun BackupScreen(nav: Navigator, bottomPad: Dp) {
    val snapshot by rememberSnapshot()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Share.JSON)) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val json = repo.exportJson()
                val ok = withContext(Dispatchers.IO) {
                    try {
                        Share.writeToUri(context, uri) { out: OutputStream -> out.write(json.toByteArray(Charsets.UTF_8)) }
                    } catch (e: Exception) {
                        false
                    }
                }
                busy = false
                if (ok) info = "The backup was saved." else notice = "The backup could not be saved."
            }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    try { Share.readText(context, uri) } catch (e: Exception) { null }
                }
                if (text.isNullOrBlank()) notice = "That file could not be read." else pendingRestore = text
            }
        }
    }

    PumpPage(
        bg = Bg.BACKUP_RESTORE, title = "Backup and Restore", onBack = { nav.pop() }, bottomPadding = bottomPad,
        overlay = {
            NoticeDialog(notice) { notice = null }
            NoticeDialog(info, "Done") { info = null }
            ConfirmDialog(
                visible = pendingRestore != null, title = "Restore this backup?",
                message = "All current customers, records, bills, payments and expenses will be replaced by the backup. A safety copy of the current data is kept inside the app first.",
                confirmLabel = "Restore", destructive = true,
                onConfirm = {
                    val text = pendingRestore
                    pendingRestore = null
                    if (text != null) {
                        scope.launch {
                            busy = true
                            when (val result = repo.restore(text)) {
                                is Outcome.Ok -> info = "The backup was restored."
                                is Outcome.Err -> notice = result.message
                            }
                            busy = false
                        }
                    }
                },
                onDismiss = { pendingRestore = null },
            )
        },
    ) {
        item(key = "summary") {
            Panel(spacing = 8.dp) {
                DataRow("Customers", snapshot.customers.size.toString())
                DataRow("Pump records", snapshot.completedSessions.size.toString())
                DataRow("Bills", snapshot.bills.size.toString())
                DataRow("Payments", snapshot.payments.size.toString())
                DataRow("Expenses", snapshot.expenses.size.toString())
                DataRow("Oil purchases", snapshot.oilPurchases.size.toString())
            }
        }
        item(key = "backup-label") { SectionLabel("Backup") }
        item(key = "backup") {
            Panel(spacing = 10.dp) {
                MutedText("A backup is one JSON file with all your data. Keep it on your phone, in Drive or send it to yourself on WhatsApp.")
                PrimaryButton("Save backup to a file", "square.and.arrow.down", {
                    saveLauncher.launch("PumpSetManagerPro-backup-${stamp()}.json")
                }, Modifier.fillMaxWidth(), enabled = !busy)
                SoftButton("Share backup", "square.and.arrow.up", {
                    scope.launch {
                        busy = true
                        try {
                            val json = repo.exportJson()
                            val file = withContext(Dispatchers.IO) {
                                Share.cacheFile(context, "PumpSetManagerPro-backup-${stamp()}.json") { it.write(json.toByteArray(Charsets.UTF_8)) }
                            }
                            Share.shareFile(context, file, Share.JSON, "PumpSet Manager Pro backup")
                        } catch (e: Exception) {
                            notice = "The backup could not be shared."
                        } finally {
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
        item(key = "restore-label") { SectionLabel("Restore") }
        item(key = "restore") {
            Panel(spacing = 10.dp) {
                MutedText("Choose a backup file made by this app. The file is checked completely before anything is replaced.")
                SoftButton("Restore from a file", "arrow.counterclockwise", {
                    openLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
        item(key = "csv-label") { SectionLabel("Spreadsheet export") }
        item(key = "csv") {
            Panel(spacing = 10.dp) {
                MutedText("CSV files open in Excel or Google Sheets: customers, pump history, bills, payments, expenses and oil purchases in one ZIP.")
                SoftButton("Export CSV files (ZIP)", "tablecells", {
                    scope.launch {
                        busy = true
                        try {
                            val files = BackupCodec.csvFiles(snapshot)
                            val zip = withContext(Dispatchers.IO) {
                                Share.cacheFile(context, "PumpSetManagerPro-csv-${stamp()}.zip") { out ->
                                    ZipOutputStream(out).use { z ->
                                        files.forEach { (name, text) ->
                                            z.putNextEntry(ZipEntry(name))
                                            z.write(("\uFEFF" + text).toByteArray(Charsets.UTF_8))
                                            z.closeEntry()
                                        }
                                    }
                                }
                            }
                            Share.shareFile(context, zip, Share.ZIP, "PumpSet Manager Pro CSV export")
                        } catch (e: Exception) {
                            notice = "The CSV files could not be created."
                        } finally {
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
        item(key = "note") {
            MutedText("Last opened ${DateFmt.dateTime(System.currentTimeMillis())}. This app works fully offline and never uploads your data.")
        }
    }
}
