package de.neuperti.studiostats.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.CommentsState
import de.neuperti.studiostats.vm.ContentState
import de.neuperti.studiostats.vm.FormatsState
import de.neuperti.studiostats.vm.GigsState
import de.neuperti.studiostats.vm.IdeasState

/** Where a Home widget leads. */
class HomeNav(
    val openStats: (StatsTab) -> Unit = {},
    val openTab: (MainTab) -> Unit = {},
    val openGigsTab: (GigsTab) -> Unit = {},
    val openGig: (Long) -> Unit = {},
    val openFormat: (Long) -> Unit = {},
    val openContent: (Long) -> Unit = {},
    val openComment: (Long) -> Unit = {},
    val openIdea: (Long) -> Unit = {},
)

/** Home: the widget board, fed from what the other tabs already loaded. */
@Composable
fun HomeScreen(
    d: Dashboard?, cs: ContentState, ms: CommentsState, gs: GigsState, fs: FormatsState, ids: IdeasState,
    env: Env, loading: Boolean, onRefresh: () -> Unit, nav: HomeNav,
) {
    val ctx = LocalContext.current
    val dismissed by remember { DismissedWarnings.keys(ctx) }.collectAsState()
    val settings by remember { BoardPrefs.state(ctx) }.collectAsState()
    var editing by rememberSaveable { mutableStateOf(false) }
    BackHandler(editing) { editing = false }

    val posts = cs.posts.takeIf { cs.hasKey && cs.loaded }
    val snap = remember(d, cs.rows, cs.posts, cs.loaded, cs.hasKey, ms.comments, ms.unansweredCount, gs.items, gs.hidden, fs.items, ids.items, ids.hidden, ids.prevSeen, dismissed, env.now, env.today) {
        buildWidgetSnapshot(d, cs, ms, gs, fs, ids, env.today, env.now, env.zone, dismissed)
    }
    val apply = remember(fs.items, fs.today) { applyNextCandidates(fs.items, fs.today) }
    val data = HomeData(
        snap = snap,
        missing = remember(d, posts, env.today, env.now, dismissed) { missingSlots(d, posts, env.today, env.now, dismissed) },
        analyst = d?.analyst?.firstOrNull(),
        best = remember(d, env.today) { bestPosts(d, env.today) },
        watch = remember(d) { watchByPlatform(d) },
        apply = apply, applyIndex = applyIndex(settings.apply, env.today, apply.size),
        today = env.today, now = env.now, zone = env.zone, hasKey = cs.hasKey,
    )
    val boardNav = BoardNav(
        section = { s ->
            when (s) {
                BoardSection.Upcoming -> nav.openStats(StatsTab.Upcoming)
                BoardSection.Content -> nav.openStats(StatsTab.Content)
                BoardSection.Overview -> nav.openStats(StatsTab.Overview)
                BoardSection.History -> nav.openStats(StatsTab.History)
                BoardSection.Posts -> nav.openStats(StatsTab.Posts)
                BoardSection.Comments -> nav.openTab(MainTab.Comments)
                BoardSection.Ideas -> nav.openTab(MainTab.Ideas)
                BoardSection.Gigs -> nav.openGigsTab(GigsTab.Gigs)
                BoardSection.Formats -> nav.openGigsTab(GigsTab.Formats)
            }
        },
        gig = nav.openGig, format = nav.openFormat, comment = nav.openComment, idea = nav.openIdea, content = nav.openContent,
        url = openUrl(),
        anotherApply = { BoardPrefs.update(ctx) { it.copy(apply = "${env.today}|${data.applyIndex + 1}") } },
    )
    HomeBoard(data, boardNav, loading, onRefresh, editing) { editing = it }
}
