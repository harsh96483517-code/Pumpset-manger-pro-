package com.pumpset.manager.data

import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.pumpset.manager.core.Billing
import com.pumpset.manager.core.Litres
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything needed to turn a pump run (live or typed in by hand) into a saved record and bill. */
data class FinishRequest(
    val customerId: Long,
    /** The running/paused session being stopped, or null for a manually added record. */
    val sessionId: Long?,
    val startAt: Long,
    val endAt: Long,
    /** Net running time (pauses excluded). */
    val durationMs: Long,
    val ratePaise: Long,
    val oilMode: OilMode,
    val oilValuePaise: Long,
    val otherDeductionPaise: Long,
    val oilMl: Long = 0L,
    val notes: String = "",
    /** Optional payment received right now (0 = none). */
    val paymentPaise: Long = 0L,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
)

/** The database tables the in-memory [Snapshot] is built from. */
internal enum class Table {
    OWNER, SETTINGS, CUSTOMER, SESSION, PAYMENT, EXPENSE, OIL, BILL;

    companion object {
        val ALL: Set<Table> = java.util.EnumSet.allOf(Table::class.java)
        val SESSIONS_ONLY: Set<Table> = setOf(SESSION)
    }
}

/**
 * The single owner of the database. Every change runs in one transaction, then the whole
 * [Snapshot] is reloaded so every screen sees consistent data. All amounts are recomputed here
 * from the raw inputs, never trusted from the UI.
 */
class Repository(private val helper: PumpDb, private val safetyDir: File) {

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val lock = Mutex()

    suspend fun load() {
        withContext(Dispatchers.IO) {
            lock.withLock { _snapshot.value = readSnapshot(helper.writableDatabase) }
        }
        _loaded.value = true
    }

    /**
     * Runs [block] in one transaction. Afterwards only the tables listed in [touches] are read again; the other
     * lists of the [Snapshot] keep their identity, so screens that only show them do not redraw and nothing
     * re-reads rows that cannot have changed. When in doubt an operation declares [Table.ALL].
     */
    private suspend fun <T> tx(touches: Set<Table> = Table.ALL, block: (SQLiteDatabase) -> Outcome<T>): Outcome<T> = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val db = helper.writableDatabase
                db.beginTransaction()
                val result = try {
                    block(db).also { if (it is Outcome.Ok) db.setTransactionSuccessful() }
                } finally {
                    db.endTransaction()
                }
                if (result is Outcome.Ok) _snapshot.value = readSnapshot(db, touches, _snapshot.value)
                result
            } catch (e: SQLiteConstraintException) {
                Outcome.Err(friendly(e))
            } catch (e: SQLiteException) {
                Outcome.Err("Could not save the data: ${e.message}")
            }
        }
    }

    private fun friendly(e: SQLiteConstraintException): String {
        val m = e.message.orEmpty()
        return when {
            "idx_one_active_session" in m -> "A pump is already running. Stop it before starting another."
            "bill_no" in m -> "That bill number already exists."
            "session_id" in m -> "A bill was already created for this pump record."
            "FOREIGN KEY" in m -> "This record refers to data that no longer exists."
            else -> "The data was rejected by the database: $m"
        }
    }

    // ---- reading ---------------------------------------------------------------------------------

    private fun readSnapshot(db: SQLiteDatabase, touches: Set<Table> = Table.ALL, prev: Snapshot = Snapshot()): Snapshot {
        /** Re-reads a table only when asked to, and hands back the old list when the rows came out identical. */
        fun <T> table(t: Table, old: List<T>, read: () -> List<T>): List<T> {
            if (t !in touches) return old
            val fresh = read()
            return if (fresh == old) old else fresh
        }
        return Snapshot(
            owner = if (Table.OWNER in touches) readOwner(db) else prev.owner,
            settings = if (Table.SETTINGS in touches) readSettings(db) else prev.settings,
            customers = table(Table.CUSTOMER, prev.customers) { db.list("SELECT * FROM customer ORDER BY name COLLATE NOCASE, id") { toCustomer() } },
            sessions = table(Table.SESSION, prev.sessions) { db.list("SELECT * FROM pump_session ORDER BY start_at DESC, id DESC") { toSession() } },
            payments = table(Table.PAYMENT, prev.payments) { db.list("SELECT * FROM payment ORDER BY paid_at DESC, id DESC") { toPayment() } },
            expenses = table(Table.EXPENSE, prev.expenses) { db.list("SELECT * FROM expense ORDER BY date_day DESC, id DESC") { toExpense() } },
            oilPurchases = table(Table.OIL, prev.oilPurchases) { db.list("SELECT * FROM oil_purchase ORDER BY purchase_day DESC, id DESC") { toOilPurchase() } },
            bills = table(Table.BILL, prev.bills) { db.list("SELECT * FROM bill ORDER BY start_at DESC, id DESC") { toBill() } },
        )
    }

    /** Test hook: the snapshot as a brand-new full read would build it (used to prove the selective reload is exact). */
    internal suspend fun readFullSnapshotForTest(): Snapshot = withContext(Dispatchers.IO) {
        lock.withLock { readSnapshot(helper.writableDatabase) }
    }

    private fun readOwner(db: SQLiteDatabase): OwnerProfile =
        db.list("SELECT * FROM owner_profile WHERE id = 1") { toOwner() }.firstOrNull() ?: OwnerProfile()

    private fun readSettings(db: SQLiteDatabase): AppSettings =
        db.list("SELECT * FROM app_settings WHERE id = 1") { toSettings() }.firstOrNull() ?: AppSettings()

    private fun <T> SQLiteDatabase.list(sql: String, args: Array<String>? = null, map: Cursor.() -> T): List<T> =
        rawQuery(sql, args).use { it.mapRows(map) }

    private fun SQLiteDatabase.scalar(sql: String, args: Array<String>? = null): Long? =
        rawQuery(sql, args).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    private fun customerExists(db: SQLiteDatabase, id: Long) =
        db.scalar("SELECT id FROM customer WHERE id = ?", arrayOf(id.toString())) != null

    private fun sessionById(db: SQLiteDatabase, id: Long): PumpSession? =
        db.list("SELECT * FROM pump_session WHERE id = ?", arrayOf(id.toString())) { toSession() }.firstOrNull()

    // ---- owner and settings ------------------------------------------------------------------------

    suspend fun updateOwner(transform: (OwnerProfile) -> OwnerProfile): Outcome<Unit> = tx(setOf(Table.OWNER)) { db ->
        val next = transform(readOwner(db)).let {
            it.copy(
                name = it.name.trim(), businessName = it.businessName.trim().ifEmpty { "PumpSet Services" },
                address = it.address.trim(), mobile = it.mobile.trim(),
            )
        }
        db.update("owner_profile", next.toValues(), "id = 1", null)
        Outcome.Ok(Unit)
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): Outcome<Unit> = tx(setOf(Table.SETTINGS)) { db ->
        val next = transform(readSettings(db)).let {
            it.copy(
                billPrefix = it.billPrefix.trim().ifEmpty { "PSM-" }.take(12),
                nextBillNo = it.nextBillNo.coerceAtLeast(1L),
            )
        }
        if (next.defaultRatePaise < 0 || next.oilValuePaise < 0 || next.openingStockMl < 0) {
            return@tx Outcome.Err("Amounts cannot be negative.")
        }
        db.update("app_settings", next.toValues(), "id = 1", null)
        Outcome.Ok(Unit)
    }

    // ---- customers -----------------------------------------------------------------------------------

    /** Inserts (id = 0) or updates a customer; returns the customer id. */
    suspend fun saveCustomer(input: Customer, now: Long = System.currentTimeMillis()): Outcome<Long> = tx(setOf(Table.CUSTOMER)) { db ->
        val name = input.name.trim()
        if (name.isEmpty()) return@tx Outcome.Err("Enter the customer's name.")
        val rate = input.hourlyRatePaise
        val oilValue = input.oilValuePaise
        if ((rate != null && rate < 0) || (oilValue != null && oilValue < 0)) {
            return@tx Outcome.Err("Amounts cannot be negative.")
        }
        val clean = input.copy(
            name = name, mobile = input.mobile.trim(), village = input.village.trim(),
            address = input.address.trim(), notes = input.notes.trim(),
        )
        if (clean.id == 0L) {
            val id = db.insertOrThrow("customer", null, clean.copy(createdAt = now, updatedAt = now).toValues())
            Outcome.Ok(id)
        } else {
            val values = clean.copy(updatedAt = now).toValues().apply { remove("id"); remove("created_at") }
            val rows = db.update("customer", values, "id = ?", arrayOf(clean.id.toString()))
            if (rows == 1) Outcome.Ok(clean.id) else Outcome.Err("This customer no longer exists.")
        }
    }

    /** Deletes the customer with all their records (sessions, bills, payments, expenses). */
    suspend fun deleteCustomer(id: Long): Outcome<Unit> = tx(setOf(Table.CUSTOMER, Table.SESSION, Table.BILL, Table.PAYMENT, Table.EXPENSE)) { db ->
        val runningFor = db.scalar("SELECT customer_id FROM pump_session WHERE status <> 'COMPLETED'")
        if (runningFor == id) return@tx Outcome.Err("This customer's pump is running. Stop or discard it first.")
        db.delete("customer", "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    // ---- live pump timer ------------------------------------------------------------------------------

    suspend fun startSession(customerId: Long, startAt: Long, now: Long = System.currentTimeMillis()): Outcome<Long> = tx(Table.SESSIONS_ONLY) { db ->
        if (!customerExists(db, customerId)) return@tx Outcome.Err("Select a customer first.")
        if (startAt > now + CLOCK_TOLERANCE_MS) return@tx Outcome.Err("The start time is in the future.")
        val activeCustomer = db.scalar("SELECT customer_id FROM pump_session WHERE status <> 'COMPLETED'")
        if (activeCustomer != null) {
            val name = db.list("SELECT name FROM customer WHERE id = ?", arrayOf(activeCustomer.toString())) { str("name") }.firstOrNull()
            return@tx Outcome.Err("A pump is already running${if (name != null) " for $name" else ""}. Stop it before starting another.")
        }
        val session = PumpSession(
            customerId = customerId, status = SessionStatus.RUNNING, startAt = startAt,
            lastResumeAt = startAt, createdAt = now,
        )
        Outcome.Ok(db.insertOrThrow("pump_session", null, session.toValues()))
    }

    suspend fun pauseSession(id: Long, now: Long = System.currentTimeMillis()): Outcome<Unit> = tx(Table.SESSIONS_ONLY) { db ->
        val s = sessionById(db, id) ?: return@tx Outcome.Err("This pump session no longer exists.")
        if (s.status != SessionStatus.RUNNING) return@tx Outcome.Err("The pump is not running.")
        val paused = s.copy(status = SessionStatus.PAUSED, accumulatedMs = s.runningMs(now), lastResumeAt = null)
        db.update("pump_session", paused.toValues().apply { remove("id") }, "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    suspend fun resumeSession(id: Long, now: Long = System.currentTimeMillis()): Outcome<Unit> = tx(Table.SESSIONS_ONLY) { db ->
        val s = sessionById(db, id) ?: return@tx Outcome.Err("This pump session no longer exists.")
        if (s.status != SessionStatus.PAUSED) return@tx Outcome.Err("The pump is not paused.")
        val resumed = s.copy(status = SessionStatus.RUNNING, lastResumeAt = now)
        db.update("pump_session", resumed.toValues().apply { remove("id") }, "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    /** Throws away a running/paused session without creating a bill. */
    suspend fun discardActiveSession(id: Long): Outcome<Unit> = tx(Table.SESSIONS_ONLY) { db ->
        db.delete("pump_session", "id = ? AND status <> 'COMPLETED'", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    /** Deletes a completed record. Its bill goes with it; payments stay on the customer's account. */
    suspend fun deleteSession(id: Long): Outcome<Unit> = tx(setOf(Table.SESSION, Table.BILL, Table.PAYMENT)) { db ->
        db.delete("pump_session", "id = ? AND status = 'COMPLETED'", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    /**
     * Completes a session (or saves a manual record), creates its bill with the next bill number
     * and optionally books a payment, all in one transaction. Returns the new bill id.
     */
    suspend fun finish(req: FinishRequest, now: Long = System.currentTimeMillis()): Outcome<Long> = tx(setOf(Table.SESSION, Table.BILL, Table.PAYMENT, Table.SETTINGS)) { db ->
        if (!customerExists(db, req.customerId)) return@tx Outcome.Err("Select a customer first.")
        if (req.startAt <= 0L || req.endAt < req.startAt) return@tx Outcome.Err("The end time must be after the start time.")
        if (req.endAt > now + CLOCK_TOLERANCE_MS) return@tx Outcome.Err("The end time is in the future.")
        if (req.durationMs <= 0L) return@tx Outcome.Err("The pump running time is zero. Discard the record instead.")
        if (req.durationMs > req.endAt - req.startAt + 1_000L) return@tx Outcome.Err("The running time is longer than the time between start and end.")
        if (req.ratePaise < 0 || req.oilValuePaise < 0 || req.otherDeductionPaise < 0 || req.oilMl < 0 || req.paymentPaise < 0) {
            return@tx Outcome.Err("Amounts cannot be negative.")
        }
        val settings = readSettings(db)
        val amounts = Billing.compute(
            req.durationMs, req.ratePaise, req.oilMode, req.oilValuePaise, req.otherDeductionPaise, settings.roundToRupee,
        )
        Billing.validate(amounts)?.let { return@tx Outcome.Err(it) }

        val session: PumpSession
        if (req.sessionId != null) {
            val live = sessionById(db, req.sessionId) ?: return@tx Outcome.Err("This pump session no longer exists.")
            if (live.status == SessionStatus.COMPLETED) return@tx Outcome.Err("This pump session was already saved.")
            if (live.customerId != req.customerId) return@tx Outcome.Err("This pump session belongs to another customer.")
            session = live
        } else {
            val duplicate = db.scalar(
                "SELECT id FROM pump_session WHERE customer_id = ? AND start_at = ? AND end_at = ? AND status = 'COMPLETED'",
                arrayOf(req.customerId.toString(), req.startAt.toString(), req.endAt.toString()),
            )
            if (duplicate != null) return@tx Outcome.Err("This pump record already exists for the customer.")
            session = PumpSession(customerId = req.customerId, status = SessionStatus.COMPLETED, startAt = req.startAt, createdAt = now)
        }

        val done = session.copy(
            status = SessionStatus.COMPLETED, startAt = req.startAt, endAt = req.endAt, lastResumeAt = null,
            accumulatedMs = req.durationMs, manualEntry = req.sessionId == null, ratePaise = req.ratePaise,
            grossPaise = amounts.grossPaise, oilMode = req.oilMode, oilDeductionPaise = amounts.oilPaise,
            otherDeductionPaise = amounts.otherPaise, netPaise = amounts.netPaise, oilMl = req.oilMl,
            notes = req.notes.trim(),
        )
        val sessionId = if (req.sessionId != null) {
            db.update("pump_session", done.toValues().apply { remove("id") }, "id = ?", arrayOf(req.sessionId.toString()))
            req.sessionId
        } else {
            db.insertOrThrow("pump_session", null, done.toValues())
        }

        var number = settings.nextBillNo
        while (db.scalar("SELECT id FROM bill WHERE bill_no = ?", arrayOf(Billing.billNumber(settings.billPrefix, number))) != null) number++
        val bill = Bill(
            billNo = Billing.billNumber(settings.billPrefix, number), customerId = req.customerId, sessionId = sessionId,
            startAt = req.startAt, endAt = req.endAt, durationMs = req.durationMs, ratePaise = req.ratePaise,
            grossPaise = amounts.grossPaise, oilPaise = amounts.oilPaise, otherPaise = amounts.otherPaise,
            netPaise = amounts.netPaise, notes = req.notes.trim(), createdAt = now,
        )
        val billId = db.insertOrThrow("bill", null, bill.toValues())
        db.update("app_settings", settings.copy(nextBillNo = number + 1).toValues(), "id = 1", null)

        if (req.paymentPaise > 0L) {
            val payment = Payment(
                customerId = req.customerId, billId = billId, amountPaise = req.paymentPaise,
                method = req.paymentMethod, paidAt = now, note = "Received with ${bill.billNo}", createdAt = now,
            )
            db.insertOrThrow("payment", null, payment.toValues())
        }
        Outcome.Ok(billId)
    }

    // ---- payments --------------------------------------------------------------------------------------

    suspend fun addPayment(
        customerId: Long, billId: Long?, amountPaise: Long, method: PaymentMethod, paidAt: Long,
        note: String = "", now: Long = System.currentTimeMillis(),
    ): Outcome<Long> = tx(setOf(Table.PAYMENT)) { db ->
        if (amountPaise <= 0L) return@tx Outcome.Err("Enter the amount received.")
        if (!customerExists(db, customerId)) return@tx Outcome.Err("Select a customer first.")
        if (paidAt > now + CLOCK_TOLERANCE_MS) return@tx Outcome.Err("The payment date is in the future.")
        if (billId != null) {
            val owner = db.scalar("SELECT customer_id FROM bill WHERE id = ?", arrayOf(billId.toString()))
            if (owner != customerId) return@tx Outcome.Err("That bill belongs to another customer.")
        }
        val payment = Payment(
            customerId = customerId, billId = billId, amountPaise = amountPaise, method = method,
            paidAt = paidAt, note = note.trim(), createdAt = now,
        )
        Outcome.Ok(db.insertOrThrow("payment", null, payment.toValues()))
    }

    suspend fun deletePayment(id: Long): Outcome<Unit> = tx(setOf(Table.PAYMENT)) { db ->
        db.delete("payment", "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    // ---- expenses and oil ------------------------------------------------------------------------------

    suspend fun saveExpense(input: Expense, now: Long = System.currentTimeMillis()): Outcome<Long> = tx(setOf(Table.EXPENSE)) { db ->
        val title = input.title.trim()
        if (title.isEmpty()) return@tx Outcome.Err("Enter what the expense was for.")
        if (input.amountPaise <= 0L) return@tx Outcome.Err("Enter the expense amount.")
        val customerId = if (input.scope == ExpenseScope.CUSTOMER) input.customerId else null
        if (input.scope == ExpenseScope.CUSTOMER && (customerId == null || !customerExists(db, customerId))) {
            return@tx Outcome.Err("Select the customer this expense belongs to.")
        }
        val clean = input.copy(title = title, customerId = customerId, notes = input.notes.trim())
        if (clean.id == 0L) {
            Outcome.Ok(db.insertOrThrow("expense", null, clean.copy(createdAt = now).toValues()))
        } else {
            val values = clean.toValues().apply { remove("id"); remove("created_at") }
            val rows = db.update("expense", values, "id = ?", arrayOf(clean.id.toString()))
            if (rows == 1) Outcome.Ok(clean.id) else Outcome.Err("This expense no longer exists.")
        }
    }

    suspend fun deleteExpense(id: Long): Outcome<Unit> = tx(setOf(Table.EXPENSE)) { db ->
        db.delete("expense", "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    /** The total is always recalculated as litres x price per litre. */
    suspend fun saveOilPurchase(input: OilPurchase, now: Long = System.currentTimeMillis()): Outcome<Long> = tx(setOf(Table.OIL)) { db ->
        val type = input.oilType.trim()
        if (type.isEmpty()) return@tx Outcome.Err("Enter the oil type.")
        if (input.quantityMl <= 0L) return@tx Outcome.Err("Enter the quantity in litres.")
        if (input.pricePerLitrePaise < 0L) return@tx Outcome.Err("The price cannot be negative.")
        val clean = input.copy(
            oilType = type, shop = input.shop.trim(), notes = input.notes.trim(),
            totalPaise = Litres.totalPaise(input.quantityMl, input.pricePerLitrePaise),
        )
        if (clean.id == 0L) {
            Outcome.Ok(db.insertOrThrow("oil_purchase", null, clean.copy(createdAt = now).toValues()))
        } else {
            val values = clean.toValues().apply { remove("id"); remove("created_at") }
            val rows = db.update("oil_purchase", values, "id = ?", arrayOf(clean.id.toString()))
            if (rows == 1) Outcome.Ok(clean.id) else Outcome.Err("This purchase no longer exists.")
        }
    }

    suspend fun deleteOilPurchase(id: Long): Outcome<Unit> = tx(setOf(Table.OIL)) { db ->
        db.delete("oil_purchase", "id = ?", arrayOf(id.toString()))
        Outcome.Ok(Unit)
    }

    // ---- backup / restore / data management ---------------------------------------------------------------

    /** The whole database as JSON text (see [BackupCodec]). */
    suspend fun exportJson(now: Long = System.currentTimeMillis()): String = withContext(Dispatchers.Default) {
        BackupCodec.encode(_snapshot.value, now)
    }

    /**
     * Replaces ALL data with the backup. The file is fully validated first and the replacement is
     * one transaction, so a bad file never changes anything. A safety copy of the current data is
     * kept in the app's private storage before the data is replaced.
     */
    suspend fun restore(json: String, now: Long = System.currentTimeMillis()): Outcome<Unit> {
        val parsed = try {
            withContext(Dispatchers.Default) { BackupCodec.decode(json) }
        } catch (e: BackupException) {
            return Outcome.Err(e.message ?: "This file is not a valid backup.")
        }
        writeSafetyCopy("before-restore", now)
        return tx { db ->
            wipe(db)
            db.update("owner_profile", parsed.owner.toValues(), "id = 1", null)
            db.update("app_settings", parsed.settings.copy(nextBillNo = safeNextBillNo(parsed)).toValues(), "id = 1", null)
            parsed.customers.forEach { db.insertOrThrow("customer", null, it.toValues()) }
            parsed.sessions.forEach { db.insertOrThrow("pump_session", null, it.toValues()) }
            parsed.bills.forEach { db.insertOrThrow("bill", null, it.toValues()) }
            parsed.payments.forEach { db.insertOrThrow("payment", null, it.toValues()) }
            parsed.expenses.forEach { db.insertOrThrow("expense", null, it.toValues()) }
            parsed.oilPurchases.forEach { db.insertOrThrow("oil_purchase", null, it.toValues()) }
            Outcome.Ok(Unit)
        }
    }

    /** Deletes customers, pump records, bills, payments, expenses and oil purchases. Settings stay. */
    suspend fun clearBusinessData(now: Long = System.currentTimeMillis()): Outcome<Unit> {
        writeSafetyCopy("before-clear", now)
        return tx { db ->
            wipe(db)
            db.execSQL("UPDATE app_settings SET next_bill_no = 1 WHERE id = 1")
            Outcome.Ok(Unit)
        }
    }

    private fun wipe(db: SQLiteDatabase) {
        listOf("payment", "expense", "oil_purchase", "bill", "pump_session", "customer").forEach { db.delete(it, null, null) }
        db.execSQL("DELETE FROM sqlite_sequence")
    }

    /** Next bill number that cannot collide with a restored bill that uses the same prefix. */
    private fun safeNextBillNo(s: Snapshot): Long {
        val prefix = s.settings.billPrefix
        val highest = s.bills.mapNotNull { b ->
            if (b.billNo.startsWith(prefix)) b.billNo.removePrefix(prefix).toLongOrNull() else null
        }.maxOrNull() ?: 0L
        return maxOf(s.settings.nextBillNo, highest + 1L)
    }

    /** Best effort: keeps the 5 most recent automatic copies in private storage. */
    private suspend fun writeSafetyCopy(label: String, now: Long) = withContext(Dispatchers.IO) {
        try {
            if (_snapshot.value.customers.isEmpty() && _snapshot.value.payments.isEmpty()) return@withContext
            safetyDir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(now))
            File(safetyDir, "auto-$label-$stamp.json").writeText(BackupCodec.encode(_snapshot.value, now))
            safetyDir.listFiles { f -> f.name.startsWith("auto-") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(5)?.forEach { it.delete() }
        } catch (e: Exception) {
            // a failed safety copy must never block the user's own action
        }
    }

    private companion object {
        /** Phone clocks and date pickers are rarely exact; allow a minute of drift into the "future". */
        const val CLOCK_TOLERANCE_MS = 60_000L
    }
}
