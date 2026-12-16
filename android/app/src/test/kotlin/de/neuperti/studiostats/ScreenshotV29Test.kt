package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Version 2.9: Gigs tab with the Gigs and Formats sub-tabs. PNGs go to build/shots/v2.16. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV29Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.16"
    private val today = LocalDate.of(2026, 12, 14)
    private val env = Env(today, Sample.now, ZoneId.of("Europe/Berlin"))
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private val gigs = listOf(
        Gig(1, "g1", "2026-12-16", "19:00", null, "21:00", "Science Slam Berlin", "Urban Spree", "Berlin", "slam", "confirmed", true, source = "sanity", link = "https://www.scienceslam.de/termine/berlin"),
        Gig(2, "g2", "2026-12-19", "10:00", null, "11:00", "Workshop: Wissenschaft auf die Bühne", "Volkshochschule", "Potsdam", "workshop", "requested", false, contact = "Frau Meier", source = "email"),
        Gig(3, "g3", "2027-01-23", "20:00", null, "22:30", "Science Slam Hamburg", "Uebel & Gefährlich", "Hamburg", "slam", "confirmed", true, link = "https://www.science-slam.com/termine/hamburg/slam-23-januar-2027", source = "sanity",
            contact = "Orga: Jana Beispiel, jana@example.test, +49 151 0000000", notes = "Soundcheck 18:30, 7 min slot", address = "Feldstraße 66, 20359 Hamburg", hotel = "Hotel Michaelis", hotelAddress = "Steinhöft 7, 20459 Hamburg"),
        Gig(4, "g4", "2027-02-10", "14:30", null, null, "Talk: KI und die Zukunft der Arbeit", "Stage 3", "Berlin", "talk", "confirmed", true, source = "sanity"),
        Gig(5, "g5", "2027-05-12", null, "2027-05-14", null, "re:publica 27", "STATION Berlin", "Berlin", "talk", "requested", false, notes = "Angefragt, Zusage offen", source = "email"),
        Gig(6, "g6", "2027-02-27", "19:30", null, null, "Moderation Stadtwerke-Gala", "Congress Center", "Leipzig", "moderation", "cancelled", false, source = "app"),
        Gig(7, "g7", "2026-11-20", "19:00", null, "21:00", "Science Slam Köln", "Comedia Theater", "Köln", "slam", "confirmed", true, source = "sanity"),
    )
    private val formats = listOf(
        SciFormat(1, "republica-27", "re:publica 27 Call for Participation", "Konferenz", "hoch", "ja", "Größte Konferenz zu Digitalisierung und Gesellschaft in Europa.",
            "Session-Vorschlag über das Online-Formular einreichen.", "2026-12-22", false, "22. Dezember 2026", "Mai 2027, Berlin", "https://re-publica.com", "2026-12-08", myStatus = "interesting"),
        SciFormat(2, "famelab", "FameLab Germany", "Wettbewerb", "hoch", "ja", "Dreiminütiger Science-Talk vor Jury, internationaler Wettbewerb.",
            "Anmeldung über den British Council, Video-Pitch.", "2027-02-15", true, "voraussichtlich Februar", "Finale im Herbst", "https://www.famelab-germany.de", "2026-10-02", myStatus = "applying"),
        SciFormat(3, "falling-walls-lab", "Falling Walls Lab", "Wettbewerb", "hoch", "unklar", "Drei Minuten für eine Forschungsidee.",
            "Bewerbung über die lokale Ausscheidung.", "2027-06-30", true, null, "Berlin, November 2027", "https://falling-walls.com", "2026-12-12"),
        SciFormat(4, "tedx-leipzig", "TEDx Leipzig Speaker Call", "TEDx", "mittel", "ja", "Lokales TEDx-Event mit offenen Speaker-Slots.",
            "Formular auf der Website.", null, false, "laufend", null, "https://example.test/tedx", "2026-09-01"),
        SciFormat(5, "wissenschaftskommunikation-preis", "Preis für Wissenschaftskommunikation", "Preis", "mittel", "ja", "Jährlicher Preis.", "Nominierung.", "2026-10-31", false, null, null, null, "2026-08-01", myStatus = "dismissed"),
    )
    private val setup: TestModels.() -> Unit = {
        this.gigs.preset(GigsState(hasKey = true, items = this@ScreenshotV29Test.gigs, loaded = true, today = today))
        this.formats.preset(FormatsState(hasKey = true, items = this@ScreenshotV29Test.formats, loaded = true, today = today))
    }

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false, act: () -> Unit = {}) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h1500dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        act()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun gigsLight() = shot("1_gigs", false, NavInit(MainTab.Gigs))
    @Test fun gigsDark() = shot("1_gigs", true, NavInit(MainTab.Gigs))
    @Test fun editorLight() = shot("2_gig_editor", false, NavInit(MainTab.Gigs, sub = "gigedit:3"), tall = true)
    @Test fun detailLight() = shot("5_gig_detail", false, NavInit(MainTab.Gigs, sub = "gig:3"), tall = true)
    @Test fun detailDark() = shot("5_gig_detail", true, NavInit(MainTab.Gigs, sub = "gig:3"))
    @Test fun detailOfferPrivate() {
        shot("6_gig_detail_public_tap", false, NavInit(MainTab.Gigs, sub = "gig:3"), tall = true) { rule.onNodeWithText("Public").performClick(); rule.waitForIdle() }
    }
    @Test fun formatsLight() = shot("3_formats", false, NavInit(MainTab.Gigs, gigs = GigsTab.Formats))
    @Test fun formatDetailDark() = shot("4_format_detail", true, NavInit(MainTab.Gigs, gigs = GigsTab.Formats, sub = "format:1"), tall = true)
}
