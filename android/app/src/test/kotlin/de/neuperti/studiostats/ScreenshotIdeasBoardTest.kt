package de.neuperti.studiostats

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

/** Ideas Kanban (Mac 2.52 port): board on a phone, quick capture, move sheet, detail with saturation. PNGs go to build/shots/ideas-board. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotIdeasBoardTest {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir")?.let { "$it/ideas-board" } ?: "build/shots/ideas-board"
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, ZoneId.of("Europe/Berlin"))
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private val ideas = listOf(
        Idea(1, "Radium im Alltag", "Warum Uhren früher leuchteten und was davon übrig ist.", icon = "🧪", board = "pinned", pinOrder = 1, slug = "radium", sat = 70, addedAt = "2026-12-01T08:00:00Z",
            research = buildJsonObject { put("pitch", "Jahrestag der Entdeckung") }),
        Idea(2, "Neuralese: Wenn KIs in ihrer eigenen Sprache denken", titleEn = "Neuralese", icon = "🧠", board = "pinned", pinOrder = 2, slug = "neuralese", suggested = true, sat = 15, addedAt = "2026-12-08T08:00:00Z"),
        Idea(3, "Deine Wetter-App weiß, wo du schläfst", titleEn = "Your weather app knows where you sleep", icon = "📍", slug = "location-data", suggested = true, sat = 20, addedAt = "2026-12-14T07:45:09Z"),
        Idea(4, "Prediction Markets: Wetten auf die Zukunft", titleEn = "Prediction markets", icon = "🎲", slug = "prediction-markets", suggested = true, sat = 45, addedAt = "2026-12-10T08:00:00Z", board = "backlogged"),
        Idea(5, "Der Bezahlkumpel und andere Datenfreunde", body = "Idee aus dem Auto", board = "pinned", pinOrder = 3, addedAt = "2026-12-14T10:00:00Z"),
        Idea(6, "Ist der digitale Euro die Zukunft?", icon = "💶", slug = "euro", suggested = true, sat = 82, addedAt = "2026-12-13T08:00:00Z"),
    )

    private fun app(dark: Boolean, nav: NavInit, state: IdeasState) {
        val m = TestModels().apply { this.ideas.preset(state) }
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
    }

    private fun shot(name: String, dark: Boolean) {
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private fun st(col: IdeaColumn = IdeaColumn.Pinned, vararg extra: Pair<String, Any>) =
        IdeasState(hasKey = true, items = ideas, loaded = true, column = col)

    @Test fun boardPinnedLight() { app(false, NavInit(MainTab.Ideas), st()); shot("1_board_pinned", false) }
    @Test fun boardPinnedDark() { app(true, NavInit(MainTab.Ideas), st()); shot("1_board_pinned", true) }
    @Test fun boardInboxLight() { app(false, NavInit(MainTab.Ideas), st(IdeaColumn.Inbox)); shot("2_board_inbox", false) }
    @Test fun boardInboxDark() { app(true, NavInit(MainTab.Ideas), st(IdeaColumn.Inbox)); shot("2_board_inbox", true) }
    @Test fun moveSheetLight() { app(false, NavInit(MainTab.Ideas), st().copy(moveFor = setOf(2L))); shot("3_move_sheet", false) }
    @Test fun detailSaturationLight() { app(false, NavInit(MainTab.Ideas, sub = "idea:1"), st()); shot("5_detail_saturation", false) }
    @Test fun detailSaturationDark() { app(true, NavInit(MainTab.Ideas, sub = "idea:6"), st()); shot("5_detail_saturation", true) }

    @Test fun quickCaptureLight() = capture(false, "Ist der digitale Euro die Zukunft?", "4_quick_capture")
    @Test fun quickCaptureDark() = capture(true, "Ist der digitale Euro die Zukunft?", "4_quick_capture")

    private fun capture(dark: Boolean, title: String, name: String) {
        val m = TestModels()
        rule.setContent { StudioTheme(dark = dark, dynamic = false) { QuickCaptureSheet(m.ideas, onDismiss = {}) } }
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput(title)
        shot(name, dark)
    }
}
