package de.neuperti.studiostats.data

import java.time.Instant

/** What a content item is worth on one platform: sums of the latest reading of each of its posts there. */
data class PlatformAgg(val platform: String, val posts: Int, val views: Long, val likes: Long, val comments: Long, val hasViews: Boolean = true)

data class ContentAgg(val platforms: List<PlatformAgg>, val views: Long, val likes: Long, val comments: Long)

/** Per-platform and overall sums of the latest numbers of all posts, platforms ordered by views (then name). */
fun aggregate(posts: List<ApiPost>): ContentAgg {
    val per = posts.groupBy { it.platform }.map { (pf, ps) ->
        PlatformAgg(pf, ps.size, ps.sumOf { it.latest?.views ?: 0 }, ps.sumOf { it.latest?.likes ?: 0 }, ps.sumOf { it.latest?.comments ?: 0 },
            hasViews = pf !in NO_VIEWS && ps.any { it.latest?.views != null })
    }.sortedWith(compareByDescending<PlatformAgg> { it.views }.thenBy { it.platform })
    return ContentAgg(per, per.sumOf { it.views }, per.sumOf { it.likes }, per.sumOf { it.comments })
}

/** Watch time of one platform across its posts (latest readings). Any field is null when no post has it. */
data class WatchAgg(val platform: String, val watchMinutes: Double?, val avgDurationS: Double?, val avgPct: Double?, val estPct: Double?,
                    val minutesEst: Boolean = false) {
    /** Share of the video watched, measured or estimated (0..100), for the "how much is watched" circles. */
    val viewedPct: Double? get() = avgPct ?: estPct
}

/**
 * Per platform: total watch minutes (sum), average view duration and % viewed (weighted by views, plain mean without views),
 * and Instagram's estimated % viewed. Instagram's avg_watch_ms stands in for the duration where there is no avg_view_duration_s.
 * Platforms without any of these numbers are left out; ordered by watch time.
 */
fun watchTime(posts: List<ApiPost>): List<WatchAgg> {
    fun weighted(ps: List<ApiPost>, f: (ApiPost) -> Double?): Double? {
        val xs = ps.mapNotNull { p -> f(p)?.let { v -> v to (p.latest?.views?.coerceAtLeast(1)?.toDouble() ?: 1.0) } }
        return if (xs.isEmpty()) null else xs.sumOf { it.first * it.second } / xs.sumOf { it.second }
    }
    fun avgDur(p: ApiPost) = p.latest?.avgViewDurationS ?: p.latest?.avgWatchMs?.let { it / 1000.0 }
    // the video's length: every post of one content item is the same video, so any platform that reports it will do
    val videoS = posts.mapNotNull { it.durationS }.filter { it > 0 }.maxOrNull()?.toDouble()
    return posts.groupBy { it.platform }.mapNotNull { (pf, ps) ->
        val measured = ps.mapNotNull { it.latest?.watchMinutes }.takeIf { it.isNotEmpty() }?.sum()
        // no total from the platform (e.g. LinkedIn): views × average watch time
        val computed = if (measured != null) null else ps.mapNotNull { p -> avgDur(p)?.let { d -> p.latest?.views?.let { v -> v * d / 60.0 } } }.takeIf { it.isNotEmpty() }?.sum()
        val dur = weighted(ps) { avgDur(it) }
        val pct = weighted(ps) { it.latest?.avgViewPct }
        val est = weighted(ps) { it.estViewPct }
            ?: if (pct == null && videoS != null) weighted(ps) { p -> avgDur(p)?.let { (it / videoS * 100).coerceAtMost(100.0) } } else null
        if (measured == null && computed == null && dur == null && pct == null && est == null) null
        else WatchAgg(pf, measured ?: computed, dur, pct, est, minutesEst = measured == null && computed != null)
    }.sortedWith(compareByDescending<WatchAgg> { it.watchMinutes ?: -1.0 }.thenBy { it.platform })
}

fun aggregate(d: ContentDetail): ContentAgg = aggregate(d.posts)

/** One platform line of the combined chart: views, or likes where the platform has no views at all. */
class PlatformSeries(val platform: String, val metric: String, val points: List<Pt>)

fun isoMinute(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).epochSecond / 60 }.getOrNull() }

/**
 * One line per platform: at every timestamp of any post of that platform, the sum of those posts' last known value
 * (a post counts 0 before its first reading). Points are minutes since epoch, as TimeChart expects.
 */
fun platformSeries(posts: List<ApiPost>): List<PlatformSeries> =
    posts.groupBy { it.platform }.mapNotNull { (pf, ps) ->
        val metric = if (ps.any { p -> p.series.any { it.views != null } }) "views" else "likes"
        fun value(m: Metrics) = if (metric == "views") m.views else m.likes
        val per = ps.map { p -> p.series.mapNotNull { m -> isoMinute(m.ts)?.let { t -> value(m)?.let { v -> Pt(t, v.toDouble()) } } }.sortedBy { it.t } }.filter { it.isNotEmpty() }
        val times = per.flatMap { l -> l.map { it.t } }.distinct().sorted()
        if (times.isEmpty()) return@mapNotNull null
        val pts = times.map { t -> Pt(t, per.sumOf { l -> l.lastOrNull { it.t <= t }?.v ?: 0.0 }) }
        PlatformSeries(pf, metric, pts)
    }.sortedBy { it.platform }

/** Chart window: [hours] back from the server time (or the newest point); "all" starts at the first point. */
fun chartWindow(series: List<PlatformSeries>, range: String, serverTime: String?): Pair<Long, Long>? {
    val all = series.flatMap { it.points }
    if (all.isEmpty()) return null
    val to = maxOf(isoMinute(serverTime) ?: 0L, all.maxOf { it.t })
    val hours = when (range) { "48h" -> 48L; "7d" -> 168L; "30d" -> 720L; else -> null }
    val from = hours?.let { to - it * 60 } ?: all.minOf { it.t }
    return (if (from >= to) to - 60 else from) to to
}

/** A row of the content list. */
data class ContentRow(val item: ContentItem, val platforms: List<String>, val views: Long, val newest: String)

/** Joins content items with their posts (GET /posts, any order) into list rows. */
fun contentRows(content: List<ContentItem>, posts: List<ApiPost>): List<ContentRow> {
    val byContent = posts.filter { it.contentId != null && !it.hidden }.groupBy { it.contentId }
    return content.map { c ->
        val ps = byContent[c.id].orEmpty()
        val agg = aggregate(ps)
        ContentRow(c, agg.platforms.map { it.platform }, agg.views, ps.mapNotNull { it.publishedAt }.maxOrNull() ?: c.createdAt.orEmpty())
    }
}

enum class ContentSort(val label: String) { Newest("Newest"), Views("Most views") }

/** Items whose (non-hidden) posts all sit on one platform: candidates for merging with posts of other platforms. */
val ContentRow.isSinglePlatform: Boolean get() = platforms.size == 1

fun List<ContentRow>.filterSort(query: String, sort: ContentSort, singlePlatform: Boolean = false, kind: ContentKind? = null): List<ContentRow> {
    val q = query.trim()
    val k = if (kind == null) this else filter { ContentKind.of(it.item.kind) == kind }
    val s = if (singlePlatform) k.filter { it.isSinglePlatform } else k
    val f = if (q.isEmpty()) s else s.filter { it.item.title.contains(q, ignoreCase = true) }
    return when (sort) {
        ContentSort.Newest -> f.sortedByDescending { it.newest }
        ContentSort.Views -> f.sortedByDescending { it.views }
    }
}

/** Merge an incremental update into a list by id (updated items replace old ones, new ones are added). */
fun <T> List<T>.mergeById(update: List<T>, id: (T) -> Long): List<T> {
    val m = LinkedHashMap<Long, T>()
    forEach { m[id(it)] = it }
    update.forEach { m[id(it)] = it }
    return m.values.toList()
}

/**
 * Incremental content update: merge by id, then drop what must not be shown. Deleted items and hidden ones come back in the
 * update flagged, so a hide on another device (or a merge) removes them here.
 */
fun List<ContentItem>.mergeContent(update: List<ContentItem>): List<ContentItem> =
    mergeById(update) { it.id }.filter { it.deletedAt == null && !it.hidden }

/** "just now", "5 min ago", "3 h ago", "2 d ago", else the date. */
fun relativeTime(iso: String?, now: Instant = Instant.now()): String {
    val t = runCatching { Instant.parse(iso!!) }.getOrNull() ?: return ""
    val s = now.epochSecond - t.epochSecond
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        s < 86400 * 14 -> "${s / 86400} d ago"
        else -> java.time.LocalDate.ofInstant(t, java.time.ZoneOffset.UTC).toString()
    }
}

/** Platforms that never count views (Pixelfed, Mastodon): the app shows "no views" there instead of 0. */
val NO_VIEWS = setOf("pixelfed", "mastodon")
