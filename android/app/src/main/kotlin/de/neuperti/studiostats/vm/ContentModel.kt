package de.neuperti.studiostats.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.neuperti.studiostats.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The "Link a post" picker: posts to choose from (GET /posts), filtered by the search text in the UI. */
data class LinkDialog(val loading: Boolean = true, val posts: List<ApiPost> = emptyList(), val error: String? = null)

data class DetailState(
    val id: Long = 0,
    val range: String = "7d",
    val data: ContentDetail? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val link: LinkDialog? = null,
    val busy: Boolean = false,
    val selection: Selection<Long> = Selection(),
)

enum class HideKind { Content, Posts, Urls }

/** What was just hidden: drives the "N hidden" snackbar and its Undo. [seq] makes repeated identical hides distinct events. */
data class HideEvent(val kind: HideKind, val ids: List<Long> = emptyList(), val urls: List<String> = emptyList(), val seq: Long = 0) {
    val count get() = ids.size + urls.size
}

/** The "Hidden items" screen. Keys of the selection: "c:ID" (content), "p:ID" (post), "u:URL" (hidden on this phone only). */
data class HiddenState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val content: List<ContentItem> = emptyList(),
    val posts: List<ApiPost> = emptyList(),
    val selection: Selection<String> = Selection(),
)

/** The History tab fed by the server: picked post, its readings for [range], chosen [metric]. */
data class ServerHistory(
    val selectedId: Long? = null,
    val range: String = "7d",
    val metric: HMetric = HMetric.Views,
    val query: String = "",
    val post: ApiPost? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** The Post detail screen's own server post: [post] carries the series for [range]. */
data class PostDetailState(
    val id: Long = 0,
    val range: String = "7d",
    val post: ApiPost? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

data class ContentState(
    val hasKey: Boolean = false,
    val rows: List<ContentRow> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val query: String = "",
    val sort: ContentSort = ContentSort.Newest,
    val singlePlatform: Boolean = false,                  // content filter: only items on exactly one platform
    val kind: ContentKind? = null,                        // content filter: one type (Short, Long video, ...), null = all
    val posts: List<ApiPost> = emptyList(),               // all non-hidden posts (History picker)
    val history: ServerHistory = ServerHistory(),
    val detail: DetailState = DetailState(),
    val postDetail: PostDetailState = PostDetailState(),
    val message: String? = null,
    val youtubeConnection: YoutubeConnection? = null,
    val selection: Selection<Long> = Selection(),          // content list
    val urlSelection: Selection<String> = Selection(),     // Nextcloud posts list
    val hiddenUrls: Set<String> = emptySet(),              // urls hidden on this phone (Nextcloud lists)
    val hideEvent: HideEvent? = null,
    val hidden: HiddenState = HiddenState(),
    val analyst: List<Analyst>? = null,                   // from the server (update 30); null = not there, use stats.json's
)

val CONTENT_RANGES = listOf("48h" to "48 h", "7d" to "7 d", "30d" to "30 d", "all" to "All")

class ContentModel(private val api: ApiClient, private val scope: CoroutineScope, private val urlStore: HiddenUrlStore = MemoryHiddenUrlStore()) {
    private val _state = MutableStateFlow(ContentState())
    val state: StateFlow<ContentState> = _state

    /** Overview chart in days or hours, keyed "day:28"; loading/failed keys are tracked so the chart can say so. */
    private val _series = MutableStateFlow<Map<String, SeriesLoad>>(emptyMap())
    val series: StateFlow<Map<String, SeriesLoad>> = _series

    /** Tests inject a ready-made chart series (no network). */
    internal fun presetSeries(bucket: String, days: Int, data: OverviewSeries) { _series.update { it + ("$bucket:$days" to SeriesLoad(data, at = System.currentTimeMillis())) } }

    fun loadSeries(bucket: String, days: Int, force: Boolean = false) {
        val key = "$bucket:$days"
        val cur = _series.value[key]
        if (!force && (cur?.loading == true || (cur?.data != null && System.currentTimeMillis() - cur.at < 5 * 60_000))) return
        _series.update { it + (key to (cur ?: SeriesLoad()).copy(loading = true, error = null)) }
        scope.launch {
            val r = runCatching { api.overviewSeries(bucket, days) }
            _series.update { m -> m + (key to SeriesLoad(r.getOrNull() ?: m[key]?.data, false, r.exceptionOrNull()?.message, System.currentTimeMillis())) }
        }
    }

    /** Tests inject ready-made state (no network). */
    internal fun preset(s: ContentState) { _state.value = s }

    private var content: List<ContentItem> = emptyList()
    private var posts: List<ApiPost> = emptyList()
    private var since: String? = null
    private var hideSeq = 0L
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()
    private fun bg(block: suspend () -> Unit) { jobs.removeAll { it.isCompleted }; jobs += scope.launch { block() } }
    /** Waits for everything started so far (tests). */
    internal suspend fun settle() { while (jobs.isNotEmpty()) jobs.removeAt(0).join() }

    /** Items hidden in this session, kept so Undo can bring them back at once. */
    private val stashContent = LinkedHashMap<Long, ContentItem>()
    private val stashPosts = LinkedHashMap<Long, ApiPost>()

    init {
        scope.launch { val u = urlStore.load(); _state.update { it.copy(hiddenUrls = it.hiddenUrls + u) } }
    }

    fun onConfig(hasKey: Boolean) {
        if (!hasKey) {
            content = emptyList(); posts = emptyList(); since = null
            _state.update { ContentState(hasKey = false, hiddenUrls = it.hiddenUrls) }
        } else {
            _state.update { it.copy(hasKey = true) }
            refresh()
        }
    }

    fun refresh() { bg { load() } }

    /** Content incrementally (since the last server time); posts fully, because their numbers change without the list changing. */
    suspend fun load() {
        if (!_state.value.hasKey) return
        _state.update { it.copy(loading = true) }
        try {
            val c = api.content(since)
            val p = api.posts()
            content = if (since == null) emptyList<ContentItem>().mergeContent(c.items) else content.mergeContent(c.items)   // merged-away and hidden items come back flagged and are dropped
            posts = p.items.filter { !it.hidden }
            since = c.serverTime ?: since
            val yt = try { api.overview().youtubeConnection } catch (e: ApiException) { null }   // banner only: best effort
            val an = try { api.analyst().takeIf { it.isNotEmpty() } } catch (e: ApiException) { null }   // fallback: stats.json
            val before = _state.value.history.selectedId
            _state.update { it.copy(rows = contentRows(content, posts), posts = posts, error = null, loaded = true, youtubeConnection = yt, analyst = an ?: it.analyst, selection = it.selection.retain(content.map { c -> c.id })) }
            ensureHistorySelection()
            val h = _state.value.history
            if (h.selectedId != before || (h.selectedId != null && h.post == null)) loadHistory()
        } catch (e: ApiException) {
            _state.update { it.copy(error = e.message, loaded = true) }
        }
        _state.update { it.copy(loading = false) }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun setSort(s: ContentSort) = _state.update { it.copy(sort = s) }
    fun setSinglePlatform(on: Boolean) = _state.update { it.copy(singlePlatform = on) }
    fun setKind(k: ContentKind?) = _state.update { it.copy(kind = k) }

    // ---- history (server series of one post) ----

    fun historySelect(id: Long) {
        _state.update { it.copy(history = it.history.copy(selectedId = id, post = null, error = null)) }
        bg { loadHistory() }
    }
    fun historySetRange(r: String) { _state.update { it.copy(history = it.history.copy(range = r)) }; bg { loadHistory() } }
    fun historySetMetric(m: HMetric) = _state.update { it.copy(history = it.history.copy(metric = m)) }
    fun historySetQuery(q: String) = _state.update { it.copy(history = it.history.copy(query = q)) }
    fun refreshHistory() { bg { loadHistory() } }

    /** Newest post if nothing (valid) is picked yet. */
    private fun ensureHistorySelection() {
        val h = _state.value.history
        if (h.selectedId != null && posts.any { it.id == h.selectedId }) return
        val first = posts.pickerList("").firstOrNull()
        _state.update { it.copy(history = it.history.copy(selectedId = first?.id, post = null)) }
    }

    suspend fun loadHistory() {
        if (!_state.value.hasKey) return
        val h = _state.value.history
        val id = h.selectedId ?: return
        _state.update { it.copy(history = it.history.copy(loading = true)) }
        try {
            val p = api.post(id, h.range)
            _state.update { s -> if (s.history.selectedId == id && s.history.range == h.range) s.copy(history = s.history.copy(post = p, error = null)) else s }
        } catch (e: ApiException) {
            _state.update { it.copy(history = it.history.copy(error = e.message)) }
        }
        _state.update { it.copy(history = it.history.copy(loading = false)) }
    }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    // ---- post detail (one post, its series) ----

    fun openPost(id: Long) {
        val p = _state.value.postDetail
        if (p.id == id && p.post != null) return
        _state.update { it.copy(postDetail = PostDetailState(id = id, range = it.postDetail.range, loading = true)) }
        bg { loadPost() }
    }

    fun setPostRange(r: String) { _state.update { it.copy(postDetail = it.postDetail.copy(range = r)) }; bg { loadPost() } }
    fun refreshPost() { bg { loadPost() } }

    suspend fun loadPost() {
        val d = _state.value.postDetail
        if (d.id == 0L || !_state.value.hasKey) { _state.update { it.copy(postDetail = it.postDetail.copy(loading = false)) }; return }
        _state.update { it.copy(postDetail = it.postDetail.copy(loading = true)) }
        try {
            val p = api.post(d.id, d.range)
            _state.update { s -> if (s.postDetail.id == d.id && s.postDetail.range == d.range) s.copy(postDetail = s.postDetail.copy(post = p, error = null)) else s }
        } catch (e: ApiException) {
            _state.update { it.copy(postDetail = it.postDetail.copy(error = e.message)) }
        }
        _state.update { it.copy(postDetail = it.postDetail.copy(loading = false)) }
    }

    // ---- detail ----

    fun openContent(id: Long) {
        if (_state.value.detail.id == id && _state.value.detail.data != null) return
        _state.update { it.copy(detail = DetailState(id = id, range = it.detail.range, loading = true)) }
        bg { loadDetail() }
    }

    fun closeContent() = _state.update { it.copy(detail = it.detail.copy(id = 0, data = null, link = null, selection = Selection())) }

    fun setRange(r: String) {
        _state.update { it.copy(detail = it.detail.copy(range = r)) }
        bg { loadDetail() }
    }

    fun refreshDetail() { bg { loadDetail() } }

    suspend fun loadDetail() {
        val d = _state.value.detail
        if (d.id == 0L) return
        _state.update { it.copy(detail = it.detail.copy(loading = true)) }
        try {
            val data = api.contentDetail(d.id, d.range).let { it.copy(posts = it.posts.filter { p -> !p.hidden }) }   // detail still returns hidden posts
            _state.update { s -> if (s.detail.id == d.id && s.detail.range == d.range) s.copy(detail = s.detail.copy(data = data, error = null)) else s }
        } catch (e: ApiException) {
            _state.update { it.copy(detail = it.detail.copy(error = e.message)) }
        }
        _state.update { it.copy(detail = it.detail.copy(loading = false)) }
    }

    // ---- selection ----

    private fun visibleContentIds(s: ContentState) = s.rows.filterSort(s.query, s.sort, s.singlePlatform, s.kind).map { it.item.id }

    fun toggleContent(id: Long) = _state.update { it.copy(selection = it.selection.toggle(id)) }
    fun selectAllContent() = _state.update { it.copy(selection = it.selection.selectAll(visibleContentIds(it))) }
    fun exitContentSelection() = _state.update { it.copy(selection = Selection()) }

    fun togglePost(id: Long) = _state.update { it.copy(detail = it.detail.copy(selection = it.detail.selection.toggle(id))) }
    fun selectAllPosts() = _state.update { it.copy(detail = it.detail.copy(selection = it.detail.selection.selectAll(it.detail.data?.posts?.map { p -> p.id }.orEmpty()))) }
    fun exitPostSelection() = _state.update { it.copy(detail = it.detail.copy(selection = Selection())) }

    fun toggleUrl(url: String) = _state.update { it.copy(urlSelection = it.urlSelection.toggle(url.trim())) }
    fun selectAllUrls(urls: Collection<String>) = _state.update { it.copy(urlSelection = it.urlSelection.selectAll(urls.map { u -> u.trim() })) }
    fun exitUrlSelection() = _state.update { it.copy(urlSelection = Selection()) }

    fun exitAllSelections() = _state.update {
        it.copy(selection = Selection(), urlSelection = Selection(), detail = it.detail.copy(selection = Selection()), hidden = it.hidden.copy(selection = Selection()))
    }

    // ---- hide / unhide ----

    private fun announce(kind: HideKind, ids: List<Long> = emptyList(), urls: List<String> = emptyList()) = HideEvent(kind, ids, urls, ++hideSeq)

    /** Hides the selected content items (and with them all their posts): removed at once, undone if the server refuses. */
    fun hideSelectedContent() {
        val ids = _state.value.selection.selected.toList().ifEmpty { return }
        val items = content.filter { it.id in ids }
        val gone = posts.filter { it.contentId in ids }
        items.forEach { stashContent[it.id] = it }; gone.forEach { stashPosts[it.id] = it }
        content = content.filter { it.id !in ids }
        posts = posts.filter { it.contentId !in ids }
        _state.update { it.copy(rows = contentRows(content, posts), posts = posts, selection = Selection(), hideEvent = announce(HideKind.Content, ids)) }
        bg {
            try { api.hideContent(ids, true) } catch (e: ApiException) {
                restoreContent(ids)
                _state.update { it.copy(message = e.message, hideEvent = null) }
            }
        }
    }

    private fun restoreContent(ids: List<Long>) {
        val back = ids.mapNotNull { stashContent.remove(it) }
        val backPosts = stashPosts.values.filter { it.contentId in ids }
        backPosts.forEach { stashPosts.remove(it.id) }
        content = content.mergeContent(back)
        posts = posts.mergeById(backPosts) { it.id }
        _state.update { it.copy(rows = contentRows(content, posts), posts = posts) }
    }

    /** Hides the selected post cards of the open content item. */
    fun hideSelectedPosts() {
        val d = _state.value.detail
        val ids = d.selection.selected.toList().ifEmpty { return }
        val data = d.data ?: return
        val gone = data.posts.filter { it.id in ids }
        gone.forEach { stashPosts[it.id] = it }
        posts = posts.filter { it.id !in ids }
        _state.update { it.copy(rows = contentRows(content, posts), posts = posts, detail = it.detail.copy(data = data.copy(posts = data.posts.filter { p -> p.id !in ids }), selection = Selection()), hideEvent = announce(HideKind.Posts, ids)) }
        bg {
            try { api.hidePosts(ids = ids, hidden = true); load() } catch (e: ApiException) {
                restorePosts(ids)
                _state.update { it.copy(message = e.message, hideEvent = null) }
            }
        }
    }

    private fun restorePosts(ids: List<Long>) {
        val back = ids.mapNotNull { stashPosts.remove(it) }
        posts = posts.mergeById(back) { it.id }
        _state.update { s ->
            val d = s.detail
            val data = d.data?.let { dd -> dd.copy(posts = dd.posts.mergeById(back.filter { it.contentId == dd.id || it.contentId == null }) { it.id }.sortedByDescending { it.publishedAt ?: "" }) }
            s.copy(rows = contentRows(content, posts), posts = posts, detail = d.copy(data = data ?: d.data))
        }
    }

    /** Hides the selected Nextcloud rows: kept in a local set (so they vanish from the local lists, no key needed) and sent to the server by url when there is a key. */
    fun hideSelectedUrls() {
        val urls = _state.value.urlSelection.selected.toList().ifEmpty { return }
        val hasKey = _state.value.hasKey
        val all = _state.value.hiddenUrls + urls
        _state.update { it.copy(hiddenUrls = all, urlSelection = Selection(), hideEvent = announce(HideKind.Urls, urls = urls)) }
        bg {
            urlStore.save(all)
            if (hasKey) try { api.hidePosts(urls = urls, hidden = true); load() } catch (e: ApiException) { /* the local set already hides them; the server catches up with the next hide */ }
        }
    }

    /** Undo of a [HideEvent]. */
    fun undo(e: HideEvent) {
        when (e.kind) {
            HideKind.Content -> {
                restoreContent(e.ids)
                bg { try { api.hideContent(e.ids, false); load() } catch (x: ApiException) { _state.update { it.copy(message = x.message) } } }
            }
            HideKind.Posts -> {
                restorePosts(e.ids)
                bg { try { api.hidePosts(ids = e.ids, hidden = false); loadDetail(); load() } catch (x: ApiException) { _state.update { it.copy(message = x.message) } } }
            }
            HideKind.Urls -> unhideUrls(e.urls)
        }
    }

    fun consumeHideEvent() = _state.update { it.copy(hideEvent = null) }

    private fun unhideUrls(urls: List<String>) {
        val hasKey = _state.value.hasKey
        val rest = _state.value.hiddenUrls.filterNot { h -> urls.any { normUrl(it) == normUrl(h) } }.toSet()
        _state.update { it.copy(hiddenUrls = rest) }
        bg {
            urlStore.save(rest)
            if (hasKey) try { api.hidePosts(urls = urls, hidden = false); load() } catch (x: ApiException) { _state.update { it.copy(message = x.message) } }
        }
    }

    // ---- hidden items screen ----

    fun resetHidden() = _state.update { it.copy(hidden = HiddenState()) }
    fun toggleHidden(key: String) = _state.update { it.copy(hidden = it.hidden.copy(selection = it.hidden.selection.toggle(key))) }
    fun selectAllHidden() = _state.update { s -> s.copy(hidden = s.hidden.copy(selection = s.hidden.selection.selectAll(hiddenKeys(s)))) }
    fun exitHiddenSelection() = _state.update { it.copy(hidden = it.hidden.copy(selection = Selection())) }

    /** Keys of everything on the Hidden items screen, in display order. */
    fun hiddenKeys(s: ContentState): List<String> = hiddenKeysOf(s.hidden, s.hiddenUrls)

    /** Loads hidden content and posts (include_hidden=1, only the flagged ones); the local urls need no request. */
    fun loadHidden() {
        bg {
            _state.update { it.copy(hidden = it.hidden.copy(loading = true)) }
            if (!_state.value.hasKey) { _state.update { it.copy(hidden = it.hidden.copy(loading = false, loaded = true, error = null, content = emptyList(), posts = emptyList())) }; return@bg }
            try {
                val c = api.content(includeHidden = true).items.filter { it.hidden && it.deletedAt == null }
                val p = api.posts(includeHidden = true).items.filter { it.hidden }
                _state.update { it.copy(hidden = it.hidden.copy(loading = false, loaded = true, error = null, content = c, posts = p, selection = it.hidden.selection.retain(hiddenKeysOf(HiddenState(content = c, posts = p), it.hiddenUrls)))) }
            } catch (e: ApiException) {
                _state.update { it.copy(hidden = it.hidden.copy(loading = false, loaded = true, error = e.message)) }
            }
        }
    }

    fun unhideSelected() {
        val s = _state.value
        val keys = s.hidden.selection.selected.toList().ifEmpty { return }
        val cIds = keys.filter { it.startsWith("c:") }.mapNotNull { it.drop(2).toLongOrNull() }
        val pIds = keys.filter { it.startsWith("p:") }.mapNotNull { it.drop(2).toLongOrNull() }
        val urls = keys.filter { it.startsWith("u:") }.map { it.drop(2) }
        val h = s.hidden
        val rest = s.hiddenUrls - urls.toSet()
        _state.update { it.copy(hiddenUrls = rest, hidden = h.copy(content = h.content.filter { c -> c.id !in cIds }, posts = h.posts.filter { p -> p.id !in pIds }, selection = Selection()), message = "${keys.size} unhidden") }
        bg {
            urlStore.save(rest)
            try {
                if (cIds.isNotEmpty()) api.hideContent(cIds, false)
                if (pIds.isNotEmpty() || (urls.isNotEmpty() && s.hasKey)) api.hidePosts(ids = pIds, urls = if (s.hasKey) urls else emptyList(), hidden = false)
                if (s.hasKey) load()
            } catch (e: ApiException) {
                _state.update { it.copy(message = e.message) }
                loadHidden()
            }
        }
    }

    // ---- fixing groupings ----

    fun openLinkDialog() {
        _state.update { it.copy(detail = it.detail.copy(link = LinkDialog())) }
        bg {
            try {
                val p = api.posts().items
                _state.update { it.copy(detail = it.detail.copy(link = LinkDialog(loading = false, posts = p))) }
            } catch (e: ApiException) {
                _state.update { it.copy(detail = it.detail.copy(link = LinkDialog(loading = false, error = e.message))) }
            }
        }
    }

    fun closeLinkDialog() = _state.update { it.copy(detail = it.detail.copy(link = null)) }

    /** Link [post] to the open content item. */
    fun linkPost(post: ApiPost) = relink(post.id, _state.value.detail.id, "Post linked")

    fun unlinkPost(post: ApiPost) = relink(post.id, null, "Post unlinked")

    /** Merges content item [candidateId] into the open one: all its posts are linked to the open item (the same call as "Link a post"); the emptied item disappears from the list. */
    fun mergeInto(candidateId: Long) {
        val target = _state.value.detail.id.takeIf { it != 0L } ?: return
        val ps = posts.filter { it.contentId == candidateId }.ifEmpty { return }
        bg {
            _state.update { it.copy(detail = it.detail.copy(busy = true)) }
            var linked = 0
            try {
                ps.forEach { api.linkPost(it.id, target); linked++ }
                _state.update { it.copy(message = "Merged $linked post${if (linked == 1) "" else "s"}") }
            } catch (e: ApiException) {
                _state.update { it.copy(message = if (linked > 0) "Merged $linked of ${ps.size} posts: ${e.message}" else e.message) }
            }
            loadDetail()
            load()
            _state.update { it.copy(detail = it.detail.copy(busy = false)) }
        }
    }

    private fun relink(postId: Long, contentId: Long?, done: String) {
        bg {
            _state.update { it.copy(detail = it.detail.copy(busy = true, link = null)) }
            try {
                api.linkPost(postId, contentId)
                _state.update { it.copy(message = done) }
                loadDetail()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(message = e.message) }
            }
            _state.update { it.copy(detail = it.detail.copy(busy = false)) }
        }
    }
}

class ContentViewModel(app: Application) : AndroidViewModel(app) {
    val model: ContentModel

    init {
        val g = Graph.get(app)
        model = ContentModel(g.api, viewModelScope, g.hiddenUrls)
        viewModelScope.launch {
            g.settings.version.collect { model.onConfig(g.settings.apiKey() != null) }
        }
    }
}

/** Keys shown on the Hidden items screen: hidden content, then posts hidden on their own (not those that went with a content item or are already in the local list), then local urls. */
fun hiddenKeysOf(h: HiddenState, localUrls: Set<String>): List<String> {
    val hiddenContent = h.content.map { it.id }.toSet()
    return h.content.map { "c:${it.id}" } +
        h.posts.filter { it.contentId !in hiddenContent && !isUrlHidden(it.url, localUrls) }.map { "p:${it.id}" } +
        localUrls.sorted().map { "u:$it" }
}

data class SeriesLoad(val data: OverviewSeries? = null, val loading: Boolean = false, val error: String? = null, val at: Long = 0)
