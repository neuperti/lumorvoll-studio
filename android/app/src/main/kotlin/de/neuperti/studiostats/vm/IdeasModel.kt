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
import java.time.Instant

enum class IdeaSection(val title: String) { Pinned("Pinned"), New("New suggestions"), Backlog("Backlog"), Archive("Archive") }

/** Section of an idea, as in the Video ideas dashboard: the board decides, "new" = an unpinned suggestion added after the previous visit. */
fun Idea.section(prevSeen: String?): IdeaSection = when {
    board == "pinned" -> IdeaSection.Pinned
    board == "discarded" -> IdeaSection.Archive
    board == "none" && suggested && prevSeen != null && (addedAt ?: createdAt).orEmpty() > prevSeen -> IdeaSection.New
    else -> IdeaSection.Backlog
}

data class IdeasState(
    val hasKey: Boolean = false,
    val items: List<Idea> = emptyList(),
    val prevSeen: String? = null,                // the visit before this one: suggestions added since then are "new"
    val badgeMark: String? = null,               // last time the tab was looked at: suggestions added after it get the tab badge
    val section: IdeaSection? = null,            // chip filter; null = all sections
    val hidden: Set<Long> = emptySet(),          // deleted in the UI, DELETE is sent once the undo snackbar is gone
    val selection: Set<Long> = emptySet(),       // multi-select (long press), Signal-style bottom bar
    val status: String? = null,
    val query: String = "",
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null,
    val column: IdeaColumn = IdeaColumn.Pinned,   // Kanban column shown on a phone
    val sort: IdeaSort = IdeaSort.Newest,         // remembered between app starts
    val moveFor: Set<Long>? = null,               // ideas the "Move to" sheet is open for
) {
    /** Ideas of one Kanban column (search applied), in the chosen sort. */
    fun columnItems(col: IdeaColumn): List<Idea> = items.filter { it.id !in hidden && it.column() == col && matches(it, query) }.sortedBy(sort)
    fun columnCount(col: IdeaColumn) = items.count { it.id !in hidden && it.column() == col && matches(it, query) }

    val visible get() = items.filter { it.id !in hidden && (section == null || it.section(prevSeen) == section) && matches(it, query) }
    fun count(sec: IdeaSection?) = items.count { it.id !in hidden && (sec == null || it.section(prevSeen) == sec) }
    /** Suggestions added since the tab was last looked at and not yet pinned, backlogged or discarded (blue tab badge). */
    val unseenCount: Int get() = badgeMark?.let { m -> items.count { it.id !in hidden && it.board == "none" && it.suggested && (it.addedAt ?: it.createdAt).orEmpty() > m } } ?: 0

    /** Visible ideas grouped by section in dashboard order: pins by pin order, the rest newest first. */
    val grouped: List<Pair<IdeaSection, List<Idea>>> get() = visible.groupBy { it.section(prevSeen) }.toSortedMap().map { (sec, l) ->
        sec to if (sec == IdeaSection.Pinned) l.sortedBy { it.pinOrder ?: Int.MAX_VALUE } else l.sortedByDescending { (it.addedAt ?: it.createdAt).orEmpty() }
    }
}

internal fun matches(i: Idea, q: String): Boolean {
    val s = q.trim()
    return s.isEmpty() || i.title.contains(s, true) || i.titleEn?.contains(s, true) == true || i.tags.any { it.contains(s, true) } || i.niche?.contains(s, true) == true || i.body?.contains(s, true) == true
}

class IdeasModel(private val api: ApiClient, private val cache: IdeasCache, private val scope: CoroutineScope) {
    private val snap = cache.load()
    private val _state = MutableStateFlow(IdeasState(items = snap.items, loaded = snap.items.isNotEmpty(), sort = IdeaSort.of(snap.sort),
        badgeMark = snap.seenAt ?: Instant.now().minusSeconds(86_400).toString()))
    val state: StateFlow<IdeasState> = _state

    /** Tests inject ready-made state (no network). */
    internal fun preset(s: IdeasState) { _state.value = s }
    private var since: String? = snap.serverTime
    private var seenAt: String? = snap.seenAt
    private var visited = false

    private fun save() = cache.save(IdeasSnapshot(since, _state.value.items, seenAt, _state.value.sort.name))

    /**
     * First time the tab is shown in this app session: what was added since the previous visit counts as new
     * (first visit ever: the last 24 hours), and this visit becomes the new mark.
     */
    fun onVisit(now: Instant = Instant.now()) {
        if (!visited) {
            visited = true
            _state.update { it.copy(prevSeen = seenAt ?: now.minusSeconds(86_400).toString()) }
        }
        markSeen(now)
    }

    /** The tab is on screen: everything there now has been seen, so the badge goes away. */
    fun markSeen(now: Instant = Instant.now()) {
        val newest = _state.value.items.maxOfOrNull { (it.addedAt ?: it.createdAt).orEmpty() }.orEmpty()
        val mark = maxOf(now.toString(), newest)
        seenAt = mark
        _state.update { it.copy(badgeMark = mark) }
        save()
    }

    fun setSection(sec: IdeaSection?) = _state.update { it.copy(section = sec) }
    fun setColumn(c: IdeaColumn) = _state.update { it.copy(column = c) }
    fun setSort(sort: IdeaSort) { _state.update { it.copy(sort = sort) }; save() }

    // ---- Kanban moves ----
    fun openMove(ids: Set<Long>) = _state.update { it.copy(moveFor = ids) }
    fun closeMove() = _state.update { it.copy(moveFor = null) }

    /** Moves ideas to a column: optimistic, rolled back with a message if the server refuses (Inbox = unpin). */
    fun moveTo(ids: Collection<Long>, col: IdeaColumn) {
        _state.update { it.copy(moveFor = null, selection = it.selection - ids.toSet()) }
        val todo = ids.filter { id -> _state.value.items.firstOrNull { it.id == id }?.column() != col }
        if (todo.isNotEmpty()) boardMany(todo, col.action)
    }

    /** Moves everything selected together. */
    fun moveSelected(col: IdeaColumn) = moveTo(selectedIdeas().map { it.id }, col)

    /** Selects every idea of the Kanban column on screen. */
    fun selectColumn() = _state.update { s -> s.copy(selection = s.selection + s.columnItems(s.column).map { it.id }) }

    // ---- multi-select ----
    fun toggleSelect(id: Long) = _state.update { it.copy(selection = if (id in it.selection) it.selection - id else it.selection + id) }
    fun exitSelection() = _state.update { it.copy(selection = emptySet()) }
    /** Selects every idea of the list on screen (current filter and search). */
    fun selectAll() = _state.update { s -> s.copy(selection = s.selection + s.visible.map { it.id }) }
    fun selectedIdeas(): List<Idea> = _state.value.let { s -> s.items.filter { it.id in s.selection && it.id !in s.hidden } }

    /** One board action for all selected ideas (one request), shown at once and rolled back if the server refuses. */
    fun boardSelected(action: String) {
        val ids = selectedIdeas().map { it.id }
        _state.update { it.copy(selection = emptySet()) }
        if (ids.isNotEmpty()) boardMany(ids, action)
    }

    /** Board change, shown at once; rolled back with a message if the server refuses. */
    fun board(id: Long, action: String) = boardMany(listOf(id), action)

    private fun boardMany(ids: List<Long>, action: String) {
        val to = when (action) { "pin" -> "pinned"; "unpin" -> "none"; "discard" -> "discarded"; else -> "backlogged" }
        val before = _state.value.items
        var next = before.maxOfOrNull { it.pinOrder ?: 0 } ?: 0
        _state.update { s -> s.copy(items = s.items.map { if (it.id in ids) it.copy(board = to, pinOrder = if (to == "pinned") (it.pinOrder.takeIf { _ -> it.board == "pinned" } ?: ++next) else null) else it }) }
        scope.launch {
            try {
                api.ideaBoard(ids, action)
                sync()
            } catch (e: ApiException) {
                _state.update { it.copy(items = before, message = e.message) }
            }
        }
    }

    fun onConfig(hasKey: Boolean) {
        _state.update { it.copy(hasKey = hasKey) }
        if (hasKey) refresh()
    }

    fun refresh() { scope.launch { sync() } }

    /** Incremental when there is a server time from an earlier sync (cache included), else a full list. */
    suspend fun sync() {
        if (!_state.value.hasKey) return
        _state.update { it.copy(loading = true) }
        try {
            val r = api.ideas(since)
            val merged = if (since == null) r.items.filter { it.deletedAt == null }.sortedByDescending { it.updatedAt.orEmpty() } else _state.value.items.applySync(r.items)
            since = r.serverTime ?: since
            _state.update { it.copy(items = merged, loaded = true) }
            save()
        } catch (e: ApiException) {
            _state.update { it.copy(message = e.message, loaded = true) }
        }
        _state.update { it.copy(loading = false) }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun save(id: Long?, draft: IdeaDraft, done: () -> Unit) { scope.launch { if (saveNow(id, draft)) done() } }

    /**
     * Optimistic save, last write wins: the list shows the change at once; on failure it is rolled back and false is returned,
     * so the editor keeps its content. After a successful save the list is refreshed.
     */
    suspend fun saveNow(id: Long?, draft: IdeaDraft): Boolean {
        val before = _state.value.items
        val now = Instant.now().toString()
        val optimistic = Idea(id ?: -1, draft.title.trim(), draft.body.ifBlank { null }, draft.status, draft.tags, draft.niche.ifBlank { null }, draft.source.ifBlank { null },
            draft.sourceUrl.ifBlank { null }, before.firstOrNull { it.id == id }?.score, updatedAt = now, icon = draft.icon.ifBlank { null },
            board = before.firstOrNull { it.id == id }?.board ?: "pinned", pinOrder = before.firstOrNull { it.id == id }?.pinOrder ?: ((before.maxOfOrNull { it.pinOrder ?: 0 } ?: 0) + 1))
        _state.update { s -> s.copy(saving = true, items = if (id == null) listOf(optimistic) + s.items else s.items.map { if (it.id == id) it.copy(
            title = optimistic.title, body = optimistic.body, status = optimistic.status, tags = optimistic.tags, niche = optimistic.niche, source = optimistic.source, sourceUrl = optimistic.sourceUrl, icon = optimistic.icon) else it }) }
        return try {
            val saved = if (id == null) api.createIdea(draft) else api.updateIdea(id, draft)
            _state.update { s -> s.copy(saving = false, items = (s.items.filter { it.id != -1L && it.id != saved.id } + saved).sortedByDescending { it.updatedAt.orEmpty() }) }
            save()
            sync()
            true
        } catch (e: ApiException) {
            _state.update { it.copy(saving = false, items = before, message = e.message) }
            false
        }
    }

    /**
     * Quick capture: creates the idea (the server pins new ideas), then moves it if [target] is not Pinned. Shown at once in the target column;
     * a failed create rolls back, a failed move keeps the saved idea (pinned) and says so.
     */
    suspend fun capture(draft: IdeaDraft, target: IdeaColumn): Boolean {
        val before = _state.value.items
        val now = Instant.now().toString()
        val optimistic = Idea(-1, draft.title.trim(), draft.body.ifBlank { null }, draft.status, draft.tags, updatedAt = now, createdAt = now, icon = draft.icon.ifBlank { null },
            board = target.board, pinOrder = if (target == IdeaColumn.Pinned) (before.maxOfOrNull { it.pinOrder ?: 0 } ?: 0) + 1 else null)
        _state.update { it.copy(saving = true, items = listOf(optimistic) + it.items) }
        val saved = try {
            api.createIdea(draft)
        } catch (e: ApiException) {
            _state.update { it.copy(saving = false, items = before, message = e.message) }
            return false
        }
        var moveError: String? = null
        if (target != IdeaColumn.Pinned) {
            try { api.ideaBoard(listOf(saved.id), target.action) } catch (e: ApiException) { moveError = e.message }
        }
        val landed = if (moveError == null && target != IdeaColumn.Pinned) saved.copy(board = target.board, pinOrder = null) else saved
        _state.update { s -> s.copy(saving = false, items = (s.items.filter { it.id != -1L && it.id != saved.id } + landed).sortedByDescending { it.updatedAt.orEmpty() },
            message = moveError?.let { "Saved in Pinned, could not move: $it" }) }
        save()
        sync()
        return true
    }

    // ---- delete with undo: hidden at once, DELETE only when the undo time is over (the API cannot restore a soft-deleted idea) ----

    fun hide(id: Long) = _state.update { it.copy(hidden = it.hidden + id) }
    fun undoDelete(id: Long) = _state.update { it.copy(hidden = it.hidden - id) }

    fun commitDelete(id: Long) {
        scope.launch {
            try {
                api.deleteIdea(id)
                _state.update { it.copy(items = it.items.filter { i -> i.id != id }, hidden = it.hidden - id) }
                save()
            } catch (e: ApiException) {
                _state.update { it.copy(hidden = it.hidden - id, message = "Not deleted: ${e.message}") }
            }
        }
    }
}

class IdeasViewModel(app: Application) : AndroidViewModel(app) {
    val model: IdeasModel

    init {
        val g = Graph.get(app)
        model = IdeasModel(g.api, g.ideasCache, viewModelScope)
        viewModelScope.launch {
            g.settings.version.collect { model.onConfig(g.settings.apiKey() != null) }
        }
    }
}
