@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.CONTENT_RANGES
import de.neuperti.studiostats.vm.ContentModel
import de.neuperti.studiostats.vm.ContentState
import de.neuperti.studiostats.vm.DetailState
import java.time.ZoneId

// ---------- Content list (first sub-tab of Stats) ----------

@Composable
fun ContentListScreen(s: ContentState, model: ContentModel, onOpen: (Long) -> Unit, onOpenSettings: () -> Unit) {
    if (!s.hasKey) {
        ConnectCard("Content groups the same video or post across your platforms and adds up the views. It needs your server's app key.", onOpenSettings)
        return
    }
    val rows = remember(s.rows, s.query, s.sort, s.singlePlatform, s.kind) { s.rows.filterSort(s.query, s.sort, s.singlePlatform, s.kind) }
    val kindCounts = remember(s.rows) { s.rows.groupingBy { ContentKind.of(it.item.kind) }.eachCount() }
    PullToRefreshBox(s.loading, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(s.query, model::setQuery, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search titles") }, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (s.query.isNotEmpty()) IconButton({ model.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") } })
            }
            item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    ContentSort.entries.forEach { FilterChip(s.sort == it, { model.setSort(it) }, { Text(it.label) }) }
                    FilterChip(s.singlePlatform, { model.setSinglePlatform(!s.singlePlatform) }, { Text("Single platform") },
                        leadingIcon = if (s.singlePlatform) ({ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }) else null)
                }
            }
            item {
                // type filter: tap again to show all
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    ContentKind.entries.filter { (kindCounts[it] ?: 0) > 0 || s.kind == it }.forEach { k ->
                        val on = s.kind == k
                        FilterChip(on, { model.setKind(if (on) null else k) }, { Text("${k.label} ${kindCounts[k] ?: 0}") },
                            leadingIcon = { Icon(kindIcon(k), null, Modifier.size(18.dp), tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else kindColor(k)) })
                    }
                }
            }
            if (s.singlePlatform) item {
                Text("Not merged with other platforms: long-press or open to link posts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.error?.let { item { ErrorLine(it) } }
            if (rows.isEmpty()) item {
                when {
                    !s.loaded -> SkeletonCards(5)
                    s.rows.isEmpty() -> CenterNote("No content yet", "Posts show up here once the server has collected them.", Icons.Default.Info)
                    s.singlePlatform && s.query.isBlank() && s.kind == null -> CenterNote("Nothing on a single platform", "Every content item has posts on more than one platform.", Icons.Default.Info)
                    s.query.isBlank() -> CenterNote("Nothing here", "No ${s.kind?.label?.lowercase() ?: "content"} matches these filters.", Icons.Default.Info)
                    else -> CenterNote("Nothing matches \"${s.query.trim()}\"", icon = Icons.Default.Search)
                }
            }
            items(rows, key = { it.item.id }) { r ->
                ContentRowCard(r, r.item.id in s.selection, s.selection.active, { onOpen(r.item.id) }, { model.toggleContent(r.item.id) })
            }
        }
    }
}

@Composable
private fun ContentRowCard(r: ContentRow, selected: Boolean, selecting: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth().selectableRow(selecting, onOpen, onToggle), colors = selectableCardColors(selected)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val kind = ContentKind.of(r.item.kind)
            KindTile(kind, selected)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(kind.label.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kindColor(kind), letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp))
                Text(r.item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    platformsWithMissing(kind, r.platforms, r.item.plannedPlatforms).forEach { (p, on) ->
                        if (on) PlatformIcon(p, size = 18.dp, tint = platformTint(p))
                        else PlatformIcon(p, Modifier.semantics { contentDescription = "${platformLabel(p)}: not yet" }, size = 18.dp,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f), describe = false)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(count(r.views), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("views", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Colour per kind, so shorts, long videos, carousels and posts tell apart at a glance. */
@Composable
fun kindColor(k: ContentKind): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val c = when (k) {
        ContentKind.Short -> Color(0xFFD63FB8)      // pink
        ContentKind.Long -> Color(0xFF00897B)       // teal
        ContentKind.Carousel -> Color(0xFFE08A00)   // amber
        ContentKind.Post -> Color(0xFF5C6BC0)       // indigo
        ContentKind.Other -> Color(0xFF78909C)
    }
    return if (dark) lerp(c, Color.White, 0.25f) else c
}

fun kindIcon(k: ContentKind): androidx.compose.ui.graphics.vector.ImageVector = when (k) {
    ContentKind.Short -> Icons.Default.Smartphone
    ContentKind.Long -> Icons.Default.OndemandVideo
    ContentKind.Carousel -> Icons.Default.ViewCarousel
    ContentKind.Post -> Icons.Default.Image
    ContentKind.Other -> Icons.Default.Info
}

/** Rounded tile in the kind's colour with its icon; a check while the row is selected. */
@Composable
fun KindTile(k: ContentKind, selected: Boolean = false) {
    val c = kindColor(k)
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) MaterialTheme.colorScheme.primary else c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        if (selected) Icon(Icons.Default.Check, "Selected", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimary)
        else Icon(kindIcon(k), k.label, Modifier.size(24.dp), tint = c)
    }
}

// ---------- Content detail ----------

@Composable
fun ContentDetailScreen(d: DetailState, model: ContentModel, zone: ZoneId, candidates: List<MergeCandidate> = emptyList(), onOpenPost: (ApiPost) -> Unit = {}) {
    val open = openUrl()
    val data = d.data
    var confirmMerge by remember { mutableStateOf<MergeCandidate?>(null) }
    var barMetric by rememberSaveable { mutableStateOf(BarMetric.Views) }
    PullToRefreshBox(d.loading || d.busy, model::refreshDetail, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (data == null) {
                item { if (d.error != null) ErrorLine(d.error) else SkeletonCards(4, 110.dp) }
                return@LazyColumn
            }
            val agg = aggregate(data)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(data.title, style = MaterialTheme.typography.titleLarge)
                    Text("${ContentKind.of(data.kind).label} · ${data.posts.size} post${if (data.posts.size == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            d.error?.let { item { ErrorLine(it) } }
            item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    CONTENT_RANGES.forEach { (k, label) -> FilterChip(d.range == k, { model.setRange(k) }, { Text(label) }) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(BarMetric.Views to agg.views, BarMetric.Likes to agg.likes, BarMetric.Comments to agg.comments).forEach { (m, v) ->
                        StatTile(m.label, count(v), Modifier.weight(1f), icon = m.icon, selected = barMetric == m, onClick = { barMetric = m })
                    }
                }
            }
            if (agg.platforms.isNotEmpty()) item { PlatformBars(agg.platforms, barMetric) }
            val watch = watchTime(data.posts)
            if (watch.any { it.viewedPct != null }) item { WatchedShareCard(watch) }
            if (watch.any { it.watchMinutes != null }) item { WatchTimeCard(watch) }
            item { SeriesCard(data, d.range, zone) }
            item { SectionTitle("Posts") }
            if (data.posts.isEmpty()) item { Text("No posts linked to this content.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(data.posts, key = { it.id }) { p ->
                PostCard(p, p.id in d.selection, d.selection.active, onDetail = { onOpenPost(p) }, onOpen = { open(p.url) }, onUnlink = { model.unlinkPost(p) }, onToggle = { model.togglePost(p.id) })
            }
            if (candidates.isNotEmpty()) {
                item { SectionTitle("Possible matches") }
                item { Text("Same video length (±1 s), published within 14 days, on a platform this item is not on yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(candidates, key = { "m${it.item.id}" }) { c -> MergeCandidateCard(c, enabled = !d.busy, onMerge = { confirmMerge = c }) }
            }
            item { OutlinedButton({ model.openLinkDialog() }, Modifier.fillMaxWidth()) { Text("Link a post…") } }
        }
    }
    confirmMerge?.let { c ->
        AlertDialog({ confirmMerge = null }, title = { Text("Merge into this item?") },
            text = { Text("The ${c.posts.size} post${if (c.posts.size == 1) "" else "s"} of \"${c.item.title}\" are linked to \"${data?.title.orEmpty()}\". The other item disappears from the list.") },
            confirmButton = { TextButton({ model.mergeInto(c.item.id); confirmMerge = null }) { Text("Merge") } },
            dismissButton = { TextButton({ confirmMerge = null }) { Text("Cancel") } })
    }
    d.link?.let { LinkDialogUi(it, data?.posts?.map { p -> p.id }.orEmpty(), onPick = model::linkPost, onDismiss = model::closeLinkDialog) }
}

/** A content item that looks like the same video: kind, title, its platforms and the Merge button. */
@Composable
fun MergeCandidateCard(c: MergeCandidate, enabled: Boolean, onMerge: () -> Unit) {
    val kind = ContentKind.of(c.item.kind)
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(kind.label.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kindColor(kind), letterSpacing = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp))
                Text(c.item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    c.platforms.forEach { PlatformIcon(it, size = 18.dp, tint = platformTint(it)) }
                }
            }
            FilledTonalButton(onMerge, enabled = enabled) { Text("Merge") }
        }
    }
}

/** What the per-platform bars of a content item show; picked with the tiles above them (Views by default). */
enum class BarMetric(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val get: (PlatformAgg) -> Long) {
    Views("Views", androidx.compose.material.icons.Icons.Outlined.Visibility, { it.views }),
    Likes("Likes", androidx.compose.material.icons.Icons.Outlined.FavoriteBorder, { it.likes }),
    Comments("Comments", androidx.compose.material.icons.Icons.Outlined.ChatBubbleOutline, { it.comments }),
}

/** Latest views, likes or comments per platform as horizontal bars in the platform colour, largest first. */
@Composable
fun PlatformBars(platforms: List<PlatformAgg>, metric: BarMetric = BarMetric.Views) {
    val counted = platforms.filter { metric != BarMetric.Views || it.hasViews }.sortedByDescending(metric.get)
    val without = platforms.filter { metric == BarMetric.Views && !it.hasViews }
    val max = (counted.maxOfOrNull(metric.get) ?: 0L).coerceAtLeast(1)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${metric.label} per platform", style = MaterialTheme.typography.titleSmall)
            counted.forEach { p -> BarRow(p.platform, count(metric.get(p)), metric.get(p).toFloat() / max) }
            without.forEach { p -> BarRow(p.platform, "no views", 0f, muted = true) }
            if (without.isNotEmpty()) Text("${without.joinToString(" and ") { platformLabel(it.platform) }} ${if (without.size == 1) "doesn't" else "don't"} count views, only likes, comments and boosts.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Platform glyph, a value and a bar filled to [fraction] in the platform colour. */
@Composable
private fun BarRow(platform: String, value: String, fraction: Float, sub: String? = null, muted: Boolean = false, info: (@Composable () -> Unit)? = null) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlatformIcon(platform, size = 20.dp, tint = if (muted) grey else platformTint(platform))
            Column(Modifier.weight(1f)) {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = if (muted) FontWeight.Normal else FontWeight.SemiBold, color = if (muted) grey else Color.Unspecified)
                if (sub != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    info?.invoke()
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (!muted) Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(platformTint(platform)))
        }
    }
}

const val ESTIMATE_NOTE = "Estimated from the YouTube length; the Instagram cut can differ."

/** Info button next to an estimated number; opens the note. */
@Composable
private fun EstimateInfo() {
    var show by rememberSaveable { mutableStateOf(false) }
    IconButton({ show = true }, Modifier.size(28.dp)) { Icon(Icons.Default.Info, "About this estimate", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (show) AlertDialog({ show = false }, confirmButton = { TextButton({ show = false }) { Text("OK") } }, title = { Text("Estimated value") }, text = { Text(ESTIMATE_NOTE) })
}

/** Under a platform's total watch time: its average view duration. */
private fun watchSub(w: WatchAgg): String? = w.avgDurationS?.let { "avg view ${fmtDurationS(it)}" }

/** How much of the video people watch, per platform: one circle each, filled to the share viewed. */
@Composable
fun WatchedShareCard(watch: List<WatchAgg>) {
    val shown = watch.filter { it.viewedPct != null }.sortedByDescending { it.viewedPct }
    if (shown.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("How much is watched", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (shown.any { it.avgPct == null }) EstimateInfo()
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                shown.forEach { w -> WatchedCircle(w) }
            }
        }
    }
}

@Composable
private fun WatchedCircle(w: WatchAgg) {
    val pct = (w.viewedPct ?: 0.0).coerceIn(0.0, 100.0)
    val tint = platformTint(w.platform)
    val track = tint.copy(alpha = 0.18f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "${platformLabel(w.platform)}: ${fmtPct(pct)} watched" }) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp)) {
            // Material-style progress ring: a thin track all the way round, the watched share as a thicker rounded arc
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val sw = 6.dp.toPx()
                val inset = sw / 2
                val arcSize = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw))
                if (pct > 0) drawArc(tint, -90f, (pct * 3.6).toFloat(), useCenter = false, topLeft = topLeft, size = arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            PlatformIcon(w.platform, size = 24.dp, tint = tint, describe = false)
        }
        Text((if (w.avgPct == null) "≈ " else "") + fmtPct(pct), style = MaterialTheme.typography.titleSmall)
        w.avgDurationS?.let { Text(fmtDurationS(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Total watch time per platform (bars); where a platform gives no total, views × average view duration (≈). */
@Composable
fun WatchTimeCard(watch: List<WatchAgg>) {
    val rows = watch.filter { it.watchMinutes != null }
    if (rows.isEmpty()) return
    val max = rows.maxOf { it.watchMinutes ?: 0.0 }.coerceAtLeast(1.0)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Total watch time", style = MaterialTheme.typography.titleSmall)
            rows.forEach { w ->
                BarRow(w.platform, (if (w.minutesEst) "≈ " else "") + fmtWatchTime(w.watchMinutes!!), ((w.watchMinutes) / max).toFloat(), watchSub(w))
            }
            if (rows.any { it.minutesEst })
                Text("≈ = views × average view duration.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (rows.any { it.platform == "youtube" })
                Text("YouTube Analytics lags 1 to 3 days.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SeriesCard(data: ContentDetail, range: String, zone: ZoneId) {
    val series = remember(data) { platformSeries(data.posts).filter { it.metric == "views" } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Over time", style = MaterialTheme.typography.titleSmall)
            Crossfade(range, label = "range") { r ->
                val win = chartWindow(series, r, data.serverTime)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (win == null) Text("No readings in this range.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    else {
                        TimeChart(series.map { TimeSeries(platformTint(it.platform), it.points) }, win.first, win.second, zone, height = 170.dp)
                        Legend(series.map { Series(platformLabel(it.platform), platformTint(it.platform), emptyList(), it.platform) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricText(value: String, label: String) = Text(buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(value) }
    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" $label") }
}, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun PostCard(p: ApiPost, selected: Boolean, selecting: Boolean, onDetail: () -> Unit, onOpen: () -> Unit, onUnlink: () -> Unit, onToggle: () -> Unit) {
    val l = p.latest
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth().selectableRow(selecting, onDetail, onToggle), colors = selectableCardColors(selected)) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectedCheck(selected)
                PlatformIcon(p.platform, size = 22.dp, tint = platformTint(p.platform))
                p.type?.let { Text(it.replaceFirstChar { c -> c.uppercase() }, style = MaterialTheme.typography.titleSmall) }
                p.durationS?.takeIf { it > 0 }?.let { Text(fmtDurationS(it.toDouble()), style = MaterialTheme.typography.labelMedium, color = muted) }
                Spacer(Modifier.weight(1f))
                if (p.linkSource == "manual") Text("linked by hand", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            fmtPublished(p.publishedAt, ZoneId.systemDefault())?.let {
                val rel = relativeTime(p.publishedAt)
                Text("Published ${if (rel.endsWith("ago") || rel == "just now") rel else it}", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            if (l == null) Text("No numbers yet", style = MaterialTheme.typography.bodySmall)
            else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("views" to l.views, "likes" to l.likes, "comments" to l.comments, "shares" to l.shares, "saves" to l.saves, "reach" to l.reach).forEach { (k, v) ->
                        if (v != null) MetricText(count(v), k)
                    }
                }
                val extra = buildList {
                    l.watchMinutes?.let { add(fmtWatchTime(it) to "watched") }
                    (l.avgViewDurationS ?: l.avgWatchMs?.let { it / 1000.0 })?.let { add(fmtDurationS(it) to "avg view") }
                    l.avgViewPct?.let { add(fmtPct(it) to "viewed") }
                    if (l.avgViewPct == null) p.estViewPct?.let { add("≈ ${fmtPct(it)}" to "viewed (est.)") }
                    if (l.subsGained != null || l.subsLost != null) add("+${l.subsGained ?: 0} / −${l.subsLost ?: 0}" to "subs")
                    l.skipRate?.let { add(fmtPct(skipPct(it)) to "skipped") }
                }
                if (extra.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    extra.forEach { (v, k) -> MetricText(v, k) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onOpen, enabled = !p.url.isNullOrBlank() && !selecting) { Text("Open") }
                TextButton(onUnlink, enabled = !selecting) { Text("Unlink") }
            }
        }
    }
}

@Composable
private fun LinkDialogUi(l: de.neuperti.studiostats.vm.LinkDialog, already: List<Long>, onPick: (ApiPost) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = remember(l.posts, q) {
        l.posts.filter { it.id !in already && (q.isBlank() || (it.title ?: "").contains(q.trim(), true) || it.platform.contains(q.trim(), true)) }.take(60)
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Link a post") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search posts") })
                when {
                    l.loading -> Text("Loading…")
                    l.error != null -> ErrorLine(l.error)
                    shown.isEmpty() -> Text("No posts found.")
                    else -> LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(shown, key = { it.id }) { p ->
                            Row(Modifier.fillMaxWidth().clickable { onPick(p) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlatformIcon(p.platform, size = 20.dp, tint = platformTint(p.platform))
                                Column {
                                    Text(p.title?.ifBlank { null } ?: "(untitled)", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(platformLabel(p.platform) + (p.publishedAt?.let { " · " + it.take(10) } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
