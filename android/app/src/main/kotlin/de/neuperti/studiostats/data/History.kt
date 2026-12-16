package de.neuperti.studiostats.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// ---------- model (live.json, written by export_live.py on the Mac Mini) ----------

@Serializable
data class LiveFile(
    val schema: Int? = null,
    val generated: String? = null,
    @SerialName("last_snapshot") val lastSnapshot: String? = null,
    val accounts: List<Entry> = emptyList(),
    val items: List<Entry> = emptyList(),
) {
    /** Minute (since epoch, UTC) of the newest snapshot. All ranges end here, so stale data still shows something. */
    val lastMinute: Long? get() = lastSnapshot?.let { runCatching { Instant.parse(it).epochSecond / 60 }.getOrNull() }
        ?: (accounts + items).mapNotNull { it.last }.maxOrNull()
}

@Serializable
data class Entry(
    val platform: String = "",
    val kind: String = "",
    val id: String = "",
    val url: String? = null,
    val title: String? = null,
    val type: String? = null,
    val published: String? = null,
    val last: Long? = null,
    val latest: Map<String, JsonElement> = emptyMap(),
    val series: Map<String, List<List<Double?>>> = emptyMap(),
) {
    val key get() = "$platform:$id"
    val firstLine get() = title?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: "(untitled)"

    /** Latest numeric value of a metric, null if absent (not 0). */
    fun num(metric: String): Double? = (latest[metric] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

    /** Points of a series sorted by time; malformed pairs are dropped. */
    fun points(metric: String): List<Pt> = series[metric].orEmpty().mapNotNull { p ->
        val t = p.getOrNull(0); val v = p.getOrNull(1)
        if (t != null && v != null) Pt(t.toLong(), v) else null
    }.sortedBy { it.t }

    val publishedMinute: Long? get() = published?.let { runCatching { Instant.parse(it).epochSecond / 60 }.getOrNull() }
    val typeLabel: String get() = when (type) { "reel" -> "Reel"; "carousel" -> "Carousel"; "image" -> "Image"; else -> if (platform == "youtube") "Video" else "Post" }
    val firstTracked: Long? get() = series.keys.mapNotNull { points(it).firstOrNull()?.t }.minOrNull()
}

/** One reading: [t] minutes since epoch UTC, [v] the cumulative total. */
data class Pt(val t: Long, val v: Double)

private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

/** Returns null for blank, malformed or empty content (never throws). */
fun parseLive(text: String): LiveFile? {
    if (text.isBlank()) return null
    return runCatching { json.decodeFromString<LiveFile>(text) }.getOrNull()?.takeIf { it.accounts.isNotEmpty() || it.items.isNotEmpty() }
}

// ---------- ranges, filters, sorting ----------

enum class HRange(val label: String, val hours: Long?) {
    H24("24 h", 24), H48("48 h", 48), D7("7 d", 168), D30("30 d", 720), All("All", null);

    /** Start minute of the range ending at [to]; "All" starts at [earliest]. */
    fun from(to: Long, earliest: Long?): Long = hours?.let { to - it * 60 } ?: earliest ?: to
}

enum class HFilter(val label: String, val platform: String?) { All("All", null), Instagram("Instagram", "instagram"), YouTube("YouTube", "youtube") }
enum class HSort(val label: String) { Trending("Trending"), Newest("Newest"), Views("Views") }

/** Earliest point over the given entries' series (for the "All" range). */
fun earliest(entries: List<Entry>): Long? = entries.mapNotNull { it.firstTracked }.minOrNull()

/** Views gained in the last 24 h up to [to]; null if the series does not cover it. */
fun Entry.gain24(to: Long): Double? = points("views").gain(to - 1440, to)

fun List<Entry>.filtered(f: HFilter) = filter { f.platform == null || it.platform == f.platform }

fun List<Entry>.sorted(s: HSort, to: Long): List<Entry> = when (s) {
    HSort.Trending -> sortedByDescending { it.gain24(to) ?: Double.NEGATIVE_INFINITY }
    HSort.Newest -> sortedByDescending { it.published ?: "" }
    HSort.Views -> sortedByDescending { it.num("views") ?: Double.NEGATIVE_INFINITY }
}

// ---------- computations on irregular series ----------

/** Linear interpolation between neighbours; null outside the covered time span. */
fun List<Pt>.valueAt(t: Long): Double? {
    if (isEmpty() || t < first().t || t > last().t) return null
    val i = indexOfFirst { it.t >= t }
    val b = this[i]
    if (b.t == t || i == 0) return b.v
    val a = this[i - 1]
    return a.v + (b.v - a.v) * (t - a.t).toDouble() / (b.t - a.t)
}

/** Points inside [from, to], plus interpolated points on the borders where the series covers them. */
fun List<Pt>.window(from: Long, to: Long): List<Pt> {
    val inside = filter { it.t in from..to }
    val head = if (inside.firstOrNull()?.t != from) valueAt(from)?.let { Pt(from, it) } else null
    val tail = if (inside.lastOrNull()?.t != to) valueAt(to)?.let { Pt(to, it) } else null
    return listOfNotNull(head) + inside + listOfNotNull(tail)
}

/** Increase over [from, to]; if the series starts later, since its first point. Null with fewer than two readings. */
fun List<Pt>.gain(from: Long, to: Long): Double? = window(from, to).let { if (it.size < 2) null else it.last().v - it.first().v }

/** Gain of one local clock hour. [start] is minutes since epoch. */
data class HourGain(val start: Long, val gain: Double)

private fun hourStart(m: Long, zone: ZoneId): Long =
    Instant.ofEpochSecond(m * 60).atZone(zone).truncatedTo(ChronoUnit.HOURS).toEpochSecond() / 60

private fun nextHour(start: Long, zone: ZoneId): Long =
    Instant.ofEpochSecond(start * 60).atZone(zone).plusHours(1).truncatedTo(ChronoUnit.HOURS).toEpochSecond() / 60

/**
 * Gain per local clock hour within [from, to]. The increase between two readings is spread over the hours
 * in between in proportion to the time spent in each; negative steps are skipped. Hours without any covering
 * pair of readings are absent (not 0).
 */
fun List<Pt>.hourlyGain(from: Long, to: Long, zone: ZoneId): List<HourGain> {
    val sums = sortedMapOf<Long, Double>()
    for ((a, b) in window(from, to).zipWithNext()) {
        val dv = b.v - a.v
        if (dv < 0 || b.t <= a.t) continue
        var h = hourStart(a.t, zone)
        while (h < b.t) {
            val next = nextHour(h, zone)
            val overlap = min(next, b.t) - max(h, a.t)
            if (overlap > 0) sums[h] = (sums[h] ?: 0.0) + dv * overlap / (b.t - a.t)
            h = next
        }
    }
    return sums.map { HourGain(it.key, it.value) }
}

fun List<HourGain>.peak(): HourGain? = maxByOrNull { it.gain }?.takeIf { it.gain > 0 }

// ---------- formatting ----------

private fun zoned(m: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochSecond(m * 60).atZone(zone)
private fun fmt(m: Long, zone: ZoneId, pattern: String): String = zoned(m, zone).format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

fun fmtDateTime(m: Long, zone: ZoneId) = fmt(m, zone, "EEE d MMM, HH:mm")

fun fmtPublished(iso: String?, zone: ZoneId): String? =
    iso?.let { runCatching { fmtDateTime(Instant.parse(it).epochSecond / 60, zone) }.getOrNull() }

/** Gain with sign; fractional gains (from spreading over hours) are rounded sensibly. */
fun fmtGain(v: Double?): String? = v?.let { delta(if (abs(it) >= 10) it.roundToLong().toDouble() else (it * 10).roundToLong() / 10.0) }

/** "Picked up: Sun 13, 19:00–20:00 (+1.2K/h)" */
fun peakLabel(p: HourGain, zone: ZoneId) =
    "Picked up: ${fmt(p.start, zone, "EEE d, HH:mm")}–${fmt(nextHour(p.start, zone), zone, "HH:mm")} (${fmtGain(p.gain)}/h)"

/** "Last snapshot 13:02 (7 min ago)" in local time. */
fun snapshotHeader(f: LiveFile, now: Instant, zone: ZoneId): String? {
    val m = f.lastMinute ?: return null
    val ago = (now.epochSecond / 60 - m).coerceAtLeast(0)
    val text = when { ago < 1 -> "just now"; ago < 60 -> "$ago min ago"; ago < 1440 -> "${ago / 60} h ago"; else -> "${ago / 1440} d ago" }
    return "Last snapshot ${fmt(m, zone, "HH:mm")} ($text)"
}

/** "0:12" from milliseconds. */
fun fmtWatch(ms: Double): String { val s = (ms / 1000).roundToLong(); return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

fun fmtPercent(v: Double) = String.format(Locale.US, "%.1f %%", v)
