@file:OptIn(ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Everything the Home widgets show, worked out once per composition from what the tabs loaded. */
class HomeData(
    val snap: WidgetSnapshot,
    val missing: List<MissingSlot>,
    val analyst: Analyst?,
    val best: List<BestPost>,
    val watch: List<Pair<String, Double>>,
    val apply: List<ApplyCandidate>,
    val applyIndex: Int,
    val today: LocalDate,
    val now: Instant,
    val zone: ZoneId,
    /** The server key is set (comments, ideas, gigs and the "posted" check need it). */
    val hasKey: Boolean = true,
) {
    val loaded: Boolean get() = snap.loaded
}

/** What a tap inside a widget does. */
class BoardNav(
    val section: (BoardSection) -> Unit = {},
    val gig: (Long) -> Unit = {},
    val format: (Long) -> Unit = {},
    val comment: (Long) -> Unit = {},
    val idea: (Long) -> Unit = {},
    val content: (Long) -> Unit = {},
    val url: (String?) -> Unit = {},
    val anotherApply: () -> Unit = {},
)

private val hm = DateTimeFormatter.ofPattern("HH:mm")
private val dayMon = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
internal fun boardTint(t: BoardTint): Color {
    val dark = LocalDarkTheme.current
    return when (t) {
        BoardTint.Teal -> if (dark) Color(0xFF5ED6C8) else Color(0xFF0E8C82)
        BoardTint.Pink -> if (dark) Color(0xFFF472B6) else Color(0xFFD63FB8)
        BoardTint.Orange -> if (dark) Color(0xFFFFB454) else Color(0xFFD9822B)
        BoardTint.Purple -> if (dark) Color(0xFFC4A5FF) else Color(0xFF7C4DDB)
        BoardTint.Blue -> if (dark) Color(0xFF8FB2FF) else Color(0xFF2F6FED)
        BoardTint.Red -> MaterialTheme.colorScheme.error
        BoardTint.YouTube -> if (dark) Color(0xFFFF5A5A) else Color(0xFFE62117)
    }
}

internal fun WKind.icon(): ImageVector = when (this) {
    WKind.TodayPosts -> Icons.Default.Today
    WKind.NextPost -> Icons.Default.Schedule
    WKind.MissingPosts -> Icons.Default.ReportProblem
    WKind.TopContent -> Icons.AutoMirrored.Filled.TrendingUp
    WKind.Stats -> Icons.Default.Insights
    WKind.LiveFollowers -> Icons.Default.Groups
    WKind.WatchTime -> Icons.Default.Timer
    WKind.AnalystTake -> Icons.Default.Psychology
    WKind.History -> Icons.AutoMirrored.Filled.ShowChart
    WKind.LatestPosts -> Icons.Default.Star
    WKind.Comments -> Icons.AutoMirrored.Filled.Chat
    WKind.PinnedIdeas -> Icons.Default.PushPin
    WKind.IdeasBoard -> Icons.Default.ViewKanban
    WKind.Gigs -> Icons.Default.Mic
    WKind.ApplyNext -> Icons.AutoMirrored.Filled.Send
    WKind.Deadlines -> Icons.Default.HourglassBottom
    WKind.NewFormats -> Icons.Default.NewReleases
}

/** Optional teal text right of a widget's title. */
internal fun WKind.trailing(size: WSize, d: HomeData): String? = when (this) {
    WKind.TodayPosts -> if (size != WSize.Small) d.snap.todayPosts.let { s -> if (s.isEmpty()) null else "${s.count { it.state == "done" }}/${s.size}" } else null
    WKind.Comments -> if (size != WSize.Small && d.snap.commentTotal > 0) "${d.snap.commentTotal}" else null
    WKind.PinnedIdeas -> if (size == WSize.Large && d.snap.pinnedCount > 0) "${d.snap.pinnedCount}" else null
    WKind.Stats, WKind.History -> if (size != WSize.Small) d.snap.week else null
    else -> null
}

/** Whether the widget is an alert right now (red frame). */
internal fun WKind.alert(d: HomeData) = this == WKind.MissingPosts && d.missing.isNotEmpty()

/** Whether the widget has something to show. */
private fun WKind.isEmpty(d: HomeData): Boolean = when (this) {
    WKind.TodayPosts -> d.snap.todayPosts.isEmpty()
    WKind.NextPost -> d.snap.nextPosts.isEmpty()
    WKind.MissingPosts -> d.missing.isEmpty()
    WKind.TopContent -> d.snap.top.isEmpty()
    WKind.Stats -> d.snap.kpis.all { it.value == null }
    WKind.LiveFollowers -> d.snap.live.isEmpty()
    WKind.WatchTime -> d.snap.watch?.hours == null
    WKind.AnalystTake -> d.analyst == null
    WKind.History -> d.snap.weekly.isEmpty()
    WKind.LatestPosts -> d.best.isEmpty()
    WKind.Comments -> d.snap.commentTotal == 0
    WKind.PinnedIdeas -> d.snap.pinned.isEmpty()
    WKind.IdeasBoard -> d.snap.ideaCounts.sum() == 0
    WKind.Gigs -> d.snap.gigs.isEmpty()
    WKind.ApplyNext -> d.apply.isEmpty()
    WKind.Deadlines -> d.snap.deadlines.isEmpty()
    WKind.NewFormats -> d.snap.newFormats.isEmpty()
}

/** The content under a widget's header. */
@Composable
internal fun WidgetBody(kind: WKind, size: WSize, d: HomeData, low: Boolean, nav: BoardNav) {
    if (!d.loaded) { Loading(); return }
    if (kind.isEmpty(d)) {
        val ok = kind == WKind.Comments || kind == WKind.MissingPosts
        Empty(if (ok) Icons.Default.CheckCircle else kind.icon(), kind.empty, if (ok) boardTint(BoardTint.Teal) else null)
        return
    }
    when (kind) {
        WKind.TodayPosts -> TodayPostsBody(size, d, low)
        WKind.NextPost -> NextPostBody(size, d)
        WKind.MissingPosts -> MissingBody(size, d)
        WKind.TopContent -> TopContentBody(size, d, nav)
        WKind.Stats -> StatsBody(size, d)
        WKind.LiveFollowers -> FollowersBody(size, d)
        WKind.WatchTime -> WatchBody(size, d)
        WKind.AnalystTake -> AnalystBody(size, d.analyst!!)
        WKind.History -> HistoryBody(size, d)
        WKind.LatestPosts -> BestPostsBody(size, d)
        WKind.Comments -> CommentsBody(size, d, low, nav)
        WKind.PinnedIdeas -> PinnedBody(size, d, low, nav)
        WKind.IdeasBoard -> IdeasBoardBody(size, d)
        WKind.Gigs -> GigsBody(size, d, low, nav)
        WKind.ApplyNext -> ApplyBody(size, d, nav)
        WKind.Deadlines -> DeadlinesBody(size, d, nav)
        WKind.NewFormats -> NewFormatsBody(size, d)
    }
}

// ---------- shared bits ----------

@Composable
private fun Loading() = Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
    Spacer(Modifier.width(8.dp))
    Text("Loading…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Empty(icon: ImageVector, text: String, tint: Color?) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(26.dp), tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3)
}

@Composable private fun muted() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun Big(text: String, color: Color = MaterialTheme.colorScheme.onSurface) =
    Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, color: Color = muted(), lines: Int = 1, weight: FontWeight? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis, fontWeight = weight)

@Composable
private fun Line(text: String, modifier: Modifier = Modifier, lines: Int = 1, weight: FontWeight? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, maxLines = lines, overflow = TextOverflow.Ellipsis, fontWeight = weight)

/** One list row: optional leading text (time), optional platform glyph, title, optional trailing text. */
@Composable
private fun RowItem(lead: String? = null, platform: String? = null, title: String, trail: String? = null, leadIcon: (@Composable () -> Unit)? = null,
                    onClick: (() -> Unit)? = null, titleColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        leadIcon?.let { it(); Spacer(Modifier.width(6.dp)) }
        if (lead != null) { Text(lead, style = MaterialTheme.typography.labelMedium, color = muted(), maxLines = 1); Spacer(Modifier.width(6.dp)) }
        if (platform != null) { PlatformIcon(platform, size = 14.dp); Spacer(Modifier.width(6.dp)) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trail != null) { Spacer(Modifier.width(6.dp)); Text(trail, style = MaterialTheme.typography.labelMedium, color = muted(), maxLines = 1) }
    }
}

@Composable
private fun DeltaText(change: Double?, suffix: String = "") {
    val t = delta(change) ?: return
    Text("$t$suffix", style = MaterialTheme.typography.labelMedium, color = deltaColor(change), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun parseInstant(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun ago(at: String?, now: Instant): String? {
    val t = parseInstant(at) ?: return null
    val m = Duration.between(t, now).toMinutes().coerceAtLeast(0)
    return when { m < 1 -> "now"; m < 60 -> "$m min"; m < 60 * 24 -> "${m / 60} h"; else -> "${m / 1440} d" }
}

private fun dayCountdown(date: LocalDate?, today: LocalDate): String = when (val n = date?.let { ChronoUnit.DAYS.between(today, it) }) {
    null -> ""; 0L -> "today"; 1L -> "tomorrow"; else -> if (n < 0) "${-n} d ago" else "in $n days"
}

@Composable
private fun SlotGlyph(state: String) {
    val (icon, tint) = when (state) {
        "done" -> Icons.Default.CheckCircle to boardTint(BoardTint.Teal)
        "missing" -> Icons.Default.Error to MaterialTheme.colorScheme.error
        "checking" -> Icons.Default.HourglassTop to muted()
        "dismissed" -> Icons.Default.Close to muted()
        else -> Icons.Default.RadioButtonUnchecked to muted()
    }
    Icon(icon, state, Modifier.size(14.dp), tint = tint)
}

// ---------- posting plan ----------

private fun List<WSlot>.window(n: Int): List<WSlot> {
    if (size <= n) return this
    val first = indexOfFirst { it.state != "done" }.let { if (it < 0) size - n else it }
    val start = (first - 1).coerceIn(0, size - n)
    return subList(start, start + n)
}

@Composable
private fun NextLine(d: HomeData, big: Boolean = false) {
    val nx = d.snap.todayPosts.firstOrNull { it.state == "upcoming" } ?: return
    val at = parseInstant(nx.at)
    if (big) {
        Column(Modifier.fillMaxSize().clip22().background(boardTint(BoardTint.Teal).copy(alpha = 0.10f)).padding(12.dp)) {
            Small("Next", weight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) { PlatformIcon(nx.platform, size = 20.dp); Spacer(Modifier.width(8.dp)); Big(nx.time) }
            at?.let { Small(untilText(it, d.now)) }
            Spacer(Modifier.height(6.dp))
            Line(nx.title, lines = 3)
        }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Next", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(6.dp))
        PlatformIcon(nx.platform, size = 14.dp); Spacer(Modifier.width(4.dp))
        Small(listOfNotNull(nx.time, at?.let { untilText(it, d.now) }).joinToString(" · "))
    }
}

private fun Modifier.clip22() = this.clip(RoundedCornerShape(16.dp))

@Composable
private fun TodayPostsBody(size: WSize, d: HomeData, low: Boolean) {
    val s = d.snap.todayPosts
    val done = s.count { it.state == "done" }
    when (size) {
        WSize.Small -> Column {
            Row(verticalAlignment = Alignment.Bottom) { Big("$done"); Text(" of ${s.size}", style = MaterialTheme.typography.titleMedium, color = muted()) }
            Small("posted today")
            Spacer(Modifier.weight(1f))
            val nx = s.firstOrNull { it.state == "upcoming" }
            if (nx == null) Small(if (s.any { it.state == "missing" }) "${s.count { it.state == "missing" }} not found" else "All posted",
                color = if (s.any { it.state == "missing" }) MaterialTheme.colorScheme.error else boardTint(BoardTint.Teal), weight = FontWeight.SemiBold)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformIcon(nx.platform, size = 14.dp); Spacer(Modifier.width(4.dp))
                Small("${nx.time} ${parseInstant(nx.at)?.let { untilText(it, d.now) }.orEmpty()}")
            }
        }
        WSize.Medium -> Column { s.window(3).forEach { RowItem(it.time, it.platform, it.title, leadIcon = { SlotGlyph(it.state) }) } }
        WSize.Large -> Column {
            val n = if (low) 5 else 7
            s.window(n).forEach { RowItem(it.time, it.platform, it.title, leadIcon = { SlotGlyph(it.state) }) }
            if (s.size <= 5) { Spacer(Modifier.weight(1f)); NextLine(d) }
        }
        WSize.ExtraLarge -> Row {
            Column(Modifier.weight(1f)) { s.window(7).forEach { RowItem(it.time, it.platform, it.title, leadIcon = { SlotGlyph(it.state) }) } }
            if (s.any { it.state == "upcoming" }) { Spacer(Modifier.width(12.dp)); Box(Modifier.width(220.dp).fillMaxHeight()) { NextLine(d, big = true) } }
        }
    }
}

private fun nextLead(p: WNextPost, today: LocalDate, zone: ZoneId): String {
    val t = parseInstant(p.at)?.atZone(zone)
    val day = t?.toLocalDate()
    val dl = when (day) { null -> ""; today -> "Today"; today.plusDays(1) -> "Tmrw"; else -> day.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)) }
    return listOf(dl, if (p.timed) p.time else "").filter { it.isNotEmpty() }.joinToString(" ")
}

@Composable
private fun NextPostBody(size: WSize, d: HomeData) {
    val n = d.snap.nextPosts
    if (size == WSize.Small) Column {
        val p = n.first()
        PlatformIcon(p.platform, size = 22.dp)
        Spacer(Modifier.height(4.dp))
        Text(parseInstant(p.at)?.let { untilText(it, d.now) }?.ifEmpty { "now" } ?: nextLead(p, d.today, d.zone), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Small(p.title, lines = 2, color = MaterialTheme.colorScheme.onSurface)
    } else Column { n.take(3).forEach { RowItem(nextLead(it, d.today, d.zone), it.platform, it.title) } }
}

@Composable
private fun MissingBody(size: WSize, d: HomeData) {
    val m = d.missing
    if (size == WSize.Small) Column {
        Big("${m.size}", MaterialTheme.colorScheme.error)
        Small("not found", color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) { PlatformIcon(m.first().platform, size = 14.dp); Spacer(Modifier.width(4.dp)); Small(m.first().title, color = MaterialTheme.colorScheme.onSurface) }
    } else Column {
        m.take(3).forEach { s ->
            val day = parseDate(s.date)
            val lead = listOfNotNull(if (day == d.today) "Today" else day?.format(dayMon), s.time.takeIf { it.isNotBlank() }).joinToString(" ")
            RowItem(lead, s.platform, s.title)
        }
    }
}

// ---------- stats ----------

@Composable
private fun TopContentBody(size: WSize, d: HomeData, nav: BoardNav) {
    val t = d.snap.top
    when (size) {
        WSize.Small -> Column {
            Big(compact(t.first().views.toDouble())); Small("views")
            Spacer(Modifier.weight(1f)); Small(t.first().title, lines = 2, color = MaterialTheme.colorScheme.onSurface)
        }
        WSize.Medium -> Column { t.take(3).forEachIndexed { i, x -> RowItem("${i + 1}", null, x.title, compact(x.views.toDouble()), onClick = x.id?.let { { nav.content(it) } }) } }
        else -> Column {
            t.take(5).forEachIndexed { i, x ->
                Row(Modifier.fillMaxWidth().clickable(enabled = x.id != null) { x.id?.let(nav.content) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = muted(), modifier = Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(x.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { x.platforms.take(if (size == WSize.ExtraLarge) 8 else 6).forEach { PlatformIcon(it, size = 11.dp) } }
                    }
                    Text(compact(x.views.toDouble()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun WKpi.icon(): ImageVector = when (symbol) {
    "views" -> Icons.Default.Visibility; "followers" -> Icons.Default.Groups; "newFollowers" -> Icons.Default.PersonAdd; else -> Icons.Default.Favorite
}

@Composable
private fun KpiTile(k: WKpi, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)).padding(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(k.icon(), null, Modifier.size(12.dp), tint = muted()); Spacer(Modifier.width(4.dp))
        Text(k.label, style = MaterialTheme.typography.labelSmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(compact(k.value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    DeltaText(k.change)
}

@Composable
private fun StatsBody(size: WSize, d: HomeData) {
    val k = d.snap.kpis
    when (size) {
        WSize.Small -> Column {
            val v = k.firstOrNull { it.symbol == "views" }
            Big(compact(v?.value)); Small("views this week")
            Spacer(Modifier.weight(1f)); DeltaText(v?.change, " vs last week")
        }
        WSize.Medium -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { k.take(4).forEach { KpiTile(it, Modifier.weight(1f).fillMaxHeight()) } }
        WSize.Large -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            k.take(4).chunked(2).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { r.forEach { KpiTile(it, Modifier.weight(1f)) } } }
            AreaChart(d.snap.weekly.takeLast(12).map { it.value }, Modifier.fillMaxWidth().weight(1f), axes = false)
        }
        WSize.ExtraLarge -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { k.take(4).forEach { KpiTile(it, Modifier.weight(1f)) } }
            AreaChart(d.snap.weekly.takeLast(12).map { it.value }, Modifier.fillMaxWidth().weight(1f), axes = true, labels = d.snap.weekly.takeLast(12).map { it.week })
        }
    }
}

@Composable
private fun FollowersBody(size: WSize, d: HomeData) {
    val l = d.snap.live
    when (size) {
        WSize.Small -> Column {
            Big(compact(l.sumOf { it.followers ?: 0.0 })); Small("followers")
            DeltaText(l.mapNotNull { it.change7d }.takeIf { it.isNotEmpty() }?.sum(), " in 7 days")
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { l.take(8).forEach { PlatformIcon(it.platform, size = 12.dp) } }
        }
        WSize.Medium -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            l.sortedByDescending { it.followers ?: 0.0 }.take(4).forEach { f ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    PlatformIcon(f.platform, size = 18.dp)
                    Text(compact(f.followers), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Small("followers"); DeltaText(f.change7d)
                }
            }
        }
        else -> {
            val cols = if (size == WSize.ExtraLarge) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                l.take(8).chunked(cols).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { f ->
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                PlatformIcon(f.platform, size = 16.dp); Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(compact(f.followers), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    DeltaText(f.change7d, " 7 d")
                                }
                            }
                        }
                        repeat(cols - r.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchBody(size: WSize, d: HomeData) {
    val w = d.snap.watch!!
    Column {
        Row(verticalAlignment = Alignment.Bottom) { Big(compact(w.hours)); Text(" h", style = MaterialTheme.typography.titleMedium, color = muted()) }
        Small("watched this week"); DeltaText(w.change, " h")
        if (size == WSize.Medium) {
            Spacer(Modifier.weight(1f))
            val top = d.watch.take(3); val max = top.maxOfOrNull { it.second } ?: 1.0
            top.forEach { (p, h) ->
                Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlatformIcon(p, size = 12.dp); Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((h / max).toFloat().coerceIn(0.02f, 1f)).clip(CircleShape).background(platformTint(p)))
                    }
                    Spacer(Modifier.width(6.dp)); Text(compact(h), style = MaterialTheme.typography.labelSmall, color = muted())
                }
            }
        }
    }
}

@Composable
private fun AnalystBody(size: WSize, a: Analyst) = Column {
    val summary = a.summary ?: a.title.orEmpty()
    Line(summary, lines = when (size) { WSize.Medium -> 5; WSize.Large -> 6; else -> 12 })
    if (size != WSize.Medium && a.decisions.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Small("Decisions", weight = FontWeight.SemiBold)
        a.decisions.take(3).forEach { Small("• $it", color = MaterialTheme.colorScheme.onSurface) }
    }
    if (size == WSize.ExtraLarge && a.lessons.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Small("Lessons", weight = FontWeight.SemiBold)
        a.lessons.take(3).forEach { Small("• $it", color = MaterialTheme.colorScheme.onSurface) }
    }
}

@Composable
private fun HistoryBody(size: WSize, d: HomeData) {
    val pts = d.snap.weekly.takeLast(if (size == WSize.ExtraLarge) 26 else 12)
    AreaChart(pts.map { it.value }, Modifier.fillMaxSize(), axes = size != WSize.Medium, labels = pts.map { it.week })
}

/** A small filled line chart; with [axes] the max value and the first/last week label. */
@Composable
internal fun AreaChart(values: List<Double>, modifier: Modifier, axes: Boolean, labels: List<String> = emptyList()) {
    val c = boardTint(BoardTint.Teal)
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Column(modifier) {
        Row(Modifier.weight(1f)) {
            if (axes) Column(Modifier.fillMaxHeight().padding(end = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(compact(values.maxOrNull()), style = MaterialTheme.typography.labelSmall, color = muted(), fontSize = 9.sp)
                Text("0", style = MaterialTheme.typography.labelSmall, color = muted(), fontSize = 9.sp)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                if (values.isEmpty()) return@Canvas
                val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
                if (axes) { drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f)); drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height)) }
                val step = if (values.size > 1) size.width / (values.size - 1) else 0f
                fun pt(i: Int) = Offset(i * step, size.height - (values[i] / max).toFloat() * size.height * 0.92f)
                val line = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until values.size) lineTo(pt(i).x, pt(i).y) }
                val fill = Path().apply { addPath(line); lineTo(pt(values.size - 1).x, size.height); lineTo(0f, size.height); close() }
                drawPath(fill, Brush.verticalGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0.02f))))
                drawPath(line, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        if (axes && labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Text(labels.first(), style = MaterialTheme.typography.labelSmall, color = muted(), fontSize = 9.sp)
            Spacer(Modifier.weight(1f))
            Text(labels.last(), style = MaterialTheme.typography.labelSmall, color = muted(), fontSize = 9.sp)
        }
    }
}

@Composable
private fun BestPostsBody(size: WSize, d: HomeData) {
    val b = d.best
    if (size == WSize.Small) Column {
        Big(compact(b.first().views.toDouble())); Small("views")
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) { PlatformIcon(b.first().platform, size = 14.dp); Spacer(Modifier.width(4.dp)); Small(b.first().title, lines = 2, color = MaterialTheme.colorScheme.onSurface) }
    } else Column { b.take(if (size == WSize.Medium) 3 else 7).forEach { RowItem(null, it.platform, it.title, compact(it.views.toDouble())) } }
}

// ---------- inbox ----------

@Composable
private fun CommentRow(c: WComment, d: HomeData, nav: BoardNav, lines: Int = 2) {
    Column(Modifier.fillMaxWidth().clickable { nav.comment(c.id) }.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlatformIcon(c.platform, size = 14.dp); Spacer(Modifier.width(6.dp))
            Text(c.author, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ago(c.at, d.now)?.let { Spacer(Modifier.width(6.dp)); Text(it, style = MaterialTheme.typography.labelSmall, color = muted()) }
        }
        Text(c.text, style = MaterialTheme.typography.bodySmall, maxLines = lines, overflow = TextOverflow.Ellipsis)
        c.post?.let { Text("on $it", style = MaterialTheme.typography.labelSmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun CountRow(d: HomeData) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("${d.snap.commentTotal}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    d.snap.commentPlatforms.take(4).forEach { Row(verticalAlignment = Alignment.CenterVertically) { PlatformIcon(it.platform, size = 13.dp); Spacer(Modifier.width(3.dp)); Small("${it.count}") } }
}

@Composable
private fun CommentsBody(size: WSize, d: HomeData, low: Boolean, nav: BoardNav) {
    val cs = d.snap.comments
    when (size) {
        WSize.Small -> Column {
            Big("${d.snap.commentTotal}"); Small("unanswered")
            Spacer(Modifier.weight(1f))
            d.snap.commentPlatforms.take(3).forEach { Row(verticalAlignment = Alignment.CenterVertically) { PlatformIcon(it.platform, size = 12.dp); Spacer(Modifier.width(4.dp)); Small("${it.count}") } }
        }
        WSize.Medium -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(56.dp)) { Big("${d.snap.commentTotal}"); Small("open") }
            cs.firstOrNull()?.let { Box(Modifier.weight(1f)) { CommentRow(it, d, nav, lines = 2) } }
        }
        WSize.Large -> Column { CountRow(d); cs.take(if (low) 2 else 3).forEach { CommentRow(it, d, nav) } }
        WSize.ExtraLarge -> Column {
            CountRow(d)
            cs.take(if (low) 4 else 6).chunked(2).forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { Box(Modifier.weight(1f)) { CommentRow(it, d, nav, lines = 1) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PinnedBody(size: WSize, d: HomeData, low: Boolean, nav: BoardNav) {
    val p = d.snap.pinned
    when (size) {
        WSize.Small -> Column(Modifier.clickable { nav.idea(p.first().id) }) {
            Text(p.first().emoji, fontSize = 30.sp)
            Spacer(Modifier.height(4.dp))
            Line(p.first().title, lines = 3, weight = FontWeight.Medium)
        }
        else -> Column {
            val n = if (size == WSize.Medium) 3 else if (low) 6 else 8
            p.take(n).forEach { i -> RowItem(null, null, i.title, onClick = { nav.idea(i.id) }, leadIcon = { Text(i.emoji, fontSize = 14.sp) }) }
            val more = d.snap.pinnedCount - n
            if (size == WSize.Large && more > 0) Small("+$more more pinned")
        }
    }
}

private val COLUMNS = listOf("Inbox", "Pinned", "Backlog", "Archive")

@Composable
private fun columnTint(i: Int) = when (i) { 0 -> boardTint(BoardTint.Blue); 1 -> boardTint(BoardTint.Teal); 2 -> boardTint(BoardTint.Orange); else -> muted() }

@Composable
private fun IdeasBoardBody(size: WSize, d: HomeData) {
    val c = d.snap.ideaCounts
    @Composable fun Cell(i: Int, m: Modifier) = Column(m.clip(RoundedCornerShape(10.dp)).background(columnTint(i).copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text("${c.getOrElse(i) { 0 }}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = columnTint(i))
        Text(COLUMNS[i], style = MaterialTheme.typography.labelSmall, color = muted(), maxLines = 1)
    }
    if (size == WSize.Small) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Cell(0, Modifier.weight(1f)); Cell(1, Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Cell(2, Modifier.weight(1f)); Cell(3, Modifier.weight(1f)) }
    } else Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (0..3).forEach { Cell(it, Modifier.weight(1f)) } }
        Spacer(Modifier.weight(1f))
        if (d.snap.newIdeas > 0) Small("${d.snap.newIdeas} new suggestion${if (d.snap.newIdeas == 1) "" else "s"} in the inbox", color = boardTint(BoardTint.Blue), weight = FontWeight.Medium)
    }
}

// ---------- stage ----------

@Composable
private fun DateTile(g: WGig, size: androidx.compose.ui.unit.Dp = 44.dp) = Column(
    Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Color(0xFF000000 or g.color)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    val on = Color(0xFF000000 or g.onColor)
    Text(g.weekday.uppercase(), style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.85f), fontSize = 9.sp, lineHeight = 10.sp)
    Text("${g.dayNumber}", style = MaterialTheme.typography.titleMedium, color = on, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
}

@Composable
private fun GigRow(g: WGig, d: HomeData, nav: BoardNav, hotel: Boolean = false) {
    Row(Modifier.fillMaxWidth().clickable { nav.gig(g.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        DateTile(g, 38.dp); Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(g.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Small(listOfNotNull(dayCountdown(parseDate(g.date), d.today), g.place).joinToString(" · "))
            if (hotel && g.hotel != null) Small("🏨 ${g.hotel}")
        }
    }
}

@Composable
private fun GigsBody(size: WSize, d: HomeData, low: Boolean, nav: BoardNav) {
    val g = d.snap.gigs
    when (size) {
        WSize.Small -> Column(Modifier.clickable { nav.gig(g.first().id) }) {
            DateTile(g.first())
            Spacer(Modifier.height(6.dp))
            Line(g.first().title, lines = 2, weight = FontWeight.Medium)
            Small(dayCountdown(parseDate(g.first().date), d.today), color = boardTint(BoardTint.Pink))
        }
        WSize.Medium -> Column { g.take(2).forEach { GigRow(it, d, nav) } }
        WSize.Large -> Column {
            g.take(if (low) 2 else 4).forEach { GigRow(it, d, nav) }
            Spacer(Modifier.weight(1f)); Small("Show all gigs", Modifier.clickable { nav.section(BoardSection.Gigs) }, color = boardTint(BoardTint.Pink), weight = FontWeight.Medium)
        }
        WSize.ExtraLarge -> Column { g.take(4).chunked(2).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { Box(Modifier.weight(1f)) { GigRow(it, d, nav, hotel = true) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } } }
    }
}

@Composable
private fun DeadlineChip(days: Int?, estimated: Boolean, redBelow: Int) {
    val txt = (if (estimated) "≈ " else "") + when (days) { null -> "rolling"; 0 -> "today"; 1 -> "1 day"; else -> "$days days" }
    val red = days != null && days < redBelow
    val c = if (red) MaterialTheme.colorScheme.error else boardTint(BoardTint.Purple)
    Text(txt, Modifier.clip(CircleShape).background(c.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = c, maxLines = 1)
}

@Composable
private fun ApplyBody(size: WSize, d: HomeData, nav: BoardNav) {
    val c = d.apply[d.applyIndex.coerceIn(0, d.apply.size - 1)]
    val f = c.format
    val days = f.daysToDeadline(d.today)
    Column(Modifier.clickable { nav.format(f.id) }) {
        Line(f.name, lines = if (size == WSize.Small) 3 else 2, weight = FontWeight.SemiBold)
        if (size != WSize.Small) siteHost(f.url)?.let { Small(it) }
        Spacer(Modifier.height(4.dp))
        DeadlineChip(days, f.deadlineEstimated, 7)
        if (size != WSize.Small) { Spacer(Modifier.height(6.dp)); Small(c.reason, lines = if (size == WSize.Medium) 2 else 5, color = MaterialTheme.colorScheme.onSurface) }
        if (size == WSize.Large) {
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (f.url != null) TextButton({ nav.url(f.url) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Open call page") }
                TextButton({ nav.format(f.id) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("View") }
                Spacer(Modifier.weight(1f))
                if (d.apply.size > 1) IconButton(nav.anotherApply, Modifier.size(32.dp)) { Icon(Icons.Default.Refresh, "Another", Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
private fun DeadlinesBody(size: WSize, d: HomeData, nav: BoardNav) {
    val l = d.snap.deadlines
    fun cd(x: WDeadline) = (if (x.estimated) "≈ " else "") + when (x.days) { 0 -> "today"; 1 -> "tomorrow"; else -> "in ${x.days} days" }
    @Composable fun red(x: WDeadline) = if (x.days <= 3) MaterialTheme.colorScheme.error else muted()
    if (size == WSize.Small) Column(Modifier.clickable { nav.format(l.first().id) }) {
        Big("${l.size}"); Small("in 14 days")
        Spacer(Modifier.weight(1f))
        Small(l.first().name, color = MaterialTheme.colorScheme.onSurface, lines = 2); Small(cd(l.first()), color = red(l.first()), weight = FontWeight.Medium)
    } else Column {
        val n = if (size == WSize.Medium) 3 else 8
        l.take(n).forEach { x ->
            Row(Modifier.fillMaxWidth().clickable { nav.format(x.id) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(x.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp)); Text(cd(x), style = MaterialTheme.typography.labelMedium, color = red(x))
            }
        }
        if (size == WSize.Large && l.size > n) Small("+${l.size - n} more")
    }
}

@Composable
private fun NewFormatsBody(size: WSize, d: HomeData) {
    val n = d.snap.newFormats
    if (size == WSize.Small) Column {
        Big("${n.size}", boardTint(BoardTint.Blue)); Small("not looked at")
        Spacer(Modifier.weight(1f)); Small(n.first(), lines = 2, color = MaterialTheme.colorScheme.onSurface)
    } else Row {
        Column(Modifier.width(64.dp)) { Big("${n.size}", boardTint(BoardTint.Blue)); Small("new") }
        Column(Modifier.weight(1f)) { n.take(3).forEach { Small("• $it", color = MaterialTheme.colorScheme.onSurface) } }
    }
}

