package de.neuperti.studiostats.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider as GColor
import de.neuperti.studiostats.R
import de.neuperti.studiostats.data.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun today() = LocalDate.now(BERLIN)
private fun rgb(v: Long) = Color(0xFF000000L or v)
private fun fixed(c: Color): GColor = ColorProvider(day = c, night = c)
private val Bad: GColor get() = tintProvider(Tints.Red)
private fun iso(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }
private fun firstLine(s: String) = s.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: s
private fun platformName(p: String) = when (p) { "youtube" -> "YouTube"; "linkedin" -> "LinkedIn"; "peertube" -> "PeerTube"; else -> p.replaceFirstChar { it.uppercase() } }

private val SIZES_SML = setOf(SIZE_S, SIZE_M, SIZE_L)
private val SIZES_ALL = setOf(SIZE_S, SIZE_M, SIZE_L, SIZE_XL)

// ---------- Upcoming · Today's posts ----------

class TodayPostsWidget : StudioWidget(SIZES_SML, "Today's posts", "Today", "schedule", Tints.Teal, "upcoming") {
    private fun open(s: WidgetSnapshot, now: Instant) = s.todayPosts.firstOrNull { it.state == "upcoming" && (iso(it.at)?.isAfter(now) ?: true) }
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.todayPosts.isEmpty()) "No posts planned today" else null
    override fun emptyIcon() = "schedule"
    override fun alert(s: WidgetSnapshot, now: Instant) = s.todayPosts.any { it.state == "missing" }
    override fun trailing(s: WidgetSnapshot, now: Instant): String? {
        val missing = s.todayPosts.count { it.state == "missing" }
        if (missing > 0) return "$missing not found"
        val n = open(s, now) ?: return "all posted"
        return iso(n.at)?.let { untilText(it, now) }?.ifEmpty { null }
    }

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val slots = s.todayPosts
        val posted = slots.count { it.state == "done" }
        val next = open(s, now)
        when (fam) {
            Fam.S -> Column {
                T("$posted of ${slots.size}", 26, bold = true); T("posted today", 11, color = Muted)
                Gap(8)
                if (next != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Pf(next.platform, 16.dp); GapW(6); T(next.time, 13, bold = true); GapW(6); T(iso(next.at)?.let { untilText(it, now) }.orEmpty(), 12, color = Muted)
                } else T("All posted", 13, bold = true, color = tintProvider(Tints.Teal))
            }
            else -> {
                val cap = if (fam == Fam.M) 3 else rowsFit(size.height, 28, 8, reserve = 76 + if (next != null) 30 else 0)
                val start = slots.indexOfFirst { it.state != "done" && it.state != "dismissed" }.let { if (it < 0) maxOf(0, slots.size - cap) else it }
                val shown = slots.drop(start).take(cap)
                Column(GlanceModifier.fillMaxWidth()) {
                    shown.forEach { SlotRow(it, now) }
                    if (slots.size - start > shown.size) T("+${slots.size - start - shown.size} more", 11, color = Muted)
                }
                if (fam != Fam.M && next != null && next !in shown) {
                    Gap(4)
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        T("Next", 11, bold = true, color = Muted); GapW(8); Pf(next.platform, 16.dp); GapW(6); T(next.time, 13, bold = true); GapW(6)
                        T(iso(next.at)?.let { untilText(it, now) }.orEmpty(), 12, color = Muted)
                    }
                }
            }
        }
    }

    @Composable
    private fun SlotRow(u: WSlot, now: Instant) {
        val past = u.state != "upcoming" || iso(u.at)?.isAfter(now) == false
        val bad = u.state == "missing"
        val muted = past && !bad
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            T(u.time.ifEmpty { "–" }, 13, bold = true, color = if (muted) Muted else null, modifier = GlanceModifier.width(42.dp))
            Pf(u.platform, 16.dp); GapW(8)
            T(u.title, 13, color = if (bad) Bad else if (muted) Muted else null, modifier = GlanceModifier.defaultWeight())
            GapW(6)
            when (u.state) {
                "done" -> Ic("check", Muted, 16.dp)
                "missing" -> Ic("warning", Bad, 16.dp)
                "checking" -> Ic("hourglass", Muted, 16.dp)
                "dismissed" -> Ic("close", Muted, 16.dp)
                else -> if (past) Ic("schedule", Muted, 16.dp)
            }
        }
    }
}

// ---------- Upcoming · Next post ----------

class NextPostWidget : StudioWidget(setOf(SIZE_S, SIZE_M), "Next post", "Next post", "schedule", Tints.Teal, "upcoming") {
    private fun items(s: WidgetSnapshot, now: Instant) = s.nextPosts.filter { !it.timed || iso(it.at)?.isAfter(now) != false }
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (items(s, now).isEmpty()) "Nothing planned" else null
    override fun emptyIcon() = "schedule"

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val list = items(s, now)
        if (fam == Fam.S) {
            val n = list.first()
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) { Pf(n.platform, 18.dp); GapW(6); T(platformName(n.platform), 12, color = Muted) }
                Gap(4)
                T(if (n.timed) iso(n.at)?.let { untilText(it, now) }.orEmpty().ifEmpty { n.time } else "Today", 20, bold = true)
                T(firstLine(n.title), 12, lines = 2)
            }
        } else {
            val berlinToday = today()
            Column(GlanceModifier.fillMaxWidth()) {
                list.take(3).forEach { n ->
                    val day = iso(n.at)?.atZone(BERLIN)?.toLocalDate()
                    val label = when (day) { null -> ""; berlinToday -> "Today"; berlinToday.plusDays(1) -> "Tmrw"; else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale.ENGLISH)) }
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(listOf(label, n.time).filter { it.isNotEmpty() }.joinToString(" "), 12, bold = true, modifier = GlanceModifier.width(76.dp))
                        Pf(n.platform, 16.dp); GapW(8)
                        T(firstLine(n.title), 13, modifier = GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }
}

// ---------- Comments · Unanswered ----------

class CommentsWidget : StudioWidget(SIZES_ALL, "Unanswered comments", "Comments", "forum", Tints.Teal, "comments") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.commentTotal <= 0) "All answered" else null
    override fun target(s: WidgetSnapshot, fam: Fam) = "comments" to null

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        when (fam) {
            Fam.S -> Column {
                T(s.commentTotal.toString(), 32, bold = true); T("unanswered", 11, color = Muted); Gap(6)
                Row(verticalAlignment = Alignment.CenterVertically) { s.commentPlatforms.take(3).forEach { Pf(it.platform, 14.dp); GapW(3); T(it.count.toString(), 12, bold = true); GapW(8) } }
            }
            Fam.M -> {
                CountRow(s, 3)
                Gap(6)
                s.comments.firstOrNull()?.let { CommentCell(it, 2, GlanceModifier.fillMaxWidth()) }
            }
            Fam.L -> {
                CountRow(s, 4)
                Gap(6)
                Column(GlanceModifier.fillMaxWidth()) { s.comments.take(rowsFit(size.height, 44, 4, reserve = 76 + 40)).forEach { CommentCell(it, 2, GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) } }
            }
            Fam.XL -> {
                CountRow(s, 5)
                Gap(6)
                val per = rowsFit(size.height, 44, 4, reserve = 76 + 40)
                val items = s.comments.take(per * 2)
                Row(GlanceModifier.fillMaxWidth()) {
                    Column(GlanceModifier.defaultWeight()) { items.take(per).forEach { CommentCell(it, 2, GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) } }
                    GapW(12)
                    Column(GlanceModifier.defaultWeight()) { items.drop(per).forEach { CommentCell(it, 2, GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) } }
                }
            }
        }
    }

    @Composable
    private fun CountRow(s: WidgetSnapshot, maxPlatforms: Int) = Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(s.commentTotal.toString(), 26, bold = true); GapW(6); T("unanswered", 12, color = Muted); GapW(12)
        s.commentPlatforms.take(maxPlatforms).forEach { Pf(it.platform, 14.dp); GapW(3); T(it.count.toString(), 12, bold = true); GapW(8) }
    }

    @Composable
    private fun CommentCell(c: WComment, lines: Int, modifier: GlanceModifier) = Row(modifier.link("comments", c.id), verticalAlignment = Alignment.Top) {
        Pf(c.platform, 16.dp, GlanceModifier.padding(top = 1.dp)); GapW(8)
        Column(GlanceModifier.defaultWeight()) { T(c.author, 12, bold = true); T(c.text, 12, color = Muted, lines = lines) }
    }
}

// ---------- Gigs · Next gigs ----------

class GigsWidget : StudioWidget(SIZES_SML, "Next gigs", "Next gig", "mic", Tints.Pink, "gigs") {
    private fun upcoming(s: WidgetSnapshot) = today().let { t -> s.gigs.filter { g -> parseDay(g.date)?.let { it >= t } != false } }
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (upcoming(s).isEmpty()) "No upcoming gigs" else null
    override fun emptyIcon() = "mic"
    override fun target(s: WidgetSnapshot, fam: Fam) = "gigs" to (if (fam == Fam.S) upcoming(s).firstOrNull()?.id else null)

    @Composable
    private fun DateTile(g: WGig, d: Int) = Column(GlanceModifier.size(d.dp).background(fixed(rgb(g.color))).cornerRadius(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
        T(g.weekday.uppercase(), 9, bold = true, color = fixed(rgb(g.onColor))); T(g.dayNumber.toString(), if (d >= 44) 18 else 16, bold = true, color = fixed(rgb(g.onColor)))
    }

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val t = today()
        val list = upcoming(s)
        fun cd(g: WGig) = parseDay(g.date)?.let { countdown(it, t) }.orEmpty()
        if (fam == Fam.S) {
            val g = list.first()
            Row(verticalAlignment = Alignment.CenterVertically) {
                DateTile(g, 40); GapW(8)
                Column(GlanceModifier.defaultWeight()) { T(cd(g), 12, bold = true, color = tintProvider(Tints.Pink)) }
            }
            Gap(6); T(g.title, 13, bold = true, lines = 3)
        } else {
            val cap = if (fam == Fam.M) 2 else rowsFit(size.height, 56, 4, reserve = 76)
            Column(GlanceModifier.fillMaxWidth()) {
                list.take(cap).forEach { g ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).link("gigs", g.id), verticalAlignment = Alignment.CenterVertically) {
                        DateTile(g, if (fam == Fam.M) 40 else 44); GapW(10)
                        Column(GlanceModifier.defaultWeight()) {
                            T(g.title, 13, bold = true)
                            T(listOfNotNull(g.place, g.`when`.substringAfter(" · ", "").ifEmpty { null }).joinToString(" · ").ifEmpty { g.`when` }, 12, color = Muted)
                            if (fam != Fam.M && g.hotel != null) T("Hotel: ${g.hotel}", 11, color = Muted)
                        }
                        GapW(6); T(cd(g), 12, bold = true, color = tintProvider(Tints.Pink))
                    }
                }
            }
        }
    }
}

// ---------- Formats · Apply next ----------

class ApplyNextWidget : StudioWidget(SIZES_SML, "Apply next", "Apply next", "sparkle", Tints.Purple, "formats") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.apply == null) "No open calls right now" else null
    override fun emptyIcon() = "sparkle"
    override fun target(s: WidgetSnapshot, fam: Fam) = "formats" to s.apply?.id?.takeIf { it > 0 }

    private fun days(a: WApply): Int? = parseDay(a.deadline)?.let { ChronoUnit.DAYS.between(today(), it).toInt() } ?: a.deadlineDays

    @Composable
    private fun Chip(a: WApply) {
        val n = days(a)
        val text = if (n == null) "No deadline" else (if (a.estimated) "≈ " else "") + countdown(today().plusDays(n.toLong()), today())
        val c = if (n != null && n < 7) Tints.Red else Tints.Purple
        Box(GlanceModifier.background(softProvider(c)).cornerRadius(10.dp).padding(horizontal = 8.dp, vertical = 3.dp)) { T(text, 12, bold = true, color = tintProvider(c)) }
    }

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val a = s.apply ?: return
        when (fam) {
            Fam.S -> Column { T(a.name, 14, bold = true, lines = 3); Gap(6); Chip(a) }
            Fam.M -> Column {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(a.name, 14, bold = true, modifier = GlanceModifier.defaultWeight()); GapW(6); Chip(a) }
                a.host?.let { T(it, 11, color = Muted) }
                Gap(3); T(a.reason, 12, lines = 2)
            }
            else -> Column {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(a.name, 16, bold = true, lines = 2, modifier = GlanceModifier.defaultWeight()); GapW(6); Chip(a) }
                a.host?.let { T(it, 12, color = Muted) }
                Gap(6); T(a.reason, 13, lines = 10)
            }
        }
    }
}

// ---------- Formats · Deadlines ----------

class DeadlinesWidget : StudioWidget(setOf(SIZE_S, SIZE_M), "Deadlines", "Deadlines", "alarm", Tints.Orange, "formats") {
    private fun list(s: WidgetSnapshot) = today().let { t -> s.deadlines.mapNotNull { d -> parseDay(d.date)?.let { day -> d to ChronoUnit.DAYS.between(t, day).toInt() } }.filter { it.second >= 0 } }
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (list(s).isEmpty()) "No deadlines in the next 14 days" else null
    override fun emptyIcon() = "alarm"
    override fun target(s: WidgetSnapshot, fam: Fam) = "formats" to (if (fam == Fam.S) list(s).firstOrNull()?.first?.id else null)

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val l = list(s)
        fun cd(n: Int, est: Boolean) = (if (est) "≈ " else "") + countdown(today().plusDays(n.toLong()), today())
        if (fam == Fam.S) {
            val (d, n) = l.first()
            Column {
                Row(verticalAlignment = Alignment.Bottom) { T(l.size.toString(), 28, bold = true); GapW(6); T(if (l.size == 1) "deadline" else "deadlines", 11, color = Muted) }
                Gap(4); T(d.name, 12, lines = 2)
                T(cd(n, d.estimated), 12, bold = true, color = if (n <= 3) Bad else tintProvider(Tints.Orange))
            }
        } else Column(GlanceModifier.fillMaxWidth()) {
            l.take(4).forEach { (d, n) ->
                Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).link("formats", d.id), verticalAlignment = Alignment.CenterVertically) {
                    T(d.name, 13, modifier = GlanceModifier.defaultWeight()); GapW(8)
                    T(cd(n, d.estimated), 12, bold = true, color = if (n <= 3) Bad else Muted)
                }
            }
        }
    }
}

// ---------- Overview · This week ----------

class StatsWidget : StudioWidget(SIZES_ALL, "This week", "This week", "insights", Tints.Teal, "overview") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.kpis.isEmpty()) "No stats yet" else null
    override fun emptyIcon() = "insights"
    override fun trailing(s: WidgetSnapshot, now: Instant) = s.week?.let { weekLabel(it) }

    @Composable
    private fun Delta(v: Double?, size: Int = 11, suffix: String = "") {
        val txt = delta(v) ?: "–"
        T(txt + suffix, size, bold = true, color = when { v == null || v == 0.0 -> Muted; v > 0 -> tintProvider(Tints.Teal); else -> Bad })
    }

    @Composable
    private fun Kpis(s: WidgetSnapshot, compactTiles: Boolean) = Row(GlanceModifier.fillMaxWidth()) {
        s.kpis.forEachIndexed { i, k ->
            if (i > 0) GapW(6)
            Tile(GlanceModifier.defaultWeight()) {
                Ic(when (k.symbol) { "followers" -> "groups"; "newFollowers" -> "person_add"; "interactions" -> "favorite"; else -> "visibility" }, tintProvider(Tints.Teal), 14.dp)
                if (!compactTiles) T(k.label, 10, color = Muted)
                T(compact(k.value), 16, bold = true)
                Delta(k.change)
            }
        }
    }

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val views = s.kpis.firstOrNull { it.symbol == "views" }
        when (fam) {
            Fam.S -> Column { T(compact(views?.value), 30, bold = true); T("views", 11, color = Muted); Gap(2); Delta(views?.change, 12, " vs last week") }
            Fam.M -> Kpis(s, false)
            else -> {
                Kpis(s, true)
                Gap(6)
                val n = if (fam == Fam.XL) 26 else 12
                val pts = s.weekly.takeLast(n)
                if (pts.size >= 2) ChartImage(pts.map { it.value }, DpSize(size.width - 28.dp, (size.height - 150.dp).coerceAtLeast(40.dp)), axes = fam == Fam.XL,
                    first = weekLabel(pts.first().week), last = weekLabel(pts.last().week))
                else T("Not enough weeks for a chart yet", 12, color = Muted)
            }
        }
    }
}

// ---------- Overview · Live followers ----------

class LiveFollowersWidget : StudioWidget(SIZES_SML, "Live followers", "Followers", "groups", Tints.Teal, "overview") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.live.isEmpty()) "No follower numbers yet" else null
    override fun emptyIcon() = "groups"

    @Composable
    private fun Delta(v: Double?, size: Int = 11) = T(delta(v) ?: "", size, bold = true, color = when { v == null || v == 0.0 -> Muted; v > 0 -> tintProvider(Tints.Teal); else -> Bad })

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        when (fam) {
            Fam.S -> {
                val total = s.live.sumOf { it.followers ?: 0.0 }
                val change = s.live.mapNotNull { it.change7d }.takeIf { it.isNotEmpty() }?.sum()
                Column {
                    T(compact(total), 28, bold = true)
                    Row(verticalAlignment = Alignment.CenterVertically) { Delta(change, 12); if (change != null) { GapW(4); T("this week", 11, color = Muted) } }
                    Gap(6)
                    Row { s.live.take(6).forEach { Pf(it.platform, 13.dp); GapW(4) } }
                }
            }
            Fam.M -> Row(GlanceModifier.fillMaxWidth()) {
                s.live.take(4).forEachIndexed { i, f ->
                    if (i > 0) GapW(6)
                    Tile(GlanceModifier.defaultWeight()) { Pf(f.platform, 16.dp); Gap(2); T(compact(f.followers), 16, bold = true); Delta(f.change7d) }
                }
            }
            else -> {
                val per = rowsFit(size.height, 34, 4)
                val items = s.live.take(per * 2)
                Row(GlanceModifier.fillMaxWidth()) {
                    listOf(items.take(per), items.drop(per)).forEachIndexed { i, col ->
                        if (i > 0) GapW(14)
                        Column(GlanceModifier.defaultWeight()) {
                            col.forEach { f ->
                                Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Pf(f.platform, 16.dp); GapW(6)
                                    Column(GlanceModifier.defaultWeight()) { T(platformName(f.platform), 11, color = Muted); T(compact(f.followers), 14, bold = true) }
                                    Delta(f.change7d)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Content · Top content ----------

class TopContentWidget : StudioWidget(setOf(SIZE_M, SIZE_L), "Top content, last 7 days", "Top content", "trending", Tints.Teal, "content") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.top.isEmpty()) "Nothing posted in the last 7 days" else null
    override fun emptyIcon() = "trending"

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val big = fam != Fam.M
        val cap = if (big) rowsFit(size.height, 40, 6) else 3
        Column(GlanceModifier.fillMaxWidth()) {
            s.top.take(cap).forEachIndexed { i, t ->
                val mod = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
                Row(if (t.id != null) mod.link("content", t.id) else mod.link("content"), verticalAlignment = Alignment.CenterVertically) {
                    T("${i + 1}", 14, bold = true, color = tintProvider(Tints.Teal), modifier = GlanceModifier.width(18.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        T(t.title, 13)
                        if (big) Row { t.platforms.take(6).forEach { Pf(it, 12.dp); GapW(4) } }
                    }
                    GapW(6); T(compact(t.views.toDouble()), 13, bold = true)
                }
            }
        }
    }
}

// ---------- Overview · Watch time ----------

class WatchTimeWidget : StudioWidget(setOf(SIZE_S), "Watch time", "Watch time", "watch", Tints.YouTube, "overview") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.watch?.hours == null) "No stats yet" else null
    override fun emptyIcon() = "watch"

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val w = s.watch ?: return
        Column {
            T(compact(w.hours) + " h", 28, bold = true); T("this week", 11, color = Muted); Gap(2)
            val c = w.change
            T((delta(c) ?: "–") + " h vs last week", 11, bold = true, lines = 2, color = when { c == null || c == 0.0 -> Muted; c > 0 -> tintProvider(Tints.Teal); else -> Bad })
        }
    }
}

// ---------- Ideas · Pinned ----------

class PinnedIdeasWidget : StudioWidget(SIZES_SML, "Pinned ideas", "Pinned", "pin", Tints.Orange, "ideas") {
    override fun emptyText(s: WidgetSnapshot, now: Instant) = if (s.pinned.isEmpty()) "Nothing pinned" else null
    override fun emptyIcon() = "pin"
    override fun trailing(s: WidgetSnapshot, now: Instant) = s.pinnedCount.takeIf { it > 0 }?.toString()

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        if (fam == Fam.S) {
            val i = s.pinned.first()
            Column { T(i.emoji, 24); Gap(2); T(i.title, 13, bold = true, lines = 3) }
        } else {
            val cap = if (fam == Fam.M) 4 else rowsFit(size.height, 26, 10, reserve = 76 + 16)
            Column(GlanceModifier.fillMaxWidth()) {
                s.pinned.take(cap).forEach { i ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).link("ideas", i.id.takeIf { it > 0 }), verticalAlignment = Alignment.CenterVertically) {
                        T(i.emoji, 14, modifier = GlanceModifier.width(26.dp)); T(i.title, 13, modifier = GlanceModifier.defaultWeight())
                    }
                }
            }
            if (s.pinnedCount > cap) T("+${s.pinnedCount - cap} more pinned", 11, color = Muted)
        }
    }
}

// ---------- Ideas · Board ----------

class IdeasBoardWidget : StudioWidget(setOf(SIZE_S, SIZE_M), "Ideas board", "Ideas", "lightbulb", Tints.Orange, "ideas") {
    private val labels = listOf("Inbox", "Pinned", "Backlog", "Archive")

    @Composable
    private fun Count(i: Int, n: Int, mod: GlanceModifier) = Tile(mod) { T(n.toString(), 18, bold = true); T(labels[i], 10, color = Muted) }

    @Composable
    override fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant) {
        val c = s.ideaCounts + List(4) { 0 }
        if (fam == Fam.S) Column(GlanceModifier.fillMaxWidth()) {
            Row(GlanceModifier.fillMaxWidth()) { Count(0, c[0], GlanceModifier.defaultWeight()); GapW(4); Count(1, c[1], GlanceModifier.defaultWeight()) }
            Gap(4)
            Row(GlanceModifier.fillMaxWidth()) { Count(2, c[2], GlanceModifier.defaultWeight()); GapW(4); Count(3, c[3], GlanceModifier.defaultWeight()) }
        } else Column(GlanceModifier.fillMaxWidth()) {
            Row(GlanceModifier.fillMaxWidth()) { (0..3).forEach { i -> if (i > 0) GapW(6); Count(i, c[i], GlanceModifier.defaultWeight()) } }
            if (s.newIdeas > 0) { Gap(6); T("${s.newIdeas} new suggestion${if (s.newIdeas == 1) "" else "s"} in the inbox", 12, color = tintProvider(Tints.Orange), bold = true) }
        }
    }
}
