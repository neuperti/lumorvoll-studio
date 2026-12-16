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
import java.time.LocalDate
import java.time.YearMonth

private const val FRESH_MS = 60_000L

data class GigsState(
    val hasKey: Boolean = false,
    val items: List<Gig> = emptyList(),
    val filter: GigFilter = GigFilter.Upcoming,
    val visibility: Boolean? = null,              // null = public and private, true = public only, false = private only
    val query: String = "",
    val today: LocalDate = berlinToday(),        // Berlin calendar day, decides upcoming vs past
    val hidden: Set<Long> = emptySet(),          // deleted in the UI, DELETE is sent once the undo snackbar is gone
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null,
) {
    private val shown get() = items.filter { it.id !in hidden }
    fun count(f: GigFilter) = shown.filter { visibility == null || it.public == visibility }.forFilter(f, today).size
    /** Gigs of the current time filter that are public ([pub] true) or private. */
    fun countVisibility(pub: Boolean) = shown.filter { it.public == pub }.forFilter(filter, today).size
    val visible: List<Gig> get() = shown.filter { it.matches(query) && (visibility == null || it.public == visibility) }.forFilter(filter, today)
    val grouped: List<Pair<YearMonth, List<Gig>>> get() = visible.groupByMonth()
}

class GigsModel(private val api: ApiClient, private val cache: GigsCache, private val scope: CoroutineScope) {
    private val snap = cache.load()
    private val _state = MutableStateFlow(GigsState(items = snap.items, loaded = snap.items.isNotEmpty()))
    val state: StateFlow<GigsState> = _state
    private var since: String? = snap.serverTime
    private var lastSync = 0L

    /** Tests inject ready-made state (no network); it counts as freshly synced. */
    internal fun preset(s: GigsState) { _state.value = s; lastSync = System.currentTimeMillis() }

    private fun save() = cache.save(GigsSnapshot(since, _state.value.items))

    fun onConfig(hasKey: Boolean) {
        _state.update { it.copy(hasKey = hasKey) }
        if (hasKey) refresh()
    }

    /** The tab came into view: sync unless that was done a moment ago. */
    fun onVisible() { if (System.currentTimeMillis() - lastSync > FRESH_MS) refresh() }

    fun refresh() { scope.launch { sync() } }

    suspend fun sync() {
        if (!_state.value.hasKey) return
        _state.update { it.copy(loading = true, today = berlinToday()) }
        try {
            val r = api.gigs(since)
            val merged = if (since == null) r.items.filter { it.deletedAt == null } else _state.value.items.applyGigSync(r.items)
            since = r.serverTime ?: since
            lastSync = System.currentTimeMillis()
            _state.update { it.copy(items = merged, loaded = true) }
            save()
        } catch (e: ApiException) {
            _state.update { it.copy(message = e.message, loaded = true) }
        }
        _state.update { it.copy(loading = false) }
    }

    fun setFilter(f: GigFilter) = _state.update { it.copy(filter = f) }
    /** Tapping the selected visibility again shows both. */
    fun toggleVisibility(pub: Boolean) = _state.update { it.copy(visibility = if (it.visibility == pub) null else pub) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun save(id: Long?, draft: GigDraft, done: () -> Unit) { scope.launch { if (saveNow(id, draft)) done() } }

    /** Optimistic save, last write wins: shown at once, rolled back with a message on failure (returns false, the editor keeps its content). */
    suspend fun saveNow(id: Long?, d: GigDraft): Boolean {
        val before = _state.value.items
        val now = Instant.now().toString()
        val old = before.firstOrNull { it.id == id }
        val opt = (old ?: Gig(id = -1, source = "app", createdAt = now)).copy(
            date = d.date.trim(), startTime = d.startTime.trim().ifEmpty { null }, endDate = d.endDate.trim().ifEmpty { null }, endTime = d.endTime.trim().ifEmpty { null },
            title = d.title.trim(), venue = d.venue.trim().ifEmpty { null }, city = d.city.trim().ifEmpty { null }, type = d.type.trim().ifEmpty { null }, status = d.status,
            public = d.public, link = d.link.trim().ifEmpty { null }, contact = d.contact.trim().ifEmpty { null }, notes = d.notes.trim().ifEmpty { null }, address = d.address.trim().ifEmpty { null }, hotel = d.hotel.trim().ifEmpty { null },
            hotelAddress = d.hotelAddress.trim().ifEmpty { null }, organizer = d.organizer.trim().ifEmpty { null }, updatedAt = now)
        _state.update { s -> s.copy(saving = true, items = if (id == null) s.items + opt else s.items.map { if (it.id == id) opt else it }) }
        return try {
            val saved = if (id == null) api.createGig(d) else api.updateGig(id, d)
            _state.update { s -> s.copy(saving = false, items = s.items.filter { it.id != -1L && it.id != saved.id } + saved) }
            save()
            true
        } catch (e: ApiException) {
            _state.update { it.copy(saving = false, items = before, message = e.message) }
            false
        }
    }

    // ---- delete with undo: hidden at once, DELETE only when the undo time is over ----

    fun hide(id: Long) = _state.update { it.copy(hidden = it.hidden + id) }
    fun undoDelete(id: Long) = _state.update { it.copy(hidden = it.hidden - id) }

    fun commitDelete(id: Long) {
        scope.launch {
            try {
                api.deleteGig(id)
                _state.update { it.copy(items = it.items.filter { g -> g.id != id }, hidden = it.hidden - id) }
                save()
            } catch (e: ApiException) {
                _state.update { it.copy(hidden = it.hidden - id, message = "Not deleted: ${e.message}") }
            }
        }
    }
}

data class FormatsState(
    val hasKey: Boolean = false,
    val items: List<SciFormat> = emptyList(),
    val filter: FormatFilter = FormatFilter.Open,
    val query: String = "",
    val today: LocalDate = berlinToday(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null,
    val selection: Set<Long> = emptySet(),       // multi-select (long press), Signal-style bottom bar
    val seenIds: Set<Long>? = null,              // formats shown on the Formats tab; null = never opened yet
) {
    fun count(f: FormatFilter) = items.forFilter(f, today).size
    /**
     * New finds not looked at yet (blue tab badge): still "new" for Luca, not gone from the research, and not on screen
     * since they arrived. Before the tab was ever opened, only finds of the last 7 days count.
     */
    val unseenCount: Int get() = items.count { f ->
        f.myStatus == "new" && !f.missing && f.researchState != "removed" && f.researchState != "excluded" &&
            (seenIds?.let { f.id !in it } ?: (parseDay(f.addedOn)?.let { it >= today.minusDays(7) } == true))
    }
    val visible: List<SciFormat> get() = items.filter { it.matches(query) }.forFilter(filter, today)
    /** Pinned (= "interesting") formats of the list on screen, then everything else, each in deadline order. */
    val pinned: List<SciFormat> get() = visible.filter { it.isPinned() }
    val unpinned: List<SciFormat> get() = visible.filter { !it.isPinned() }
    /** The list as shown: the Pinned section, then the rest. */
    val ordered: List<SciFormat> get() = pinned + unpinned
}

class FormatsModel(private val api: ApiClient, private val cache: FormatsCache, private val scope: CoroutineScope) {
    private val snap = cache.load()
    private val _state = MutableStateFlow(FormatsState(items = snap.items, loaded = snap.items.isNotEmpty(), seenIds = snap.seenIds?.toSet()))
    val state: StateFlow<FormatsState> = _state
    private var since: String? = snap.serverTime
    private var lastSync = 0L

    internal fun preset(s: FormatsState) { _state.value = s; lastSync = System.currentTimeMillis() }

    private fun save() = cache.save(FormatsSnapshot(since, _state.value.items, _state.value.seenIds?.toList()))

    /** The Formats tab is on screen: every format there now counts as seen. */
    fun markSeen() {
        val s = _state.value
        if (!s.loaded) return
        val ids = s.items.map { it.id }.toSet()
        if (s.seenIds != null && s.seenIds.containsAll(ids)) return
        _state.update { it.copy(seenIds = (it.seenIds.orEmpty() + ids)) }
        save()
    }

    fun onConfig(hasKey: Boolean) {
        _state.update { it.copy(hasKey = hasKey) }
        if (hasKey) refresh()
    }

    fun onVisible() { if (System.currentTimeMillis() - lastSync > FRESH_MS) refresh() }
    fun refresh() { scope.launch { sync() } }

    suspend fun sync() {
        if (!_state.value.hasKey) return
        _state.update { it.copy(loading = true, today = berlinToday()) }
        try {
            val r = api.formats(since)
            val merged = if (since == null) r.items else _state.value.items.applyFormatSync(r.items)
            since = r.serverTime ?: since
            lastSync = System.currentTimeMillis()
            _state.update { it.copy(items = merged, loaded = true) }
            save()
        } catch (e: ApiException) {
            _state.update { it.copy(message = e.message, loaded = true) }
        }
        _state.update { it.copy(loading = false) }
    }

    fun setFilter(f: FormatFilter) = _state.update { it.copy(filter = f) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun toggleSelect(id: Long) = _state.update { it.copy(selection = if (id in it.selection) it.selection - id else it.selection + id) }
    fun exitSelection() = _state.update { if (it.selection.isEmpty()) it else it.copy(selection = emptySet()) }
    fun selectAll() = _state.update { s -> s.copy(selection = s.selection + s.ordered.map { it.id }) }

    /** Sets my status of every selected format at once (shown at once; each one's notes are kept). Failures reload the list and say so. */
    fun setStatusSelected(status: String) {
        val sel = _state.value.items.filter { it.id in _state.value.selection }
        _state.update { it.copy(selection = emptySet()) }
        if (sel.isEmpty()) return
        val ids = sel.map { it.id }.toSet()
        _state.update { s -> s.copy(items = s.items.map { if (it.id in ids) it.copy(myStatus = status) else it }) }
        scope.launch {
            var failed = 0
            for (f in sel) try {
                val saved = api.updateFormat(f.id, status, f.myNotes.orEmpty())
                _state.update { s -> s.copy(items = s.items.map { if (it.id == saved.id) saved else it }) }
            } catch (e: ApiException) { failed++ }
            if (failed > 0) { since = null; sync(); _state.update { it.copy(message = "$failed of ${sel.size} not saved") } } else save()
        }
    }

    /** Pin = "interesting"; unpinning goes back to "new". */
    fun togglePin(f: SciFormat) = setMy(f.id, if (f.isPinned()) "new" else "interesting", f.myNotes.orEmpty())

    /** Optimistic: my status and notes show at once, rolled back with a message if the server refuses. */
    suspend fun saveNow(id: Long, status: String, notes: String): Boolean {
        val before = _state.value.items
        _state.update { s -> s.copy(saving = true, items = s.items.map { if (it.id == id) it.copy(myStatus = status, myNotes = notes.trim().ifEmpty { null }) else it }) }
        return try {
            val saved = api.updateFormat(id, status, notes)
            _state.update { s -> s.copy(saving = false, items = s.items.map { if (it.id == saved.id) saved else it }) }
            save()
            true
        } catch (e: ApiException) {
            _state.update { it.copy(saving = false, items = before, message = e.message) }
            false
        }
    }

    fun setMy(id: Long, status: String, notes: String) { scope.launch { saveNow(id, status, notes) } }
}

class GigsViewModel(app: Application) : AndroidViewModel(app) {
    val gigs: GigsModel
    val formats: FormatsModel

    init {
        val g = Graph.get(app)
        gigs = GigsModel(g.api, g.gigsCache, viewModelScope)
        formats = FormatsModel(g.api, g.formatsCache, viewModelScope)
        viewModelScope.launch {
            g.settings.version.collect { val k = g.settings.apiKey() != null; gigs.onConfig(k); formats.onConfig(k) }
        }
    }
}
