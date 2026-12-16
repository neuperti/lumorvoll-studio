package de.neuperti.studiostats

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.widget.*
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/** Renders widgets from a snapshot without a launcher: checks what each size says. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetRenderTest {
    private val now = Instant.parse("2026-12-14T12:00:00Z")
    private val snap = WidgetSnapshot(
        generated = now.toString(), loaded = true, week = "2026-W50",
        todayPosts = listOf(
            WSlot("09:00", "2026-12-14T08:00:00Z", "youtube", "Morning short", "done"),
            WSlot("18:05", "2026-12-14T17:05:00Z", "instagram", "Evening reel", "upcoming"),
            WSlot("20:00", "2026-12-14T19:00:00Z", "linkedin", "Late text", "upcoming"),
        ),
        commentTotal = 7, commentPlatforms = listOf(WCount("instagram", 4), WCount("youtube", 3)),
        comments = listOf(WComment(1, "instagram", "anna.photo", "Great tip, which preset?"), WComment(2, "youtube", "Bob", "Nice video")),
        kpis = listOf(WKpi("Views", "views", 4500.0, 1500.0), WKpi("Followers", "followers", 196.0, 20.0), WKpi("New followers", "newFollowers", 20.0, 5.0), WKpi("Interactions", "interactions", 120.0, -4.0)),
        weekly = (1..12).map { WPoint("2026-W$it", it * 100.0) },
        ideaCounts = listOf(14, 5, 22, 31), newIdeas = 3,
        pinned = listOf(WIdea(1, "🎬", "Why vinyl is back"), WIdea(2, "💡", "Digital euro")), pinnedCount = 2,
    )
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun render(w: StudioWidget, size: DpSize, s: WidgetSnapshot?, check: androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest.() -> Unit) = runTest {
        runGlanceAppWidgetUnitTest {
            setContext(ctx)
            setAppWidgetSize(size)
            provideComposable { GlanceTheme { w.Root(s, size, now) } }
            check()
        }
    }

    @Test fun beforeFirstLoad() = render(CommentsWidget(), SIZE_S, null) { onNode(hasText("Open the app once to load data")).assertExists() }
    @Test fun todayPostsSmall() = render(TodayPostsWidget(), SIZE_S, snap) { onNode(hasText("1 of 3")).assertExists(); onNode(hasText("18:05")).assertExists() }
    @Test fun todayPostsMedium() = render(TodayPostsWidget(), SIZE_M, snap) { onNode(hasText("Evening reel")).assertExists(); onNode(hasText("Late text")).assertExists() }
    @Test fun commentsSmall() = render(CommentsWidget(), SIZE_S, snap) { onNode(hasText("7")).assertExists(); onNode(hasText("unanswered")).assertExists() }
    @Test fun commentsMedium() = render(CommentsWidget(), SIZE_M, snap) { onNode(hasText("anna.photo")).assertExists() }
    @Test fun commentsEmpty() = render(CommentsWidget(), SIZE_M, snap.copy(commentTotal = 0, comments = emptyList())) { onNode(hasText("All answered")).assertExists() }
    @Test fun statsMedium() = render(StatsWidget(), SIZE_M, snap) { onNode(hasText("4.5K")).assertExists(); onNode(hasText("Followers")).assertExists() }
    @Test fun statsLargeHasChart() = render(StatsWidget(), SIZE_L, snap) { onNode(hasText("4.5K")).assertExists() }
    @Test fun ideasBoardSmall() = render(IdeasBoardWidget(), SIZE_S, snap) { onNode(hasText("Archive")).assertExists(); onNode(hasText("31")).assertExists() }
    @Test fun ideasBoardMedium() = render(IdeasBoardWidget(), SIZE_M, snap) { onNode(hasText("3 new suggestions in the inbox")).assertExists() }
    @Test fun pinnedIdeasMedium() = render(PinnedIdeasWidget(), SIZE_M, snap) { onNode(hasText("Why vinyl is back")).assertExists() }
    @Test fun emptyTexts() {
        render(GigsWidget(), SIZE_S, snap) { onNode(hasText("No upcoming gigs")).assertExists() }
        render(ApplyNextWidget(), SIZE_M, snap) { onNode(hasText("No open calls right now")).assertExists() }
        render(DeadlinesWidget(), SIZE_S, snap) { onNode(hasText("No deadlines in the next 14 days")).assertExists() }
    }
}
