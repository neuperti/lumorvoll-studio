package de.neuperti.studiostats.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.updateAll
import de.neuperti.studiostats.data.Dashboard
import de.neuperti.studiostats.data.WidgetSnapshot
import de.neuperti.studiostats.data.buildWidgetSnapshot
import de.neuperti.studiostats.data.parseWidgetSnapshot
import de.neuperti.studiostats.data.writeWidgetSnapshotIfChanged
import de.neuperti.studiostats.ui.DismissedWarnings
import de.neuperti.studiostats.ui.Env
import de.neuperti.studiostats.vm.CommentsState
import de.neuperti.studiostats.vm.ContentState
import de.neuperti.studiostats.vm.FormatsState
import de.neuperti.studiostats.vm.GigsState
import de.neuperti.studiostats.vm.IdeasState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** filesDir/widgets.json: written by the app, read by the widgets. */
object WidgetStore {
    fun file(ctx: Context) = File(ctx.filesDir, "widgets.json")
    fun read(ctx: Context): WidgetSnapshot? = parseWidgetSnapshot(runCatching { file(ctx).readText() }.getOrNull())
}

/** Every widget, so one change can refresh them all. */
fun allWidgets(): List<GlanceAppWidget> = listOf(
    TodayPostsWidget(), NextPostWidget(), CommentsWidget(), GigsWidget(), ApplyNextWidget(), DeadlinesWidget(),
    StatsWidget(), LiveFollowersWidget(), TopContentWidget(), WatchTimeWidget(), PinnedIdeasWidget(), IdeasBoardWidget(),
)

/** Rebuilds the snapshot, writes it only when something changed, and then redraws the widgets. */
suspend fun syncWidgets(ctx: Context, snap: WidgetSnapshot) {
    val changed = withContext(Dispatchers.IO) { runCatching { writeWidgetSnapshotIfChanged(WidgetStore.file(ctx), snap) }.getOrDefault(false) }
    if (changed) allWidgets().forEach { runCatching { it.updateAll(ctx) } }
}

/** Keeps the widgets current while the app is open: one effect, re-run when any input or the minute changes. */
@Composable
fun WidgetSyncEffect(d: Dashboard?, cs: ContentState, ms: CommentsState, gs: GigsState, fs: FormatsState, ids: IdeasState, env: Env) {
    val ctx = LocalContext.current.applicationContext
    val dismissed by remember { DismissedWarnings.keys(ctx) }.collectAsState()
    val minute by produceState(0L) { while (true) { value = System.currentTimeMillis() / 60_000; delay(60_000 - System.currentTimeMillis() % 60_000) } }
    LaunchedEffect(d, cs.rows, cs.posts, cs.loaded, cs.hasKey, ms.comments, ms.unansweredCount, ms.loaded, gs.items, gs.hidden, gs.loaded,
        fs.items, fs.loaded, ids.items, ids.hidden, ids.prevSeen, ids.loaded, dismissed, minute) {
        withContext(Dispatchers.Default) {
            runCatching { syncWidgets(ctx, buildWidgetSnapshot(d, cs, ms, gs, fs, ids, LocalDate.now(env.zone), Instant.now(), env.zone, dismissed)) }
        }
    }
}
