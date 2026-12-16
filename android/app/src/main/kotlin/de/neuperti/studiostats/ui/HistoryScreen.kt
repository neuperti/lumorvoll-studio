@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

const val NOT_SHARED = "History isn't shared yet: in Nextcloud, share the studio-stats folder by public link (read-only) and paste that link in Settings."

data class HistoryState(
    val file: LiveFile? = null,
    val fetchedAt: Long? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val notShared: Boolean = false,
    val notice: String? = null,
)

/** Range, filter and sort survive a trip to the detail screen. */
data class HistoryChoice(val range: HRange = HRange.H48, val filter: HFilter = HFilter.All, val sort: HSort = HSort.Trending)

private fun fmtInt(v: Double?) = v?.let { String.format(Locale.US, "%,.0f", it) } ?: "–"
private fun rangeText(r: HRange) = if (r == HRange.All) "overall" else "in ${r.label}"

// ---------- History tab ----------

@Composable
fun HistoryScreen(h: HistoryState, choice: HistoryChoice, onChoice: (HistoryChoice) -> Unit, now: Instant, zone: ZoneId, onOpen: (Entry) -> Unit) {
    val file = h.file
    if (file == null) {
        HistoryEmpty(h)
        return
    }
    val to = file.lastMinute ?: (now.epochSecond / 60)
    val from = choice.range.from(to, earliest(file.accounts + file.items))
    val rows = remember(file, choice.filter, choice.sort) { file.items.filtered(choice.filter).sorted(choice.sort, to) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Text(snapshotHeader(file, now, zone) ?: "History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                (if (h.notShared) NOT_SHARED else h.notice)?.let {
                    Text("$it Showing the last good copy.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                HRange.entries.forEach { r -> FilterChip(choice.range == r, { onChoice(choice.copy(range = r)) }, { Text(r.label) }) }
            }
        }
        file.accounts.inPlatformOrder { it.platform }.flatMap { accountMetrics(it) }.forEach { (e, metric, label) ->
            item(key = "${e.key}/$metric") { AccountCard(e, metric, label, choice.range, from, to, zone) }
        }
        item { SectionTitle("Posts and videos") }
        item {
            FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                HFilter.entries.forEach { f -> FilterChip(choice.filter == f, { onChoice(choice.copy(filter = f)) }, { Text(f.label) }) }
            }
        }
        item {
            FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Sort", style = MaterialTheme.typography.labelLarge)
                HSort.entries.forEach { s -> FilterChip(choice.sort == s, { onChoice(choice.copy(sort = s)) }, { Text(s.label) }) }
            }
        }
        if (rows.isEmpty()) item { CenterNote("Nothing tracked yet", "Tracked posts appear here.", Icons.Default.Info) }
        items(rows, key = { it.key }) { e -> HistoryRow(e, from, to, zone) { onOpen(e) } }
    }
}

@Composable
private fun HistoryEmpty(h: HistoryState) {
    if (!h.loaded && !h.notShared) {
        Column(Modifier.fillMaxSize().padding(16.dp)) { SkeletonCards(5, 90.dp) }
        return
    }
    Column(Modifier.fillMaxSize().padding(32.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(80.dp))
        Text(if (h.notShared) "No history yet" else "History", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(when {
            h.notShared -> NOT_SHARED
            !h.loaded -> "Loading…"
            else -> (h.notice ?: "The history file is empty or not valid yet.") + "\nPull down to refresh, or check the link in Settings."
        }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

private data class AccountMetric(val entry: Entry, val metric: String, val label: String)

private fun accountMetrics(e: Entry): List<AccountMetric> {
    val name = when (e.platform) { "instagram" -> "Instagram"; "youtube" -> "YouTube"; else -> e.platform.replaceFirstChar { it.uppercase() } }
    val wanted = when (e.kind) {
        "account" -> listOf("followers_count" to "followers")
        "channel" -> listOf("subscribers" to "subscribers", "views" to "channel views")
        else -> emptyList()
    }
    return wanted.filter { (m, _) -> e.num(m) != null || e.series[m].orEmpty().isNotEmpty() }.map { (m, w) -> AccountMetric(e, m, "$name $w") }
}

@Composable
private fun AccountCard(e: Entry, metric: String, label: String, range: HRange, from: Long, to: Long, zone: ZoneId) {
    val pts = remember(e, metric) { e.points(metric) }
    val start = range.from(to, pts.firstOrNull()?.t)
    val change = pts.gain(start, to)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlatformIcon(e.platform, size = 22.dp, tint = platformTint(e.platform))
                Text(label.substringAfter(' '), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtInt(e.num(metric) ?: pts.lastOrNull()?.v), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(fmtGain(change)?.let { "$it ${rangeText(range)}" } ?: "– ${rangeText(range)}",
                        style = MaterialTheme.typography.labelMedium, color = deltaColor(change))
                }
            }
            TimeChart(listOf(TimeSeries(platformColor(e.platform), pts)), if (range == HRange.All) start else from, to, zone, height = 120.dp)
        }
    }
}

@Composable
private fun HistoryRow(e: Entry, from: Long, to: Long, zone: ZoneId, onClick: () -> Unit) {
    val pts = remember(e) { e.points("views") }
    val gain = e.gain24(to)
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.align(Alignment.Top).padding(top = 2.dp)) { PlatformIcon(e.platform, size = 22.dp, tint = platformTint(e.platform)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(e.firstLine, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(e.typeLabel, fmtPublished(e.published, zone)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${compact(e.num("views"))} views", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("${fmtGain(gain) ?: "–"} in 24 h", style = MaterialTheme.typography.bodySmall, color = deltaColor(gain))
                }
            }
            Sparkline(pts, from, to, platformColor(e.platform), Modifier.width(72.dp).height(40.dp))
        }
    }
}

// ---------- detail ----------

private val detailMetrics = listOf("views" to "Views", "reach" to "Reach", "likes" to "Likes", "comments" to "Comments", "shares" to "Shares", "saved" to "Saves")

@Composable
fun DetailScreen(e: Entry, range: HRange, to: Long, zone: ZoneId) {
    val open = openUrl()
    val available = detailMetrics.filter { (k, _) -> e.series[k].orEmpty().isNotEmpty() }
    var metric by rememberSaveable { mutableStateOf(available.firstOrNull()?.first ?: "views") }
    val pts = remember(e, metric) { e.points(metric) }
    val from = range.from(to, pts.firstOrNull()?.t)
    val color = platformColor(e.platform)
    val barFrom = maxOf(from, to - 168 * 60)
    val bars = remember(pts, barFrom, to, zone) { pts.hourlyGain(barFrom, to, zone) }
    val peak = bars.peak()
    val label = detailMetrics.firstOrNull { it.first == metric }?.second ?: "Views"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(e.firstLine, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlatformIcon(e.platform, size = 22.dp, tint = platformTint(e.platform))
            Text(listOfNotNull(e.typeLabel, fmtPublished(e.published, zone)).joinToString(" · "),
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton({ open(e.url) }, enabled = !e.url.isNullOrBlank()) { Text("Open") }
        }
        if (available.size > 1) {
            FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                available.forEach { (k, l) -> FilterChip(metric == k, { metric = k }, { Text(l) }) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val g = pts.gain(from, to)
                Text("$label · total, ${if (range == HRange.All) "all time" else "last ${range.label}"}", style = MaterialTheme.typography.titleSmall)
                Text("${fmtGain(g) ?: "–"} ${rangeText(range)}", style = MaterialTheme.typography.labelMedium, color = deltaColor(g))
                TimeChart(listOf(TimeSeries(color, pts)), from, to, zone)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("$label gained per hour" + if (barFrom > from) " (last 7 d)" else "", style = MaterialTheme.typography.titleSmall)
                if (bars.isEmpty()) Text("Not enough readings in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    HourBars(bars, peak, barFrom, to, zone, color.copy(alpha = 0.55f), color)
                    Text(peak?.let { peakLabel(it, zone) } ?: "No gain in this period.", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        SectionTitle("Latest numbers")
        val cells = listOfNotNull(
            e.num("views")?.let { "Views" to fmtInt(it) }, e.num("reach")?.let { "Reach" to fmtInt(it) },
            e.num("likes")?.let { "Likes" to fmtInt(it) }, e.num("comments")?.let { "Comments" to fmtInt(it) },
            e.num("shares")?.let { "Shares" to fmtInt(it) }, e.num("saved")?.let { "Saves" to fmtInt(it) },
            e.num("reposts")?.let { "Reposts" to fmtInt(it) }, e.num("ig_reels_avg_watch_time")?.let { "Avg watch" to fmtWatch(it) },
            e.num("reels_skip_rate")?.let { "Skip rate" to fmtPercent(it) }, e.num("follows")?.let { "Follows" to fmtInt(it) },
            e.num("profile_visits")?.let { "Profile visits" to fmtInt(it) },
            (e.latest["privacy"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.let { "Privacy" to it.content },
        )
        cells.chunked(3).forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                r.forEach { (l, v) ->
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer)) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(l, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Text(v, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
                repeat(3 - r.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text("First tracked: ${e.firstTracked?.let { fmtDateTime(it, zone) } ?: "–"}", style = MaterialTheme.typography.bodySmall, color = muted)
        Text("Last updated: ${(e.last ?: e.series.keys.mapNotNull { e.points(it).lastOrNull()?.t }.maxOrNull())?.let { fmtDateTime(it, zone) } ?: "–"}",
            style = MaterialTheme.typography.bodySmall, color = muted)
    }
}
