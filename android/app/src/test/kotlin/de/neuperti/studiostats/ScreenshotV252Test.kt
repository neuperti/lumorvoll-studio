package de.neuperti.studiostats

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Version 2.52: new-gig sheet, folded edit form, decluttered gig detail, comment detail. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV252Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.52"
    private val today = LocalDate.of(2026, 12, 15)
    private val now = Instant.parse("2026-12-15T12:00:00Z")

    private val future = Gig(3, "g3", "2027-01-23", "20:00", null, "22:30", "Science Slam Hamburg", "Uebel & Gefährlich", "Hamburg", "slam", "confirmed", true,
        link = "https://www.science-slam.com/termine/hamburg", contact = "Frau Meier, meier@example.test, +49 40 1234567", notes = "Soundcheck 17:00", source = "sanity",
        address = "Feldstraße 66, 20359 Hamburg", hotel = "Hotel Wedina", hotelAddress = "Gurlittstraße 23, Hamburg", organizer = "Science & Stories", updatedAt = "2026-12-02T10:00:00Z")
    private val past = Gig(7, "g7", "2026-11-20", "19:00", null, "21:00", "Science Slam Köln", "Comedia Theater", "Köln", "slam", "confirmed", true, organizer = "scienceslam.de", source = "sanity")
    private val history = listOf(future, past, Gig(8, "g8", "2026-10-01", title = "Talk", venue = "Urania", city = "Berlin", address = "An der Urania 17"))

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent { StudioTheme(dark = dark, dynamic = false) { Surface { content() } } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private fun both(name: String, content: @Composable () -> Unit) { shot(name, false, content) }

    @Test fun newGigLight() = shot("1_new_gig", false) { NewGigForm(history, today, false, {}) }
    @Test fun newGigDark() = shot("1_new_gig", true) { NewGigForm(history, today, false, {}) }
    @Test fun newGigDetailsLight() = shot("1b_new_gig_details", false) { NewGigForm(history, today, false, {}, startOpen = true) }
    @Test fun editLight() = shot("2_edit", false) { GigEditor(future, false, today, {}, gigs = history) }
    @Test fun editDark() = shot("2_edit", true) { GigEditor(future, false, today, {}, gigs = history) }
    @Test fun detailFutureLight() = shot("3_detail_future", false) { GigDetail(future, today = today) }
    @Test fun detailFutureDark() = shot("3_detail_future", true) { GigDetail(future, today = today) }
    @Test fun detailPastLight() = shot("4_detail_past", false) { GigDetail(past, today = today) }
    @Test fun detailPastDark() = shot("4_detail_past", true) { GigDetail(past, today = today) }

    private val comment = Comment(1, "instagram", "c1", 5, "Ist KI männlich?", "https://example.test/p", null, "anna_berg", "anna_berg",
        text = "Spannend! Wie kommt ihr darauf, dass Sprachmodelle ein Geschlecht haben, und gibt es dazu auch eine Studie, die man nachlesen kann?", createdAt = "2026-12-15T10:30:00Z", likeCount = 3, canLike = true)
    private val reply = Comment(2, "instagram", "c2", 5, "Ist KI männlich?", null, "c1", "luca", "luca", authorIsMe = true, text = "Danke dir! Die Studie verlinke ich morgen in den Stories.", createdAt = "2026-12-15T11:00:00Z")
    private val named = comment.copy(id = 3, platform = "youtube", authorName = "Anna Berg", authorHandle = "@annaberg", answered = true)
    @Composable private fun detail(c: Comment, r: List<Comment>) = CommentDetail(c, r, null, now, {}, {}, {}, {}, {}, {}, {}, {})

    @Test fun commentLight() = shot("5_comment", false) { detail(comment, listOf(reply)) }
    @Test fun commentDark() = shot("5_comment", true) { detail(named, listOf(reply)) }

    @Test fun editorFoldsOpenOnTap() {
        rule.setContent { StudioTheme(dark = false, dynamic = false) { Surface { GigEditor(future, false, today, {}) } } }
        rule.onNodeWithText("Address & hotel").assertExists()
        rule.onNodeWithText("Feldstraße 66, 20359 Hamburg · Hotel: Hotel Wedina · Hotel address: Gurlittstraße 23, Hamburg").assertExists()
        rule.onNodeWithText("Hotel").assertDoesNotExist()
        rule.onNodeWithText("Address & hotel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Venue address").assertExists()
    }
}
