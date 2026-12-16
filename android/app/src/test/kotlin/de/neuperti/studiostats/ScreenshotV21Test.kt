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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

/** Version 2.1 screens with injected fake data (no network). PNGs go to build/shots/v2.1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV21Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.1"
    private val berlin = ZoneId.of("Europe/Berlin")
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, berlin)
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false, e: Env = env, settings: SettingsUi = SettingsUi(hasKey = true), freeze: Boolean = false, setup: TestModels.() -> Unit) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h1500dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, settings, m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, e, nav) } }
        if (freeze) rule.mainClock.autoAdvance = false else rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val contentList: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true)) }
    private val detail: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, detail = DetailState(1, "7d", Sample.detail))) }
    private val comments: TestModels.() -> Unit = { comments.preset(CommentsState(hasKey = true, comments = Sample.comments, outbox = Sample.outbox, unansweredCount = 7, loaded = true)) }
    private val ytBanner: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, youtubeConnection = YoutubeConnection("expired"))) }

    @Test fun contentListLight() = shot("1_content_list", false, NavInit(MainTab.Stats), setup = contentList)
    @Test fun contentListDark() = shot("1_content_list", true, NavInit(MainTab.Stats), setup = contentList)
    @Test fun contentBannerLight() = shot("1_content_list_youtube_expired", false, NavInit(MainTab.Stats), setup = ytBanner)
    @Test fun contentDetailLight() = shot("2_content_detail", false, NavInit(sub = "content:1"), tall = true, setup = detail)
    @Test fun contentDetailDark() = shot("2_content_detail", true, NavInit(sub = "content:1"), tall = true, setup = detail)
    @Test fun commentsLight() = shot("3_comments", false, NavInit(MainTab.Comments), tall = true, setup = comments)
    @Test fun commentsDark() = shot("3_comments", true, NavInit(MainTab.Comments), tall = true, setup = comments)
    @Test fun overviewLight() = shot("4_overview", false, NavInit(stats = StatsTab.Overview), tall = true, setup = contentList)
    @Test fun overviewDark() = shot("4_overview", true, NavInit(stats = StatsTab.Overview), tall = true, setup = contentList)
    @Test fun postsLight() = shot("5_posts", false, NavInit(stats = StatsTab.Posts), setup = contentList)
    @Test fun postsDark() = shot("5_posts", true, NavInit(stats = StatsTab.Posts), setup = contentList)
    @Test fun settingsLight() = shot("6_settings", false, NavInit(sub = "settings"), tall = true) {}
    @Test fun upcomingLight() = shot("7_upcoming", false, NavInit(stats = StatsTab.Upcoming), setup = contentList)
    @Test fun loadingLight() = shot("9_loading_skeleton", false, NavInit(MainTab.Stats), setup = { content.preset(ContentState(hasKey = true)) }, freeze = true)
}
