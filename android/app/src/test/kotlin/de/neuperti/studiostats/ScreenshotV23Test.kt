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

/** Version 2.3 screens (selection mode, hidden items) with injected fake data (no network). PNGs go to build/shots/v2.3. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV23Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.3"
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

    private val topUrls = stats.data!!.latestPosts().sortedBy(PostSort.Views).mapNotNull { it.url?.trim() }
    private val selectedContent: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, selection = Selection(setOf(1L, 3L)))) }
    private val selectedPosts: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, urlSelection = Selection(setOf(topUrls[0], topUrls[2])))) }
    private val hiddenScreen: TestModels.() -> Unit = {
        val hidden = HiddenState(loaded = true,
            content = listOf(ContentItem(7, "Old gear review", kind = "long", postsCount = 3, hidden = true), ContentItem(8, "Test post, ignore", kind = "text", postsCount = 1, hidden = true)),
            posts = listOf(Sample.posts[12].copy(hidden = true, contentId = null, title = "Duplicate upload")),
            selection = Selection(setOf("c:8")))
        content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, hidden = hidden, hiddenUrls = setOf(topUrls[1])))
    }

    @Test fun contentSelectionLight() = shot("1_content_list_selection", false, NavInit(MainTab.Stats), setup = selectedContent)
    @Test fun contentSelectionDark() = shot("1_content_list_selection", true, NavInit(MainTab.Stats), setup = selectedContent)
    @Test fun postsSelectionLight() = shot("2_posts_selection", false, NavInit(stats = StatsTab.Posts), setup = selectedPosts)
    @Test fun postsSelectionDark() = shot("2_posts_selection", true, NavInit(stats = StatsTab.Posts), setup = selectedPosts)
    @Test fun hiddenLight() = shot("3_hidden_items", false, NavInit(sub = "hidden"), setup = hiddenScreen)
    @Test fun hiddenDark() = shot("3_hidden_items", true, NavInit(sub = "hidden"), setup = hiddenScreen)
    @Test fun settingsLight() = shot("4_settings", false, NavInit(sub = "settings"), tall = true) {}
}
