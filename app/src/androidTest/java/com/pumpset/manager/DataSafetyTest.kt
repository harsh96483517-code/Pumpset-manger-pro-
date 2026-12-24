package com.pumpset.manager

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pumpset.manager.core.ReportEngine
import com.pumpset.manager.core.ReportKind
import com.pumpset.manager.data.Bill
import com.pumpset.manager.data.BackupCodec
import com.pumpset.manager.data.Customer
import com.pumpset.manager.data.Expense
import com.pumpset.manager.data.ExpenseCategory
import com.pumpset.manager.data.ExpenseScope
import com.pumpset.manager.data.FinishRequest
import com.pumpset.manager.data.OilMode
import com.pumpset.manager.data.OilPurchase
import com.pumpset.manager.data.Outcome
import com.pumpset.manager.data.Payment
import com.pumpset.manager.data.PaymentMethod
import com.pumpset.manager.data.PumpDb
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.Repository
import com.pumpset.manager.data.SessionStatus
import com.pumpset.manager.data.SqlScript
import com.pumpset.manager.data.toValues
import com.pumpset.manager.export.BillPdf
import com.pumpset.manager.export.ReportPdf
import com.pumpset.manager.export.Share
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Random

/**
 * Runs on a real (emulated) Android device against real SQLite. Every test uses its own temporary database file,
 * never the app's real one, so it is safe to run on a phone that has business data in it.
 */
@RunWith(AndroidJUnit4::class)
class DataSafetyTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val created = mutableListOf<String>()
    private val hour = 3_600_000L

    private fun newName() = "test_${System.nanoTime()}.db".also { created += it }
    private fun newRepo(name: String = newName()) = Repository(PumpDb(ctx, name), File(ctx.cacheDir, "safety-$name"))
    private fun perf(line: String) { Log.i("PUMPPERF", line); println("PUMPPERF $line") }

    @After fun cleanup() {
        created.forEach { ctx.deleteDatabase(it); File(ctx.cacheDir, "safety-$it").deleteRecursively() }
    }

    private fun <T> ok(o: Outcome<T>): T = (o as? Outcome.Ok)?.value ?: error("expected Ok but was $o")

    // ---- schema upgrade ---------------------------------------------------------------------------------------

    private fun indexNames(db: SQLiteDatabase): Set<String> =
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'index'", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    private val v2Indexes = setOf("idx_payment_paid", "idx_bill_start", "idx_expense_customer")

    @Test fun upgradeFromVersion1KeepsEveryRowAndAddsOnlyIndexes() {
        val name = newName()
        val file = ctx.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        // 1) a database exactly as the previous app version created it
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        raw.execSQL("PRAGMA foreign_keys = ON")
        val script = ctx.resources.openRawResource(R.raw.schema_v1).bufferedReader().use { it.readText() }
        SqlScript.split(script).forEach { raw.execSQL(it) }
        raw.version = 1
        val customer = Customer(1, "Ramesh Kumar", "9876543210", "Rampur", createdAt = 5, updatedAt = 5)
        val session = PumpSession(1, 1, SessionStatus.COMPLETED, startAt = 1_000_000, endAt = 4_600_000, accumulatedMs = hour, ratePaise = 15_000, grossPaise = 15_000, netPaise = 15_000)
        val bill = Bill(1, "PSM-1", 1, 1, 1_000_000, 4_600_000, hour, 15_000, 15_000, 0, 0, 15_000)
        val payment = Payment(1, 1, 1, 10_000, PaymentMethod.UPI, 5_000_000)
        val expense = Expense(1, 20_000, ExpenseCategory.REPAIR, "Belt", 2_500, ExpenseScope.CUSTOMER, 1)
        raw.insertOrThrow("customer", null, customer.toValues())
        raw.insertOrThrow("pump_session", null, session.toValues())
        raw.insertOrThrow("bill", null, bill.toValues())
        raw.insertOrThrow("payment", null, payment.toValues())
        raw.insertOrThrow("expense", null, expense.toValues())
        assertTrue("v1 must not have the new indexes", indexNames(raw).intersect(v2Indexes).isEmpty())
        raw.close()

        // 2) the new app version opens it
        val db = PumpDb(ctx, name).writableDatabase
        assertEquals(PumpDb.VERSION, db.version)
        assertEquals(v2Indexes, indexNames(db).intersect(v2Indexes))
        db.rawQuery("PRAGMA integrity_check", null).use { c -> c.moveToFirst(); assertEquals("ok", c.getString(0)) }
        db.rawQuery("PRAGMA foreign_key_check", null).use { c -> assertEquals(0, c.count) }
        for (t in listOf("customer", "pump_session", "bill", "payment", "expense")) {
            db.rawQuery("SELECT COUNT(*) FROM $t", null).use { c -> c.moveToFirst(); assertEquals("rows in $t", 1, c.getInt(0)) }
        }
        db.close()

        // 3) and the data is still exactly what was saved
        val repo = Repository(PumpDb(ctx, name), File(ctx.cacheDir, "safety-$name"))
        runBlocking { repo.load() }
        val s = repo.snapshot.value
        assertEquals(listOf(customer), s.customers)
        assertEquals(listOf(session), s.sessions)
        assertEquals(listOf(bill), s.bills)
        assertEquals(listOf(payment), s.payments)
        assertEquals(listOf(expense), s.expenses)
    }

    @Test fun aNewInstallGetsTheSameSchemaAsAnUpgrade() {
        val db = PumpDb(ctx, newName()).writableDatabase
        assertEquals(PumpDb.VERSION, db.version)
        assertEquals(v2Indexes, indexNames(db).intersect(v2Indexes))
        assertTrue("idx_one_active_session" in indexNames(db))
    }

    // ---- workload ---------------------------------------------------------------------------------------------

    /** A realistic run of the app's operations. [check] runs after every one of them. */
    private suspend fun workload(repo: Repository, customers: Int, check: () -> Unit) {
        val now = System.currentTimeMillis()
        val rnd = Random(1)
        for (i in 1..customers) {
            val cid = ok(repo.saveCustomer(Customer(name = "Customer $i", village = "Village ${i % 5}", mobile = "98765${10000 + i}"))); check()
            val sid = ok(repo.startSession(cid, now - 3 * hour)); check()
            ok(repo.pauseSession(sid, now - 2 * hour)); check()
            ok(repo.resumeSession(sid, now - 2 * hour + 600_000)); check()
            val billId = ok(
                repo.finish(
                    FinishRequest(
                        customerId = cid, sessionId = sid, startAt = now - 3 * hour, endAt = now - hour,
                        durationMs = 2 * hour - 600_000, ratePaise = 15_000, oilMode = OilMode.GENERAL, oilValuePaise = 0,
                        otherDeductionPaise = 0, paymentPaise = 5_000L + rnd.nextInt(5_000),
                    ),
                    now,
                ),
            ); check()
            ok(repo.addPayment(cid, billId, 1_000, PaymentMethod.CASH, now - 1_000, "part", now)); check()
            ok(repo.saveExpense(Expense(dateDay = LocalDate.now().toEpochDay(), category = ExpenseCategory.DIESEL, title = "Diesel $i", amountPaise = 40_000), now)); check()
            ok(repo.saveExpense(Expense(dateDay = LocalDate.now().toEpochDay(), title = "Belt $i", amountPaise = 9_000, scope = ExpenseScope.CUSTOMER, customerId = cid), now)); check()
            ok(repo.saveOilPurchase(OilPurchase(purchaseDay = LocalDate.now().toEpochDay(), oilType = "15W40", quantityMl = 5_000, pricePerLitrePaise = 40_000, totalPaise = 0, shop = "Shop"), now)); check()
            if (i % 7 == 0) { ok(repo.deletePayment(repo.snapshot.value.payments.first { it.customerId == cid }.id)); check() }
            if (i % 9 == 0) { ok(repo.deleteSession(repo.snapshot.value.completedSessions.first { it.customerId == cid }.id)); check() }
            if (i % 13 == 0) { ok(repo.deleteCustomer(cid)); check() }
            if (i % 5 == 0) { ok(repo.updateOwner { it.copy(name = "Owner $i") }); check() }
            if (i % 6 == 0) { ok(repo.updateSettings { it.copy(defaultRatePaise = 16_000L + i) }); check() }
        }
    }

    @Test fun selectiveReloadAlwaysEqualsAFullRead() = runBlocking {
        val repo = newRepo()
        repo.load()
        var checks = 0
        workload(repo, 40) {
            assertEquals("snapshot drifted from the database after operation #$checks", runBlocking { repo.readFullSnapshotForTest() }, repo.snapshot.value)
            checks++
        }
        assertTrue("only $checks checks ran", checks > 300)
        val s = repo.snapshot.value
        assertTrue(s.customers.isNotEmpty() && s.bills.isNotEmpty() && s.payments.isNotEmpty() && s.expenses.isNotEmpty())
        // no orphan rows: every record points at an existing customer
        assertTrue(s.sessions.all { s.customer(it.customerId) != null })
        assertTrue(s.bills.all { s.customer(it.customerId) != null })
        assertTrue(s.payments.all { s.customer(it.customerId) != null })
        Unit
    }

    @Test fun unchangedTablesKeepTheirListIdentity() = runBlocking {
        val repo = newRepo()
        repo.load()
        val cid = ok(repo.saveCustomer(Customer(name = "A")))
        ok(repo.saveCustomer(Customer(name = "B")))
        val before = repo.snapshot.value
        ok(repo.addPayment(cid, null, 100, PaymentMethod.CASH, System.currentTimeMillis() - 1_000))
        val after = repo.snapshot.value
        assertTrue("customers list should be the same instance", before.customers === after.customers)
        assertTrue(before.sessions === after.sessions)
        assertNotEquals(before.payments, after.payments)
    }

    // ---- double taps, concurrency ------------------------------------------------------------------------------

    @Test fun twoStartsAtOnceStartOnlyOnePump() = runBlocking {
        val repo = newRepo()
        repo.load()
        val cid = ok(repo.saveCustomer(Customer(name = "A")))
        val now = System.currentTimeMillis()
        val results = coroutineScope { (1..8).map { async(Dispatchers.Default) { repo.startSession(cid, now) } }.awaitAll() }
        assertEquals(1, results.count { it is Outcome.Ok })
        assertEquals(1, repo.snapshot.value.sessions.size)
        assertEquals(repo.readFullSnapshotForTest(), repo.snapshot.value)
    }

    @Test fun savingTheSameRecordTwiceMakesOneBill() = runBlocking {
        val repo = newRepo()
        repo.load()
        val cid = ok(repo.saveCustomer(Customer(name = "A")))
        val now = System.currentTimeMillis()
        val sid = ok(repo.startSession(cid, now - 3 * hour))
        val req = FinishRequest(cid, sid, now - 3 * hour, now - hour, 2 * hour, 15_000, OilMode.GENERAL, 0, 0, paymentPaise = 7_000)
        val results = coroutineScope { (1..6).map { async(Dispatchers.Default) { repo.finish(req, now) } }.awaitAll() }
        assertEquals(1, results.count { it is Outcome.Ok })
        val s = repo.snapshot.value
        assertEquals(1, s.bills.size)
        assertEquals(1, s.payments.size)
        assertEquals(1, s.completedSessions.size)
        assertEquals(2, s.settings.nextBillNo)
    }

    @Test fun manyConcurrentPaymentsAreAllKept() = runBlocking {
        val repo = newRepo()
        repo.load()
        val cid = ok(repo.saveCustomer(Customer(name = "A")))
        val t = System.currentTimeMillis() - 5_000
        val results = coroutineScope {
            (1..8).map { w -> async(Dispatchers.Default) { (1..25).map { n -> repo.addPayment(cid, null, 100L * w + n, PaymentMethod.CASH, t) } } }.awaitAll().flatten()
        }
        assertTrue(results.all { it is Outcome.Ok })
        val s = repo.snapshot.value
        assertEquals(200, s.payments.size)
        assertEquals(200, s.payments.map { it.id }.toSet().size)
        assertEquals(repo.readFullSnapshotForTest(), s)
    }

    // ---- persistence ------------------------------------------------------------------------------------------

    @Test fun everythingSurvivesClosingAndReopeningTheDatabase() = runBlocking {
        val name = newName()
        val repo = newRepo(name)
        repo.load()
        workload(repo, 12) {}
        val cid = ok(repo.saveCustomer(Customer(name = "Live")))
        val start = System.currentTimeMillis() - 90 * 60_000
        val sid = ok(repo.startSession(cid, start))
        val saved = repo.snapshot.value

        // "kill the app": a brand new helper + repository on the same file
        val reopened = newRepo(name)
        reopened.load()
        assertEquals(saved, reopened.snapshot.value)
        val active = reopened.snapshot.value.activeSession
        assertEquals(sid, active?.id)
        val ran = active!!.runningMs(System.currentTimeMillis())
        assertTrue("the running pump lost time: $ran ms", ran in (89 * 60_000L)..(95 * 60_000L))
    }

    // ---- backup / restore -------------------------------------------------------------------------------------

    @Test fun jsonBackupRestoresExactlyAndABadFileChangesNothing() = runBlocking {
        val source = newRepo()
        source.load()
        workload(source, 15) {}
        val original = source.snapshot.value
        val json = source.exportJson()

        val target = newRepo()
        target.load()
        ok(target.saveCustomer(Customer(name = "Will be replaced")))
        ok(target.restore(json))
        val restored = target.snapshot.value
        assertEquals(original.owner, restored.owner)
        assertEquals(original.settings, restored.settings)
        assertEquals(original.customers, restored.customers)
        assertEquals(original.sessions, restored.sessions)
        assertEquals(original.bills, restored.bills)
        assertEquals(original.payments, restored.payments)
        assertEquals(original.expenses, restored.expenses)
        assertEquals(original.oilPurchases, restored.oilPurchases)
        assertEquals(target.readFullSnapshotForTest(), restored)

        // a damaged or foreign file is refused and nothing changes
        for (bad in listOf("", "{not json", "{\"app\":\"Other\",\"format\":1}", json.take(json.length / 2))) {
            val r = target.restore(bad)
            assertTrue("restore of a bad file must fail: ${bad.take(20)}", r is Outcome.Err)
            assertEquals(restored, target.snapshot.value)
            assertEquals(restored, target.readFullSnapshotForTest())
        }
        // restoring replaced data kept a safety copy first
        assertTrue(File(ctx.cacheDir, "safety-${created[1]}").listFiles { f -> f.name.startsWith("auto-") }?.isNotEmpty() == true)
        // the restored database keeps working
        ok(target.saveCustomer(Customer(name = "After restore")))
        assertEquals(target.readFullSnapshotForTest(), target.snapshot.value)
        Unit
    }

    // ---- PDF and CSV ------------------------------------------------------------------------------------------

    @Test fun billReportAndCsvExportsAreRealFiles() = runBlocking {
        val repo = newRepo()
        repo.load()
        workload(repo, 12) {}
        val s = repo.snapshot.value
        val bill = s.bills.first()

        val billBytes = ByteArrayOutputStream().also { assertTrue(BillPdf.write(s, bill.id, it)) }.toByteArray()
        assertPdf(billBytes, 1_500)
        val file = Share.cacheFile(ctx, BillPdf.fileName(bill, s.customer(bill.customerId))) { BillPdf.write(s, bill.id, it) }
        assertTrue(file.length() > 1_500)
        assertTrue(Share.uriFor(ctx, file).toString().startsWith("content://"))

        val today = LocalDate.now()
        val report = ReportEngine.build(ReportKind.CUSTOM, today.minusDays(30), today.plusDays(1), s)
        val reportBytes = ByteArrayOutputStream().also { ReportPdf.write(report, s.owner, it) }.toByteArray()
        assertPdf(reportBytes, 2_000)

        val csvs = BackupCodec.csvFiles(s).toMap()
        val customers = csvs.getValue("customers.csv").trim().lines()
        assertEquals(s.customers.size + 1, customers.size)
        assertTrue(customers.first().startsWith("Name,"))
        assertTrue(csvs.getValue("pump_history.csv").trim().lines().size == s.completedSessions.size + 1)
        Unit
    }

    private fun assertPdf(bytes: ByteArray, minSize: Int) {
        assertTrue("PDF too small: ${bytes.size}", bytes.size > minSize)
        assertEquals("%PDF-", String(bytes, 0, 5, Charsets.ISO_8859_1))
        assertTrue("no %%EOF marker", String(bytes, maxOf(0, bytes.size - 64), minOf(64, bytes.size), Charsets.ISO_8859_1).contains("%%EOF"))
    }

    // ---- measurements -----------------------------------------------------------------------------------------

    private fun bulkInsert(db: SQLiteDatabase, customers: Int, sessionsEach: Int) {
        val rnd = Random(3)
        val base = System.currentTimeMillis() - 800L * 86_400_000L
        db.beginTransaction()
        try {
            var id = 1L
            for (c in 1..customers) db.insertOrThrow("customer", null, Customer(c.toLong(), "Customer $c", village = "V${c % 20}", createdAt = base, updatedAt = base).toValues())
            for (c in 1..customers) {
                for (k in 0 until sessionsEach) {
                    val start = base + (k * 2L + rnd.nextInt(2)) * 86_400_000L
                    val dur = (1 + rnd.nextInt(5)) * hour
                    val net = dur / hour * 15_000L
                    db.insertOrThrow("pump_session", null, PumpSession(id, c.toLong(), SessionStatus.COMPLETED, startAt = start, endAt = start + dur, accumulatedMs = dur, ratePaise = 15_000, grossPaise = net, netPaise = net).toValues())
                    db.insertOrThrow("bill", null, Bill(id, "PSM-$id", c.toLong(), id, start, start + dur, dur, 15_000, net, 0, 0, net).toValues())
                    if (k % 2 == 0) db.insertOrThrow("payment", null, Payment(id, c.toLong(), id, net, PaymentMethod.CASH, start + dur).toValues())
                    if (k % 10 == 0) db.insertOrThrow("expense", null, Expense(id, start / 86_400_000L, ExpenseCategory.REPAIR, "Repair", 5_000, ExpenseScope.CUSTOMER, c.toLong()).toValues())
                    id++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun medianMs(runs: Int = 5, block: () -> Unit): Double {
        block() // warm up
        val t = List(runs) { val s = System.nanoTime(); block(); (System.nanoTime() - s) / 1e6 }.sorted()
        return t[t.size / 2]
    }

    @Test fun measureReadAndWriteCostOnALargeDatabase() = runBlocking {
        val name = newName()
        val helper = PumpDb(ctx, name)
        val repo = Repository(helper, File(ctx.cacheDir, "safety-$name"))
        val db = helper.writableDatabase
        bulkInsert(db, customers = 400, sessionsEach = 50)          // 20,000 pump records and bills
        repo.load()
        val s = repo.snapshot.value
        perf("database: ${s.customers.size} customers, ${s.sessions.size} pump records, ${s.bills.size} bills, ${s.payments.size} payments, ${s.expenses.size} expenses")

        val fullWithIndexes = medianMs { runBlocking { repo.readFullSnapshotForTest() } }
        v2Indexes.forEach { db.execSQL("DROP INDEX IF EXISTS $it") }
        val fullWithoutIndexes = medianMs { runBlocking { repo.readFullSnapshotForTest() } }
        db.execSQL("CREATE INDEX idx_payment_paid ON payment (paid_at)")
        db.execSQL("CREATE INDEX idx_bill_start ON bill (start_at)")
        db.execSQL("CREATE INDEX idx_expense_customer ON expense (customer_id)")
        perf("full snapshot read: %.1f ms with the v2 indexes, %.1f ms without them".format(fullWithIndexes, fullWithoutIndexes))

        // one payment: what the app does now (write + reload the payment table only) vs what it did before (write + reload everything)
        val t = System.currentTimeMillis() - 5_000
        var n = 0L
        val now = medianMs(9) { runBlocking { ok(repo.addPayment(1, null, 100 + n++, PaymentMethod.CASH, t)) } }
        val before = medianMs(9) {
            db.insertOrThrow("payment", null, Payment(customerId = 1, amountPaise = 100 + n++, paidAt = t).toValues())
            runBlocking { repo.readFullSnapshotForTest() }
        }
        perf("add one payment: %.1f ms now (payment table only), %.1f ms with the old full reload (%.1fx)".format(now, before, before / now))
        assertTrue("selective reload should not be slower than a full reload ($now vs $before)", now < before)

        // statistics for the dashboard on this much data
        val big = repo.snapshot.value
        val statsMs = medianMs { com.pumpset.manager.core.Stats.customerStats(big); com.pumpset.manager.core.Stats.dailyEarnings(big); com.pumpset.manager.core.Stats.monthlyEarnings(big) }
        perf("dashboard statistics: %.1f ms".format(statsMs))

        // a full report as PDF and the whole backup as JSON
        val today = LocalDate.now()
        // ten days of this data (about 2,000 pump records) is already a multi-page report
        val report = ReportEngine.build(ReportKind.CUSTOM, today.minusDays(800), today.minusDays(790), big)
        val pdfStart = System.nanoTime()
        val pdf = ByteArrayOutputStream().also { ReportPdf.write(report, big.owner, it) }.toByteArray()
        perf("report PDF for this database: %.0f ms, %d KB".format((System.nanoTime() - pdfStart) / 1e6, pdf.size / 1024))
        assertPdf(pdf, 5_000)
        val jsonStart = System.nanoTime()
        val json = repo.exportJson()
        perf("JSON backup of this database: %.0f ms, %d KB".format((System.nanoTime() - jsonStart) / 1e6, json.length / 1024))
        assertTrue(BackupCodec.decode(json).bills.size == big.bills.size)
        Unit
    }
}
