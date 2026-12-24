package com.pumpset.manager.data

/*
 * Pure Kotlin domain models (no Android types) so every calculation built on them can be
 * unit-tested on the JVM. All money values are integer paise (1 rupee = 100 paise); all
 * instants are epoch milliseconds; calendar dates are epoch days (LocalDate.toEpochDay()).
 */

enum class SessionStatus { RUNNING, PAUSED, COMPLETED }

enum class PaymentMethod(val label: String, val symbol: String) {
    CASH("Cash", "banknote"),
    UPI("UPI", "qrcode"),
    BANK("Bank", "building.columns");

    companion object {
        fun parse(name: String?): PaymentMethod = entries.firstOrNull { it.name == name } ?: CASH
    }
}

enum class ThemeMode(val label: String) {
    AUTO("Automatic"), LIGHT("Light"), DARK("Dark");

    companion object {
        fun parse(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/**
 * How a pump session's oil deduction is allocated to the customer's bill.
 *  GENERAL  - oil is a general business expense, nothing is deducted from the customer.
 *  CUSTOMER - a customer-specific fixed amount is deducted for every session.
 *  PER_HOUR - an amount per running hour is deducted (value x hours).
 *  MANUAL   - the operator types the deduction for this session.
 */
enum class OilMode(val label: String, val hint: String) {
    GENERAL("General business expense", "Nothing is deducted from the customer's bill."),
    CUSTOMER("Customer-specific", "A fixed oil amount is deducted for this customer's session."),
    PER_HOUR("Per-hour expense", "Oil amount per running hour is deducted (rate x hours)."),
    MANUAL("Manual deduction", "Type the oil deduction for this session yourself.");

    companion object {
        fun parse(name: String?): OilMode = entries.firstOrNull { it.name == name } ?: GENERAL
        fun parseOrNull(name: String?): OilMode? = entries.firstOrNull { it.name == name }
    }
}

enum class ExpenseCategory(val label: String, val symbol: String) {
    DIESEL("Diesel", "fuelpump"),
    OIL("Engine oil", "drop"),
    REPAIR("Repair", "wrench.and.screwdriver"),
    LABOUR("Labour", "person.2"),
    TRANSPORT("Transport", "truck.box"),
    OTHER("Other", "ellipsis.circle");

    companion object {
        fun parse(name: String?): ExpenseCategory = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

/** GENERAL expenses belong to the business; CUSTOMER expenses are attributed to one customer profile. */
enum class ExpenseScope(val label: String) {
    GENERAL("General business expense"), CUSTOMER("Customer-specific expense");

    companion object {
        fun parse(name: String?): ExpenseScope = entries.firstOrNull { it.name == name } ?: GENERAL
    }
}

data class OwnerProfile(
    val name: String = "",
    val businessName: String = "PumpSet Services",
    val address: String = "",
    val mobile: String = "",
)

data class AppSettings(
    val defaultRatePaise: Long = 15_000L,
    val oilMode: OilMode = OilMode.GENERAL,
    val oilValuePaise: Long = 0L,
    val stockTracking: Boolean = false,
    val openingStockMl: Long = 0L,
    val roundToRupee: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val billPrefix: String = "PSM-",
    val nextBillNo: Long = 1L,
)

data class Customer(
    val id: Long = 0L,
    val name: String,
    val mobile: String = "",
    val village: String = "",
    val address: String = "",
    val notes: String = "",
    /** Null means "use the default hourly rate from Settings". */
    val hourlyRatePaise: Long? = null,
    /** Null means "use the default oil deduction from Settings". */
    val oilMode: OilMode? = null,
    val oilValuePaise: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

data class PumpSession(
    val id: Long = 0L,
    val customerId: Long,
    val status: SessionStatus,
    val startAt: Long,
    val endAt: Long? = null,
    /** Start of the current running segment (null while paused or completed). */
    val lastResumeAt: Long? = null,
    /** Running time collected by segments that already ended (pauses excluded). */
    val accumulatedMs: Long = 0L,
    val manualEntry: Boolean = false,
    val ratePaise: Long = 0L,
    val grossPaise: Long = 0L,
    val oilMode: OilMode = OilMode.GENERAL,
    val oilDeductionPaise: Long = 0L,
    val otherDeductionPaise: Long = 0L,
    val netPaise: Long = 0L,
    val oilMl: Long = 0L,
    val notes: String = "",
    val createdAt: Long = 0L,
) {
    /** Net running time at [nowMs]; for completed sessions it is the stored duration. */
    fun runningMs(nowMs: Long): Long = when (status) {
        SessionStatus.RUNNING -> accumulatedMs + (nowMs - (lastResumeAt ?: nowMs)).coerceAtLeast(0L)
        SessionStatus.PAUSED, SessionStatus.COMPLETED -> accumulatedMs
    }
}

data class Payment(
    val id: Long = 0L,
    val customerId: Long,
    val billId: Long? = null,
    val amountPaise: Long,
    val method: PaymentMethod = PaymentMethod.CASH,
    val paidAt: Long,
    val note: String = "",
    val createdAt: Long = 0L,
)

data class Expense(
    val id: Long = 0L,
    val dateDay: Long,
    val category: ExpenseCategory = ExpenseCategory.OTHER,
    val title: String,
    val amountPaise: Long,
    val scope: ExpenseScope = ExpenseScope.GENERAL,
    val customerId: Long? = null,
    val notes: String = "",
    val createdAt: Long = 0L,
)

data class OilPurchase(
    val id: Long = 0L,
    val purchaseDay: Long,
    val oilType: String,
    val quantityMl: Long,
    val pricePerLitrePaise: Long,
    val totalPaise: Long,
    val shop: String = "",
    val notes: String = "",
    val createdAt: Long = 0L,
)

data class Bill(
    val id: Long = 0L,
    val billNo: String,
    val customerId: Long,
    val sessionId: Long? = null,
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
    val ratePaise: Long,
    val grossPaise: Long,
    val oilPaise: Long,
    val otherPaise: Long,
    val netPaise: Long,
    val notes: String = "",
    val createdAt: Long = 0L,
)

/** Everything the app needs, loaded once and recomputed whenever the database changes. */
data class Snapshot(
    val owner: OwnerProfile = OwnerProfile(),
    val settings: AppSettings = AppSettings(),
    val customers: List<Customer> = emptyList(),
    val sessions: List<PumpSession> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val oilPurchases: List<OilPurchase> = emptyList(),
    val bills: List<Bill> = emptyList(),
) {
    /** Total rows in all tables; used to decide whether derived figures are cheap enough to compute inline. */
    val rowCount: Int get() = customers.size + sessions.size + payments.size + expenses.size + oilPurchases.size + bills.size

    val activeSession: PumpSession? by lazy { sessions.firstOrNull { it.status != SessionStatus.COMPLETED } }
    val completedSessions: List<PumpSession> by lazy { sessions.filter { it.status == SessionStatus.COMPLETED } }

    // Built on first use, then every per-row lookup in a list is O(1) instead of a scan of the whole table.
    private val customersById: Map<Long, Customer> by lazy { customers.associateBy { it.id } }
    private val billsById: Map<Long, Bill> by lazy { bills.associateBy { it.id } }
    fun customer(id: Long?): Customer? = if (id == null) null else customersById[id]
    fun bill(id: Long?): Bill? = if (id == null) null else billsById[id]
}
