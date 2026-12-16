package de.neuperti.studiostats

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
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

/** Pure parts of the Home widget board (3.0). */
class HomeBoardLogicTest {
    @Test fun packingFillsGapsLikeIpad() {
        val items = listOf(BoardItem("a", "comments", "medium"), BoardItem("b", "stats", "large"), BoardItem("c", "nextPost", "small"), BoardItem("d", "gigs", "small"))
        val p = packBoard(items, 4)
        assertEquals(listOf(0 to 0, 2 to 0, 0 to 1, 1 to 1), p.map { it.col to it.row })
        assertEquals(2, p.rows())
        val two = packBoard(items, 2)
        assertEquals(listOf(0 to 0, 0 to 1, 0 to 3, 1 to 3), two.map { it.col to it.row })
    }

    @Test fun xlShowsAsLargeOnNarrowBoards() {
        assertEquals(2 to 2, span(WSize.ExtraLarge, 2))
        assertEquals(4 to 2, span(WSize.ExtraLarge, 4))
    }

    @Test fun gridOnAPhoneHasTwoColumns() {
        val g = boardGrid(361f)
        assertEquals(2, g.cols); assertTrue(g.cellH in 160f..190f)
        assertEquals(4, boardGrid(800f).cols)
    }

    @Test fun sizesCycleThroughAllowedOnes() {
        assertEquals(WSize.Medium, WKind.NextPost.nextSize(WSize.Small))
        assertEquals(WSize.Small, WKind.NextPost.nextSize(WSize.Medium))
        assertEquals(WSize.Large, WKind.AnalystTake.nextSize(WSize.Medium))
        assertEquals(WSize.Medium, WKind.AnalystTake.nextSize(WSize.ExtraLarge))
        assertEquals(WSize.Large, WKind.Comments.defaultSize)
        assertEquals(WSize.Medium, WKind.NextPost.defaultSize)
    }

    @Test fun layoutRoundTripsAndDropsUnknownKinds() {
        val json = """[{"id":"x","kind":"todayPosts","size":"small","glass":true},{"id":"y","kind":"bogus","size":"large"},{"id":"z","kind":"nextPost","size":"large"}]"""
        val b = parseBoard(json)!!
        assertEquals(listOf("x", "z"), b.map { it.id })
        assertEquals(WSize.Medium, b[1].wsize) // large isn't allowed for Next post
        assertEquals(b, parseBoard(b.toBoardJson()))
        assertEquals(null, parseBoard("garbage"))
        assertEquals(6, DEFAULT_BOARD.size)
    }

    @Test fun wiggleIsGentleAndWideWidgetsTiltLess() {
        val id = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        val small = (0..240).map { wiggleAngle(id, it / 100.0, 170f, 170f) }
        val wide = (0..240).map { wiggleAngle(id, it / 100.0, 720f, 360f) }
        assertTrue(small.maxOf { kotlin.math.abs(it) } <= 0.5f + 1e-4f)
        assertTrue(wide.maxOf { kotlin.math.abs(it) } < small.maxOf { kotlin.math.abs(it) })
        // full swing ≈ 1.15–1.25 s: the angle repeats after one period
        val p = 1.15 + 0.10 * (0x3f / 255.0)
        assertEquals(wiggleAngle(id, 0.3, 170f, 170f), wiggleAngle(id, 0.3 + p, 170f, 170f), 1e-3f)
    }

    @Test fun moveAndApplyIndex() {
        assertEquals(listOf(2, 1, 3), listOf(1, 2, 3).moved(1, 0))
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(2, applyIndex("2026-12-15|2", today, 3))
        assertEquals(0, applyIndex("2026-12-15|3", today, 3))
        assertEquals(0, applyIndex("2026-12-14|2", today, 3))
        assertEquals("Good evening", greeting(20)); assertEquals("Hello", greeting(2))
    }
}

/** A Home full of plausible numbers. */
internal fun sampleHomeData(empty: Boolean = false, loaded: Boolean = true): HomeData {
    val today = LocalDate.of(2026, 12, 15); val now = Instant.parse("2026-12-15T16:20:00Z")
    val snap = if (empty) WidgetSnapshot(loaded = loaded) else WidgetSnapshot(
        loaded = true, week = "2026-W51",
        todayPosts = listOf(
            WSlot("07:46", "2026-12-15T06:46:00Z", "linkedin", "Ist KI männlich?", "done"),
            WSlot("17:00", "2026-12-15T16:00:00Z", "youtube", "Ist KI männlich?", "done"),
            WSlot("17:00", "2026-12-15T16:00:00Z", "dailymotion", "Ist KI männlich?", "missing"),
            WSlot("17:40", "2026-12-15T16:40:00Z", "pixelfed", "Ist KI männlich?", "upcoming"),
            WSlot("17:40", "2026-12-15T16:40:00Z", "mastodon", "Ist KI männlich?", "upcoming"),
            WSlot("18:05", "2026-12-15T17:05:00Z", "instagram", "Ist KI männlich?", "upcoming"),
            WSlot("18:05", "2026-12-15T17:05:00Z", "loops", "Ist KI männlich?", "upcoming"),
        ),
        nextPosts = listOf(WNextPost("2026-12-15T16:40:00Z", "17:40", "pixelfed", "Ist KI männlich?"), WNextPost("2026-12-15T17:05:00Z", "18:05", "instagram", "Ist KI männlich?"),
            WNextPost("2026-12-16T06:46:00Z", "07:46", "linkedin", "Wer hat den Hashtag erfunden?")),
        commentTotal = 7, commentPlatforms = listOf(WCount("instagram", 4), WCount("youtube", 2), WCount("mastodon", 1)),
        comments = listOf(
            WComment(1, "instagram", "@anna.k", "Das ist so gut erklärt, endlich versteh ich den digitalen Euro!", "Digitaler Euro in 60 Sekunden", "2026-12-15T15:50:00Z"),
            WComment(2, "youtube", "Max Mustermann", "Wann kommt der nächste Teil?", "Ist KI männlich?", "2026-12-15T13:02:00Z"),
            WComment(3, "mastodon", "@lea@wisskomm.social", "Super Talk, danke fürs Teilen 🙌", "Kann KI auch nachhaltig?", "2026-12-14T19:00:00Z"),
            WComment(4, "instagram", "@ben", "🔥🔥", null, "2026-12-14T11:00:00Z"),
            WComment(5, "youtube", "Science Fan", "Quelle für die Zahl bei 2:10?", "Bargeld", "2026-12-13T09:00:00Z"),
            WComment(6, "instagram", "@mia", "Mehr davon!", null, "2026-12-12T09:00:00Z"),
        ),
        gigs = listOf(
            WGig(1, "2026-12-18", 18, "Fri", "18 Dec · 19:30", "Science Slam Leipzig", "Moritzbastei, Leipzig", "Motel One", 0xFFED00, 0x000000),
            WGig(2, "2026-12-20", 20, "Sun", "20 Dec · 20:00", "Science Slam Hamburg", "Uebel & Gefährlich, Hamburg", null, 0x319D55, 0xFFFFFF),
            WGig(3, "2027-01-09", 9, "Sat", "9 Jan · 19:00", "PowerPoint Karaoke", "Berlin", null, 0xEC4899, 0xFFFFFF),
            WGig(4, "2027-01-22", 22, "Fri", "22 Jan", "Science Slam Köln", "Gloria, Köln", "Hotel Chelsea", 0xFFED00, 0x000000),
        ),
        kpis = listOf(WKpi("Views", "views", 48200.0, 6100.0), WKpi("Followers", "followers", 1830.0, 3.0), WKpi("New followers", "newFollowers", 103.0, 89.0), WKpi("Interactions", "interactions", 2140.0, -120.0)),
        weekly = (1..26).map { WPoint("2026-W%02d".format(25 + it), (1000.0 * it + (it % 4) * 3000.0) * if (it > 20) 2.5 else 1.0) },
        live = listOf(WFollower("instagram", 1120.0, 12.0), WFollower("youtube", 412.0, 5.0), WFollower("linkedin", 260.0, 2.0), WFollower("mastodon", 18.0, 3.0),
            WFollower("dailymotion", 4.0, null), WFollower("peertube", 2.0, 0.0), WFollower("pixelfed", 9.0, 1.0), WFollower("loops", 5.0, 2.0)),
        top = listOf(WTop("Ist KI männlich?", 18400, listOf("instagram", "youtube", "linkedin", "dailymotion", "pixelfed", "loops"), 1),
            WTop("Wer hat den Hashtag erfunden?", 9200, listOf("instagram", "youtube"), 2), WTop("Bargeld ist Freiheit?", 4100, listOf("youtube", "linkedin"), 3),
            WTop("Kann KI auch nachhaltig?", 2300, listOf("peertube", "mastodon"), 4), WTop("Digitaler Euro in 60 Sekunden", 1900, listOf("instagram"), 5)),
        pinned = listOf(WIdea(1, "💶", "Digitaler Euro: wer bekommt meine Daten?"), WIdea(2, "🤖", "KI im Klimaschutz: Hype oder Hilfe?"), WIdea(3, "#️⃣", "Warum Hashtags sterben"),
            WIdea(4, "🎤", "Hinter den Kulissen eines Science Slams")),
        pinnedCount = 9, ideaCounts = listOf(12, 9, 21, 40), newIdeas = 3,
        deadlines = listOf(WDeadline(1, "Falling Walls Lab", "2026-12-17", 2), WDeadline(2, "FameLab Deutschland", "2026-12-23", 8, true), WDeadline(3, "Wissenschaft im Dialog Pitch", "2026-12-28", 13)),
        newFormats = listOf("Science Comedy Night Wien", "Nerd Nite Berlin", "Pint of Science 2027"),
        watch = WWatch(212.0, 31.0),
    )
    val fmt = SciFormat(id = 7, name = "FameLab Deutschland", url = "https://famelab.de/bewerbung", deadline = "2026-12-23")
    return HomeData(snap,
        missing = if (empty) emptyList() else listOf(MissingSlot("2026-12-15", "17:00", "dailymotion", "Ist KI männlich?"), MissingSlot("2026-12-13", "18:05", "dailymotion", "Ist der digitale Euro die Zukunft?")),
        analyst = if (empty) null else Analyst("2026-W50", "Week 50", "Shorts with a question in the title did 2.4× better on Instagram. Morning LinkedIn posts beat the evening ones. Dailymotion is still tiny but growing steadily.",
            lessons = listOf("Questions in titles work", "Keep the 18:05 IG slot"), decisions = listOf("Test 07:46 on LinkedIn for two weeks", "Re-cut the Bargeld short", "Boost long talks on Mastodon")),
        best = if (empty) emptyList() else listOf(BestPost("Ist KI männlich?", "instagram", 12100, "2026-12-14"), BestPost("Ist KI männlich?", "youtube", 4300, "2026-12-14"), BestPost("Hashtag", "linkedin", 2100, "2026-12-13")),
        watch = if (empty) emptyList() else listOf("youtube" to 140.0, "instagram" to 52.0, "linkedin" to 20.0),
        apply = if (empty) emptyList() else listOf(ApplyCandidate(fmt, "Deadline in 8 days.", false)), applyIndex = 0,
        today = today, now = now, zone = ZoneId.of("Europe/Berlin"))
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class HomeBoardScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v3.0"

    @Before fun clean() {
        BoardPrefs.reset()
        ApplicationProvider.getApplicationContext<android.content.Context>().getSharedPreferences("ui_prefs", 0).edit().clear().commit()
        File(dir).mkdirs()
    }

    private fun board(dark: Boolean, editing: Boolean = false, data: HomeData = sampleHomeData()) {
        rule.setContent { StudioTheme(dark = dark, dynamic = false) { Surface { HomeBoard(data, BoardNav(), false, {}, editing) {} } } }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    @Test fun defaultBoardLight() { board(false); rule.onRoot().captureRoboImage("$dir/home_default_light.png") }
    @Test fun defaultBoardDark() { board(true); rule.onRoot().captureRoboImage("$dir/home_default_dark.png") }
    @Test fun editMode() { board(false, editing = true); rule.onRoot().captureRoboImage("$dir/home_edit.png") }
    @Test fun emptyAndLoading() {
        board(false, data = sampleHomeData(empty = true))
        rule.onRoot().captureRoboImage("$dir/home_empty.png")
    }

    @Test fun glassOverAPreset() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        BoardPrefs.update(ctx) { it.copy(glass = true, background = BoardBackground.Teal) }
        board(true); rule.onRoot().captureRoboImage("$dir/home_glass_teal_dark.png")
    }

    @Test fun removeAndResizeInEditMode() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        board(false, editing = true)
        val before = BoardPrefs.state(ctx).value.items.size
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Remove widget"))[0].performClick()
        rule.waitForIdle()
        assertEquals(before - 1, BoardPrefs.state(ctx).value.items.size)
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Size L, tap to change"))[0].performClick()
        rule.waitForIdle()
        assertEquals("extraLarge", BoardPrefs.state(ctx).value.items[0].size)
    }

    @Test fun gallery() {
        rule.setContent { StudioTheme(dark = false, dynamic = false) { Surface { WidgetGallery(sampleHomeData(), false) { _, _ -> } } } }
        rule.waitForIdle(); rule.onRoot().captureRoboImage("$dir/gallery_stats.png")
        rule.onNodeWithText("Stage").performClick(); rule.waitForIdle(); rule.onRoot().captureRoboImage("$dir/gallery_stage.png")
    }

    @Test fun backgroundPicker() {
        rule.setContent { StudioTheme(dark = true, dynamic = false) { Surface { BackgroundPicker(BoardSettings(background = BoardBackground.Night)) } } }
        rule.waitForIdle(); rule.onRoot().captureRoboImage("$dir/background_picker_dark.png")
    }
}

@OptIn(ExperimentalLayoutApi::class)
/** Every widget in every size it supports (Luca: test every size), light and dark, at real cell size on a 4-column board. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h2000dp-xhdpi")
class HomeWidgetSizesTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v3.0/sizes"

    private fun sheet(dark: Boolean, kinds: List<WKind>, name: String, data: HomeData = sampleHomeData()) {
        rule.setContent { StudioTheme(dark = dark, dynamic = false) { Surface { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            kinds.forEach { k ->
                Text(k.title, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    k.sizes.forEach { s ->
                        Box(Modifier.size((180 * s.w + 16 * (s.w - 1)).dp, (180 * s.h + 16 * (s.h - 1)).dp)) { WidgetCard(k, s, data, false, false, BoardNav()) }
                    }
                }
            }
        } } } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/$name.png")
    }

    private val a = listOf(WKind.TodayPosts, WKind.NextPost, WKind.MissingPosts)
    private val b = listOf(WKind.TopContent, WKind.Stats, WKind.LiveFollowers)
    private val c = listOf(WKind.WatchTime, WKind.AnalystTake, WKind.History, WKind.LatestPosts)
    private val e = listOf(WKind.Comments, WKind.PinnedIdeas, WKind.IdeasBoard)
    private val f = listOf(WKind.Gigs, WKind.ApplyNext, WKind.Deadlines, WKind.NewFormats)

    @Test fun planLight() = sheet(false, a, "1_plan_light")
    @Test fun statsLight() = sheet(false, b, "2_stats_light")
    @Test fun moreStatsLight() = sheet(false, c, "3_more_light")
    @Test fun inboxLight() = sheet(false, e, "4_inbox_light")
    @Test fun stageLight() = sheet(false, f, "5_stage_light")
    @Test fun planDark() = sheet(true, a, "1_plan_dark")
    @Test fun statsDark() = sheet(true, b, "2_stats_dark")
    @Test fun moreStatsDark() = sheet(true, c, "3_more_dark")
    @Test fun inboxDark() = sheet(true, e, "4_inbox_dark")
    @Test fun stageDark() = sheet(true, f, "5_stage_dark")
    @Test fun emptyStates() = sheet(false, WKind.entries.filter { WSize.Small in it.sizes }.take(7), "6_empty", sampleHomeData(empty = true))
}
