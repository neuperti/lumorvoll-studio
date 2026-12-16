package de.neuperti.studiostats

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.DisposableEffect
import de.neuperti.studiostats.ui.ThemePrefs
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.SettingsUi
import de.neuperti.studiostats.ui.StudioApp
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import de.neuperti.studiostats.ui.StudioTheme
import de.neuperti.studiostats.ui.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val STALE_MS = 5 * 60_000L

class StatsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init {
        viewModelScope.launch {
            val cache = repo.loadCache()
            val hist = repo.loadHistoryCache()
            _state.update {
                it.copy(shareLink = repo.shareLink.first(), historyLink = repo.historyLink.first(), data = cache?.first, fetchedAt = cache?.second,
                    history = it.history.copy(file = hist?.first, fetchedAt = hist?.second))
            }
            refresh()
        }
    }

    /** Pull-to-refresh and app start: stats.json and live.json. */
    fun refresh() {
        refreshStats()
        refreshHistory()
    }

    /** Called whenever the History tab is shown: fetches only if nothing was fetched yet or the last fetch is older than 5 minutes. */
    fun onHistoryOpened() {
        val h = _state.value.history
        if (h.fetchedAt == null || System.currentTimeMillis() - h.fetchedAt > STALE_MS) refreshHistory()
    }

    private fun refreshStats() {
        if (_state.value.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val share = repo.shareLink.first()
            val r = repo.fetchStats(share)
            _state.update {
                when (r) {
                    is FetchResult.Ok -> it.copy(data = r.data, fetchedAt = System.currentTimeMillis(), notice = null)
                    FetchResult.Empty -> it.copy(notice = "The data file is empty or not valid yet.")
                    is FetchResult.Failed -> it.copy(notice = "Could not refresh (${r.message}).")
                }.copy(loading = false, loaded = true, shareLink = share)
            }
        }
    }

    private fun refreshHistory() {
        if (_state.value.history.loading) return
        viewModelScope.launch {
            _state.update { it.copy(history = it.history.copy(loading = true)) }
            val r = repo.fetchHistory(repo.shareLink.first(), repo.historyLink.first())
            _state.update {
                val h = it.history
                it.copy(history = when (r) {
                    is HistoryResult.Ok -> h.copy(file = r.file, fetchedAt = System.currentTimeMillis(), notShared = false, notice = null)
                    HistoryResult.NotShared -> h.copy(notShared = true, notice = null)
                    HistoryResult.Empty -> h.copy(notShared = false, notice = "The history file is empty or not valid yet.")
                    is HistoryResult.Failed -> h.copy(notShared = false, notice = "Could not refresh history (${r.message}).")
                }.copy(loading = false, loaded = true))
            }
        }
    }

    fun saveLinks(share: String, history: String) {
        viewModelScope.launch {
            repo.saveLinks(share, history)
            _state.update { it.copy(shareLink = repo.shareLink.first(), historyLink = repo.historyLink.first()) }
            refresh()
        }
    }
}

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Graph.get(app).settings
    val ui: StateFlow<SettingsUi> = combine(settings.serverUrl, settings.hasKey) { u, k -> SettingsUi(u, k) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUi())

    fun save(serverUrl: String, key: String?) { viewModelScope.launch { settings.save(serverUrl, key) } }
    fun clearKey() { viewModelScope.launch { settings.clearKey() } }
}

class MainActivity : ComponentActivity() {
    private val vm: StatsViewModel by viewModels()
    private val settingsVm: SettingsViewModel by viewModels()
    private val contentVm: ContentViewModel by viewModels()
    private val commentsVm: CommentsViewModel by viewModels()
    private val ideasVm: IdeasViewModel by viewModels()
    private val gigsVm: GigsViewModel by viewModels()

    private var deepLink by mutableStateOf<de.neuperti.studiostats.ui.DeepLink?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLink = de.neuperti.studiostats.ui.parseDeepLink(intent.dataString)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) deepLink = de.neuperti.studiostats.ui.parseDeepLink(intent?.dataString)
        if (CrashLog.showIfAny(this) { showApp() }) return
        showApp()
    }

    private fun showApp() {
        enableEdgeToEdge()
        setContent {
            val state by vm.state.collectAsState()
            val settings by settingsVm.ui.collectAsState()
            val themeMode by ThemePrefs.mode(this).collectAsState()
            val dark = themeMode.isDark()
            DisposableEffect(dark) {
                // status and navigation bar icons follow the app's theme, not only the system's
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF), android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { dark },
                )
                onDispose {}
            }
            StudioTheme(dark = dark) {
                StudioApp(state, settings, contentVm.model, commentsVm.model, ideasVm.model, gigsVm.gigs, gigsVm.formats,
                    onRefreshStats = { vm.refresh(); contentVm.model.refresh(); commentsVm.model.refresh(); ideasVm.model.refresh(); gigsVm.gigs.refresh(); gigsVm.formats.refresh() },
                    onSaveSettings = { share, history, server, key -> vm.saveLinks(share, history); settingsVm.save(server, key) },
                    onClearKey = settingsVm::clearKey,
                    onHistoryOpened = vm::onHistoryOpened,
                    deepLink = deepLink, onDeepLinkHandled = { deepLink = null })
            }
        }
    }
}
