@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.VideoLibrary as VideoLibraryOutlined
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Dashboard as DashboardOutlined
import androidx.compose.material.icons.outlined.Event as EventOutlined
import androidx.compose.material.icons.outlined.Timeline as TimelineOutlined
import androidx.compose.material.icons.automirrored.filled.Article as ArticleFilled
import androidx.compose.material.icons.automirrored.outlined.Article as ArticleOutlined
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.BuildConfig
import de.neuperti.studiostats.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class UiState(
    val data: Dashboard? = null,
    val fetchedAt: Long? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val notice: String? = null,
    val shareLink: String = DEFAULT_SHARE,
    val historyLink: String = "",
    val history: HistoryState = HistoryState(),
)

enum class StatsTab(val title: String) { Overview("Overview"), Content("Content"), Upcoming("Upcoming"), History("History"), Posts("Posts") }

/** Icon of a Stats sub-tab: filled when selected, outlined otherwise. */
fun StatsTab.icon(selected: Boolean): androidx.compose.ui.graphics.vector.ImageVector = when (this) {
    StatsTab.Content -> if (selected) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibraryOutlined
    StatsTab.Overview -> if (selected) Icons.Filled.Dashboard else Icons.Outlined.DashboardOutlined
    StatsTab.Upcoming -> if (selected) Icons.Filled.Event else Icons.Outlined.EventOutlined
    StatsTab.History -> if (selected) Icons.Filled.Timeline else Icons.Outlined.TimelineOutlined
    StatsTab.Posts -> if (selected) Icons.AutoMirrored.Filled.ArticleFilled else Icons.AutoMirrored.Outlined.ArticleOutlined
}

internal val HistoryChoiceSaver = androidx.compose.runtime.saveable.listSaver<HistoryChoice, String>(
    save = { listOf(it.range.name, it.filter.name, it.sort.name) },
    restore = { HistoryChoice(HRange.valueOf(it[0]), HFilter.valueOf(it[1]), HSort.valueOf(it[2])) },
)

// ---------- shared bits ----------

@Composable
internal fun Notice(text: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(text + " Showing the last good data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
internal fun EmptyState(state: UiState) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(32.dp)) {
        item {
            Column(Modifier.fillParentMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CircleShape, modifier = Modifier.size(72.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Info, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                }
                Spacer(Modifier.height(12.dp))
                Text("No stats yet", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (!state.loaded) "Loading…" else (state.notice ?: "The data file has no content yet.") + "\nPull down to refresh, or check the link in Settings.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun Dot(c: Color, size: Int = 10) = Box(Modifier.size(size.dp).background(c, CircleShape))

@Composable
internal fun deltaColor(d: Double?): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        d == null || d == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
        d > 0 -> if (dark) Color(0xFF81C784) else Color(0xFF2E7D32)
        else -> if (dark) Color(0xFFEF9A9A) else Color(0xFFC62828)
    }
}

@Composable
internal fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

private val gap = Arrangement.spacedBy(12.dp)

// ---------- Overview ----------

@Composable
fun OverviewScreen(d: Dashboard, fetchedAt: Long?, content: de.neuperti.studiostats.vm.ContentModel? = null) {
    val open = openUrl()
    var metric by rememberSaveable { mutableStateOf(Metric.Views) }
    val latest = d.latest()
    val keys = d.platforms.map { it.key }.ifEmpty { d.weekly.map { it.platform }.distinct() }.inPlatformOrder()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = gap) {
        item {
            Column {
                Text(latest?.let { "Week ${weekLabel(it).removePrefix("W")} · ${it.substringBefore('-')}" } ?: "Latest week", style = MaterialTheme.typography.headlineSmall)
                val upd = fmtUpdated(d.generated)
                Text("Totals across platforms, change vs previous week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOfNotNull(upd?.let { "updated $it" }, fetchedAt?.let { "synced ${fmtMillis(it)}" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            val kpis = listOf(
                d.kpi("Views") { it.views } to Icons.Outlined.Visibility, d.kpi("Followers") { it.followers } to Icons.Outlined.Groups,
                d.kpi("New followers") { it.followersGained } to Icons.Outlined.PersonAdd, d.kpi("Interactions") { it.interactions } to Icons.Outlined.FavoriteBorder,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kpis.forEach { (k, icon) ->
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer)) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(k.label, style = MaterialTheme.typography.labelSmall, minLines = 2, maxLines = 2, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f))
                            Text(compact(k.total), style = MaterialTheme.typography.titleLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Text(delta(k.change) ?: "–", style = MaterialTheme.typography.labelSmall,
                                color = deltaColor(k.change), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text("Followers: total now, and the net change since last week. New followers: follows the platforms report for this week. Instagram also counts people who unfollowed again, so it can be far above the net change.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (d.analyst.isNotEmpty()) item { AnalystCard(d.analyst) }
        item { ChartCard(d, keys, metric, content) { metric = it } }
        item { SectionTitle("Platforms") }
        items(keys) { k -> PlatformCard(d, k, latest, open) }
    }
}

@Composable
private fun ChartCard(d: Dashboard, keys: List<String>, metric: Metric, content: de.neuperti.studiostats.vm.ContentModel?, onMetric: (Metric) -> Unit) {
    var range by rememberSaveable { mutableStateOf(ChartRange.All) }
    val allWeeks = d.chartWeeks()
    val weeks = weeksInRange(allWeeks, range.days, java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")))
    var gran by rememberSaveable { mutableStateOf(Granularity.Weekly) }
    val days = range.days ?: chartDays(allWeeks.size)
    val loads by (content?.series ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap()) }).collectAsState()
    val load = gran.bucket?.let { loads["$it:$days"] }
    LaunchedEffect(gran, days) { gran.bucket?.let { content?.loadSeries(it, days) } }
    val labels: List<String>
    val series: List<Series>
    val server = load?.data
    if (gran == Granularity.Weekly || server == null) {
        labels = if (gran == Granularity.Weekly) weeks.map(::weekLabel) else emptyList()
        series = if (gran == Granularity.Weekly) keys.map { k -> Series(d.platformName(k), platformTint(k), weeks.map { w -> d.row(w, k)?.let(metric.get) }, k) } else emptyList()
    } else {
        val order = (keys + server.series.map { it.platform }.filter { it !in keys }).inPlatformOrder()
        val raw = order.mapNotNull { k -> server.series.firstOrNull { it.platform == k }?.values(metric)?.let { k to it } }
        val from = firstWithData(raw.map { it.second })
        labels = server.buckets.drop(from).map(::bucketLabel)
        series = raw.map { (k, v) -> Series(d.platformName(k), platformTint(k), v.drop(from), k) }
    }
    val shown = series.filter { s -> s.values.any { it != null } }
    var log by rememberSaveable { mutableStateOf(false) }
    var hidden by rememberSaveable { mutableStateOf(listOf<String>()) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (content != null) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Granularity.entries.forEachIndexed { i, g ->
                    SegmentedButton(gran == g, { gran = g }, SegmentedButtonDefaults.itemShape(i, Granularity.entries.size)) { Text(g.label) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChartRange.entries.forEach { r -> FilterChip(range == r, { range = r }, { Text(r.label) }) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric.entries.forEach { m -> FilterChip(metric == m, { onMetric(m) }, { Text(m.label) }) }
            }
            if (gran != Granularity.Weekly && server == null) {
                Text(if (load?.error != null) "Couldn't load ${gran.label.lowercase()} numbers: ${load.error}" else "Loading ${gran.label.lowercase()} numbers…",
                    Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (shown.isEmpty()) {
                Text("No readable ${metric.label.lowercase()} data yet.", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LineChart(labels, shown.filter { it.name !in hidden }, log = log, dots = labels.size <= 40, maxXLabels = if (gran == Granularity.Hourly) 4 else 6)
                if (gran != Granularity.Weekly) Text(
                    (if (metric == Metric.Followers) "Followers as read in each ${if (gran == Granularity.Hourly) "hour" else "day"}" else "Gained per ${if (gran == Granularity.Hourly) "hour" else "day"}") +
                        " · from the server's own readings, which start ${labels.firstOrNull().orEmpty()}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Legend(shown, hidden) { n -> hidden = if (n in hidden) hidden - n else hidden + n }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tap a platform to hide it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    FilterChip(log, { log = !log }, { Text("Log scale") })
                }
            }
        }
    }
}

@Composable
private fun PlatformCard(d: Dashboard, key: String, latest: String?, open: (String?) -> Unit) {
    val p = d.platforms.firstOrNull { it.key == key } ?: Platform(key = key)
    val cur = d.row(latest, key); val prev = d.row(d.previousWeek(), key)
    fun stat(label: String, f: (Weekly) -> Double?): @Composable RowScope.() -> Unit = {
        val v = cur?.let(f); val dv = if (v != null) prev?.let(f)?.let { v - it } else null
        Column(Modifier.weight(1f)) {
            Text(compact(v), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(delta(dv) ?: " ", style = MaterialTheme.typography.labelSmall, color = deltaColor(dv))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
    val viewsLabel = when (p.viewsMeans) { "impressions" -> "Impressions"; "no views" -> "Views (n/a)"; else -> "Views" }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlatformIcon(key, size = 26.dp, tint = platformTint(key))
                if (key !in PlatformIcons.keys) Text(p.name ?: d.platformName(key), style = MaterialTheme.typography.titleMedium)
                p.role?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Row {
                stat(viewsLabel) { it.views }(this)
                stat("Followers") { it.followers }(this)
                stat("Interactions") { it.interactions }(this)
                stat("Watch h") { it.watchH }(this)
            }
            listOfNotNull(cur?.note?.takeIf { it.isNotBlank() }, if (cur?.partial == true) "Week in progress" + (cur.asOf?.let { ", as of $it" } ?: "") else null)
                .joinToString(" · ").takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ open(p.studio) }, enabled = !p.studio.isNullOrBlank()) { Text("Studio") }
                OutlinedButton({ open(p.profile) }, enabled = !p.profile.isNullOrBlank()) { Text("Profile") }
            }
        }
    }
}

// ---------- Posts ----------

@Composable
fun PostsScreen(d: Dashboard, selection: Selection<String> = Selection(), filter: String? = null, onFilter: (String?) -> Unit = {}, onToggle: (String) -> Unit = {}, onOpenPost: (Post) -> Unit = {}) {
    val open = openUrl()
    var sort by rememberSaveable { mutableStateOf(PostSort.Views) }
    val all = remember(d) { d.latestPosts() }
    val keys = all.map { it.platform }.distinct().inPlatformOrder()
    val posts = all.filter { filter == null || it.platform == filter }.sortedBy(sort)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                FilterChip(filter == null, { onFilter(null) }, { Text("All") })
                keys.forEach { k ->
                    FilterChip(filter == k, { onFilter(k) }, { PlatformIcon(k, size = 20.dp, tint = platformTint(k), describe = false) },
                        Modifier.semantics { contentDescription = d.platformName(k) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sort", style = MaterialTheme.typography.labelLarge)
                PostSort.entries.forEach { s -> FilterChip(sort == s, { sort = s }, { Text(s.label) }) }
            }
        }
        if (posts.isEmpty()) item { CenterNote("No posts yet", "Posts show up here after the next sync.", Icons.Default.Info) }
        items(posts) { p ->
            val key = p.url?.takeIf { it.isNotBlank() }?.trim()
            PostRow(d, p, key != null && key in selection, selection.active, { onOpenPost(p) }, { open(p.url) }, { key?.let(onToggle) })
        }
    }
}

@Composable
private fun PostRow(d: Dashboard, p: Post, selected: Boolean, selecting: Boolean, onDetail: () -> Unit, onOpenExternal: () -> Unit, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth().selectableRow(selecting, onDetail, onToggle), colors = selectableCardColors(selected)) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SelectedCheck(selected)
            PlatformIcon(p.platform, size = 22.dp, tint = platformTint(p.platform))
            Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.firstLine, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(p.type?.replaceFirstChar { it.uppercase() }, p.published?.let(::fmtDate)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val means = d.platforms.firstOrNull { it.key == p.platform }?.viewsMeans
                Text(listOf(if (means == "no views" || p.platform in NO_VIEWS) null else "${compact(p.views)} ${if (means == "impressions") "impr." else "views"}", "${compact(p.likes)} likes",
                    "${compact(p.comments)} comments", p.avgWatch?.let { "$it avg" }).filterNotNull().joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onOpenExternal, enabled = !p.url.isNullOrBlank() && !selecting) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open on ${platformLabel(p.platform)}") }
        }
    }
}

// ---------- Upcoming ----------

@Composable
fun UpcomingScreen(d: Dashboard, today: LocalDate, now: Instant = Instant.now(), posts: List<ApiPost>? = null, onOpenPost: (Upcoming) -> Unit = {}) {
    var showEarlier by rememberSaveable { mutableStateOf(false) }
    val plan = remember(d.upcoming, today, now) { planUpcoming(d.upcoming, today, now) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dismissed by remember { DismissedWarnings.keys(ctx) }.collectAsState()
    val checks = remember(d.upcoming, posts, now, dismissed) {
        (plan.earlier + plan.days.flatMap { it.past }).associateWith { it.check(now, posts, d.upcoming).dismissedIf(it, dismissed) }
    }
    val missing = checks.filterValues { it == PostCheck.Missing }.keys.sortedWith(compareByDescending<Upcoming> { it.date }.thenByDescending { it.time ?: "" })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (d.upcoming.isEmpty()) item { CenterNote("Nothing scheduled", "Planned posts appear here.", Icons.Default.DateRange) }
        if (missing.isNotEmpty()) item(key = "missing") { MissingBanner(missing) { u -> DismissedWarnings.dismiss(ctx, u.warnKey()) } }
        plan.days.forEach { day ->
            item(key = "h${day.date}") { SectionTitle(dayHeader(day.date, today)) }
            val isToday = parseDate(day.date) == today
            items(day.past) { UpcomingRow(it, showDate = false, past = true, now = now, check = checks[it] ?: PostCheck.Unknown, onClick = { u -> onOpenPost(u) }) }
            if (isToday) item(key = "now") { NowDivider() }
            items(day.next) { UpcomingRow(it, showDate = false, past = false, now = now, highlight = isToday) }
        }
        if (plan.earlier.isNotEmpty()) {
            item(key = "earlier") {
                Row(Modifier.fillMaxWidth().clickable { showEarlier = !showEarlier }.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Earlier (${plan.earlier.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Icon(if (showEarlier) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, "Toggle")
                }
            }
            if (showEarlier) items(plan.earlier) { UpcomingRow(it, showDate = true, past = true, now = now, check = checks[it] ?: PostCheck.Unknown, onClick = { u -> onOpenPost(u) }) }
        }
    }
}

/** Big red warning above the plan: posts whose time has passed but that the server can't find on their platform. */
@Composable
fun MissingBanner(missing: List<Upcoming>, onDismiss: (Upcoming) -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(cs.errorContainer, cs.onErrorContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Warning, null, Modifier.size(28.dp), tint = cs.error)
                Text(if (missing.size == 1) "1 post didn't go up" else "${missing.size} posts didn't go up",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text("Their time has passed, but they can't be found on the platform. Something went wrong while uploading. Dismiss one once you've taken care of it.",
                style = MaterialTheme.typography.bodyMedium)
            missing.take(5).forEach { u ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlatformIcon(u.platform, size = 18.dp, tint = platformTint(u.platform))
                    Text("${fmtDate(u.date)} ${u.time.orEmpty()} · ${u.title?.lineSequence()?.firstOrNull() ?: "(untitled)"}",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton({ onDismiss(u) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Dismiss") }
                }
            }
            if (missing.size > 5) Text("+${missing.size - 5} more", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Thin line with "now" between what has been posted today and what is still to come. */
@Composable
private fun NowDivider() {
    val c = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("now", style = MaterialTheme.typography.labelSmall, color = c, fontWeight = FontWeight.Bold)
        HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = c)
    }
}

@Composable
private fun UpcomingRow(u: Upcoming, showDate: Boolean, past: Boolean, now: Instant, highlight: Boolean = false, check: PostCheck = PostCheck.Unknown, onClick: ((Upcoming) -> Unit)? = null) {
    val rel = if (highlight && !past && !u.time.isNullOrBlank()) u.instant()?.let { untilText(it, now) }.orEmpty() else ""
    val missing = past && check == PostCheck.Missing
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth().then(if (past && !missing) Modifier.alpha(0.45f) else Modifier).then(if (past && onClick != null) Modifier.clickable { onClick(u) } else Modifier),
        colors = when {
            missing -> CardDefaults.cardColors(cs.errorContainer, cs.onErrorContainer)
            highlight && !past -> CardDefaults.cardColors(cs.primaryContainer, cs.onPrimaryContainer)
            else -> CardDefaults.cardColors()
        }) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(u.time ?: "–", Modifier.width(44.dp), style = MaterialTheme.typography.titleSmall)
            PlatformIcon(u.platform, size = 22.dp, tint = platformTint(u.platform))
            Column(Modifier.weight(1f)) {
                Text(u.title?.lineSequence()?.firstOrNull() ?: "(untitled)", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(if (showDate) fmtDate(u.date) else null, u.type?.replaceFirstChar { it.uppercase() }, rel.ifEmpty { null }).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = if (highlight && !past) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (past) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val (icon, label, tint) = when (check) {
                    PostCheck.Confirmed -> Triple(Icons.Default.Check, "posted", LocalContentColor.current)
                    PostCheck.Pending -> Triple(Icons.Default.HourglassTop, if (u.platform in DAILY_PUSH_PLATFORMS) "after 06:12" else "checking", LocalContentColor.current)
                    PostCheck.Missing -> Triple(Icons.Default.Warning, "not found", cs.error)
                    PostCheck.Dismissed -> Triple(Icons.Default.Close, "dismissed", LocalContentColor.current)
                    PostCheck.Unknown -> Triple(Icons.Default.Schedule, "not checked", LocalContentColor.current)
                }
                Icon(icon, null, Modifier.size(if (missing) 22.dp else 18.dp), tint = tint)
                Text(label, style = MaterialTheme.typography.labelSmall, color = if (missing) cs.error else Color.Unspecified, fontWeight = if (missing) FontWeight.Bold else null)
            }
            else if (u.done) Icon(Icons.Default.CheckCircle, "Done", tint = deltaColor(1.0))
        }
    }
}
