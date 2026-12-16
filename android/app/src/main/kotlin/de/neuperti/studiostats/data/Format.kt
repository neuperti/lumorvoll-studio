package de.neuperti.studiostats.data

import java.util.Locale
import kotlin.math.roundToLong

/** Compact count of a whole number: 842, 1.2K, 3.4M. null -> "–". */
fun compactCount(v: Long?): String = compact(v?.toDouble())

/** Watch time given in minutes: "<1 min", "42 min", "1 h 05 min", "26 h 40 min", "12.5K h" for very large totals. */
fun fmtWatchTime(minutes: Double?): String {
    if (minutes == null) return "–"
    if (minutes <= 0.0) return "0 min"
    if (minutes < 1) return "<1 min"
    val m = minutes.roundToLong()
    return when {
        m < 60 -> "$m min"
        m < 60 * 1000 -> "${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
        else -> compact(m / 60.0) + " h"
    }
}

/** Seconds as "3:25" or "1:02:03". */
fun fmtDurationS(seconds: Double?): String {
    if (seconds == null) return "–"
    val s = seconds.roundToLong().coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

/** "54 %" (whole percent). */
fun fmtPct(v: Double?): String = v?.let { String.format(Locale.US, "%.0f %%", it) } ?: "–"
