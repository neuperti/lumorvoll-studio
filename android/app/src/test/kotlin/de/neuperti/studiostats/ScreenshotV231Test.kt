package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.Instant
import java.time.LocalDate

/** Version 2.31: Upcoming confirms past posts against the server; a missing one gets a red warning. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV231Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.31"

    @Test fun upcomingChecks() {
        val plan = listOf(
            Upcoming("2026-12-15", "10:30", "linkedin", "Ist KI männlich?", "short"),
            Upcoming("2026-12-15", "17:00", "youtube", "Ist KI männlich?", "short"),
            Upcoming("2026-12-15", "18:05", "pixelfed", "Ist KI männlich?", "short"),
            Upcoming("2026-12-15", "18:05", "mastodon", "Ist KI männlich?", "boost"),
            Upcoming("2026-12-15", "18:05", "instagram", "Ist KI männlich?", "short"),
            Upcoming("2026-12-15", "19:00", "dailymotion", "Ist KI männlich?", "short"),
        )
        val posts = listOf(
            ApiPost(1, platform = "youtube", title = "Ist KI männlich?", publishedAt = "2026-12-15T16:00:05Z"),
            ApiPost(2, platform = "mastodon", title = "Ist KI männlich? #KI", publishedAt = "2026-12-15T16:42:00Z"),
            ApiPost(3, platform = "instagram", title = "Ist KI männlich? 🤖", publishedAt = "2026-12-15T17:05:20Z"),
            ApiPost(4, platform = "pixelfed", title = "Older post", publishedAt = "2026-12-10T16:40:00Z"),
        )
        val d = Dashboard(upcoming = plan)
        rule.setContent { StudioTheme(dark = false, dynamic = false) {
            androidx.compose.material3.Surface { UpcomingScreen(d, LocalDate.of(2026, 12, 15), Instant.parse("2026-12-15T17:50:00Z"), posts) } } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/1_upcoming_missing.png")
    }

    @Test fun dismissRemovesTheWarning() {
        val plan = listOf(Upcoming("2026-12-12", "19:00", "dailymotion", "Ist der digitale Euro die Zukunft?", "short"))
        val posts = listOf(ApiPost(9, platform = "dailymotion", title = "Other video", publishedAt = "2026-12-01T18:00:00Z"))
        rule.setContent { StudioTheme(dark = false, dynamic = false) {
            androidx.compose.material3.Surface { UpcomingScreen(Dashboard(upcoming = plan), LocalDate.of(2026, 12, 15), Instant.parse("2026-12-15T17:50:00Z"), posts) } } }
        rule.waitForIdle()
        rule.onNodeWithText("1 post didn't go up").assertExists()
        rule.onNodeWithText("Dismiss").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1 post didn't go up").assertDoesNotExist()
    }
}
