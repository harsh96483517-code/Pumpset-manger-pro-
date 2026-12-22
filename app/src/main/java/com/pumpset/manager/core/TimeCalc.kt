package com.pumpset.manager.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Duration maths shared by the live timer, the time calculator, manual records and bills. */
object TimeCalc {
    data class Parts(val hours: Long, val minutes: Int, val seconds: Int)

    /** Milliseconds from [start] to [end]; handles overnight and multi-day spans. */
    fun millisBetween(start: LocalDateTime, end: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long =
        ChronoUnit.MILLIS.between(start.atZone(zone), end.atZone(zone))

    fun parts(ms: Long): Parts {
        val totalSeconds = (if (ms < 0) 0 else ms) / 1000
        return Parts(totalSeconds / 3600, ((totalSeconds % 3600) / 60).toInt(), (totalSeconds % 60).toInt())
    }

    fun totalSeconds(ms: Long): Long = (if (ms < 0) 0 else ms) / 1000
    fun totalMinutes(ms: Long): Long = totalSeconds(ms) / 60
    fun decimalHours(ms: Long): Double = totalSeconds(ms) / 3600.0

    /** HH:MM:SS (hours may exceed two digits for very long sessions). */
    fun clock(ms: Long): String {
        val p = parts(ms)
        return String.format(Locale.ROOT, "%02d:%02d:%02d", p.hours, p.minutes, p.seconds)
    }

    /** "5 hours 30 minutes", "1 hour", "45 minutes", "30 seconds". */
    fun human(ms: Long): String {
        val p = parts(ms)
        val out = ArrayList<String>(3)
        if (p.hours > 0) out.add(plural(p.hours, "hour"))
        if (p.minutes > 0) out.add(plural(p.minutes.toLong(), "minute"))
        if (p.hours == 0L && p.seconds > 0) out.add(plural(p.seconds.toLong(), "second"))
        return if (out.isEmpty()) "0 minutes" else out.joinToString(" ")
    }

    /** Compact form for tables: "5h 30m". */
    fun short(ms: Long): String {
        val p = parts(ms)
        return when {
            p.hours > 0 && p.minutes > 0 -> "${p.hours}h ${p.minutes}m"
            p.hours > 0 -> "${p.hours}h"
            p.minutes > 0 -> "${p.minutes}m"
            else -> "${p.seconds}s"
        }
    }

    private fun plural(n: Long, unit: String) = if (n == 1L) "1 $unit" else "$n ${unit}s"
}

/** Date and time text used across screens, bills and reports. */
object DateFmt {
    private val date = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
    private val time = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val dateTime = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
    private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    private val dayMonth = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
    private val weekday = DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH)
    private val clockSeconds = DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.ENGLISH)
    private val longDate = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", Locale.ENGLISH)

    fun zone(): ZoneId = ZoneId.systemDefault()
    fun toLocal(ms: Long, zone: ZoneId = zone()): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

    fun toMillis(value: LocalDateTime, zone: ZoneId = zone()): Long =
        value.atZone(zone).toInstant().toEpochMilli()

    fun localDate(ms: Long, zone: ZoneId = zone()): LocalDate = toLocal(ms, zone).toLocalDate()
    fun epochDay(ms: Long, zone: ZoneId = zone()): Long = localDate(ms, zone).toEpochDay()
    fun startOfDayMs(day: LocalDate, zone: ZoneId = zone()): Long =
        day.atStartOfDay(zone).toInstant().toEpochMilli()

    fun date(ms: Long): String = toLocal(ms).format(date)
    fun clockSeconds(ms: Long): String = toLocal(ms).format(clockSeconds)
    fun longDate(ms: Long): String = toLocal(ms).format(longDate)
    fun time(ms: Long): String = toLocal(ms).format(time)
    fun dateTime(ms: Long): String = toLocal(ms).format(dateTime)
    fun date(day: LocalDate): String = day.format(date)
    fun dateFromEpochDay(day: Long): String = LocalDate.ofEpochDay(day).format(date)
    fun monthYear(day: LocalDate): String = day.format(monthYear)
    fun dayMonth(day: LocalDate): String = day.format(dayMonth)
    fun weekday(day: LocalDate): String = day.format(weekday)
    fun timeOf(value: LocalDateTime): String = value.format(time)
    fun dateOf(value: LocalDateTime): String = value.format(date)
}
