package de.neuperti.studiostats.data

import de.neuperti.studiostats.vm.CommentsState
import de.neuperti.studiostats.vm.ContentState
import de.neuperti.studiostats.vm.FormatsState
import de.neuperti.studiostats.vm.GigsState
import de.neuperti.studiostats.vm.IdeaSection
import de.neuperti.studiostats.vm.IdeasState
import de.neuperti.studiostats.vm.section
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Everything the home-screen widgets show, written by the app to filesDir/widgets.json. The widgets only read this file:
 * they never call the server and never see the key. Times are ISO-8601; countdowns are worked out when a widget renders.
 */
@Serializable
data class WidgetSnapshot(
    /** When the file was written (ignored when deciding whether anything changed). */
    val generated: String = "",
    /** The app had data to show when this was written. */
    val loaded: Boolean = false,
    val week: String? = null,
    val todayPosts: List<WSlot> = emptyList(),
    val nextPosts: List<WNextPost> = emptyList(),
    val commentTotal: Int = 0,
    val commentPlatforms: List<WCount> = emptyList(),
    val comments: List<WComment> = emptyList(),
    val gigs: List<WGig> = emptyList(),
    val apply: WApply? = null,
    val kpis: List<WKpi> = emptyList(),
    val weekly: List<WPoint> = emptyList(),
    val live: List<WFollower> = emptyList(),
    val top: List<WTop> = emptyList(),
    val pinned: List<WIdea> = emptyList(),
    val pinnedCount: Int = 0,
    /** Inbox, Pinned, Backlog, Archive. */
    val ideaCounts: List<Int> = listOf(0, 0, 0, 0),
    val newIdeas: Int = 0,
    val deadlines: List<WDeadline> = emptyList(),
    val newFormats: List<String> = emptyList(),
    val watch: WWatch? = null,
)

/** A planned post of today. [time] is the plan's "HH:MM" (Berlin), [at] the instant (null without a time); [state]: done | missing | checking | dismissed | upcoming. */
@Serializable data class WSlot(val time: String = "", val at: String? = null, val platform: String = "", val title: String = "", val state: String = "upcoming")
@Serializable data class WNextPost(val at: String = "", val time: String = "", val platform: String = "", val title: String = "", val timed: Boolean = true)
@Serializable data class WCount(val platform: String = "", val count: Int = 0)
@Serializable data class WComment(val id: Long = 0, val platform: String = "", val author: String = "", val text: String = "", val post: String? = null, val at: String? = null)
/** [date] ISO day, [color] / [onColor] as 0xRRGGBB. */
@Serializable data class WGig(
    val id: Long = 0, val date: String = "", val dayNumber: Int = 0, val weekday: String = "", val `when`: String = "", val title: String = "",
    val place: String? = null, val hotel: String? = null, val color: Long = 0xEC4899, val onColor: Long = 0xFFFFFF,
)
/** [deadline] ISO day (the widget counts from its own "today"), [deadlineDays] is the count when the file was written. */
@Serializable data class WApply(
    val id: Long = 0, val name: String = "", val host: String? = null, val deadline: String? = null, val deadlineDays: Int? = null,
    val estimated: Boolean = false, val reason: String = "", val byModel: Boolean = false,
)
/** [symbol]: views | followers | newFollowers | interactions. */
@Serializable data class WKpi(val label: String = "", val symbol: String = "", val value: Double? = null, val change: Double? = null)
@Serializable data class WPoint(val week: String = "", val value: Double = 0.0)
@Serializable data class WFollower(val platform: String = "", val followers: Double? = null, val change7d: Double? = null)
@Serializable data class WTop(val title: String = "", val views: Long = 0, val platforms: List<String> = emptyList(), val id: Long? = null)
@Serializable data class WIdea(val id: Long = 0, val emoji: String = "", val title: String = "")
@Serializable data class WDeadline(val id: Long = 0, val name: String = "", val date: String = "", val days: Int = 0, val estimated: Boolean = false)
@Serializable data class WWatch(val hours: Double? = null, val change: Double? = null)

val widgetJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false; encodeDefaults = true }

fun WidgetSnapshot.toJson(): String = widgetJson.encodeToString(this)
fun parseWidgetSnapshot(text: String?): WidgetSnapshot? = text?.takeIf { it.isNotBlank() }?.let { runCatching { widgetJson.decodeFromString<WidgetSnapshot>(it) }.getOrNull() }

/** Writes [snap] to [file] unless it only differs in `generated`. Returns whether the file changed. */
fun writeWidgetSnapshotIfChanged(file: File, snap: WidgetSnapshot): Boolean {
    val fresh = snap.copy(generated = "").toJson()
    val old = parseWidgetSnapshot(runCatching { file.readText() }.getOrNull())?.copy(generated = "")?.toJson()
    if (old == fresh) return false
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(snap.toJson())
    if (!tmp.renameTo(file)) { file.writeText(snap.toJson()); tmp.delete() }
    return true
}

private val PINK = 0xEC4899L
private val weekdayFmt = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

/**
 * The widget snapshot from what the app holds in memory (same sources as the Home tab). [dismissed] are the "not found"
 * warnings the user dismissed. Pure: [today], [now] and [zone] are passed in.
 */
fun buildWidgetSnapshot(
    d: Dashboard?, cs: ContentState, ms: CommentsState, gs: GigsState, fs: FormatsState, ids: IdeasState,
    today: LocalDate, now: Instant, zone: ZoneId = ZoneId.systemDefault(), dismissed: Set<String> = emptySet(),
): WidgetSnapshot {
    val plan = d?.let { planUpcoming(it.upcoming, today, now) }
    val day = plan?.days?.firstOrNull { parseDate(it.date) == today }
    val posts = cs.posts.takeIf { cs.hasKey && cs.loaded }
    val slots = day?.let { dd ->
        val checks = dd.past.associateWith { it.check(now, posts, d.upcoming).dismissedIf(it, dismissed) }
        (dd.past.map { u ->
            WSlot(u.time.orEmpty(), u.instant()?.takeIf { u.hasTime() }?.toString(), u.platform, u.title.firstLine(), when (checks[u]) {
                PostCheck.Missing -> "missing"; PostCheck.Pending -> "checking"; PostCheck.Dismissed -> "dismissed"; else -> "done"
            })
        } + dd.next.map { u -> WSlot(u.time.orEmpty(), u.instant()?.takeIf { u.hasTime() }?.toString(), u.platform, u.title.firstLine(), "upcoming") })
            .sortedBy { it.time }
    }.orEmpty()
    val next = plan?.days?.flatMap { it.next }?.take(3)?.map { u ->
        WNextPost(u.instant()?.toString().orEmpty(), if (u.hasTime()) u.time.orEmpty() else "", u.platform, u.title.firstLine(), u.hasTime())
    }.orEmpty()

    val open = ms.comments.filter { !it.answered && !it.hiddenInApp && !it.authorIsMe }
    val commentTotal = (ms.unansweredCount ?: open.size).coerceAtLeast(0)
    val commentPlatforms = open.groupingBy { it.platform }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { platformRank(it.first) }).map { WCount(it.first, it.second) }
    val comments = open.sortedByDescending { it.createdAt.orEmpty() }.take(8).map { c ->
        WComment(c.id, c.platform, c.authorName?.takeIf { it.isNotBlank() } ?: c.authorHandle ?: "Someone", c.text, c.postTitle?.takeIf { it.isNotBlank() }, c.createdAt)
    }

    val gigs = gs.items.filter { it.id !in gs.hidden }.forFilter(GigFilter.Upcoming, gs.today).take(4).mapNotNull { g ->
        val gd = g.day ?: return@mapNotNull null
        val org = Organizer.of(g)
        WGig(g.id, g.date, gd.dayOfMonth, gd.format(weekdayFmt), listOfNotNull(fmtDate(gd), g.startTime?.takeIf { it.isNotBlank() }).joinToString(" · "), g.title,
            listOfNotNull(g.venue?.trim()?.takeIf { it.isNotEmpty() }, g.city?.trim()?.takeIf { it.isNotEmpty() }).joinToString(", ").ifEmpty { null },
            g.hotel?.trim()?.takeIf { it.isNotEmpty() }, org?.let { it.argb and 0xFFFFFF } ?: PINK, org?.let { it.onArgb and 0xFFFFFF } ?: 0xFFFFFF)
    }

    val apply = applyNextCandidates(fs.items, fs.today).firstOrNull()?.let { c ->
        WApply(c.format.id, c.format.name, siteHost(c.format.url), c.format.deadline?.takeIf { c.format.deadlineDay != null }, c.format.daysToDeadline(fs.today),
            c.format.deadlineEstimated, c.reason, byModel = false)
    }

    val kpis = d?.let { dd ->
        listOf("views" to dd.kpi("Views") { it.views }, "followers" to dd.kpi("Followers") { it.followers },
            "newFollowers" to dd.kpi("New followers") { it.followersGained }, "interactions" to dd.kpi("Interactions") { it.interactions })
            .map { (s, k) -> WKpi(k.label, s, k.total, k.change) }
    }.orEmpty()
    val weekly = d?.let { dd ->
        dd.chartWeeks().map { w -> WPoint(w, dd.weekly.filter { it.week == w }.sumOf { it.views ?: 0.0 }) }.dropWhile { it.value <= 0.0 }.takeLast(26)
    }.orEmpty()
    val live = d?.let { dd ->
        val cur = dd.latest(); val prev = dd.previousWeek()
        dd.platforms.map { it.key }.ifEmpty { dd.weekly.map { it.platform }.distinct() }.inPlatformOrder().mapNotNull { k ->
            val a = dd.row(cur, k)?.followers
            val b = prev?.let { dd.row(it, k)?.followers }
            if (a == null) null else WFollower(k, a, if (b != null) a - b else null)
        }
    }.orEmpty()
    val watch = d?.kpi("Watch hours") { it.watchH }?.takeIf { it.total != null }?.let { WWatch(it.total, it.change) }

    val top = topContent(cs.rows, now, n = 6).ifEmpty { d?.let { topPosts(it, today, n = 6) }.orEmpty() }
        .map { WTop(it.title, it.views, it.platforms.inPlatformOrder(), it.contentId) }

    val live2 = ids.items.filter { it.id !in ids.hidden && it.deletedAt == null }
    val pinnedAll = pinnedIdeas(ids.items, ids.hidden)
    val counts = listOf(
        live2.count { it.board != "pinned" && it.board != "backlogged" && it.board != "discarded" }, pinnedAll.size,
        live2.count { it.board == "backlogged" }, live2.count { it.board == "discarded" })
    val newIdeas = live2.count { it.section(ids.prevSeen) == IdeaSection.New }

    val deadlines = formatDeadlines(fs.items, fs.today).take(8).map { f -> WDeadline(f.id, f.name, f.deadline.orEmpty(), f.daysToDeadline(fs.today) ?: 0, f.deadlineEstimated) }
    val newFormats = fs.items.filter { it.isOpen(fs.today) && it.myStatus == "new" && !it.missing && it.researchState != "removed" && it.researchState != "excluded" && it.isNew(fs.today) }
        .sortedBy { it.name.lowercase() }.take(10).map { it.name }

    val loaded = d != null || cs.loaded || ms.loaded || gs.loaded || fs.loaded || ids.loaded
    return WidgetSnapshot(
        generated = now.toString(), loaded = loaded, week = d?.latest(),
        todayPosts = slots, nextPosts = next, commentTotal = commentTotal, commentPlatforms = commentPlatforms, comments = comments,
        gigs = gigs, apply = apply, kpis = kpis, weekly = weekly, live = live, top = top,
        pinned = pinnedAll.take(10).map { WIdea(it.id, it.icon?.takeIf { e -> e.isNotBlank() } ?: "💡", it.title) }, pinnedCount = pinnedAll.size,
        ideaCounts = counts, newIdeas = newIdeas, deadlines = deadlines, newFormats = newFormats, watch = watch,
    )
}

private fun Upcoming.hasTime() = !time.isNullOrBlank() && normalizeTime(time).orEmpty().isNotEmpty()
private fun String?.firstLine() = this?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: "(untitled)"
