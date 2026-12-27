package com.l0gic0l.materialaudiobook.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 3:07 or 1:03:07. */
fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** 5 h 12 min. */
fun span(ms: Long): String {
    val min = (ms.coerceAtLeast(0) + 30_000) / 60_000
    return when {
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }
}

fun megabytes(bytes: Long): String = if (bytes >= 1_000_000_000) String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9) else "${(bytes + 500_000) / 1_000_000} MB"

/** 1×, 1.5× or 1.25×. */
fun times(speed: Float): String = String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.') + "\u00D7"

/** The day of [seconds] since 1970, with its year once that is over; empty for 0. */
fun dayOf(seconds: Long, now: LocalDate = LocalDate.now()): String {
    if (seconds == 0L) return ""
    val day = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()
    return day.format(DateTimeFormatter.ofPattern(if (day.year == now.year) "MMM d" else "MMM d, yyyy"))
}
