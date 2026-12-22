package com.pumpset.manager.data

import android.content.ContentValues
import android.database.Cursor

// ---- cursor access -------------------------------------------------------------------------------

internal fun Cursor.str(column: String): String = getString(getColumnIndexOrThrow(column)) ?: ""
internal fun Cursor.lng(column: String): Long = getLong(getColumnIndexOrThrow(column))
internal fun Cursor.lngOrNull(column: String): Long? =
    getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }
internal fun Cursor.flag(column: String): Boolean = lng(column) != 0L

internal fun <T> Cursor.mapRows(transform: Cursor.() -> T): List<T> {
    val out = ArrayList<T>(count)
    while (moveToNext()) out.add(transform())
    return out
}

// ---- cursor -> model -------------------------------------------------------------------------------

internal fun Cursor.toOwner() = OwnerProfile(str("name"), str("business_name"), str("address"), str("mobile"))

internal fun Cursor.toSettings() = AppSettings(
    defaultRatePaise = lng("default_rate_paise"),
    oilMode = OilMode.parse(str("oil_mode")),
    oilValuePaise = lng("oil_value_paise"),
    stockTracking = flag("stock_tracking"),
    openingStockMl = lng("opening_stock_ml"),
    roundToRupee = flag("round_to_rupee"),
    themeMode = ThemeMode.parse(str("theme_mode")),
    billPrefix = str("bill_prefix"),
    nextBillNo = lng("next_bill_no"),
)

internal fun Cursor.toCustomer() = Customer(
    id = lng("id"), name = str("name"), mobile = str("mobile"), village = str("village"),
    address = str("address"), notes = str("notes"), hourlyRatePaise = lngOrNull("hourly_rate_paise"),
    oilMode = OilMode.parseOrNull(str("oil_mode").ifEmpty { null }), oilValuePaise = lngOrNull("oil_value_paise"),
    createdAt = lng("created_at"), updatedAt = lng("updated_at"),
)

internal fun Cursor.toSession() = PumpSession(
    id = lng("id"), customerId = lng("customer_id"),
    status = SessionStatus.entries.firstOrNull { it.name == str("status") } ?: SessionStatus.COMPLETED,
    startAt = lng("start_at"), endAt = lngOrNull("end_at"), lastResumeAt = lngOrNull("last_resume_at"),
    accumulatedMs = lng("accumulated_ms"), manualEntry = flag("manual_entry"), ratePaise = lng("rate_paise"),
    grossPaise = lng("gross_paise"), oilMode = OilMode.parse(str("oil_mode")),
    oilDeductionPaise = lng("oil_deduction_paise"), otherDeductionPaise = lng("other_deduction_paise"),
    netPaise = lng("net_paise"), oilMl = lng("oil_ml"), notes = str("notes"), createdAt = lng("created_at"),
)

internal fun Cursor.toBill() = Bill(
    id = lng("id"), billNo = str("bill_no"), customerId = lng("customer_id"), sessionId = lngOrNull("session_id"),
    startAt = lng("start_at"), endAt = lng("end_at"), durationMs = lng("duration_ms"), ratePaise = lng("rate_paise"),
    grossPaise = lng("gross_paise"), oilPaise = lng("oil_paise"), otherPaise = lng("other_paise"),
    netPaise = lng("net_paise"), notes = str("notes"), createdAt = lng("created_at"),
)

internal fun Cursor.toPayment() = Payment(
    id = lng("id"), customerId = lng("customer_id"), billId = lngOrNull("bill_id"), amountPaise = lng("amount_paise"),
    method = PaymentMethod.parse(str("method")), paidAt = lng("paid_at"), note = str("note"), createdAt = lng("created_at"),
)

internal fun Cursor.toExpense() = Expense(
    id = lng("id"), dateDay = lng("date_day"), category = ExpenseCategory.parse(str("category")), title = str("title"),
    amountPaise = lng("amount_paise"), scope = ExpenseScope.parse(str("scope")), customerId = lngOrNull("customer_id"),
    notes = str("notes"), createdAt = lng("created_at"),
)

internal fun Cursor.toOilPurchase() = OilPurchase(
    id = lng("id"), purchaseDay = lng("purchase_day"), oilType = str("oil_type"), quantityMl = lng("quantity_ml"),
    pricePerLitrePaise = lng("price_per_litre_paise"), totalPaise = lng("total_paise"), shop = str("shop"),
    notes = str("notes"), createdAt = lng("created_at"),
)

// ---- model -> ContentValues (id 0 means "let SQLite assign one") ---------------------------------------

private fun ContentValues.putId(id: Long) { if (id > 0L) put("id", id) }
private fun ContentValues.putNullable(key: String, value: Long?) { if (value == null) putNull(key) else put(key, value) }
private fun ContentValues.putNullable(key: String, value: String?) { if (value == null) putNull(key) else put(key, value) }
private fun ContentValues.putFlag(key: String, value: Boolean) { put(key, if (value) 1L else 0L) }

internal fun OwnerProfile.toValues() = ContentValues().apply {
    put("name", name); put("business_name", businessName); put("address", address); put("mobile", mobile)
}

internal fun AppSettings.toValues() = ContentValues().apply {
    put("default_rate_paise", defaultRatePaise); put("oil_mode", oilMode.name); put("oil_value_paise", oilValuePaise)
    putFlag("stock_tracking", stockTracking); put("opening_stock_ml", openingStockMl)
    putFlag("round_to_rupee", roundToRupee); put("theme_mode", themeMode.name)
    put("bill_prefix", billPrefix); put("next_bill_no", nextBillNo)
}

internal fun Customer.toValues() = ContentValues().apply {
    putId(id); put("name", name); put("mobile", mobile); put("village", village); put("address", address)
    put("notes", notes); putNullable("hourly_rate_paise", hourlyRatePaise); putNullable("oil_mode", oilMode?.name)
    putNullable("oil_value_paise", oilValuePaise); put("created_at", createdAt); put("updated_at", updatedAt)
}

internal fun PumpSession.toValues() = ContentValues().apply {
    putId(id); put("customer_id", customerId); put("status", status.name); put("start_at", startAt)
    putNullable("end_at", endAt); putNullable("last_resume_at", lastResumeAt); put("accumulated_ms", accumulatedMs)
    putFlag("manual_entry", manualEntry); put("rate_paise", ratePaise); put("gross_paise", grossPaise)
    put("oil_mode", oilMode.name); put("oil_deduction_paise", oilDeductionPaise)
    put("other_deduction_paise", otherDeductionPaise); put("net_paise", netPaise); put("oil_ml", oilMl)
    put("notes", notes); put("created_at", createdAt)
}

internal fun Bill.toValues() = ContentValues().apply {
    putId(id); put("bill_no", billNo); put("customer_id", customerId); putNullable("session_id", sessionId)
    put("start_at", startAt); put("end_at", endAt); put("duration_ms", durationMs); put("rate_paise", ratePaise)
    put("gross_paise", grossPaise); put("oil_paise", oilPaise); put("other_paise", otherPaise)
    put("net_paise", netPaise); put("notes", notes); put("created_at", createdAt)
}

internal fun Payment.toValues() = ContentValues().apply {
    putId(id); put("customer_id", customerId); putNullable("bill_id", billId); put("amount_paise", amountPaise)
    put("method", method.name); put("paid_at", paidAt); put("note", note); put("created_at", createdAt)
}

internal fun Expense.toValues() = ContentValues().apply {
    putId(id); put("date_day", dateDay); put("category", category.name); put("title", title)
    put("amount_paise", amountPaise); put("scope", scope.name); putNullable("customer_id", customerId)
    put("notes", notes); put("created_at", createdAt)
}

internal fun OilPurchase.toValues() = ContentValues().apply {
    putId(id); put("purchase_day", purchaseDay); put("oil_type", oilType); put("quantity_ml", quantityMl)
    put("price_per_litre_paise", pricePerLitrePaise); put("total_paise", totalPaise); put("shop", shop)
    put("notes", notes); put("created_at", createdAt)
}
