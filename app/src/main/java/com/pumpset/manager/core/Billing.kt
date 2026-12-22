package com.pumpset.manager.core

import com.pumpset.manager.data.OilMode
import java.math.BigDecimal
import java.math.RoundingMode

/** Amounts of one pump session, all in paise. */
data class SessionAmounts(
    val grossPaise: Long,
    val oilPaise: Long,
    val otherPaise: Long,
) {
    val netPaise: Long get() = grossPaise - oilPaise - otherPaise
}

object Billing {
    private val secondsPerHour = BigDecimal(3600)

    /** Charge for [durationMs] at [ratePaisePerHour] using whole seconds (5h30m at 150/h = 825). */
    fun amountForDuration(durationMs: Long, ratePaisePerHour: Long, roundToRupee: Boolean): Long {
        if (durationMs <= 0L || ratePaisePerHour <= 0L) return 0L
        val seconds = durationMs / 1000
        val paise = BigDecimal(seconds).multiply(BigDecimal(ratePaisePerHour))
            .divide(secondsPerHour, 0, RoundingMode.HALF_UP).longValueExact()
        return if (roundToRupee) roundToRupee(paise) else paise
    }

    /** Nearest whole rupee, halves rounded up. Only for non-negative amounts. */
    fun roundToRupee(paise: Long): Long = ((paise + 50) / 100) * 100

    /** Oil deduction for one session according to its allocation mode. */
    fun oilDeduction(mode: OilMode, valuePaise: Long, durationMs: Long, roundToRupee: Boolean): Long = when (mode) {
        OilMode.GENERAL -> 0L
        OilMode.CUSTOMER, OilMode.MANUAL -> valuePaise.coerceAtLeast(0L)
        OilMode.PER_HOUR -> amountForDuration(durationMs, valuePaise, roundToRupee)
    }

    fun compute(
        durationMs: Long,
        ratePaise: Long,
        oilMode: OilMode,
        oilValuePaise: Long,
        otherDeductionPaise: Long,
        roundToRupee: Boolean,
    ): SessionAmounts {
        val gross = amountForDuration(durationMs, ratePaise, roundToRupee)
        val oil = oilDeduction(oilMode, oilValuePaise, durationMs, roundToRupee)
        return SessionAmounts(gross, oil, otherDeductionPaise.coerceAtLeast(0L))
    }

    /** Null when the amounts can be saved, otherwise a message for the user. */
    fun validate(amounts: SessionAmounts): String? = when {
        amounts.grossPaise < 0 || amounts.oilPaise < 0 || amounts.otherPaise < 0 -> "Amounts cannot be negative."
        amounts.oilPaise + amounts.otherPaise > amounts.grossPaise ->
            "Deductions (${Money.format(amounts.oilPaise + amounts.otherPaise)}) are more than the gross amount (${Money.format(amounts.grossPaise)})."
        else -> null
    }

    /** Customer Balance = Net Payable - Amount Received (negative means the customer paid in advance). */
    fun balance(netPayablePaise: Long, receivedPaise: Long): Long = netPayablePaise - receivedPaise

    fun billNumber(prefix: String, number: Long): String =
        prefix + String.format(java.util.Locale.ROOT, "%06d", number)
}
