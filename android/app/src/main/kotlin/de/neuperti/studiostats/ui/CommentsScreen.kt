@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.filled.Email
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import java.time.Instant

const val WORKER_NOTE = "Sent by the Mac Mini, usually within a few minutes."

fun routeIsWorker(platform: String) = platform != "instagram"

@Composable
fun CommentsScreen(s: CommentsState, model: CommentsModel, now: Instant, onOpenSettings: () -> Unit, onOpenDetail: (Comment) -> Unit = {}) {
    if (!s.hasKey) {
        ConnectCard("Comments, replies and the outbox come from your server. It needs your server's app key.", onOpenSettings)
        return
    }
    val open = openUrl()
    val openToLike = openUrl(preferYoutubeApp = true)
    // platforms are swipeable tabs like the Stats sub-tabs; a fixed order, so tabs never jump when a platform runs out of comments
    val pages: List<String?> = remember(s.platforms) { listOf<String?>(null) + (COMMENT_PLATFORMS + s.platforms.filter { it !in COMMENT_PLATFORMS }).inPlatformOrder() }
    val pager = rememberPagerState(initialPage = pages.indexOf(s.platform).coerceAtLeast(0)) { pages.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager, pages) { snapshotFlow { pager.settledPage }.collect { model.setPlatform(pages.getOrNull(it)) } }
    LaunchedEffect(s.platform) { pages.indexOf(s.platform).let { if (it >= 0 && pager.settledPage != it && !pager.isScrollInProgress) pager.animateScrollToPage(it) } }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(pager.currentPage.coerceIn(0, pages.size - 1), edgePadding = 8.dp) {
            pages.forEachIndexed { i, p ->
                val n = s.comments.count { p == null || it.platform == p }
                Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } },
                    text = { Text((if (p == null) "All" else platformLabel(p)) + if (n > 0) " $n" else "", maxLines = 1) },
                    icon = { if (p == null) Icon(Icons.Default.Email, null, Modifier.size(22.dp)) else PlatformIcon(p, size = 22.dp, tint = platformTint(p), describe = false) })
            }
        }
        FlowRow(Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            FilterChip(s.unansweredOnly, { model.setUnansweredOnly(true) }, { Text("Unanswered") })
            FilterChip(!s.unansweredOnly, { model.setUnansweredOnly(false) }, { Text("All comments") })
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { pages[it] ?: "all" }) { page ->
            val pf = pages[page]
            val list = remember(s.comments, pf) { s.comments.filter { pf == null || it.platform == pf } }
            PullToRefreshBox(s.loading, model::refresh, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    s.error?.let { item { ErrorLine(it) } }
                    if (list.isEmpty()) item {
                        when {
                            !s.loaded -> SkeletonCards(4, 110.dp)
                            s.unansweredOnly -> CenterNote("All caught up", if (pf == null) "No unanswered comments." else "No unanswered comments on ${platformLabel(pf)}.", Icons.Default.CheckCircle)
                            else -> CenterNote("No comments yet", "Comments from your platforms show up here.", Icons.Default.FavoriteBorder)
                        }
                    }
                    items(list, key = { it.id }) { c ->
                        CommentCard(c, s.outbox[c.id], now, open, c.id in s.selection, s.selection.isNotEmpty(), { model.toggleSelect(c.id) }, onReply = { model.openReply(c) }, onRetry = { model.retry(it) },
                            onAnswered = { model.markAnswered(c) }, onHide = { if (c.hiddenInApp) model.unhide(c) else model.hide(c) },
                            onLike = { model.toggleLike(c) }, onOpenDetail = { onOpenDetail(c) },
                            onOpenToLike = { openToLike(commentOpenUrl(c)); model.postMessage(openToLikeMessage(platformLabel(c.platform))) })
                    }
                }
            }
        }
    }
}

/** Platforms whose comments reach the app (fixed tab order). */
val COMMENT_PLATFORMS = listOf("instagram", "youtube", "linkedin", "mastodon", "peertube", "pixelfed")

@Composable
private fun CommentCard(c: Comment, out: OutboxItem?, now: Instant, open: (String?) -> Unit, selected: Boolean, selecting: Boolean, onToggle: () -> Unit, onReply: () -> Unit, onRetry: (OutboxItem) -> Unit, onAnswered: () -> Unit, onHide: () -> Unit, onLike: () -> Unit, onOpenToLike: () -> Unit, onOpenDetail: () -> Unit = {}) {
    var expanded by rememberSaveable(c.id) { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth().selectableRow(selecting, null, onToggle), colors = selectableCardColors(selected)) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.padding(end = 8.dp).heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectedCheck(selected)
                PlatformIcon(c.platform, size = 20.dp, tint = platformTint(c.platform))
                Row(Modifier.weight(1f).selectableRow(selecting, onOpenDetail, onToggle), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val a = authorLine(c.authorName, c.authorHandle)
                    Text(a.primary, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    a.subtitle?.let { Text(it, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Text(relativeTime(c.createdAt, now), style = MaterialTheme.typography.labelMedium, color = muted)
            }
            Text(c.text, Modifier.padding(end = 8.dp).selectableRow(selecting, { expanded = !expanded }, onToggle), style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
            Text(c.postTitle?.ifBlank { null } ?: "(post)", Modifier.padding(end = 8.dp).selectableRow(selecting, if (c.postUrl.isNullOrBlank()) null else ({ open(c.postUrl) }), onToggle),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.hiddenInApp) Text("Hidden", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = muted)
            else if (c.answered && out == null) Text("Answered", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = muted)
            out?.let { Box(Modifier.padding(end = 8.dp)) { ReplyStatus(it, onRetry) } }
            // stays in place while selecting (faded, inactive), so cards keep their height
            Row(Modifier.alpha(if (selecting) 0.38f else 1f), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onReply, enabled = !c.authorIsMe && !selecting, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Reply") }
                if (!c.answered) TextButton(onAnswered, enabled = !selecting, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Mark answered") }
                TextButton(onHide, enabled = !selecting, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (c.hiddenInApp) "Unhide" else "Hide") }
                Spacer(Modifier.weight(1f))
                if (c.likeCount > 0) Text(compactCount(c.likeCount.toLong()), style = MaterialTheme.typography.labelLarge, color = muted)
                LikeButton(c, if (selecting) onToggle else onLike, if (selecting) onToggle else onOpenToLike)
            }
        }
    }
}

private val LikeRose = Color(0xFFE0245E)

/**
 * The heart of a comment. Filled when I liked it, bounces and gives a tick of haptic feedback when it changes, a thin ring while the
 * server is still sending the like ("pending"), error-tinted when it failed. On platforms without a like API it is an outline heart
 * that opens the comment on the platform instead. Liking never touches the answered state.
 */
@Composable
fun LikeButton(c: Comment, onLike: () -> Unit, onOpenToLike: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val failed = c.canLike && c.likeSync == "failed"
    val pending = c.canLike && c.likeSync == "pending"
    val scale = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(c.myLike) {
        if (first) { first = false; return@LaunchedEffect }
        scale.snapTo(0.7f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium))
    }
    val tint = when {
        failed -> MaterialTheme.colorScheme.error
        !c.canLike -> MaterialTheme.colorScheme.onSurfaceVariant
        c.myLike -> if (dark) Color(0xFFFF6B93) else LikeRose
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val desc = when {
        !c.canLike -> "Open in ${platformLabel(c.platform)} to like"
        failed -> "Like failed, tap for details"
        pending -> if (c.myLike) "Liked, sending" else "Unliked, sending"
        c.myLike -> "Liked, tap to unlike"
        else -> "Like"
    }
    IconButton({
        if (c.canLike) { haptic.performHapticFeedback(if (c.myLike) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); onLike() }
        else { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); onOpenToLike() }
    }, modifier.semantics { contentDescription = desc }) {
        Box(Modifier.size(32.dp).then(if (failed) Modifier.background(MaterialTheme.colorScheme.errorContainer, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            if (pending) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 2.dp, color = tint.copy(alpha = 0.8f), trackColor = tint.copy(alpha = 0.2f))
            Icon(if (c.canLike && c.myLike) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, Modifier.size(20.dp).scale(scale.value), tint = tint)
        }
    }
}

/** Queued / Sending / Sent / Failed (with retry) for the reply to a comment. */
@Composable
fun ReplyStatus(o: OutboxItem, onRetry: (OutboxItem) -> Unit) {
    val failed = o.status == "failed"
    val (label, bg, fg) = when (o.status) {
        "queued" -> Triple("Queued", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        "sending" -> Triple("Sending", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        "sent" -> Triple("Sent", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        else -> Triple("Failed", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
    }
    Surface(color = bg, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = fg)
                Text(o.text, style = MaterialTheme.typography.bodySmall, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (failed && !o.lastError.isNullOrBlank()) Text(o.lastError, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!failed && o.route == "worker" && o.status != "sent") Text(WORKER_NOTE, style = MaterialTheme.typography.labelSmall, color = fg)
            }
            if (failed) TextButton({ onRetry(o) }) { Text("Retry") }
        }
    }
}

// ---------- reply sheet ----------

/** Content of the reply bottom sheet. [model] gets text changes and Send. */
@Composable
fun ReplySheetContent(c: Comment, d: ReplyDraft, model: CommentsModel, showQuote: Boolean = true) {
    val over = d.text.trim().length > MAX_REPLY
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Reply to ${authorLine(c.authorName, c.authorHandle, "comment").primary}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (showQuote) Text(c.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        OutlinedTextField(d.text, model::setReplyText, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8, label = { Text("Your reply") },
            isError = over, enabled = !d.sending, keyboardOptions = KeyboardOptions(autoCorrectEnabled = true),
            supportingText = { Text("${d.text.trim().length} / $MAX_REPLY", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) })
        if (routeIsWorker(c.platform)) Text(WORKER_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.error?.let { ErrorLine(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(model::closeReply, enabled = !d.sending) { Text("Cancel") }
            Button(model::sendReply, enabled = !d.sending && d.text.isNotBlank() && !over) { Text(if (d.sending) "Sending…" else if (d.error != null) "Retry" else "Send") }
        }
    }
}

@Composable
fun ReplySheet(s: CommentsState, model: CommentsModel, inline: Boolean, modifier: Modifier = Modifier) {
    val d = s.reply ?: return
    val c = s.replyTarget ?: return
    if (inline) Surface(modifier, tonalElevation = 3.dp, shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.ZeroCornerSize, bottomEnd = androidx.compose.foundation.shape.ZeroCornerSize)) { ReplySheetContent(c, d, model) }
    else ModalBottomSheet(onDismissRequest = model::closeReply, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { ReplySheetContent(c, d, model) }
}
