@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.CommentsModel
import de.neuperti.studiostats.vm.CommentsState
import java.time.Instant

/** Author line: name (or "@handle" once) and, only when it adds something, the @handle as a subtitle. */
@Composable
internal fun AuthorText(name: String?, handle: String?, modifier: Modifier = Modifier, fallback: String = "Unknown") {
    val a = authorLine(name, handle, fallback)
    Column(modifier) {
        Text(a.primary, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        a.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    }
}

/**
 * One comment, readable: a centred column (at most 620 dp), header, body, a compact action row and the replies below as right-aligned bubbles.
 * [composer] is the reply editor (null = none open).
 */
@Composable
fun CommentDetail(
    c: Comment, replies: List<Comment>, out: OutboxItem?, now: Instant,
    onOpenPost: () -> Unit, onReply: () -> Unit, onAnswered: () -> Unit, onOpen: () -> Unit, onHide: () -> Unit, onLike: () -> Unit, onOpenToLike: () -> Unit, onRetry: (OutboxItem) -> Unit,
    modifier: Modifier = Modifier, composer: (@Composable () -> Unit)? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlatformIcon(c.platform, size = 26.dp, tint = platformTint(c.platform))
                AuthorText(c.authorName, c.authorHandle, Modifier.weight(1f, fill = false))
                Text(relativeTime(c.createdAt, now), style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
                Spacer(Modifier.weight(1f))
                when {
                    c.authorIsMe -> SmallPill("You", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    c.answered -> SmallPill("Answered", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Text(c.text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), color = MaterialTheme.colorScheme.onSurface)
            val post = c.postTitle?.takeIf { it.isNotBlank() }
            if (post != null) Text("on $post", Modifier.then(if (c.postUrl.isNullOrBlank()) Modifier else Modifier.clickable(onClick = onOpenPost)),
                style = MaterialTheme.typography.bodyMedium, color = if (c.postUrl.isNullOrBlank()) muted else MaterialTheme.colorScheme.primary,
                textDecoration = if (c.postUrl.isNullOrBlank()) null else TextDecoration.Underline)
            if (c.hiddenInApp) Text("Hidden", style = MaterialTheme.typography.labelMedium, color = muted)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val pad = PaddingValues(horizontal = 8.dp)
                if (!c.authorIsMe) TextButton(onReply, contentPadding = pad) { Icon(Icons.AutoMirrored.Filled.Reply, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Reply") }
                if (!c.answered && !c.authorIsMe) TextButton(onAnswered, contentPadding = pad) { Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Mark answered") }
                TextButton(onOpen, contentPadding = pad) { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Open") }
                TextButton(onHide, contentPadding = pad) { Icon(if (c.hiddenInApp) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(if (c.hiddenInApp) "Unhide" else "Hide") }
                Spacer(Modifier.weight(1f))
                if (c.likeCount > 0) Text(compactCount(c.likeCount.toLong()), style = MaterialTheme.typography.labelLarge, color = muted)
                LikeButton(c, onLike, onOpenToLike)
            }
            // my replies, right-aligned bubbles (replies that came back from the platform, then the one still in the outbox)
            replies.forEach { r -> Bubble(r.text, relativeTime(r.createdAt, now)) }
            if (out != null) {
                if (out.status == "sent" && replies.any { it.text.trim() == out.text.trim() }) Unit
                else if (out.status == "sent") Bubble(out.text, "Sent")
                else ReplyStatus(out, onRetry)
            }
            composer?.invoke()
        }
    }
}

@Composable
private fun Bubble(text: String, caption: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large.copy(bottomEnd = androidx.compose.foundation.shape.CornerSize(4.dp)), modifier = Modifier.widthIn(max = 520.dp)) {
            Text(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The route "comment:ID": looks the comment up in the list; reply editor inline (growing, with the 2200-character counter). */
@Composable
fun CommentDetailScreen(s: CommentsState, model: CommentsModel, id: Long, now: Instant, onClose: () -> Unit) {
    val c = s.comments.firstOrNull { it.id == id }
    if (c == null) { CenterNote(if (s.loaded) "Comment not found" else "Loading…", icon = Icons.Default.FavoriteBorder); return }
    val open = openUrl(); val openToLike = openUrl(preferYoutubeApp = true)
    val replies = s.comments.filter { it.authorIsMe && it.id != c.id && it.parentPlatformCommentId != null && it.parentPlatformCommentId == c.platformCommentId && it.platform == c.platform }
    CommentDetail(c, replies, s.outbox[c.id], now,
        onOpenPost = { open(c.postUrl) }, onReply = { model.openReply(c) }, onAnswered = { model.markAnswered(c); onClose() },
        onOpen = { open(commentOpenUrl(c)) }, onHide = { if (c.hiddenInApp) model.unhide(c) else model.hide(c) }, onLike = { model.toggleLike(c) },
        onOpenToLike = { openToLike(commentOpenUrl(c)); model.postMessage(openToLikeMessage(platformLabel(c.platform))) }, onRetry = { model.retry(it) },
        composer = s.reply?.takeIf { it.commentId == c.id }?.let { d -> { ReplySheetContent(c, d, model, showQuote = false) } })
}
