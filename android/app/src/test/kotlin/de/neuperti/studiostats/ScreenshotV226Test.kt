package de.neuperti.studiostats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Version 2.26: "How much is watched" circles + "Total watch time" (LinkedIn = views × avg view). PNGs in build/shots/v2.27. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV226Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.27"

    private val posts = listOf(
        ApiPost(1, 1, platform = "instagram", latest = Metrics(views = 219_700, watchMinutes = 66_000.0, avgWatchMs = 25_000), estViewPct = 58.0),
        ApiPost(2, 1, platform = "youtube", latest = Metrics(views = 1_900, watchMinutes = 478.0, avgViewDurationS = 23.0, avgViewPct = 55.0), durationS = 43),
        ApiPost(3, 1, platform = "linkedin", latest = Metrics(views = 82, avgViewDurationS = 18.0)),
        ApiPost(4, 1, platform = "peertube", latest = Metrics(views = 1)),
    )

    @Test fun linkedinTotalAndShareAreComputed() {
        val li = watchTime(posts).first { it.platform == "linkedin" }
        assertEquals(82 * 18 / 60.0, li.watchMinutes!!, 1e-9)
        assertTrue(li.minutesEst)
        assertEquals(18.0 / 43 * 100, li.viewedPct!!, 1e-9)   // video length from the YouTube post
        val yt = watchTime(posts).first { it.platform == "youtube" }
        assertEquals(55.0, yt.viewedPct!!, 0.0); assertTrue(!yt.minutesEst)
    }

    private fun shot(dark: Boolean) {
        val w = watchTime(posts)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            androidx.compose.material3.Surface { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { WatchedShareCard(w); WatchTimeCard(w) } } } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/1_watch_cards_${if (dark) "dark" else "light"}.png")
    }

    @Test fun light() = shot(false)
    @Test fun dark() = shot(true)
}

class FindContentTest {
    @org.junit.Test fun parentFoundByTitleOnAnotherPlatform() {
        val posts = listOf(ApiPost(1, 7, platform = "youtube", title = "Meine zweite Oxford-Bewerbung war… 🎓", publishedAt = "2026-12-02T17:00:00Z"),
            ApiPost(2, 9, platform = "instagram", title = "Something else entirely", publishedAt = "2026-12-01T17:00:00Z"))
        org.junit.Assert.assertEquals(7L, findContentId("Meine zweite Oxford-Bewerbung war…", "2026-12-01", posts, emptyList()))
        org.junit.Assert.assertEquals(3L, findContentId("Ein ganz eigener Titel", null, emptyList(), listOf(ContentItem(id = 3, title = "Ein ganz eigener Titel 🔥"))))
        org.junit.Assert.assertNull(findContentId("Kurz", null, posts, emptyList()))
    }
}
