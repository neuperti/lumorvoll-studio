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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import de.neuperti.studiostats.data.*
import org.junit.Assert.assertEquals

/** Version 2.28: Overview chart Weekly / Daily / Hourly. PNGs in build/shots/v2.28. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV228ChartTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.30"
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun daily(): OverviewSeries {
        val days = (0 until 28).map { java.time.LocalDate.of(2026, 11, 18).plusDays(it.toLong()).toString() }
        fun ramp(base: Double, k: Int) = days.indices.map { i -> if (i < 26) null else base * (1 + (i * k) % 5) }
        return OverviewSeries("day", 28, days, listOf(
            BucketSeries("youtube", views = ramp(300.0, 3), interactions = ramp(20.0, 2), followers = days.indices.map { if (it >= 26) 120.0 + it else null }),
            BucketSeries("instagram", views = ramp(900.0, 2), interactions = ramp(60.0, 3)),
        ))
    }

    private fun shot(name: String, dark: Boolean, pick: String) {
        val m = TestModels()
        val weeks = stats.data!!.chartWeeks().size
        m.content.presetSeries("day", chartDays(weeks), daily())
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            androidx.compose.material3.Surface { de.neuperti.studiostats.ui.OverviewScreen(stats.data!!, stats.fetchedAt, m.content) } } }
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(androidx.compose.ui.test.hasText(pick))
        rule.onNodeWithText(pick).performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("Tap a platform to hide it"))
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun dailyLight() = shot("3_chart_daily", false, "Daily")
    @Test fun dailyDark() = shot("3_chart_daily", true, "Daily")

    @Test fun ranges() {
        assertEquals(java.time.LocalDate.of(2026, 12, 7), weekStart("2026-W50"))
        val today = java.time.LocalDate.of(2026, 12, 15)
        assertEquals(listOf("2026-W50", "2026-W51"), weeksInRange(listOf("2026-W48", "2026-W49", "2026-W50", "2026-W51"), 7, today))
        assertEquals(4, weeksInRange(listOf("2026-W48", "2026-W49", "2026-W50", "2026-W51"), null, today).size)
    }

    @Test fun helpers() {
        assertEquals(listOf(null, 5.0, 5.0, 7.0), BucketSeries(followers = listOf(null, 5.0, null, 7.0)).values(Metric.Followers))
        assertEquals("15 Dec 09h", bucketLabel("2026-12-15T09"))
        assertEquals("15 Dec", bucketLabel("2026-12-15"))
        assertEquals(1, firstWithData(listOf(listOf(null, 2.0), listOf(null, null))))
        assertEquals(120, chartDays(30))
    }
}
