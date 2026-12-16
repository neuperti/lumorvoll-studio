package de.neuperti.studiostats.data

import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class Metric(val label: String, val get: (Weekly) -> Double?) {
    Views("Views", { it.views }),
    Followers("Followers", { it.followers }),
    Interactions("Interactions", { it.interactions }),
    WatchHours("Watch hours", { it.watchH }),
}

fun platformColor(key: String): Color = when (key) {
    "youtube" -> Color(0xFFE53935)
    "instagram" -> Color(0xFFC13584)
    "linkedin" -> Color(0xFF0A66C2)
    "dailymotion" -> Color(0xFF00A6A6)
    "peertube" -> Color(0xFFF1680D)
    "loops" -> Color(0xFF7E57C2)
    "pixelfed" -> Color(0xFF2E7D32)
    "mastodon" -> Color(0xFF6364FF)
    else -> Color(0xFF8A8A8A)
}

fun Dashboard.platformName(key: String) = platforms.firstOrNull { it.key == key }?.name ?: key.replaceFirstChar { it.uppercase() }

/** Compact number: 842, 2.1K, 1.3M, 19.8 (non-whole small values keep one decimal). null -> "–". */
fun compact(v: Double?): String {
    if (v == null) return "–"
    val a = abs(v)
    fun trim(x: Double, suffix: String) = String.format(Locale.US, "%.1f", x).removeSuffix(".0") + suffix
    return when {
        a >= 1_000_000 -> trim(v / 1_000_000, "M")
        a >= 1_000 -> trim(v / 1_000, "K")
        v == Math.rint(v) -> v.toLong().toString()
        else -> String.format(Locale.US, "%.1f", v)
    }
}

fun delta(v: Double?): String? = v?.let { (if (it > 0) "+" else if (it < 0) "−" else "±") + compact(abs(it)) }

fun weekLabel(w: String) = w.substringAfter('-')

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
fun parseDate(s: String?): LocalDate? = runCatching { LocalDate.parse(s!!.take(10)) }.getOrNull()
fun fmtDate(s: String?): String = parseDate(s)?.format(dayFmt) ?: (s ?: "–")
fun fmtDate(d: LocalDate): String = d.format(dayFmt)

fun fmtUpdated(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String? = runCatching {
    OffsetDateTime.parse(iso!!).atZoneSameInstant(zone).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH))
}.getOrNull()

fun fmtMillis(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    java.time.Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH))

/** Latest week: explicit field, else last of weeks, else last week seen in rows. */
fun Dashboard.latest(): String? = latestWeek ?: weeks.lastOrNull() ?: weekly.maxOfOrNull { it.week }

/** Weeks to chart, in order. */
fun Dashboard.chartWeeks(): List<String> = weeks.ifEmpty { weekly.map { it.week }.distinct().sorted() }

fun Dashboard.previousWeek(): String? = chartWeeks().let { w -> w.indexOf(latest()).takeIf { it > 0 }?.let { w[it - 1] } }

fun Dashboard.row(week: String?, platform: String) = weekly.firstOrNull { it.week == week && it.platform == platform }

class Kpi(val label: String, val total: Double?, val change: Double?)

/** Sum of non-null values across platforms; change compares only platforms readable in both weeks. */
fun Dashboard.kpi(label: String, f: (Weekly) -> Double?): Kpi {
    val cur = latest(); val prev = previousWeek()
    val now = weekly.filter { it.week == cur }.mapNotNull(f)
    val total = if (now.isEmpty()) null else now.sum()
    var change: Double? = null
    if (prev != null) {
        val pairs = platforms.map { it.key }.ifEmpty { weekly.map { it.platform }.distinct() }.mapNotNull { k ->
            val a = row(cur, k)?.let(f); val b = row(prev, k)?.let(f)
            if (a != null && b != null) a - b else null
        }
        if (pairs.isNotEmpty()) change = pairs.sum()
    }
    return Kpi(label, total, change)
}

/** Newest reading per (platform, url or title). */
fun Dashboard.latestPosts(): List<Post> = posts
    .groupBy { it.platform to (it.url?.takeIf { u -> u.isNotBlank() } ?: it.title) }
    .map { (_, v) -> v.maxWith(compareBy { it.readOn ?: "" }) }

enum class PostSort(val label: String) { Views("Views"), Likes("Likes"), Newest("Newest") }

fun List<Post>.sortedBy(s: PostSort): List<Post> = when (s) {
    PostSort.Views -> sortedByDescending { it.views ?: -1.0 }
    PostSort.Likes -> sortedByDescending { it.likes ?: -1.0 }
    PostSort.Newest -> sortedByDescending { it.published ?: "" }
}

/** How fine the Overview chart is: calendar weeks (stats.json), days or hours (server snapshots). */
enum class Granularity(val label: String, val bucket: String?) { Weekly("Weekly", null), Daily("Daily", "day"), Hourly("Hourly", "hour") }

/** The days the weekly chart covers (whole weeks, at most what the server keeps for this chart). */
fun chartDays(weeks: Int): Int = (weeks * 7).coerceIn(7, 120)

/** One metric of a server series for one platform; followers carry the last reading forward. */
fun BucketSeries.values(metric: Metric): List<Double?>? = when (metric) {
    Metric.Views -> views
    Metric.Interactions -> interactions
    Metric.WatchHours -> watchHours
    Metric.Followers -> followers?.let { f ->
        var last: Double? = null
        f.map { v -> if (v != null) last = v; last }
    }
}

/** First bucket index that has any data in [lists] (the server keeps snapshots only since mid-December 2026). */
fun firstWithData(lists: List<List<Double?>>): Int =
    lists.mapNotNull { l -> l.indexOfFirst { it != null }.takeIf { it >= 0 } }.minOrNull() ?: 0

private val dayLabel = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
/** "15 Dec" for a day bucket, "15 Dec 09h" for an hour bucket ("2026-12-15T09"). */
fun bucketLabel(b: String): String = runCatching {
    val d = LocalDate.parse(b.take(10)).format(dayLabel)
    if (b.length > 10) "$d ${b.substring(11, 13)}h" else d
}.getOrDefault(b)

/** How far back the Overview chart goes (Luca, 15 Dec 2026); null = everything there is. */
enum class ChartRange(val label: String, val days: Int?) {
    TwoDays("48 h", 2), Week("7 days", 7), Month("30 days", 30), Quarter("90 days", 90), All("All", null)
}

/** Monday of an ISO week key like "2026-W50". */
fun weekStart(w: String): LocalDate? = runCatching {
    val (y, n) = w.split("-W").let { it[0].toInt() to it[1].toInt() }
    LocalDate.of(y, 1, 4).with(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear(), n.toLong())
        .with(java.time.temporal.WeekFields.ISO.dayOfWeek(), 1)
}.getOrNull()

/** The weeks of [weeks] that overlap the last [days] days before [today] (all of them when days is null). */
fun weeksInRange(weeks: List<String>, days: Int?, today: LocalDate): List<String> =
    if (days == null) weeks else weeks.filter { w -> weekStart(w)?.let { it.plusDays(6) >= today.minusDays(days.toLong() - 1) } ?: true }
