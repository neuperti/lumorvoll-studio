@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.ContentModel
import de.neuperti.studiostats.vm.ContentState
import java.time.Instant
import java.time.ZoneId

/** History tab with data from the server: pick a post, then chart one of its metrics over a range. */
@Composable
fun ServerHistoryScreen(s: ContentState, model: ContentModel, now: Instant, zone: ZoneId, onOpenContent: (Long) -> Unit) {
    val h = s.history
    var picking by rememberSaveable { mutableStateOf(false) }
    val selected = s.posts.firstOrNull { it.id == h.selectedId }
    // the detail answer carries the series; until it arrives the list entry gives title and numbers
    val post = h.post?.takeIf { it.id == h.selectedId }
    PullToRefreshBox(h.loading || s.loading, { model.refresh(); model.refreshHistory() }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            s.error?.takeIf { s.posts.isEmpty() }?.let { item { ErrorLine(it) } }
            if (selected == null) {
                item { if (!s.loaded) SkeletonCards(3, 110.dp) else CenterNote("No posts yet", "Posts show up here once the server has collected them.", Icons.Default.Info) }
                return@LazyColumn
            }
            item { PickedPostCard(post ?: selected, zone, onPick = { picking = true }) }
            item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    HISTORY_RANGES.forEach { (k, label) -> FilterChip(h.range == k, { model.historySetRange(k) }, { Text(label) }) }
                }
            }
            h.error?.let { item { ErrorLine(it) } }
            if (post == null) {
                if (h.error == null) item { SkeletonCards(2, 200.dp) }
                return@LazyColumn
            }
            val metrics = post.availableMetrics()
            val metric = h.metric.takeIf { it in metrics } ?: metrics.firstOrNull()
            if (metric == null) {
                item { CenterNote("No readings in this range", "The server has not stored a reading for this post yet.", Icons.Default.Info) }
                return@LazyColumn
            }
            if (metrics.size > 1) item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    metrics.forEach { m -> FilterChip(m == metric, { model.historySetMetric(m) }, { Text(m.label) }) }
                }
            }
            val pts = post.metricPoints(metric)
            val (from, to) = historyWindow(pts, h.range, post.serverTime) ?: ((now.epochSecond / 60 - 60) to now.epochSecond / 60)
            val color = platformColor(post.platform)
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val g = pts.gain(from, to)
                        val rangeLabel = HISTORY_RANGES.firstOrNull { it.first == h.range }?.second
                        Text("${metric.label} · total, ${if (h.range == "all") "all time" else "last $rangeLabel"}", style = MaterialTheme.typography.titleSmall)
                        Text("${fmtGain(g) ?: "–"} ${if (h.range == "all") "overall" else "in $rangeLabel"}", style = MaterialTheme.typography.labelMedium, color = deltaColor(g))
                        TimeChart(listOf(TimeSeries(color, pts)), from, to, zone)
                    }
                }
            }
            item {
                val barFrom = maxOf(from, to - 168 * 60)
                val (bars, peak) = remember(post, metric, barFrom, to, zone) { post.hourBars(metric, barFrom, to, zone) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${metric.label} gained per hour" + if (barFrom > from) " (last 7 d)" else "", style = MaterialTheme.typography.titleSmall)
                        if (bars.isEmpty()) Text("Not enough readings in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else {
                            HourBars(bars, peak, barFrom, to, zone, color.copy(alpha = 0.55f), color)
                            Text(peak?.let { peakLabel(it, zone) } ?: "No gain in this period.", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            post.contentId?.let { cid -> item { OutlinedButton({ onOpenContent(cid) }, Modifier.fillMaxWidth()) { Text("Open content details") } } }
            item {
                Text("Last reading: ${pts.lastOrNull()?.let { fmtDateTime(it.t, zone) } ?: "–"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (picking) PostPickerDialog(s, model, zone, onDismiss = { picking = false })
}

@Composable
private fun PickedPostCard(p: ApiPost, zone: ZoneId, onPick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onPick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlatformIcon(p.platform, size = 24.dp, tint = platformTint(p.platform))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.title?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim() ?: "(untitled)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(postMeta(p, zone), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Icon(Icons.Default.SwapVert, "Choose another post", tint = MaterialTheme.colorScheme.primary)
                Text("Change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun postMeta(p: ApiPost, zone: ZoneId): String =
    listOfNotNull(platformLabel(p.platform), p.type?.replaceFirstChar { it.uppercase() }, fmtPublished(p.publishedAt, zone), p.latest?.views?.let { "${count(it)} views" }).joinToString(" · ")

@Composable
private fun PostPickerDialog(s: ContentState, model: ContentModel, zone: ZoneId, onDismiss: () -> Unit) {
    val q = s.history.query
    val shown = remember(s.posts, q) { s.posts.pickerList(q).take(80) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Choose a post") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, model::historySetQuery, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search title or platform") }, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (q.isNotEmpty()) IconButton({ model.historySetQuery("") }) { Icon(Icons.Default.Clear, "Clear") } })
                if (shown.isEmpty()) Text("No posts found.")
                else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clickable { model.historySelect(p.id); onDismiss() }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlatformIcon(p.platform, size = 22.dp, tint = platformTint(p.platform))
                            Column {
                                Text(p.title?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim() ?: "(untitled)", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (p.id == s.history.selectedId) FontWeight.Bold else FontWeight.Normal)
                                Text(postMeta(p, zone), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
