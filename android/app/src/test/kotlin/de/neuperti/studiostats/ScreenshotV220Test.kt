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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Version 2.20: content kinds (colour tile + label) and greyed-out platforms an item should still go to. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV220Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.20"
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, kind: ContentKind? = null) {
        val m = TestModels().apply { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, kind = kind)) }
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, java.time.ZoneId.of("Europe/Berlin")), NavInit(stats = StatsTab.Content)) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun contentKindsLight() = shot("1_content_kinds", false)
    @Test fun contentKindsDark() = shot("1_content_kinds", true)
    @Test fun contentKindFilter() = shot("2_content_filter_long", false, ContentKind.Long)

    @Test fun kindFilterKeepsOnlyThatType() {
        val rows = Sample.rows.filterSort("", ContentSort.Newest, false, ContentKind.Long)
        assertEquals(setOf("long"), rows.map { it.item.kind }.toSet())
        assertEquals(Sample.rows.size, Sample.rows.filterSort("", ContentSort.Newest, false, null).size)
    }

    @Test fun missingPlatformsFollowTheKind() {
        assertEquals(listOf("instagram" to true, "youtube" to true, "mastodon" to false, "dailymotion" to false, "pixelfed" to false, "loops" to false),
            platformsWithMissing(ContentKind.Short, listOf("instagram", "youtube")))
        assertEquals(listOf("linkedin" to true, "youtube" to true, "mastodon" to false, "dailymotion" to false, "peertube" to false),
            platformsWithMissing(ContentKind.Long, listOf("linkedin", "youtube")))
        assertEquals(listOf("linkedin" to true), platformsWithMissing(ContentKind.of("text"), listOf("linkedin")))
    }
}
