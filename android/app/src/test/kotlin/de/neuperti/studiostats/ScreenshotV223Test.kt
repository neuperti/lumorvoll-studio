package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Version 2.23: Home tab, Analyst card, Upcoming with now line, possible merge matches. PNGs go to build/shots/v2.23. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV223Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.23"
    private val today = LocalDate.of(2026, 12, 14)
    private val env = Env(today, Sample.now, ZoneId.of("Europe/Berlin"))    // 13:00 in Berlin
    private val base = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!
    private val data = base.copy(upcoming = base.upcoming + listOf(
        Upcoming("2026-12-14", "10:30", "linkedin", "Wer hat den Hashtag erfunden?", "LinkedIn-Short"),
        Upcoming("2026-12-14", "11:00", "youtube", "Der digitale Euro, einfach erklärt", "Short", done = true),
        Upcoming("2026-12-14", "18:05", "instagram", "Warum Firmen KI wie Magie verkaufen", "Reel (stark)"),
        Upcoming("2026-12-14", "19:00", "youtube", "Warum Firmen KI wie Magie verkaufen", "Reel (stark)"),
    ))
    private val stats = UiState(data = data, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false, height: Int = 1500, setup: TestModels.() -> Unit) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h${height}dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val home: TestModels.() -> Unit = {
        content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true))
        comments.preset(CommentsState(hasKey = true, comments = Sample.comments, unansweredCount = 7, loaded = true))
        gigs.preset(GigsState(hasKey = true, today = today, loaded = true, items = listOf(
            Gig(1, "u1", "2026-12-18", "19:00", title = "Science Slam Berlin", city = "Berlin", venue = "Urania"),
            Gig(2, "u2", "2027-01-30", title = "Keynote Wissenschaftsjahr", city = "Leipzig"))))
        formats.preset(FormatsState(hasKey = true, today = today, loaded = true, items = listOf(
            SciFormat(1, "f1", "FameLab Germany 2027", deadline = "2026-12-19", prestige = "hoch"),
            SciFormat(2, "f2", "Forschergeist Podcast Call", deadline = "2026-12-24", deadlineEstimated = true),
            SciFormat(3, "f3", "Too far away", deadline = "2027-02-01"))))
        ideas.preset(IdeasState(hasKey = true, loaded = true, items = Sample.ideas.take(2).mapIndexed { i, x -> x.copy(board = "pinned", pinOrder = i) } + Sample.ideas.drop(2)))
    }

    // detail of content 1 plus another item (7) with a 53 s video on a platform item 1 is not on
    private val match: TestModels.() -> Unit = {
        val other = ContentItem(7, "Warum ich keine Presets mehr nutze (Dailymotion-Schnitt)", kind = "short", postsCount = 1, createdAt = "2026-12-11T09:00:00.000Z")
        val otherPost = ApiPost(71, 7, "auto", "dailymotion", "dm71", "https://example.test/71", other.title, "video", "2026-12-13T19:00:00Z", durationS = 53, latest = Metrics(views = 240, likes = 9))
        val items = Sample.items + other
        val posts = Sample.posts + otherPost
        content.preset(ContentState(hasKey = true, rows = contentRows(items, posts), posts = posts, loaded = true, detail = DetailState(1, "7d", Sample.detail)))
    }

    @Test fun homeLight() = shot("1_home", false, NavInit(), tall = true, setup = home)
    @Test fun homeDark() = shot("1_home", true, NavInit(), tall = true, setup = home)
    @Test fun overviewAnalystLight() = shot("2_overview_analyst", false, NavInit(MainTab.Stats, StatsTab.Overview), tall = true) {}
    @Test fun overviewAnalystDark() = shot("2_overview_analyst", true, NavInit(MainTab.Stats, StatsTab.Overview), tall = true) {}
    @Test fun upcomingLight() = shot("3_upcoming_now_line", false, NavInit(MainTab.Stats, StatsTab.Upcoming), tall = true) {}
    @Test fun upcomingDark() = shot("3_upcoming_now_line", true, NavInit(MainTab.Stats, StatsTab.Upcoming), tall = true) {}
    @Test fun matchLight() = shot("4_content_possible_match", false, NavInit(sub = "content:1"), tall = true, height = 2500, setup = match)
    @Test fun matchDark() = shot("4_content_possible_match", true, NavInit(sub = "content:1"), tall = true, height = 2500, setup = match)

    @Test fun matchFixtureOffersTheDailymotionCut() {
        val m = TestModels().apply(match)
        val s = m.content.state.value
        assertEquals(listOf(7L), mergeCandidates(Sample.detail, s.rows, s.posts).map { it.item.id })
    }
}
