package de.neuperti.studiostats.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.neuperti.studiostats.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

const val MAX_REPLY = 2200

/** A reply being written. [key] is the Idempotency-Key: made when the sheet opens, reused for every retry of this draft. */
data class ReplyDraft(val commentId: Long, val key: String, val text: String = "", val sending: Boolean = false, val error: String? = null)

data class CommentsState(
    val hasKey: Boolean = false,
    val comments: List<Comment> = emptyList(),
    val outbox: Map<Long, OutboxItem> = emptyMap(),     // newest reply per comment id
    val platform: String? = null,
    val unansweredOnly: Boolean = true,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val unansweredCount: Int? = null,
    val reply: ReplyDraft? = null,
    val message: String? = null,
    val liking: Set<Long> = emptySet(),        // like requests in flight (taps are ignored meanwhile)
    val failedSeen: Set<Long> = emptySet(),    // failed likes whose error was shown once: the next tap retries
    val selection: Set<Long> = emptySet(),     // multi-select (long press), Signal-style bottom bar
) {
    val selected get() = comments.filter { it.id in selection }
    val platforms get() = comments.map { it.platform }.distinct().sorted()
    val visible get() = comments.filter { platform == null || it.platform == platform }
    val replyTarget get() = reply?.let { r -> comments.firstOrNull { it.id == r.commentId } }
}

class CommentsModel(private val api: ApiClient, private val scope: CoroutineScope, private val pollMs: Long = 20_000, private val newKey: () -> String = { UUID.randomUUID().toString() }) {
    private val _state = MutableStateFlow(CommentsState())
    val state: StateFlow<CommentsState> = _state

    /** Tests inject ready-made state (no network). */
    internal fun preset(s: CommentsState) { _state.value = s }

    private var visible = false
    private var poller: Job? = null

    fun onConfig(hasKey: Boolean) {
        if (!hasKey) _state.update { CommentsState(hasKey = false) }
        else { _state.update { it.copy(hasKey = true) }; refresh() }
    }

    fun refresh() { scope.launch { load() } }

    suspend fun load() {
        val s = _state.value
        if (!s.hasKey) return
        _state.update { it.copy(loading = true) }
        try {
            val list = api.comments(s.unansweredOnly).items
            val count = runCatching { api.overview().unansweredComments }.getOrNull() ?: if (s.unansweredOnly) list.size else s.unansweredCount
            _state.update { it.copy(comments = list, unansweredCount = count, error = null, loaded = true, platform = it.platform?.takeIf { p -> list.any { c -> c.platform == p } }) }
            loadOutbox()
        } catch (e: ApiException) {
            _state.update { it.copy(error = e.message, loaded = true) }
        }
        _state.update { it.copy(loading = false) }
    }

    private suspend fun loadOutbox() {
        try {
            val items = api.outbox()
            _state.update { it.copy(outbox = items.filter { o -> o.status != "cancelled" }.groupBy { o -> o.commentId }.mapValues { (_, v) -> v.maxBy { o -> o.id } }) }
        } catch (e: ApiException) {
            _state.update { it.copy(error = e.message) }
        }
        ensurePolling()
    }

    fun setUnansweredOnly(v: Boolean) { _state.update { it.copy(unansweredOnly = v) }; refresh() }
    fun setPlatform(p: String?) = _state.update { it.copy(platform = p) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    // ---- polling the outbox while the tab is visible and something is in flight ----

    fun setVisible(v: Boolean) { visible = v; if (v) ensurePolling() }

    private fun ensurePolling() {
        if (!visible || poller?.isActive == true || _state.value.outbox.values.none { it.inFlight }) return
        poller = scope.launch {
            while (visible && _state.value.outbox.values.any { it.inFlight }) {
                delay(pollMs)
                if (!visible) break
                try {
                    val items = api.outbox()
                    _state.update { it.copy(outbox = it.outbox + items.filter { o -> o.status != "cancelled" }.groupBy { o -> o.commentId }.mapValues { (_, v) -> v.maxBy { o -> o.id } }) }
                } catch (_: ApiException) { /* stay quiet, try again */ }
            }
        }
    }

    // ---- reply ----

    fun openReply(c: Comment) = _state.update { it.copy(reply = ReplyDraft(c.id, newKey())) }
    fun closeReply() = _state.update { it.copy(reply = null) }
    fun setReplyText(t: String) = _state.update { s -> s.copy(reply = s.reply?.copy(text = t.take(MAX_REPLY + 100), error = null)) }

    fun sendReply() { scope.launch { send() } }

    /** Queues the reply with the draft's own key, so sending the same draft twice (retry after a timeout) never creates two replies. */
    suspend fun send(): Boolean {
        val d = _state.value.reply ?: return false
        val text = d.text.trim()
        if (text.isEmpty() || text.length > MAX_REPLY || d.sending) return false
        _state.update { it.copy(reply = d.copy(sending = true, error = null)) }
        return try {
            val item = api.reply(d.commentId, text, d.key)
            _state.update { it.copy(reply = null, outbox = it.outbox + (item.commentId to item), message = "Reply queued") }
            ensurePolling()
            true
        } catch (e: ApiException) {
            _state.update { s -> s.copy(reply = s.reply?.copy(sending = false, error = e.message)) }
            false
        }
    }

    fun retry(o: OutboxItem) {
        scope.launch {
            try {
                val item = api.retryOutbox(o.id)
                _state.update { it.copy(outbox = it.outbox + (item.commentId to item)) }
                ensurePolling()
            } catch (e: ApiException) {
                _state.update { it.copy(message = e.message) }
            }
        }
    }

    // ---- likes ----

    fun postMessage(m: String) = _state.update { it.copy(message = m) }

    /**
     * Heart tap. Optimistic: my_like flips (and the count follows) at once, the server answer replaces the like fields,
     * an error rolls them back. Only like fields are ever touched: never `answered`, `hiddenInApp`, and the item stays in the list.
     * A failed like first shows its error; the next tap sends it again.
     */
    fun toggleLike(c: Comment) {
        val cur = _state.value.comments.firstOrNull { it.id == c.id } ?: return
        if (!cur.canLike || cur.id in _state.value.liking) return
        val failed = cur.likeSync == "failed"
        if (failed && cur.id !in _state.value.failedSeen) {
            _state.update { it.copy(message = cur.likeError?.takeIf { e -> e.isNotBlank() } ?: "Like failed", failedSeen = it.failedSeen + cur.id) }
            return
        }
        val target = if (failed) cur.myLike else !cur.myLike
        val count = (cur.likeCount + if (target == cur.myLike) 0 else if (target) 1 else -1).coerceAtLeast(0)
        fun patch(f: (Comment) -> Comment) = _state.update { s -> s.copy(comments = s.comments.map { if (it.id == cur.id) f(it) else it }) }
        patch { it.copy(myLike = target, likeCount = count, likeSync = "synced", likeError = null) }
        _state.update { it.copy(liking = it.liking + cur.id, failedSeen = it.failedSeen - cur.id) }
        scope.launch {
            try {
                val r = api.likeComment(cur.id, target)
                patch { it.copy(canLike = r.canLike, myLike = r.myLike, likeCount = r.likeCount, likeSync = r.likeSync, likeError = r.likeError) }
            } catch (e: ApiException) {
                patch { it.copy(canLike = if (e.code == "like_not_supported") false else cur.canLike, myLike = cur.myLike, likeCount = cur.likeCount, likeSync = cur.likeSync, likeError = cur.likeError) }
                _state.update { it.copy(message = e.message) }
            }
            _state.update { it.copy(liking = it.liking - cur.id) }
        }
    }

    // ---- multi-select ----
    fun toggleSelect(id: Long) = _state.update { it.copy(selection = if (id in it.selection) it.selection - id else it.selection + id) }
    fun exitSelection() = _state.update { it.copy(selection = emptySet()) }
    fun selectAll() = _state.update { s -> s.copy(selection = s.selection + s.visible.map { it.id }) }

    /** Mark answered / hide / unhide for every selected comment: shown at once, then sent one by one; on an error the list is reloaded. */
    fun markSelected(answered: Boolean? = null, hidden: Boolean? = null) {
        val sel = _state.value.selected
        _state.update { it.copy(selection = emptySet()) }
        if (sel.isEmpty()) return
        val ids = sel.map { it.id }.toSet()
        val gone = _state.value.unansweredOnly && (answered == true || hidden == true)
        _state.update { s ->
            s.copy(
                comments = if (gone) s.comments.filter { it.id !in ids } else s.comments.map { if (it.id in ids) it.copy(answered = answered ?: it.answered, hiddenInApp = hidden ?: it.hiddenInApp) else it },
                unansweredCount = if (gone) s.unansweredCount?.minus(sel.count { !it.answered && !it.hiddenInApp })?.coerceAtLeast(0) else s.unansweredCount,
            )
        }
        scope.launch {
            var failed = 0
            for (c in sel) try { api.markComment(c.id, answered, hidden) } catch (e: ApiException) { failed++ }
            if (failed > 0) { _state.update { it.copy(message = "$failed of ${sel.size} not saved") }; load() }
        }
    }

    /** Likes every selected comment that can be liked and is not liked yet. */
    fun likeSelected() {
        val sel = _state.value.selected.filter { it.canLike && !it.myLike }
        _state.update { it.copy(selection = emptySet()) }
        sel.forEach { toggleLike(it) }
    }

    // ---- mark answered / hide ----

    fun markAnswered(c: Comment) = mark(c, answered = true)
    fun hide(c: Comment) = mark(c, hidden = true)
    fun unhide(c: Comment) = mark(c, hidden = false)

    private fun mark(c: Comment, answered: Boolean? = null, hidden: Boolean? = null) {
        val before = _state.value
        val gone = _state.value.unansweredOnly && (answered == true || hidden == true)
        _state.update { s ->
            s.copy(
                comments = if (gone) s.comments.filter { it.id != c.id } else s.comments.map { if (it.id == c.id) it.copy(answered = answered ?: it.answered, hiddenInApp = hidden ?: it.hiddenInApp) else it },
                unansweredCount = if (gone) s.unansweredCount?.minus(1)?.coerceAtLeast(0) else s.unansweredCount,
            )
        }
        scope.launch {
            try {
                api.markComment(c.id, answered, hidden)
            } catch (e: ApiException) {
                _state.update { it.copy(comments = before.comments, unansweredCount = before.unansweredCount, message = e.message) }
            }
        }
    }
}

class CommentsViewModel(app: Application) : AndroidViewModel(app) {
    val model: CommentsModel

    init {
        val g = Graph.get(app)
        model = CommentsModel(g.api, viewModelScope)
        viewModelScope.launch {
            g.settings.version.collect { model.onConfig(g.settings.apiKey() != null) }
        }
    }
}
