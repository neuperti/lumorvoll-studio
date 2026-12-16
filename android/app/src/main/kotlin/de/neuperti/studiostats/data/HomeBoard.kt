package de.neuperti.studiostats.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Widget sizes on the Home board, in grid cells (Mac: S 1×1, M 2×1, L 2×2, XL 4×2). */
enum class WSize(val key: String, val w: Int, val h: Int, val label: String) {
    Small("small", 1, 1, "S"), Medium("medium", 2, 1, "M"), Large("large", 2, 2, "L"), ExtraLarge("extraLarge", 4, 2, "XL");

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } }
}

/** Gallery groups, like the Mac sidebar. */
enum class BoardGroup(val title: String) { Stats("Stats"), Inbox("Inbox"), Stage("Stage") }

/** Where a widget's header leads. */
enum class BoardSection { Upcoming, Content, Overview, History, Posts, Comments, Ideas, Gigs, Formats }

/** Accent of a widget card. */
enum class BoardTint { Teal, Pink, Orange, Purple, Blue, Red, YouTube }

/** Every widget the Home board offers (ids as on the Mac, so layouts mean the same thing on both apps). */
enum class WKind(
    val id: String, val title: String, val smallTitle: String, val group: BoardGroup, val section: BoardSection,
    val sizes: List<WSize>, val tint: BoardTint = BoardTint.Teal, val empty: String,
) {
    TodayPosts("todayPosts", "Today's posts", "Today's posts", BoardGroup.Stats, BoardSection.Upcoming, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "No posts planned today"),
    NextPost("nextPost", "Next post", "Next post", BoardGroup.Stats, BoardSection.Upcoming, listOf(WSize.Small, WSize.Medium), empty = "Nothing planned"),
    MissingPosts("missingPosts", "Missing posts", "Missing", BoardGroup.Stats, BoardSection.Upcoming, listOf(WSize.Small, WSize.Medium), BoardTint.Red, "Every post so far went up"),
    TopContent("topContent", "Top content, last 7 days", "Top content", BoardGroup.Stats, BoardSection.Content, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "Nothing posted in the last 7 days"),
    Stats("stats", "This week", "This week", BoardGroup.Stats, BoardSection.Overview, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "No stats yet"),
    LiveFollowers("liveFollowers", "Live followers", "Followers", BoardGroup.Stats, BoardSection.Overview, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "No follower numbers yet"),
    WatchTime("watchTime", "Watch time", "Watch time", BoardGroup.Stats, BoardSection.Overview, listOf(WSize.Small, WSize.Medium), BoardTint.YouTube, "No stats yet"),
    AnalystTake("analyst", "Analyst's takeaway", "Analyst's takeaway", BoardGroup.Stats, BoardSection.Overview, listOf(WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "No Analyst summary yet"),
    History("history", "Weekly views", "Weekly views", BoardGroup.Stats, BoardSection.History, listOf(WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "No stats yet"),
    LatestPosts("latestPosts", "Best posts, 7 days", "Best post", BoardGroup.Stats, BoardSection.Posts, listOf(WSize.Small, WSize.Medium, WSize.Large), empty = "No posts this week"),
    Comments("comments", "Unanswered comments", "Comments", BoardGroup.Inbox, BoardSection.Comments, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), empty = "All answered"),
    PinnedIdeas("pinnedIdeas", "Pinned ideas", "Pinned", BoardGroup.Inbox, BoardSection.Ideas, listOf(WSize.Small, WSize.Medium, WSize.Large), BoardTint.Orange, "Nothing pinned"),
    IdeasBoard("ideasBoard", "Ideas board", "Ideas", BoardGroup.Inbox, BoardSection.Ideas, listOf(WSize.Small, WSize.Medium), BoardTint.Orange, "No ideas yet"),
    Gigs("gigs", "Next gigs", "Next gig", BoardGroup.Stage, BoardSection.Gigs, listOf(WSize.Small, WSize.Medium, WSize.Large, WSize.ExtraLarge), BoardTint.Pink, "No upcoming gigs"),
    ApplyNext("applyNext", "Apply next", "Apply next", BoardGroup.Stage, BoardSection.Formats, listOf(WSize.Small, WSize.Medium, WSize.Large), BoardTint.Purple, "No open calls right now"),
    Deadlines("deadlines", "Deadlines", "Deadlines", BoardGroup.Stage, BoardSection.Formats, listOf(WSize.Small, WSize.Medium, WSize.Large), BoardTint.Orange, "No deadlines in the next 14 days"),
    NewFormats("newFormats", "New formats", "New formats", BoardGroup.Stage, BoardSection.Formats, listOf(WSize.Small, WSize.Medium), BoardTint.Blue, "Nothing new");

    /** The size a new widget gets: L if allowed, else M, else the first. */
    val defaultSize: WSize get() = if (WSize.Large in sizes) WSize.Large else if (WSize.Medium in sizes) WSize.Medium else sizes.first()

    /** The header title: the short one for small widgets. */
    fun title(size: WSize) = if (size == WSize.Small) smallTitle else title

    /** The next allowed size after [s] (S→M→L→XL→S, skipping what this widget doesn't support). */
    fun nextSize(s: WSize): WSize {
        val all = WSize.entries
        for (i in 1..all.size) { val c = all[(s.ordinal + i) % all.size]; if (c in sizes) return c }
        return s
    }

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** One widget on the board. [id] is a UUID string (stable: it also seeds the wiggle). */
@Serializable
data class BoardItem(val id: String = UUID.randomUUID().toString(), val kind: String = "", val size: String = "large") {
    val wkind: WKind? get() = WKind.of(kind)
    val wsize: WSize get() = WSize.of(size)?.takeIf { wkind?.sizes?.contains(it) != false } ?: wkind?.defaultSize ?: WSize.Large
}

val DEFAULT_BOARD: List<BoardItem> = listOf(WKind.TodayPosts, WKind.Comments, WKind.Gigs, WKind.TopContent, WKind.PinnedIdeas, WKind.ApplyNext)
    .mapIndexed { i, k -> BoardItem("00000000-0000-4000-8000-00000000000$i", k.id, WSize.Large.key) }

private val boardJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

/** Stored layout (key home.widgets.v1); unknown kinds are dropped, null/garbage gives null (= default layout). */
fun parseBoard(text: String?): List<BoardItem>? =
    text?.takeIf { it.isNotBlank() }?.let { t -> runCatching { boardJson.decodeFromString<List<BoardItem>>(t) }.getOrNull() }?.filter { it.wkind != null }

fun List<BoardItem>.toBoardJson(): String = boardJson.encodeToString(this)

/** A widget placed on the grid. */
data class Placed(val item: BoardItem, val col: Int, val row: Int, val w: Int, val h: Int)

/** The span of [size] on a board with [cols] columns (XL shows as L when there are fewer than 4 columns). */
fun span(size: WSize, cols: Int): Pair<Int, Int> = if (size == WSize.ExtraLarge && cols < 4) 2 to 2 else min(size.w, cols) to size.h

/** First fit in list order: each widget takes the first free w×h spot, scanning rows top-down, columns left-right (fills gaps like iPadOS). */
fun packBoard(items: List<BoardItem>, cols: Int): List<Placed> {
    val used = mutableSetOf<Pair<Int, Int>>()
    return items.map { it ->
        val (w, h) = span(it.wsize, cols)
        var r = 0
        while (true) {
            val c = (0..cols - w).firstOrNull { c -> (0 until w).all { dx -> (0 until h).all { dy -> (c + dx to r + dy) !in used } } }
            if (c != null) {
                for (dx in 0 until w) for (dy in 0 until h) used += (c + dx to r + dy)
                return@map Placed(it, c, r, w, h)
            }
            r++
        }
        @Suppress("UNREACHABLE_CODE") Placed(it, 0, 0, w, h)
    }
}

fun List<Placed>.rows(): Int = maxOfOrNull { it.row + it.h } ?: 0

/** Grid metrics in dp: gap 16, target cell 170, at least 2 columns; cells as tall as wide within 160–190. */
data class BoardGrid(val cols: Int, val cellW: Float, val cellH: Float) {
    val low: Boolean get() = cellH < 150f
}

const val BOARD_GAP = 16f

fun boardGrid(width: Float, rows: Int = 0, available: Float = Float.MAX_VALUE): BoardGrid {
    val cols = max(2, floor((width + BOARD_GAP) / (170f + BOARD_GAP)).toInt())
    val cellW = (width - BOARD_GAP * (cols - 1)) / cols
    var cellH = cellW.coerceIn(160f, 190f)
    if (rows > 0 && available < Float.MAX_VALUE) {
        val fit = floor((available - BOARD_GAP * (rows - 1)) / rows)
        if (fit >= 120f) cellH = min(cellH, fit)
    }
    return BoardGrid(cols, cellW, cellH)
}

/** Moves [from] to [to] in the list (live reordering while dragging). */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to || from !in indices) return this
    val m = toMutableList(); val x = m.removeAt(from); m.add(to.coerceIn(0, m.size), x); return m
}

/**
 * Edit-mode wiggle (Mac 2.52): time-driven, angle = A·sin(2π·t/P + φ) in degrees. P = 1.15 + 0.10·u1 s, φ = 2π·u2 with u1, u2 from
 * the widget's id, and A = min(0.5°, atan(1.5 / (max(w,h)/2))) so no edge moves more than about 1.5 dp (wide widgets tilt less).
 */
fun wiggleAngle(id: String, tSeconds: Double, wDp: Float, hDp: Float): Float {
    val bytes = id.filter { it.isLetterOrDigit() }.let { s -> listOf(s.take(2), s.drop(2).take(2)).map { it.toIntOrNull(16) ?: (s.hashCode() and 0xFF) } }
    val u1 = bytes[0] / 255.0; val u2 = bytes[1] / 255.0
    val period = 1.15 + 0.10 * u1
    val amp = min(0.5, Math.toDegrees(atan(1.5 / (max(wDp, hDp) / 2.0))))
    return (amp * sin(2 * PI * tSeconds / period + 2 * PI * u2)).toFloat()
}

/** Background choices (labels as on the Mac; "Desktop" isn't offered on Android). */
enum class BoardBackground(val key: String, val label: String) {
    Ambient("ambient", "Default"), Teal("teal", "Lumorvoll"), Night("night", "Night"), Warm("warm", "Warm"), Soft("soft", "Soft"), Plain("plain", "Plain"), Image("image", "Your image");

    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: Ambient }
}

/** "Good morning" etc. by hour. */
fun greeting(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; in 18..22 -> "Good evening"; else -> "Hello" }

/** A best post of the last days (Best posts widget). */
data class BestPost(val title: String, val platform: String, val views: Long, val published: String?)

fun bestPosts(d: Dashboard?, today: LocalDate, days: Long = 7, n: Int = 7): List<BestPost> =
    d?.latestPosts().orEmpty().filter { p -> parseDate(p.published)?.let { it > today.minusDays(days) && it <= today } == true && (p.views ?: 0.0) > 0 }
        .sortedWith(compareByDescending<Post> { it.views }.thenBy { platformRank(it.platform) }).take(n)
        .map { BestPost(it.firstLine, it.platform, it.views!!.toLong(), it.published) }

/** A planned post that didn't go up (Missing posts widget), newest first. */
data class MissingSlot(val date: String, val time: String, val platform: String, val title: String)

fun missingSlots(d: Dashboard?, posts: List<ApiPost>?, today: LocalDate, now: Instant, dismissed: Set<String>, days: Long = 7): List<MissingSlot> {
    if (d == null || posts == null) return emptyList()
    return d.upcoming.map { it.effective() }.filter { u -> parseDate(u.date)?.let { it <= today && it > today.minusDays(days) } == true }
        .filter { u -> u.check(now, posts, d.upcoming).dismissedIf(u, dismissed) == PostCheck.Missing }
        .sortedWith(compareByDescending<Upcoming> { it.date }.thenByDescending { it.time.orEmpty() })
        .map { MissingSlot(it.date, it.time.orEmpty(), it.platform, it.title?.lineSequence()?.firstOrNull { l -> l.isNotBlank() }?.trim() ?: "(untitled)") }
}

/** Watch hours of the latest week per platform, biggest first. */
fun watchByPlatform(d: Dashboard?): List<Pair<String, Double>> {
    val w = d?.latest() ?: return emptyList()
    return d.weekly.filter { it.week == w && (it.watchH ?: 0.0) > 0 }.map { it.platform to it.watchH!! }
        .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { platformRank(it.first) })
}

/** "Apply next" pick for [today]: the stored index for the day (↻ moves on, wraps after a full round). Stored as "YYYY-MM-DD|n". */
fun applyIndex(stored: String?, today: LocalDate, count: Int): Int {
    if (count <= 0) return 0
    val (day, n) = stored?.split("|")?.takeIf { it.size == 2 }?.let { it[0] to (it[1].toIntOrNull() ?: 0) } ?: return 0
    return if (day == today.toString()) n.mod(count) else 0
}
