package com.pumpset.manager.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Indian rupee helpers. Money is always stored as integer paise so sums never drift. */
object Money {
    const val SYMBOL = "\u20B9"
    private const val MAX_PAISE = 999_999_999_999L // 9,999,999,999.99 rupees

    private val numberPattern = Regex("^(\\d+(\\.\\d{0,3})?|\\.\\d{1,3})$")

    /** Parses input such as "150", "1,250.5" or "₹ 99.99"; returns paise, or null when invalid. */
    fun parse(input: String): Long? {
        val cleaned = input.trim().replace(SYMBOL, "").replace(",", "").replace(" ", "")
        if (cleaned.isEmpty() || !numberPattern.matches(cleaned)) return null
        val decimal = BigDecimal(if (cleaned.startsWith(".")) "0$cleaned" else cleaned)
        val paise = decimal.movePointRight(2).setScale(0, RoundingMode.HALF_UP)
        if (paise > BigDecimal(MAX_PAISE)) return null
        return paise.longValueExact()
    }

    /** "₹1,23,456" or "₹825.50" (decimals only when needed unless [forceDecimals]). */
    fun format(paise: Long, symbol: Boolean = true, forceDecimals: Boolean = false): String {
        val negative = paise < 0
        val absolute = if (paise == Long.MIN_VALUE) Long.MAX_VALUE else Math.abs(paise)
        val rupees = absolute / 100
        val fraction = (absolute % 100).toInt()
        val grouped = groupIndian(rupees)
        val body = if (fraction == 0 && !forceDecimals) grouped
        else String.format(Locale.ROOT, "%s.%02d", grouped, fraction)
        return (if (negative) "-" else "") + (if (symbol) SYMBOL else "") + body
    }

    /** Plain number for text fields: "150", "150.5", "150.55". */
    fun toInput(paise: Long): String {
        val rupees = paise / 100
        val fraction = (paise % 100).toInt()
        return when {
            fraction == 0 -> rupees.toString()
            fraction % 10 == 0 -> String.format(Locale.ROOT, "%d.%d", rupees, fraction / 10)
            else -> String.format(Locale.ROOT, "%d.%02d", rupees, fraction)
        }
    }

    /** 12,34,567 grouping: last three digits, then pairs. */
    internal fun groupIndian(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        var rest = digits.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }
}

/** Oil quantities are stored as integer millilitres. */
object Litres {
    fun parseToMl(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty() || !Regex("^(\\d+(\\.\\d{0,3})?|\\.\\d{1,3})$").matches(cleaned)) return null
        val decimal = BigDecimal(if (cleaned.startsWith(".")) "0$cleaned" else cleaned)
        val ml = decimal.movePointRight(3).setScale(0, RoundingMode.HALF_UP)
        if (ml > BigDecimal(100_000_000L)) return null
        return ml.longValueExact()
    }

    fun format(ml: Long): String = toInput(ml) + " L"

    fun toInput(ml: Long): String {
        val litres = ml / 1000
        val fraction = (ml % 1000).toInt()
        if (fraction == 0) return litres.toString()
        return String.format(Locale.ROOT, "%d.%03d", litres, fraction).trimEnd('0')
    }

    /** total = litres x price per litre, rounded to the nearest paisa. */
    fun totalPaise(quantityMl: Long, pricePerLitrePaise: Long): Long =
        BigDecimal(quantityMl).multiply(BigDecimal(pricePerLitrePaise))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP).longValueExact()
}
