package de.neuperti.studiostats.data

/** A metric of a post that History can chart: [pick] reads it from one reading of the server series. */
enum class HMetric(val label: String, val pick: (Metrics) -> Double?) {
    Views("Views", { it.views?.toDouble() }),
    Likes("Likes", { it.likes?.toDouble() }),
    Comments("Comments", { it.comments?.toDouble() }),
    Reach("Reach", { it.reach?.toDouble() }),
    Shares("Shares", { it.shares?.toDouble() }),
    Saves("Saves", { it.saves?.toDouble() }),
    WatchTime("Watch time (min)", { it.watchMinutes }),
}

/** Server range keys offered on the History tab (same as GET /posts/{id}?range=). */
val HISTORY_RANGES = listOf("48h" to "48 h", "7d" to "7 d", "30d" to "30 d", "all" to "All")

/** Series points (minutes since epoch UTC) of one metric; readings without a value or a valid time are dropped. */
fun ApiPost.metricPoints(m: HMetric): List<Pt> =
    series.mapNotNull { s -> isoMinute(s.ts)?.let { t -> m.pick(s)?.let { v -> Pt(t, v) } } }.sortedBy { it.t }

/** Metrics that have at least one reading in the series, in chip order. */
fun ApiPost.availableMetrics(): List<HMetric> = HMetric.entries.filter { m -> series.any { m.pick(it) != null } }

/** Chart window: [range] back from the server time (or the newest point); "all" starts at the first point. Null without points. */
fun historyWindow(points: List<Pt>, range: String, serverTime: String?): Pair<Long, Long>? {
    if (points.isEmpty()) return null
    val to = maxOf(isoMinute(serverTime) ?: 0L, points.maxOf { it.t })
    val hours = when (range) { "48h" -> 48L; "7d" -> 168L; "30d" -> 720L; else -> null }
    val from = hours?.let { to - it * 60 } ?: points.minOf { it.t }
    return (if (from >= to) to - 60 else from) to to
}

/** The server's "hourly gains" as chart bars: one bar per entry, height = rate per hour (a gap entry spreads its gain). */
fun Hourly.toHourGains(): List<HourGain> = gains.mapNotNull { g -> isoMinute(g.hour)?.let { HourGain(it, g.perHour) } }

fun Hourly.peakGain(): HourGain? = peak?.takeIf { it.perHour > 0 }?.let { p -> isoMinute(p.hour)?.let { HourGain(it, p.perHour) } }

/** Metric the server computed its gains for: views, or likes if the post has no views. */
fun Hourly.metricOrNull(): HMetric? = when (metric) { "views" -> HMetric.Views; "likes" -> HMetric.Likes; else -> null }

/** Publishing time used to order the picker. */
fun ApiPost.sortTime(): String = publishedAt ?: firstSeenAt ?: ""

/** Post picker: non-hidden posts, recent first, filtered by title, platform key/name or type. */
fun List<ApiPost>.pickerList(query: String): List<ApiPost> {
    val q = query.trim()
    return filter { !it.hidden && (q.isEmpty() || (it.title ?: "").contains(q, true) || it.platform.contains(q, true) || (it.type ?: "").contains(q, true)) }
        .sortedByDescending { it.sortTime() }
}

/**
 * Gain per hour for the bar chart, within [from, to]: the server's own gains when [metric] is the one it computed them for
 * (they know the first-hour rule and gaps), otherwise derived from the series of [metric]. The peak is the best bar.
 */
fun ApiPost.hourBars(metric: HMetric, from: Long, to: Long, zone: java.time.ZoneId): Pair<List<HourGain>, HourGain?> {
    val h = hourly
    val bars = if (h != null && h.metricOrNull() == metric && h.gains.isNotEmpty()) h.toHourGains().filter { it.start in from..to }
    else metricPoints(metric).hourlyGain(from, to, zone)
    val peak = if (h != null && h.metricOrNull() == metric) h.peakGain()?.takeIf { it.start in from..to } ?: bars.peak() else bars.peak()
    return bars to peak
}
