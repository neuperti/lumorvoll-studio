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
import java.time.ZoneId

/** Version 2.11: Ideas filters as swipeable pages, multi-select in Ideas and Comments. PNGs go to build/shots/v2.12. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV211Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.12"
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, ZoneId.of("Europe/Berlin"))
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private val ideas = listOf(
        Idea(1, "Radium im Alltag", icon = "🧪", board = "pinned", pinOrder = 1, slug = "radium", sat = 70, addedAt = "2026-12-01T08:00:00Z"),
        Idea(2, "Neuralese: Wenn KIs in ihrer eigenen Sprache denken", titleEn = "Neuralese", icon = "🧠", board = "pinned", pinOrder = 2, slug = "neuralese", suggested = true, sat = 15, addedAt = "2026-12-08T08:00:00Z"),
        Idea(3, "Deine Wetter-App weiß, wo du schläfst", titleEn = "Your weather app knows where you sleep", icon = "📍", slug = "location-data", suggested = true, sat = 20, addedAt = "2026-12-14T07:45:09Z"),
        Idea(4, "Prediction Markets: Wetten auf die Zukunft", titleEn = "Prediction markets", icon = "🎲", slug = "prediction-markets", suggested = true, sat = 65, addedAt = "2026-12-10T08:00:00Z", board = "backlogged"),
        Idea(5, "Der Bezahlkumpel und andere Datenfreunde", body = "Idee aus dem Auto", board = "pinned", pinOrder = 3, addedAt = "2026-12-14T10:00:00Z"),
    )

    private fun shot(name: String, dark: Boolean, nav: NavInit, setup: TestModels.() -> Unit) {
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val ideasSel: TestModels.() -> Unit = { this.ideas.preset(IdeasState(hasKey = true, items = this@ScreenshotV211Test.ideas, loaded = true, prevSeen = "2026-12-13T20:00:00Z", selection = setOf(3L, 4L))) }
    private val ideasBacklog: TestModels.() -> Unit = { this.ideas.preset(IdeasState(hasKey = true, items = this@ScreenshotV211Test.ideas, loaded = true, prevSeen = "2026-12-13T20:00:00Z", section = IdeaSection.Backlog)) }

    private val commentsSel: TestModels.() -> Unit = { comments.preset(CommentsState(hasKey = true, comments = Sample.comments, outbox = Sample.outbox, unansweredCount = 7, loaded = true,
        selection = Sample.comments.take(2).map { it.id }.toSet())) }

    @Test fun commentsSelectLight() = shot("3_comments_select", false, NavInit(MainTab.Comments), commentsSel)
    @Test fun ideasSelectLight() = shot("1_ideas_select", false, NavInit(MainTab.Ideas), ideasSel)
    @Test fun ideasSelectDark() = shot("1_ideas_select", true, NavInit(MainTab.Ideas), ideasSel)
    @Test fun ideasBacklogPage() = shot("2_ideas_backlog_page", false, NavInit(MainTab.Ideas), ideasBacklog)
}
