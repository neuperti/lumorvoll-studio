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

/** Version 2.17: the upgraded Formats sub-tab (logos, pinned section, multi-select, new details page). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV217Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.17"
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
        SciFormat(1, "klartext", "Klartext-Preis für Wissenschaftskommunikation", "Preis", "hoch", "ja", "Der Klartext-Preis der Klaus Tschira Stiftung zeichnet verständliche Wissenschaftskommunikation aus: Texte, Videos, Podcasts und Formate, die Forschung für ein breites Publikum zugänglich machen. Preisgeld bis zu 5.000 Euro.",
            "Bewerbung online mit Kurzbeschreibung des Projekts und zwei Arbeitsproben. Rückfragen an presse@klaus-tschira-stiftung.test oder +49 6221 0000000.", "2026-12-22", false, "22. Dezember 2026, 12 Uhr", "Preisverleihung im Frühjahr 2027 in Heidelberg", "https://www.klaus-tschira-stiftung.de/klartext-preis", "2026-12-08", myStatus = "interesting"),
        SciFormat(2, "falling-walls-lab", "Falling Walls Lab", "Wettbewerb", "hoch", "unklar", "Drei Minuten für eine Forschungsidee: Das Lab findet weltweit an lokalen Standorten statt, die Gewinner:innen reisen zum Finale nach Berlin.",
            "Bewerbung über die lokale Ausscheidung, Video-Pitch und Lebenslauf.", "2027-02-15", true, "voraussichtlich Februar", "Finale im November 2027 in Berlin", "https://falling-walls.com/lab", "2026-12-12"),
        SciFormat(3, "wk-preis", "Wissenschaftskommunikationspreis des Stifterverbands", "Preis", "mittel", "ja", "Jährlicher Preis für herausragende Wissenschaftskommunikation.", "Nominierung durch Dritte oder Selbstbewerbung.", "2027-01-12", false, null, null, "https://www.stifterverband.org/wissenschaftskommunikation", "2026-11-20", myStatus = "applied"),
        SciFormat(4, "famelab", "FameLab Germany", "Wettbewerb", "hoch", "ja", "Dreiminütiger Science-Talk vor Jury, internationaler Wettbewerb.", "Anmeldung über den British Council, Video-Pitch.", "2027-03-30", true, "voraussichtlich März", "Finale im Herbst", "https://www.famelab-germany.de", "2026-10-02", myStatus = "applying"),
        SciFormat(5, "tedx-leipzig", "TEDx Leipzig Speaker Call", "TEDx", "mittel", "ja", "Lokales TEDx-Event mit offenen Speaker-Slots.", "Formular auf der Website.", null, false, "laufend", null, "https://www.ted.com/tedx", "2026-09-01"),
        SciFormat(6, "alt", "Science Slam Finale 2026", "Wettbewerb", "niedrig", "ja", "Finale der Science-Slam-Saison.", "Nominierung.", "2026-10-31", false, null, null, "https://www.scienceslam.de", "2026-08-01", myStatus = "dismissed"),
    )
    private val setup: TestModels.() -> Unit = {
        this.gigs.preset(GigsState(hasKey = true, items = this@ScreenshotV217Test.gigs, loaded = true, today = today))
        this.formats.preset(FormatsState(hasKey = true, items = this@ScreenshotV217Test.formats, loaded = true, today = today))
    }

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false, selected: Set<Long> = emptySet(), act: () -> Unit = {}) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h1500dp")
        val m = TestModels().apply(setup)
        selected.forEach { m.formats.toggleSelect(it) }
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        act()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val fmtNav = NavInit(MainTab.Gigs, gigs = GigsTab.Formats)

    @Test fun formatsListLight() = shot("1_formats", false, fmtNav)
    @Test fun formatsListDark() = shot("1_formats", true, fmtNav)
    @Test fun formatsListSelected() = shot("2_formats_selected", false, fmtNav, selected = setOf(2L, 4L))
    @Test fun formatDetailLight() = shot("3_format_detail", false, NavInit(MainTab.Gigs, gigs = GigsTab.Formats, sub = "format:1"), tall = true)
    @Test fun formatDetailDark() = shot("3_format_detail", true, NavInit(MainTab.Gigs, gigs = GigsTab.Formats, sub = "format:1"), tall = true)
}
