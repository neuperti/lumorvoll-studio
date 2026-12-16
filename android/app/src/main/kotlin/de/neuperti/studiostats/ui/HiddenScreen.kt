@file:OptIn(ExperimentalMaterial3Api::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.ContentModel
import de.neuperti.studiostats.vm.ContentState
import de.neuperti.studiostats.vm.hiddenKeysOf

/** Settings > Hidden items: everything hidden from the statistics, with multi-select Unhide. [dashboard] only supplies titles for the urls hidden on this phone. */
@Composable
fun HiddenItemsScreen(s: ContentState, model: ContentModel, dashboard: Dashboard?) {
    LaunchedEffect(Unit) { if (!s.hidden.loaded) model.loadHidden() }
    DisposableEffect(Unit) { onDispose { model.resetHidden() } }
    val h = s.hidden
    val keys = remember(h.content, h.posts, s.hiddenUrls) { hiddenKeysOf(h, s.hiddenUrls) }
    val posts = remember(h.posts) { h.posts.associateBy { "p:${it.id}" } }
    val items = remember(h.content) { h.content.associateBy { "c:${it.id}" } }
    val titles = remember(dashboard) { dashboard?.posts.orEmpty().filter { !it.url.isNullOrBlank() }.associate { normUrl(it.url!!) to it } }
    PullToRefreshBox(h.loading, model::loadHidden, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Hidden items are left out of the statistics. Select items and tap the eye to bring them back.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            h.error?.let { item { ErrorLine(it) } }
            if (keys.isEmpty()) item {
                if (!h.loaded) SkeletonCards(3) else CenterNote("Nothing hidden", "Long-press a post or content item and tap the eye-off icon to hide it from the statistics.", SelectionIcons.EyeOff)
            }
            items(keys, key = { it }) { k ->
                val selected = k in h.selection
                Card(Modifier.fillMaxWidth().selectableRow(h.selection.active, null) { model.toggleHidden(k) }, colors = selectableCardColors(selected)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SelectedCheck(selected)
                        when {
                            k.startsWith("c:") -> items[k]?.let { c ->
                                HiddenRow(null, c.title, "Content · ${ContentKind.of(c.kind).label}" + if (c.postsCount > 0) " · ${c.postsCount} post${if (c.postsCount == 1) "" else "s"}" else "")
                            }
                            k.startsWith("p:") -> posts[k]?.let { p ->
                                HiddenRow(p.platform, p.title?.lineSequence()?.firstOrNull { it.isNotBlank() } ?: p.url ?: "(untitled)",
                                    listOfNotNull("Post", platformLabel(p.platform), p.publishedAt?.take(10)).joinToString(" · "))
                            }
                            else -> {
                                val url = k.drop(2)
                                val post = titles[normUrl(url)]
                                HiddenRow(post?.platform, post?.firstLine ?: url, listOfNotNull("Hidden on this phone", post?.platform?.let(::platformLabel)).joinToString(" · "))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.HiddenRow(platform: String?, title: String, sub: String) {
    if (platform != null) PlatformIcon(platform, size = 22.dp, tint = platformTint(platform))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
