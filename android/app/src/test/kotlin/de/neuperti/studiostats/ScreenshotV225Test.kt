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

/** Version 2.25: Post detail, open-externally icon on the Posts list. PNGs go to build/shots/v2.25. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV225Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.25"
    private val today = LocalDate.of(2026, 12, 14)
    private val env = Env(today, Sample.now, ZoneId.of("Europe/Berlin"))
    private val data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!
    private val stats = UiState(data = data, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, nav: NavInit, height: Int = 1500, setup: TestModels.() -> Unit = {}) {
        RuntimeEnvironment.setQualifiers("+w393dp-h${height}dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    // Instagram reel 11 of content 1, with its 7 day series from the content detail
    private val withSeries: TestModels.() -> Unit = {
        val p = Sample.detail.posts.first { it.id == 11L }
        content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true, postDetail = PostDetailState(11, "7d", p)))
    }
    private val ref11 = Sample.posts.first { it.id == 11L }.let { PostRef(it.platform, it.url, it.title, "Reel", "2026-12-13") }
    private val noMatch = Post(platform = "dailymotion", title = "Ein Knopf im Untermenü: Wie Design Gesetze aushebelt", type = "Long-form video", published = "2026-12-14",
        views = 0.0, likes = 1.0, comments = 0.0, url = "https://www.dailymotion.com/video/xc55ooe").toRef()

    @Test fun detailLight() = shot("1_post_detail", false, NavInit(sub = "post", post = ref11), 1400, withSeries)
    @Test fun detailDark() = shot("1_post_detail", true, NavInit(sub = "post", post = ref11), 1400, withSeries)
    @Test fun listLight() = shot("2_posts_list_open_icon", false, NavInit(MainTab.Stats, StatsTab.Posts))
    @Test fun listDark() = shot("2_posts_list_open_icon", true, NavInit(MainTab.Stats, StatsTab.Posts))
    @Test fun noMatchLight() = shot("3_post_detail_stats_json_only", false, NavInit(sub = "post", post = noMatch), 1100)
    @Test fun noMatchDark() = shot("3_post_detail_stats_json_only", true, NavInit(sub = "post", post = noMatch), 1100)

    @Test fun fixtureResolvesToParentPost() {
        assertEquals(11L, matchServerPost(ref11.platform, ref11.url, ref11.title, ref11.date, Sample.posts)?.id)
        assertEquals(1L, matchServerPost(ref11.platform, ref11.url, ref11.title, ref11.date, Sample.posts)?.contentId)
    }
}
