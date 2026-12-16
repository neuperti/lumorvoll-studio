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
import java.time.LocalDate
import java.time.ZoneId

/** Home with the real stats.json of 15 Dec evening (when present). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class RealDataHomeTest {
    @get:Rule val rule = createComposeRule()
    @Test fun home() {
        val f = File("/tmp/rd/data.json"); if (!f.exists()) return
        val d = parseDashboard(f.readText())!!
        val now = Instant.parse("2026-12-15T22:10:00Z"); val today = LocalDate.of(2026, 12, 15)
        val env = Env(today, now, ZoneId.of("Europe/Berlin"))
        val m = TestModels().apply {
            content.preset(ContentState(hasKey = true, rows = Sample.rows, posts = Sample.posts, loaded = true))
            comments.preset(CommentsState(hasKey = true, comments = Sample.comments, unansweredCount = 7, loaded = true))
            ideas.preset(IdeasState(hasKey = true, loaded = true, items = Sample.ideas))
        }
        rule.setContent { StudioTheme(dark = false, dynamic = false) {
            StudioApp(UiState(data = d, fetchedAt = 1, loaded = true), SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, NavInit()) } }
        rule.waitForIdle()
        File("build/shots/v3.0").mkdirs()
        rule.onRoot().captureRoboImage("build/shots/v3.0/realdata_home.png")
    }
}
