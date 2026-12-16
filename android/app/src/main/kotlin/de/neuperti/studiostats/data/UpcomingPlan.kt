package de.neuperti.studiostats.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The planned time of a post as an instant: date and "HH:MM" are Europe/Berlin local time. Without a (valid) time the day counts until its end. */
fun Upcoming.instant(zone: ZoneId = BERLIN): Instant? {
    val day = parseDate(date) ?: return null
    val t = time?.let { normalizeTime(it) }?.takeIf { it.isNotEmpty() }?.let { LocalTime.parse(it) }
    return if (t != null) day.atTime(t).atZone(zone).toInstant() else day.plusDays(1).atStartOfDay(zone).toInstant()
}

/** True once the planned time has passed. */
fun Upcoming.isPast(now: Instant): Boolean = instant()?.let { it <= now } ?: false

/** Items of one calendar day: [past] ones whose time has gone by, [next] ones still to come, both in time order. */
data class UpcomingDay(val date: String, val past: List<Upcoming>, val next: List<Upcoming>)

/** [earlier]: items of days before today (newest first), [days]: today and later, each split at [now]. */
data class UpcomingPlan(val earlier: List<Upcoming>, val days: List<UpcomingDay>)

/** Splits the plan at [now]. Which day an item belongs to is its date compared with [today] (the phone's local date). */
fun planUpcoming(items: List<Upcoming>, today: LocalDate, now: Instant): UpcomingPlan {
    val sorted = items.map { it.effective() }.sortedWith(compareBy({ it.date }, { it.time ?: "" }))
    val (before, rest) = sorted.partition { (parseDate(it.date) ?: today) < today }
    val days = rest.groupBy { it.date }.map { (date, list) ->
        val (past, next) = list.partition { it.isPast(now) }
        UpcomingDay(date, past, next)
    }
    return UpcomingPlan(before.reversed(), days)
}

/** "Today · Mon 14 Dec", "Tomorrow · Tue 15 Dec", else "Wed 16 Dec". */
fun dayHeader(date: String, today: LocalDate): String =
    when (parseDate(date)) { today -> "Today · "; today.plusDays(1) -> "Tomorrow · "; else -> "" } + fmtDate(date)

/** "in 2 h 15 min", "in 45 min", "in 3 h", "in <1 min"; empty for a time that has passed. */
fun untilText(target: Instant, now: Instant): String {
    val m = Duration.between(now, target).takeIf { !it.isNegative }?.toMinutes() ?: return ""
    val h = m / 60; val min = m % 60
    return "in " + when { h == 0L && min == 0L -> "<1 min"; h == 0L -> "$min min"; min == 0L -> "$h h"; else -> "$h h $min min" }
}
