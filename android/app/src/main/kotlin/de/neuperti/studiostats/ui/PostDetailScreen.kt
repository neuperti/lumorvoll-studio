@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.ContentModel
import de.neuperti.studiostats.vm.ContentState
import java.time.ZoneId

/**
 * Statistics of ONE post on one platform. The server post is looked up by [matchServerPost] (or taken from [PostRef.serverId]);
 * without a match the numbers from stats.json (Posts tab) or just the plan info (Upcoming) are shown.
 */
@Composable
fun PostDetailScreen(ref: PostRef, s: ContentState, model: ContentModel, zone: ZoneId, onShowContent: (Long) -> Unit) {
    val open = openUrl()
    val match = remember(ref, s.posts) { ref.serverId?.let { id -> s.posts.firstOrNull { it.id == id } } ?: matchServerPost(ref.platform, ref.url, ref.title, ref.date, s.posts) }
    LaunchedEffect(match?.id) { match?.let { model.openPost(it.id) } }
    val pd = s.postDetail
    // no server post (or none linked yet): find the content item by title, so "Show in Content" is there anyway
    val parentId = remember(ref, s.posts, s.rows) { if (match?.contentId != null) null else findContentId(ref.title, ref.date, s.posts, s.rows.map { it.item }) }
    val post = pd.post?.takeIf { match != null && it.id == match.id } ?: match
    val url = post?.url?.takeIf { it.isNotBlank() } ?: ref.url
    val l = post?.latest
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val title = post?.title?.takeIf { it.isNotBlank() } ?: ref.title?.takeIf { it.isNotBlank() } ?: "(untitled)"
    val type = (post?.type ?: ref.type)?.replaceFirstChar { it.uppercase() }
    val published = post?.publishedAt?.let { fmtPublished(it, zone) } ?: ref.date?.let { d -> if (ref.plan) fmtDate(d) + (ref.time?.let { ", $it" } ?: "") + " (Berlin)" else fmtDate(d) }
    val tiles: List<Pair<String, String>> = if (l != null) buildList {
        l.views?.takeIf { ref.platform !in NO_VIEWS }?.let { add("Views" to count(it)) }; l.reach?.let { add("Reach" to count(it)) }; l.likes?.let { add("Likes" to count(it)) }
        l.comments?.let { add("Comments" to count(it)) }; l.shares?.let { add("Shares" to count(it)) }; l.saves?.let { add("Saves" to count(it)) }
        l.reposts?.let { add("Reposts" to count(it)) }
        l.watchMinutes?.let { add("Watch time" to (if (it >= 60) String.format(java.util.Locale.US, "%.1f h", it / 60) else fmtWatchTime(it))) }
        (l.avgViewDurationS ?: l.avgWatchMs?.let { it / 1000.0 })?.let { add("Avg view" to fmtDurationS(it)) }
        l.avgViewPct?.let { add("Viewed" to fmtPct(it)) }
        if (l.avgViewPct == null) post.estViewPct?.let { add("Viewed (est.)" to "≈ " + fmtPct(it)) }
        l.skipRate?.let { add("Skip rate" to fmtPct(skipPct(it))) }
        if (l.subsGained != null || l.subsLost != null) add("Subs" to "+${l.subsGained ?: 0} / −${l.subsLost ?: 0}")
    } else if (!ref.plan) buildList {
        ref.views?.takeIf { ref.platform !in NO_VIEWS }?.let { add("Views" to compact(it)) }; ref.reach?.let { add("Reach" to it) }; ref.likes?.let { add("Likes" to compact(it)) }
        ref.comments?.let { add("Comments" to compact(it)) }; ref.shares?.let { add("Shares" to compact(it)) }; ref.saves?.let { add("Saves" to compact(it)) }
        ref.follows?.let { add("Follows" to compact(it)) }; ref.avgWatch?.let { add("Avg watch" to it) }
    } else emptyList()

    PullToRefreshBox(pd.loading, { model.refresh(); model.refreshPost() }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlatformIcon(ref.platform, size = 26.dp, tint = platformTint(ref.platform))
                        Text(platformLabel(ref.platform), style = MaterialTheme.typography.titleMedium)
                        type?.let { Text("· $it", style = MaterialTheme.typography.titleMedium, color = muted) }
                    }
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    published?.let { Text(if (ref.plan && post == null) "Planned $it" else "Published $it", style = MaterialTheme.typography.labelMedium, color = muted) }
                }
            }
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ open(url) }, Modifier.fillMaxWidth(), enabled = !url.isNullOrBlank()) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Open on ${platformLabel(ref.platform)}", maxLines = 1)
                    }
                    (post?.contentId ?: parentId)?.let { cid ->
                        OutlinedButton({ onShowContent(cid) }, Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.VideoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Show in Content", maxLines = 1)
                        }
                    }
                }
            }
            if (tiles.isNotEmpty()) {
                tiles.chunked(3).forEach { row ->
                    item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (k, v) -> StatTile(k, v, Modifier.weight(1f), icon = metricIcon(k)) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    } }
                }
                if (post == null && !ref.plan) item { Text("Numbers from the weekly stats; the server has no matching post yet.", style = MaterialTheme.typography.bodySmall, color = muted) }
            } else if (post == null) item {
                if (ref.plan) CenterNote("No statistics yet", "This planned post is not on the server yet. Pull to refresh once it has been collected.", Icons.Default.Info)
                else CenterNote("No numbers yet", "Nothing is known about this post yet.", Icons.Default.Info)
            } else item { Text("No numbers yet", color = muted) }

            if (post != null) {
                pd.error?.let { item { ErrorLine(it) } }
                item {
                    FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        HISTORY_RANGES.forEach { (k, label) -> FilterChip(pd.range == k, { model.setPostRange(k) }, { Text(label) }) }
                    }
                }
                item { PostSeriesCard(post, pd.range, pd.post != null && pd.post.id == post.id, zone) }
            }
        }
    }
}

@Composable
private fun PostSeriesCard(post: ApiPost, range: String, loaded: Boolean, zone: ZoneId) {
    val metrics = post.availableMetrics()
    var picked by remember { mutableStateOf<HMetric?>(null) }
    val metric = picked?.takeIf { it in metrics } ?: metrics.firstOrNull()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Over time", style = MaterialTheme.typography.titleSmall)
            if (metric == null) {
                Text(if (loaded) "No readings in this range." else "Loading readings…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            if (metrics.size > 1) FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                metrics.forEach { m -> FilterChip(m == metric, { picked = m }, { Text(m.label) }) }
            }
            val pts = post.metricPoints(metric)
            val (from, to) = historyWindow(pts, range, post.serverTime) ?: return@Column
            val g = pts.gain(from, to)
            Text("${fmtGain(g) ?: "–"} ${metric.label.lowercase()} ${if (range == "all") "overall" else "in " + (HISTORY_RANGES.firstOrNull { it.first == range }?.second ?: range)}", style = MaterialTheme.typography.labelMedium, color = deltaColor(g))
            TimeChart(listOf(TimeSeries(platformTint(post.platform), pts)), from, to, zone, height = 170.dp)
        }
    }
}

/** One icon per number on the post page. */
fun metricIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector? = when (label) {
    "Views" -> Icons.Outlined.Visibility
    "Reach" -> Icons.Outlined.Groups
    "Likes" -> Icons.Outlined.FavoriteBorder
    "Comments" -> Icons.Outlined.ChatBubbleOutline
    "Shares" -> Icons.Outlined.Share
    "Saves" -> Icons.Outlined.BookmarkBorder
    "Reposts" -> Icons.Outlined.Repeat
    "Watch time" -> Icons.Outlined.Schedule
    "Avg view", "Avg watch" -> Icons.Outlined.Timer
    "Viewed", "Viewed (est.)" -> Icons.Outlined.DonutLarge
    "Skip rate" -> Icons.Outlined.SkipNext
    "Subs", "Follows" -> Icons.Outlined.PersonAdd
    else -> null
}
