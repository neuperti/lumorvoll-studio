package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.math.exp

/** Version 2.4 screens (single-platform filter, tab icons, History from the server) with fake data. PNGs go to build/shots/v2.4. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV24Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.4"
    private val berlin = ZoneId.of("Europe/Berlin")
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, berlin)
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, nav: NavInit, setup: TestModels.() -> Unit) {
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private fun iso(i: Instant) = i.toString().let { if (it.length == 17) it.replace("Z", ":00Z") else it }

    // content items: the sample ones plus two that live on one platform only (candidates for merging)
    private val items = Sample.items + listOf(
        ContentItem(7, "Weekend vlog: Hamburg harbour", kind = "long", postsCount = 1, createdAt = "2026-12-13T18:00:00.000Z"),
        ContentItem(8, "Poll: which lens next?", kind = "text", postsCount = 1, createdAt = "2026-12-11T18:00:00.000Z"),
    )
    private val extraPosts = listOf(
        ApiPost(71, 7, "auto", "youtube", "x71", "https://example.test/71", "Weekend vlog: Hamburg harbour", "long", iso(Sample.now.minusSeconds(40 * 3600)), latest = Metrics(iso(Sample.now), 5300, likes = 310, comments = 28)),
        ApiPost(81, 8, "auto", "linkedin", "x81", "https://example.test/81", "Poll: which lens next?", "text", iso(Sample.now.minusSeconds(90 * 3600)), latest = Metrics(iso(Sample.now), 1900, likes = 77, comments = 31)),
    )
    private val allPosts = Sample.posts + extraPosts
    private val singleFilter: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = contentRows(items, allPosts), posts = allPosts, loaded = true, singlePlatform = true)) }

    /** 7 days: a reading every 4 h before 48 h ago, every hour after; views in a daily rhythm with a peak yesterday evening. */
    private val historyPost: ApiPost = run {
        val base = Sample.posts.first { it.id == 11L }
        val steps = (0..168).filter { k -> k >= 48 && k % 4 == 0 || k < 48 }.sortedDescending()
        var views = 0.0
        var prevAge = 168
        val series = steps.map { k ->
            val age = 168 - k
            val rate = 38 * exp(-age / 60.0) + 90 * exp(-((age - 120) * (age - 120)) / 90.0)
            views += rate * (age - prevAge).coerceAtLeast(0); prevAge = age
            val v = views.toLong() + 200
            Metrics(iso(Sample.now.minusSeconds(k * 3600L)), v, reach = v * 85 / 100, likes = v / 20, comments = v / 400, watchMinutes = v * 0.5)
        }
        val gains = series.zipWithNext().filter { (a, b) -> isoMinute(b.ts)!! - isoMinute(a.ts)!! == 60L }.map { (a, b) ->
            HourGainDto(b.ts?.replace(Regex(":\\d\\d:00Z"), ":00:00Z").let { iso(Instant.parse(a.ts!!).plusSeconds(0)).substring(0, 14) + "00:00Z" }, (b.views!! - a.views!!).toDouble(), 1, (b.views!! - a.views!!).toDouble())
        }
        base.copy(range = "7d", series = series, hourly = Hourly("views", gains, gains.maxByOrNull { it.perHour }), serverTime = "2026-12-14T12:00:00.123Z")
    }
    private val history: TestModels.() -> Unit = {
        content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true,
            history = ServerHistory(selectedId = 11, range = "7d", metric = HMetric.Views, post = historyPost)))
    }
    private val historyLikes: TestModels.() -> Unit = {
        content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true,
            history = ServerHistory(selectedId = 11, range = "48h", metric = HMetric.WatchTime, post = historyPost)))
    }

    @Test fun singleLight() = shot("1_content_single_platform", false, NavInit(MainTab.Stats), singleFilter)
    @Test fun singleDark() = shot("1_content_single_platform", true, NavInit(MainTab.Stats), singleFilter)
    @Test fun tabsLight() = shot("2_tab_row_overview", false, NavInit(stats = StatsTab.Overview)) { content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true)) }
    @Test fun tabsDark() = shot("2_tab_row_upcoming", true, NavInit(stats = StatsTab.Upcoming)) { content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true)) }
    @Test fun historyLight() = shot("3_history_server", false, NavInit(stats = StatsTab.History), history)
    @Test fun historyDark() = shot("3_history_server", true, NavInit(stats = StatsTab.History), history)
    @Test fun historyWatchLight() = shot("4_history_watch_48h", false, NavInit(stats = StatsTab.History), historyLikes)
    @Test fun historyWatchDark() = shot("4_history_watch_48h", true, NavInit(stats = StatsTab.History), historyLikes)
}
