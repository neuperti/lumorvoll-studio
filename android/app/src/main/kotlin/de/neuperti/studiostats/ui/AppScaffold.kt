@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import de.neuperti.studiostats.widget.WidgetSyncEffect
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class MainTab(val title: String) { Home("Home"), Stats("Stats"), Comments("Comments"), Ideas("Ideas"), Gigs("Gigs") }

private fun MainTab.icon(selected: Boolean) = if (selected) NavIcons.filled(this) else NavIcons.outlined(this)

/** Time and place for things that depend on "now"; tests pin them. */
data class Env(val today: LocalDate = LocalDate.now(), val now: Instant = Instant.now(), val zone: ZoneId = ZoneId.systemDefault(), val inlineSheet: Boolean = false)

/** Where the app starts (tests jump straight to a screen). [sub]: "settings", "history:KEY", "content:ID", "idea:new", "idea:ID", "gig:new", "gig:ID", "format:ID", "post" (with [post]). */
data class NavInit(val main: MainTab = MainTab.Home, val stats: StatsTab = StatsTab.Overview, val sub: String? = null, val gigs: GigsTab = GigsTab.Gigs, val post: PostRef? = null)

@Composable
fun StudioApp(
    stats: UiState,
    settings: SettingsUi,
    content: ContentModel,
    comments: CommentsModel,
    ideas: IdeasModel,
    gigs: GigsModel,
    formats: FormatsModel,
    onRefreshStats: () -> Unit,
    onSaveSettings: (share: String, history: String, serverUrl: String, newKey: String?) -> Unit,
    onClearKey: () -> Unit,
    onHistoryOpened: () -> Unit = {},
    env: Env = Env(),
    initial: NavInit = NavInit(),
    deepLink: DeepLink? = null,
    onDeepLinkHandled: () -> Unit = {},
) {
    var main by rememberSaveable { mutableStateOf(initial.main) }
    var statsTab by rememberSaveable { mutableStateOf(initial.stats) }
    var sub by rememberSaveable { mutableStateOf(initial.sub) }
    var gigsTab by rememberSaveable { mutableStateOf(initial.gigs) }
    var postRef by rememberSaveable { mutableStateOf(initial.post?.encode()) }
    var postFrom by rememberSaveable { mutableStateOf<String?>(null) }
    var postsFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var choice by rememberSaveable(stateSaver = HistoryChoiceSaver) { mutableStateOf(HistoryChoice()) }
    val cs by content.state.collectAsState()
    val ms by comments.state.collectAsState()
    val ids by ideas.state.collectAsState()
    val gs by gigs.state.collectAsState()
    val fs by formats.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var capture by rememberSaveable { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf<List<Long>?>(null) }
    val scope = rememberCoroutineScope()
    // widget taps: lumorvoll-studio://<section>[/<id>] (see DeepLink.kt)
    LaunchedEffect(deepLink) {
        val t = deepLink?.target(KnownIds(gs.items.map { it.id }.toSet(), fs.items.map { it.id }.toSet(), ids.items.map { it.id }.toSet(), ms.comments.map { it.id }.toSet())) ?: return@LaunchedEffect
        main = t.main; t.stats?.let { statsTab = it }; t.gigs?.let { gigsTab = it }; sub = t.sub
        t.replyTo?.let { rid -> ms.comments.firstOrNull { it.id == rid }?.let(comments::openReply) }
        onDeepLinkHandled()
    }
    val statsData = remember(stats.data, cs.analyst) { stats.data.withAnalyst(cs.analyst) }   // server Analyst weeks over stats.json's
    WidgetSyncEffect(statsData, cs, ms, gs, fs, ids, env)

    // back from an editor returns to the item's details, otherwise to the list
    val back: () -> Unit = { sub = sub?.let { cur -> when (cur.substringBefore(':')) { "gigedit" -> "gig:" + cur.substringAfter(':'); "ideaedit" -> "idea:" + cur.substringAfter(':'); "post" -> postFrom; else -> null } } }
    val openPost: (PostRef) -> Unit = { r -> postRef = r.encode(); postFrom = sub; sub = "post" }
    BackHandler(sub != null) { back() }
    // selection mode: contextual bar for whatever list is in front; Back leaves it first
    val subKind0 = sub?.substringBefore(':')
    val onContentTab = sub == null && main == MainTab.Stats && statsTab == StatsTab.Content
    val onPostsTab = sub == null && main == MainTab.Stats && statsTab == StatsTab.Posts
    val visibleData = remember(statsData, cs.hiddenUrls) { statsData?.withoutHidden(cs.hiddenUrls) }
    val selBar: SelectionBar? = when {
        subKind0 == "hidden" && cs.hidden.selection.active -> SelectionBar(cs.hidden.selection.size, content::exitHiddenSelection, content::selectAllHidden, content::unhideSelected, restore = true)
        subKind0 == "content" && cs.detail.selection.active -> SelectionBar(cs.detail.selection.size, content::exitPostSelection, content::selectAllPosts, content::hideSelectedPosts)
        onContentTab && cs.selection.active -> SelectionBar(cs.selection.size, content::exitContentSelection, content::selectAllContent, content::hideSelectedContent)
        onPostsTab && cs.urlSelection.active -> SelectionBar(cs.urlSelection.size, content::exitUrlSelection,
            { content.selectAllUrls(visibleData?.latestPosts().orEmpty().filter { postsFilter == null || it.platform == postsFilter }.mapNotNull { it.url?.takeIf { u -> u.isNotBlank() } }) },
            content::hideSelectedUrls)
        sub == null && main == MainTab.Comments && ms.selection.isNotEmpty() -> {
            val sel = ms.selected
            val allHidden = sel.isNotEmpty() && sel.all { it.hiddenInApp }
            SelectionBar(sel.size, comments::exitSelection, comments::selectAll, actions = listOfNotNull(
                SelAction(Icons.Default.Done, "Answered", { comments.markSelected(answered = true) }, sel.any { !it.answered }),
                if (allHidden) SelAction(SelectionIcons.Eye, "Unhide", { comments.markSelected(hidden = false) }) else SelAction(SelectionIcons.EyeOff, "Hide", { comments.markSelected(hidden = true) }),
                if (sel.any { it.canLike && !it.myLike }) SelAction(Icons.Default.FavoriteBorder, "Like", comments::likeSelected) else null,
            ))
        }
        sub == null && main == MainTab.Ideas && ids.selection.isNotEmpty() -> {
            val sel = ids.items.filter { it.id in ids.selection && it.id !in ids.hidden }
            val ownOnly = sel.isNotEmpty() && sel.all { it.slug == null }
            SelectionBar(sel.size, ideas::exitSelection, ideas::selectColumn, actions = listOfNotNull(
                SelAction(Icons.AutoMirrored.Filled.ArrowForward, "Move to…", { ideas.openMove(ids.selection) }),
                if (ownOnly) SelAction(Icons.Default.Delete, "Delete", { askDelete = sel.map { it.id } }) else null,
            ))
        }
        sub == null && main == MainTab.Gigs && gigsTab == GigsTab.Formats && fs.selection.isNotEmpty() -> {
            val sel = fs.items.filter { it.id in fs.selection }
            val allPinned = sel.isNotEmpty() && sel.all { it.isPinned() }
            val allDismissed = sel.isNotEmpty() && sel.all { it.myStatus == "dismissed" }
            SelectionBar(sel.size, formats::exitSelection, formats::selectAll, actions = listOf(
                if (allPinned) SelAction(IdeaIcons.Pinned, "Unpin", { formats.setStatusSelected("new") }) else SelAction(IdeaIcons.Pin, "Pin", { formats.setStatusSelected("interesting") }),
                SelAction(Icons.Default.Check, "Applied", { formats.setStatusSelected("applied") }),
                if (allDismissed) SelAction(IdeaIcons.Restore, "Restore", { formats.setStatusSelected("new") }) else SelAction(IdeaIcons.Discard, "Dismiss", { formats.setStatusSelected("dismissed") }),
            ))
        }
        else -> null
    }
    BackHandler(selBar != null) { selBar?.onClose?.invoke() }
    val navFirst = remember { booleanArrayOf(true) }
    LaunchedEffect(main, statsTab, sub) { if (navFirst[0]) navFirst[0] = false else { content.exitAllSelections(); formats.exitSelection() } }
    val tabFirst = remember { booleanArrayOf(true) }
    LaunchedEffect(gigsTab) { if (tabFirst[0]) tabFirst[0] = false else formats.exitSelection() }
    LaunchedEffect(cs.hideEvent) {
        cs.hideEvent?.let { e ->
            if (snackbar.showSnackbar("${e.count} hidden", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) content.undo(e)
            content.consumeHideEvent()
        }
    }
    LaunchedEffect(main, sub) { comments.setVisible(main == MainTab.Comments && sub == null) }
    LaunchedEffect(main, statsTab, sub) { if (main == MainTab.Stats && statsTab == StatsTab.History && sub == null) onHistoryOpened() }
    LaunchedEffect(cs.message) { cs.message?.let { snackbar.showSnackbar(it); content.consumeMessage() } }
    LaunchedEffect(ms.message) { ms.message?.let { snackbar.showSnackbar(it); comments.consumeMessage() } }
    LaunchedEffect(gs.message) { gs.message?.let { snackbar.showSnackbar(it); gigs.consumeMessage() } }
    LaunchedEffect(fs.message) { fs.message?.let { snackbar.showSnackbar(it); formats.consumeMessage() } }
    LaunchedEffect(main) { if (main == MainTab.Gigs || main == MainTab.Home) { gigs.onVisible(); formats.onVisible() } }
    LaunchedEffect(ids.message) { ids.message?.let { snackbar.showSnackbar(it); ideas.consumeMessage() } }

    val openSettings = { sub = "settings" }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val subKind = sub?.substringBefore(':')
    val subArg = sub?.substringAfter(':', "").orEmpty()
    val editingNow = if (subKind == "idea" || subKind == "ideaedit") ids.items.firstOrNull { it.id.toString() == subArg } else null

    val gigNow = if (subKind == "gig" || subKind == "gigedit") gs.items.firstOrNull { it.id.toString() == subArg } else null

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(when (subKind) { "settings" -> "Settings"; "hidden" -> "Hidden items"; "history" -> "Details"; "post" -> "Post"; "content" -> "Content"; "idea" -> if (subArg == "new") "New idea" else "Idea"; "ideaedit" -> "Edit idea"; "gig" -> if (subArg == "new") "New gig" else "Gig"; "gigedit" -> "Edit gig"; "format" -> "Format"; "comment" -> "Comment"; else -> "Lumorvoll Studio" }) },
                navigationIcon = { if (sub != null) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (sub == null) IconButton(openSettings) { Icon(Icons.Default.Settings, "Settings") }
                    if (subKind == "idea" && editingNow != null && editingNow.slug == null) IconButton({ sub = "ideaedit:${editingNow.id}" }) { Icon(Icons.Default.Edit, "Edit idea") }
                    if (subKind == "ideaedit" && editingNow != null) IconButton({
                        ideas.hide(editingNow.id); sub = null
                        scope.launch {
                            if (snackbar.showSnackbar("Idea deleted", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) ideas.undoDelete(editingNow.id)
                            else ideas.commitDelete(editingNow.id)
                        }
                    }) { Icon(Icons.Default.Delete, "Delete idea") }
                    if (subKind == "gigedit" && gigNow != null) IconButton({
                        gigs.hide(gigNow.id); sub = null
                        scope.launch {
                            if (snackbar.showSnackbar("Gig deleted", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) gigs.undoDelete(gigNow.id)
                            else gigs.commitDelete(gigNow.id)
                        }
                    }) { Icon(Icons.Default.Delete, "Delete gig") }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        bottomBar = {
            if (selBar != null) SelectionBottomBar(selBar)
            else if (sub == null) NavigationBar {
                MainTab.entries.forEach { t ->
                    val selected = main == t
                    NavigationBarItem(selected, { main = t }, label = { Text(t.title) }, icon = {
                        val info = when (t) { MainTab.Ideas -> ids.unseenCount; MainTab.Gigs -> fs.unseenCount; else -> 0 }
                        if (t == MainTab.Comments && (ms.unansweredCount ?: 0) > 0)
                            BadgedBox({ Badge { Text(ms.unansweredCount.toString()) } }) { Icon(t.icon(selected), null) }
                        else if (info > 0) BadgedBox({ InfoBadge(info) }) { Icon(t.icon(selected), null) }
                        else Icon(t.icon(selected), null)
                    })
                }
            }
        },
        floatingActionButton = {
            if (sub == null && selBar == null && main == MainTab.Ideas) ExtendedFloatingActionButton(onClick = { capture = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("New idea") })
            if (sub == null && selBar == null && main == MainTab.Gigs && gigsTab == GigsTab.Gigs) ExtendedFloatingActionButton(onClick = { sub = "gig:new" }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("New gig") })
        },
    ) { pad ->
        val hasBottomBar = sub == null || selBar != null
        val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
        Box(Modifier.padding(start = pad.calculateStartPadding(layoutDir), top = pad.calculateTopPadding(), end = pad.calculateEndPadding(layoutDir),
            bottom = if (hasBottomBar) pad.calculateBottomPadding() else 0.dp).fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides (if (hasBottomBar) 0.dp else pad.calculateBottomPadding())) {
                // the screen is picked from the animated target, so the old one fades out unchanged while the new one fades in
                val screenStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                AnimatedContent(if (sub != null) "sub:$sub" else "main:${main.name}", Modifier.fillMaxSize(),
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "screen") { key ->
                    val kSub = key.removePrefix("sub:").takeIf { key.startsWith("sub:") }
                    val kMain = if (kSub == null) MainTab.valueOf(key.removePrefix("main:")) else main
                    val kind = kSub?.substringBefore(':')
                    val arg = kSub?.substringAfter(':', "").orEmpty()
                    val historyEntry = if (kind == "history") stats.history.file?.let { f -> (f.items + f.accounts).firstOrNull { it.key == arg } } else null
                    val editing = if (kind == "idea" || kind == "ideaedit") ids.items.firstOrNull { it.id.toString() == arg } else null
                    val gigEditing = if (kind == "gig" || kind == "gigedit") gs.items.firstOrNull { it.id.toString() == arg } else null
                    val formatOpen = if (kind == "format") fs.items.firstOrNull { it.id.toString() == arg } else null
                    // keeps each screen's scroll positions (lists, pager pages) while a detail is open on top of it
                    screenStates.SaveableStateProvider(key) { Column(Modifier.fillMaxSize()) {
                        when {
                            kind == "settings" -> SettingsScreen(stats, settings, { a, b, c, d -> onSaveSettings(a, b, c, d); sub = null }, onClearKey, onOpenHidden = { sub = "hidden" })
                            kind == "hidden" -> HiddenItemsScreen(cs, content, statsData)
                            kind == "post" -> decodePostRef(postRef)?.let { ref ->
                                PostDetailScreen(ref, cs, content, env.zone,
                                    onShowContent = { cid -> main = MainTab.Stats; statsTab = StatsTab.Content; postFrom = null; sub = "content:$cid" })
                            } ?: CenterNote("Post not found")
                            historyEntry != null -> DetailScreen(historyEntry, choice.range, stats.history.file?.lastMinute ?: (env.now.epochSecond / 60), env.zone)
                            kind == "content" -> {
                                val id = arg.toLongOrNull() ?: 0
                                LaunchedEffect(id) { content.openContent(id) }
                                val detail = if (cs.detail.id == id) cs.detail else DetailState(id = id, loading = true)
                                val candidates = remember(detail.data, cs.rows, cs.posts) { mergeCandidates(detail.data, cs.rows, cs.posts) }
                                ContentDetailScreen(detail, content, env.zone, candidates, onOpenPost = { openPost(it.toRef()) })
                            }
                            kind == "idea" && editing != null -> IdeaDetail(editing, onBoard = { a -> ideas.board(editing.id, a) })
                            kind == "idea" || kind == "ideaedit" -> IdeaEditor(editing, ids.saving, onSave = { d -> ideas.save(editing?.id, d) { sub = if (editing != null) "idea:${editing.id}" else null } })
                            kind == "gig" && gigEditing != null -> GigDetail(gigEditing, today = gs.today, onEdit = { sub = "gigedit:${gigEditing.id}" }, onSetPublic = { v -> gigs.save(gigEditing.id, GigDraft.of(gigEditing).copy(public = v)) {} })
                            kind == "gig" && gigEditing == null -> { Box(Modifier.fillMaxSize()); NewGigSheet(gs.items, gs.today, gs.saving, onSave = { d -> gigs.save(null, d) { sub = null } }, onDismiss = { sub = null }) }
                            kind == "gig" || kind == "gigedit" -> GigEditor(gigEditing, gs.saving, gs.today, onSave = { d -> gigs.save(gigEditing?.id, d) { sub = if (gigEditing != null) "gig:${gigEditing.id}" else null } }, gigs = gs.items)
                            kind == "format" && formatOpen != null -> FormatDetail(formatOpen, fs.today, fs.saving, onSave = { st, n -> formats.setMy(formatOpen.id, st, n) })
                            kind == "format" -> CenterNote("Format not found")
                            kMain == MainTab.Home -> HomeScreen(statsData, cs, ms, gs, fs, ids, env, stats.loading, onRefreshStats, HomeNav(
                                openStats = { main = MainTab.Stats; statsTab = it }, openTab = { main = it }, openGigsTab = { main = MainTab.Gigs; gigsTab = it },
                                openGig = { sub = "gig:$it" }, openFormat = { sub = "format:$it" }, openContent = { sub = "content:$it" },
                                openComment = { sub = "comment:$it" }, openIdea = { sub = "idea:$it" }))
                            kMain == MainTab.Gigs -> GigsHost(gs, gigs, fs, formats, gigsTab, { gigsTab = it }, openGig = { sub = "gig:${it.id}" }, openFormat = { sub = "format:${it.id}" }, openSettings = openSettings)
                            kMain == MainTab.Stats -> StatsHost(stats, cs, content, statsTab, { statsTab = it }, choice, { choice = it }, env, onRefreshStats, postsFilter, { postsFilter = it },
                                openContent = { sub = "content:$it" }, openHistory = { sub = "history:${it.key}" }, openSettings = openSettings, openPost = openPost)
                            kind == "comment" -> CommentDetailScreen(ms, comments, arg.toLongOrNull() ?: 0, env.now, onClose = { sub = null })
                            kMain == MainTab.Comments -> CommentsScreen(ms, comments, env.now, openSettings, onOpenDetail = { sub = "comment:${it.id}" })
                            else -> IdeasListScreen(ids, ideas, onOpen = { sub = "idea:${it.id}" }, onOpenSettings = openSettings)
                        }
                    } }
                }
            }
            if (capture) QuickCaptureSheet(ideas, onDismiss = { capture = false })
            askDelete?.let { del ->
                AlertDialog(onDismissRequest = { askDelete = null }, title = { Text(if (del.size == 1) "Delete this idea?" else "Delete ${del.size} ideas?") },
                    text = { Text("You can undo for a few seconds.") },
                    confirmButton = { TextButton({
                        askDelete = null
                        ideas.exitSelection(); del.forEach(ideas::hide)
                        scope.launch {
                            val undo = snackbar.showSnackbar(if (del.size == 1) "Idea deleted" else "${del.size} ideas deleted", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                            del.forEach { if (undo) ideas.undoDelete(it) else ideas.commitDelete(it) }
                        }
                    }) { Text("Delete") } },
                    dismissButton = { TextButton({ askDelete = null }) { Text("Cancel") } })
            }
            if (sub == null && main == MainTab.Comments) ReplySheet(ms, comments, env.inlineSheet, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun StatsHost(
    stats: UiState, cs: ContentState, content: ContentModel, tab: StatsTab, onTab: (StatsTab) -> Unit, choice: HistoryChoice, onChoice: (HistoryChoice) -> Unit,
    env: Env, onRefresh: () -> Unit, postsFilter: String?, onPostsFilter: (String?) -> Unit, openContent: (Long) -> Unit, openHistory: (Entry) -> Unit, openSettings: () -> Unit, openPost: (PostRef) -> Unit,
) {
    val tabs = StatsTab.entries
    val pager = rememberPagerState(initialPage = tabs.indexOf(tab)) { tabs.size }
    val scope = rememberCoroutineScope()
    // swipe -> remember the tab; tap or restored state -> move the pager
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { onTab(tabs[it]) } }
    LaunchedEffect(tab) { tabs.indexOf(tab).let { if (pager.settledPage != it && !pager.isScrollInProgress) pager.animateScrollToPage(it) } }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(pager.currentPage, edgePadding = 8.dp) {
            tabs.forEachIndexed { i, t ->
                val sel = pager.currentPage == i
                Tab(sel, { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t.title, maxLines = 1) }, icon = { Icon(t.icon(sel), null, Modifier.size(22.dp)) })
            }
        }
        AnimatedVisibility(cs.youtubeConnection?.expired == true && !bannerDismissed, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            YoutubeBanner(cs.youtubeConnection?.message, onDismiss = { bannerDismissed = true })
        }
        // pages next to the visible one stay composed, so a swipe never shows an empty page; each page keeps its own scroll state
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
            when (val t = tabs[page]) {
                StatsTab.Content -> ContentListScreen(cs, content, openContent, openSettings)
                StatsTab.History -> if (cs.hasKey) ServerHistoryScreen(cs, content, env.now, env.zone, openContent)
                else if (stats.history.file == null && stats.history.loaded) ConnectCard("History charts every post over time (views, likes, comments, watch time). It needs your server's app key.", openSettings)
                else PullToRefreshBox(stats.history.loading || stats.loading, onRefresh, Modifier.fillMaxSize()) {
                    HistoryScreen(stats.history.copy(file = stats.history.file?.withoutHidden(cs.hiddenUrls)), choice, onChoice, env.now, env.zone, openHistory)
                }
                else -> Column(Modifier.fillMaxSize()) {
                    val data = remember(stats.data, cs.analyst, cs.hiddenUrls) { stats.data.withAnalyst(cs.analyst)?.withoutHidden(cs.hiddenUrls) }
                    if (data != null && stats.notice != null) Notice(stats.notice)
                    PullToRefreshBox(stats.loading, onRefresh, Modifier.fillMaxSize()) {
                        when {
                            data == null -> EmptyState(stats)
                            t == StatsTab.Overview -> OverviewScreen(data, stats.fetchedAt, content)
                            t == StatsTab.Posts -> PostsScreen(data, cs.urlSelection, postsFilter, onPostsFilter, content::toggleUrl) { openPost(it.toRef()) }
                            t == StatsTab.Upcoming -> UpcomingScreen(data, env.today, env.now, cs.posts.takeIf { cs.hasKey && cs.loaded }) { openPost(it.toRef()) }
                        }
                    }
                }
            }
        }
    }
}

/** Gentle heads-up when the server lost its YouTube login: watch time and Analytics numbers stop updating. */
@Composable
private fun YoutubeBanner(message: String?, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text("YouTube connection expired. Reconnect it on the server's setup page to keep watch time up to date." + (message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            TextButton(onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun GigsHost(
    gs: GigsState, gigs: GigsModel, fs: FormatsState, formats: FormatsModel, tab: GigsTab, onTab: (GigsTab) -> Unit,
    openGig: (Gig) -> Unit, openFormat: (SciFormat) -> Unit, openSettings: () -> Unit,
) {
    val tabs = GigsTab.entries
    val pager = rememberPagerState(initialPage = tabs.indexOf(tab)) { tabs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { onTab(tabs[it]) } }
    // the Formats page is on screen: its new finds count as seen (also ones that arrive while it is open)
    LaunchedEffect(pager.settledPage, fs.items.size, fs.loaded) { if (tabs[pager.settledPage] == GigsTab.Formats) formats.markSeen() }
    LaunchedEffect(tab) { tabs.indexOf(tab).let { if (pager.settledPage != it && !pager.isScrollInProgress) pager.animateScrollToPage(it) } }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(pager.currentPage) {
            tabs.forEachIndexed { i, t -> Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t.title, maxLines = 1) }, icon = {
                val n = if (t == GigsTab.Formats) fs.unseenCount else 0
                if (n > 0) BadgedBox({ InfoBadge(n) }) { Icon(t.icon, null, Modifier.size(22.dp)) } else Icon(t.icon, null, Modifier.size(22.dp))
            }) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
            when (tabs[page]) {
                GigsTab.Gigs -> GigsListScreen(gs, gigs, openGig, openSettings)
                GigsTab.Formats -> FormatsListScreen(fs, formats, openFormat, openSettings)
            }
        }
    }
}

/** Blue count badge for news that can wait (new idea suggestions, new formats); red stays for unanswered comments. */
@Composable
fun InfoBadge(n: Int) {
    Badge(containerColor = InfoBlue, contentColor = Color.White) { Text(if (n > 99) "99+" else n.toString()) }
}

val InfoBlue = Color(0xFF2F6FED)
