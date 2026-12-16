package de.neuperti.studiostats

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import java.time.LocalDate
import java.time.ZoneId

/** Version 2.35: coming back from a detail keeps the list where it was; the format detail has a Pin button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScrollKeepTest {
    @get:Rule val rule = createComposeRule()
    private val today = LocalDate.of(2026, 12, 14)
    private val env = Env(today, Sample.now, ZoneId.of("Europe/Berlin"))
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)
    private val formats = (1..30L).map { i ->
        SciFormat(i, "f$i", "Format number $i", "Preis", "mittel", "ja", "Beschreibung $i", "Bewerbung $i", "2027-01-%02d".format(i), false, null, null, "https://example.test/$i", "2026-12-01")
    }

    @Test fun formatsListKeepsScrollAfterDetail() {
        val m = TestModels().apply { this.formats.preset(FormatsState(hasKey = true, items = this@ScrollKeepTest.formats, loaded = true, today = today)) }
        rule.setContent { StudioTheme(dark = false, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, NavInit(MainTab.Gigs, gigs = GigsTab.Formats)) } }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))[0].performScrollToNode(hasText("Format number 25"))
        rule.waitForIdle()
        rule.onNodeWithText("Format number 25").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Pin").assertExists()
        File("build/shots/v2.35").mkdirs()
        rule.onRoot().captureRoboImage("build/shots/v2.35/1_format_detail_pin.png")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Format number 25").assertIsDisplayed()
        rule.onNodeWithText("Format number 1", substring = false).assertDoesNotExist()
    }
}
