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

/** Version 2.30: per-platform bars switch with the Views / Likes / Comments tiles; Pixelfed greyed under Views. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV230Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.30"

    private fun shot(name: String, tap: String?) {
        val m = TestModels()
        val px = ApiPost(99, 1, platform = "pixelfed", title = "Pixelfed copy", latest = Metrics(likes = 4, comments = 1))
        val detail = Sample.detail.copy(posts = Sample.detail.posts + px)
        m.content.preset(de.neuperti.studiostats.vm.ContentState(hasKey = true, rows = Sample.rows, loaded = true, detail = de.neuperti.studiostats.vm.DetailState(1, "7d", detail)))
        rule.setContent { StudioTheme(dark = false, dynamic = false) {
            androidx.compose.material3.Surface { de.neuperti.studiostats.ui.ContentDetailScreen(m.content.state.value.detail!!, m.content, java.time.ZoneId.of("Europe/Berlin")) } } }
        rule.waitForIdle()
        if (tap != null) { rule.onNodeWithText(tap).performClick(); rule.waitForIdle() }
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(androidx.compose.ui.test.hasText("per platform", substring = true))
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun views() = shot("1_bars_views", null)
    @Test fun likes() = shot("2_bars_likes", "Likes")
}
