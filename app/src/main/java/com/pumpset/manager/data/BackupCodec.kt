package com.pumpset.manager.data

import com.pumpset.manager.core.Csv
import com.pumpset.manager.core.DateFmt
import com.pumpset.manager.core.Json
import com.pumpset.manager.core.JsonException
import com.pumpset.manager.core.Litres
import com.pumpset.manager.core.Money
import com.pumpset.manager.core.Stats
import com.pumpset.manager.core.TimeCalc

/** Raised when a backup file cannot be restored; the message is shown to the user. */
class BackupException(message: String) : Exception(message)

/**
 * JSON backup of the whole database (pure Kotlin, JVM-testable) and CSV exports.
 * Ids are kept in the backup so that every relation between records survives a restore.
 */
object BackupCodec {
    const val APP = "PumpSetManagerPro"
    const val FORMAT = 1

    fun encode(s: Snapshot, exportedAt: Long): String {
        val doc = linkedMapOf<String, Any?>(
            "app" to APP,
            "format" to FORMAT,
            "exportedAt" to exportedAt,
            "owner" to linkedMapOf(
                "name" to s.owner.name, "businessName" to s.owner.businessName,
                "address" to s.owner.address, "mobile" to s.owner.mobile,
            ),
            "settings" to linkedMapOf(
                "defaultRatePaise" to s.settings.defaultRatePaise,
                "oilMode" to s.settings.oilMode.name,
                "oilValuePaise" to s.settings.oilValuePaise,
                "stockTracking" to s.settings.stockTracking,
                "openingStockMl" to s.settings.openingStockMl,
                "roundToRupee" to s.settings.roundToRupee,
                "themeMode" to s.settings.themeMode.name,
                "billPrefix" to s.settings.billPrefix,
                "nextBillNo" to s.settings.nextBillNo,
            ),
            "customers" to s.customers.map { c ->
                linkedMapOf(
                    "id" to c.id, "name" to c.name, "mobile" to c.mobile, "village" to c.village,
                    "address" to c.address, "notes" to c.notes, "hourlyRatePaise" to c.hourlyRatePaise,
                    "oilMode" to c.oilMode?.name, "oilValuePaise" to c.oilValuePaise,
                    "createdAt" to c.createdAt, "updatedAt" to c.updatedAt,
                )
            },
            "sessions" to s.sessions.map { x ->
                linkedMapOf(
                    "id" to x.id, "customerId" to x.customerId, "status" to x.status.name,
                    "startAt" to x.startAt, "endAt" to x.endAt, "lastResumeAt" to x.lastResumeAt,
                    "accumulatedMs" to x.accumulatedMs, "manualEntry" to x.manualEntry,
                    "ratePaise" to x.ratePaise, "grossPaise" to x.grossPaise, "oilMode" to x.oilMode.name,
                    "oilDeductionPaise" to x.oilDeductionPaise, "otherDeductionPaise" to x.otherDeductionPaise,
                    "netPaise" to x.netPaise, "oilMl" to x.oilMl, "notes" to x.notes, "createdAt" to x.createdAt,
                )
            },
            "bills" to s.bills.map { b ->
                linkedMapOf(
                    "id" to b.id, "billNo" to b.billNo, "customerId" to b.customerId, "sessionId" to b.sessionId,
                    "startAt" to b.startAt, "endAt" to b.endAt, "durationMs" to b.durationMs,
                    "ratePaise" to b.ratePaise, "grossPaise" to b.grossPaise, "oilPaise" to b.oilPaise,
                    "otherPaise" to b.otherPaise, "netPaise" to b.netPaise, "notes" to b.notes,
                    "createdAt" to b.createdAt,
                )
            },
            "payments" to s.payments.map { p ->
                linkedMapOf(
                    "id" to p.id, "customerId" to p.customerId, "billId" to p.billId,
                    "amountPaise" to p.amountPaise, "method" to p.method.name, "paidAt" to p.paidAt,
                    "note" to p.note, "createdAt" to p.createdAt,
                )
            },
            "expenses" to s.expenses.map { e ->
                linkedMapOf(
                    "id" to e.id, "dateDay" to e.dateDay, "category" to e.category.name, "title" to e.title,
                    "amountPaise" to e.amountPaise, "scope" to e.scope.name, "customerId" to e.customerId,
                    "notes" to e.notes, "createdAt" to e.createdAt,
                )
            },
            "oilPurchases" to s.oilPurchases.map { o ->
                linkedMapOf(
                    "id" to o.id, "purchaseDay" to o.purchaseDay, "oilType" to o.oilType,
                    "quantityMl" to o.quantityMl, "pricePerLitrePaise" to o.pricePerLitrePaise,
                    "totalPaise" to o.totalPaise, "shop" to o.shop, "notes" to o.notes, "createdAt" to o.createdAt,
                )
            },
        )
        return Json.write(doc, pretty = true)
    }

    fun decode(text: String): Snapshot {
        val parsed = try {
            Json.parse(text)
        } catch (e: JsonException) {
            throw BackupException("This file is not a valid backup (${e.message}).")
        }
        val root = parsed as? Map<*, *> ?: throw BackupException("This file is not a valid backup.")
        if (root["app"] != APP) throw BackupException("This file was not created by PumpSet Manager Pro.")
        val format = (root["format"] as? Number)?.toInt() ?: throw BackupException("The backup has no version number.")
        if (format > FORMAT) throw BackupException("This backup comes from a newer version of the app. Please update the app first.")

        try {
            val owner = obj(root, "owner").let {
                OwnerProfile(str(it, "name"), str(it, "businessName"), str(it, "address"), str(it, "mobile"))
            }
            val settings = obj(root, "settings").let {
                AppSettings(
                    defaultRatePaise = long(it, "defaultRatePaise").atLeast0("default rate"),
                    oilMode = OilMode.parse(str(it, "oilMode")),
                    oilValuePaise = long(it, "oilValuePaise").atLeast0("oil value"),
                    stockTracking = bool(it, "stockTracking"),
                    openingStockMl = long(it, "openingStockMl").atLeast0("opening stock"),
                    roundToRupee = bool(it, "roundToRupee"),
                    themeMode = ThemeMode.parse(str(it, "themeMode")),
                    billPrefix = str(it, "billPrefix"),
                    nextBillNo = long(it, "nextBillNo").coerceAtLeast(1L),
                )
            }
            val customers = list(root, "customers").map {
                Customer(
                    id = long(it, "id"), name = str(it, "name").also { n -> if (n.isBlank()) bad("a customer has no name") },
                    mobile = str(it, "mobile"), village = str(it, "village"), address = str(it, "address"),
                    notes = str(it, "notes"), hourlyRatePaise = longOrNull(it, "hourlyRatePaise"),
                    oilMode = OilMode.parseOrNull(strOrNull(it, "oilMode")),
                    oilValuePaise = longOrNull(it, "oilValuePaise"),
                    createdAt = long(it, "createdAt"), updatedAt = long(it, "updatedAt"),
                )
            }
            val sessions = list(root, "sessions").map {
                PumpSession(
                    id = long(it, "id"), customerId = long(it, "customerId"),
                    status = SessionStatus.entries.firstOrNull { s -> s.name == str(it, "status") } ?: bad("unknown session status"),
                    startAt = long(it, "startAt"), endAt = longOrNull(it, "endAt"),
                    lastResumeAt = longOrNull(it, "lastResumeAt"), accumulatedMs = long(it, "accumulatedMs").atLeast0("duration"),
                    manualEntry = bool(it, "manualEntry"), ratePaise = long(it, "ratePaise"),
                    grossPaise = long(it, "grossPaise"), oilMode = OilMode.parse(str(it, "oilMode")),
                    oilDeductionPaise = long(it, "oilDeductionPaise"), otherDeductionPaise = long(it, "otherDeductionPaise"),
                    netPaise = long(it, "netPaise"), oilMl = long(it, "oilMl"), notes = str(it, "notes"),
                    createdAt = long(it, "createdAt"),
                )
            }
            val bills = list(root, "bills").map {
                Bill(
                    id = long(it, "id"), billNo = str(it, "billNo").also { n -> if (n.isBlank()) bad("a bill has no number") },
                    customerId = long(it, "customerId"), sessionId = longOrNull(it, "sessionId"),
                    startAt = long(it, "startAt"), endAt = long(it, "endAt"), durationMs = long(it, "durationMs").atLeast0("duration"),
                    ratePaise = long(it, "ratePaise"), grossPaise = long(it, "grossPaise"), oilPaise = long(it, "oilPaise"),
                    otherPaise = long(it, "otherPaise"), netPaise = long(it, "netPaise"), notes = str(it, "notes"),
                    createdAt = long(it, "createdAt"),
                )
            }
            val payments = list(root, "payments").map {
                Payment(
                    id = long(it, "id"), customerId = long(it, "customerId"), billId = longOrNull(it, "billId"),
                    amountPaise = long(it, "amountPaise").also { a -> if (a <= 0) bad("a payment has no amount") },
                    method = PaymentMethod.parse(str(it, "method")), paidAt = long(it, "paidAt"),
                    note = str(it, "note"), createdAt = long(it, "createdAt"),
                )
            }
            val expenses = list(root, "expenses").map {
                Expense(
                    id = long(it, "id"), dateDay = long(it, "dateDay"), category = ExpenseCategory.parse(str(it, "category")),
                    title = str(it, "title").also { t -> if (t.isBlank()) bad("an expense has no title") },
                    amountPaise = long(it, "amountPaise").also { a -> if (a <= 0) bad("an expense has no amount") },
                    scope = ExpenseScope.parse(str(it, "scope")), customerId = longOrNull(it, "customerId"),
                    notes = str(it, "notes"), createdAt = long(it, "createdAt"),
                )
            }
            val oil = list(root, "oilPurchases").map {
                OilPurchase(
                    id = long(it, "id"), purchaseDay = long(it, "purchaseDay"),
                    oilType = str(it, "oilType").also { t -> if (t.isBlank()) bad("an oil purchase has no type") },
                    quantityMl = long(it, "quantityMl").also { q -> if (q <= 0) bad("an oil purchase has no quantity") },
                    pricePerLitrePaise = long(it, "pricePerLitrePaise").atLeast0("oil price"),
                    totalPaise = long(it, "totalPaise").atLeast0("oil total"), shop = str(it, "shop"),
                    notes = str(it, "notes"), createdAt = long(it, "createdAt"),
                )
            }
            val snapshot = Snapshot(owner, settings, customers, sessions, payments, expenses, oil, bills)
            validate(snapshot)
            return snapshot
        } catch (e: BackupException) {
            throw e
        } catch (e: RuntimeException) {
            throw BackupException("The backup file is damaged (${e.message}).")
        }
    }

    /** Checks ids and references so that a restore cannot fail half way through. */
    internal fun validate(s: Snapshot) {
        fun unique(name: String, ids: List<Long>) {
            if (ids.any { it <= 0 }) bad("$name with an invalid id")
            if (ids.toSet().size != ids.size) bad("duplicate $name ids")
        }
        unique("customer", s.customers.map { it.id })
        unique("session", s.sessions.map { it.id })
        unique("bill", s.bills.map { it.id })
        unique("payment", s.payments.map { it.id })
        unique("expense", s.expenses.map { it.id })
        unique("oil purchase", s.oilPurchases.map { it.id })
        val customerIds = s.customers.map { it.id }.toSet()
        val sessionIds = s.sessions.map { it.id }.toSet()
        val billIds = s.bills.map { it.id }.toSet()
        if (s.sessions.any { it.customerId !in customerIds }) bad("a pump record belongs to an unknown customer")
        if (s.sessions.count { it.status != SessionStatus.COMPLETED } > 1) bad("more than one running pump")
        if (s.bills.any { it.customerId !in customerIds }) bad("a bill belongs to an unknown customer")
        if (s.bills.any { it.sessionId != null && it.sessionId !in sessionIds }) bad("a bill refers to an unknown pump record")
        if (s.bills.mapNotNull { it.sessionId }.let { it.toSet().size != it.size }) bad("two bills for one pump record")
        if (s.bills.map { it.billNo }.let { it.toSet().size != it.size }) bad("duplicate bill numbers")
        if (s.payments.any { it.customerId !in customerIds }) bad("a payment belongs to an unknown customer")
        if (s.payments.any { it.billId != null && it.billId !in billIds }) bad("a payment refers to an unknown bill")
        if (s.expenses.any { it.customerId != null && it.customerId !in customerIds }) bad("an expense belongs to an unknown customer")
        if (s.expenses.any { it.scope == ExpenseScope.CUSTOMER && it.customerId == null }) bad("a customer expense has no customer")
    }

    // ---- CSV exports (one file per table) --------------------------------------------------

    /** File name to CSV text, for the "Export all data (CSV)" action. */
    fun csvFiles(s: Snapshot): List<Pair<String, String>> {
        fun name(id: Long?) = s.customer(id)?.name ?: ""
        fun stamp(ms: Long?) = if (ms == null) "" else DateFmt.dateTime(ms)
        fun rupees(p: Long) = Money.toInput(p)
        val paidByBill = Stats.billPayments(s)
        return listOf(
            "customers.csv" to Csv.table(
                listOf("Name", "Mobile", "Village", "Address", "Hourly rate", "Notes"),
                s.customers.map { listOf(it.name, it.mobile, it.village, it.address, it.hourlyRatePaise?.let(::rupees) ?: "", it.notes) },
            ),
            "pump_history.csv" to Csv.table(
                listOf("Customer", "Start", "End", "Running time", "Hours", "Rate per hour", "Gross", "Oil deduction", "Other deduction", "Net", "Notes"),
                s.completedSessions.map {
                    listOf(
                        name(it.customerId), stamp(it.startAt), stamp(it.endAt), TimeCalc.clock(it.accumulatedMs),
                        String.format(java.util.Locale.ROOT, "%.2f", TimeCalc.decimalHours(it.accumulatedMs)),
                        rupees(it.ratePaise), rupees(it.grossPaise), rupees(it.oilDeductionPaise),
                        rupees(it.otherDeductionPaise), rupees(it.netPaise), it.notes,
                    )
                },
            ),
            "bills.csv" to Csv.table(
                listOf("Bill no", "Customer", "Start", "End", "Running time", "Rate", "Gross", "Oil", "Other", "Net", "Paid", "Pending"),
                s.bills.map { b ->
                    val paid = paidByBill[b.id] ?: 0L
                    listOf(
                        b.billNo, name(b.customerId), stamp(b.startAt), stamp(b.endAt), TimeCalc.clock(b.durationMs),
                        rupees(b.ratePaise), rupees(b.grossPaise), rupees(b.oilPaise), rupees(b.otherPaise),
                        rupees(b.netPaise), rupees(paid), rupees(b.netPaise - paid),
                    )
                },
            ),
            "payments.csv" to Csv.table(
                listOf("Date", "Customer", "Bill", "Method", "Amount", "Note"),
                s.payments.map {
                    listOf(stamp(it.paidAt), name(it.customerId), s.bill(it.billId)?.billNo ?: "", it.method.label, rupees(it.amountPaise), it.note)
                },
            ),
            "expenses.csv" to Csv.table(
                listOf("Date", "Category", "Title", "Scope", "Customer", "Amount", "Notes"),
                s.expenses.map {
                    listOf(DateFmt.dateFromEpochDay(it.dateDay), it.category.label, it.title, it.scope.label, name(it.customerId), rupees(it.amountPaise), it.notes)
                },
            ),
            "oil_purchases.csv" to Csv.table(
                listOf("Date", "Oil type", "Litres", "Price per litre", "Total", "Shop", "Notes"),
                s.oilPurchases.map {
                    listOf(DateFmt.dateFromEpochDay(it.purchaseDay), it.oilType, Litres.toInput(it.quantityMl), rupees(it.pricePerLitrePaise), rupees(it.totalPaise), it.shop, it.notes)
                },
            ),
        )
    }

    // ---- small typed accessors ----------------------------------------------------------------

    private fun bad(what: String): Nothing = throw BackupException("The backup is inconsistent: $what.")
    private fun Long.atLeast0(what: String): Long = if (this < 0) bad("negative $what") else this

    private fun obj(m: Map<*, *>, key: String): Map<*, *> = m[key] as? Map<*, *> ?: bad("section '$key' is missing")
    private fun list(m: Map<*, *>, key: String): List<Map<*, *>> =
        (m[key] as? List<*>)?.map { it as? Map<*, *> ?: bad("section '$key' has an invalid entry") } ?: bad("section '$key' is missing")

    private fun str(m: Map<*, *>, key: String): String = when (val v = m[key]) {
        is String -> v
        null -> ""
        else -> bad("'$key' must be text")
    }
    private fun strOrNull(m: Map<*, *>, key: String): String? = m[key] as? String
    private fun long(m: Map<*, *>, key: String): Long = when (val v = m[key]) {
        is Long -> v
        is Int -> v.toLong()
        is Double -> if (v == Math.rint(v)) v.toLong() else bad("'$key' must be a whole number")
        else -> bad("'$key' is missing")
    }
    private fun longOrNull(m: Map<*, *>, key: String): Long? = if (m[key] == null) null else long(m, key)
    private fun bool(m: Map<*, *>, key: String): Boolean = m[key] as? Boolean ?: bad("'$key' is missing")
}
