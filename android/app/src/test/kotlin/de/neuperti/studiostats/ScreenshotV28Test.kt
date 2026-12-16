package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

/** Version 2.8: Ideas tab in the Video ideas tool's format (sections, research detail). PNGs go to build/shots/v2.8. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV28Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.8"
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, ZoneId.of("Europe/Berlin"))
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun r(json: String): JsonObject = apiJson.parseToJsonElement(json).jsonObject

    private val location = r("""{"id":"location-data","de":"Deine Wetter-App weiß, wo du schläfst","title":"Your weather app knows where you sleep","added":"14 Dec 2026",
        "checked":"14 Dec 2026","suggested":true,"icon":"📍","sat":20,"satLabel":"Wide open",
        "verdict":"Privacy explainers exist, but nobody shows the data broker chain with a German angle.",
        "videos":[["How Data Brokers Track You","Privacy Lab",1,"Nov 2026 ✓","412K ✓","https://www.youtube.com/watch?v=aaa","US focus, broker list"],
                  ["Standortdaten: Was Apps wissen","unverified",0,"unverified","unverified","https://www.youtube.com/watch?v=bbb","Short news piece"]],
        "older":[["Databroker Files","BR/netzpolitik.org research, 2024","https://netzpolitik.org"]],
        "covered":["Privacy how-tos","Broker lists (US)"],"gaps":["The chain from app to broker to buyer, in German","What one dataset reveals about a single person"],
        "todo":"Check the new netzpolitik.org series","pitch":"New broker leak this week; the topic is in the news.","fit":"Digital sociology, data and power: your core.",
        "format":"Long video or slam","hook":[["netzpolitik.org: new location data leak","https://netzpolitik.org"]]}""")
    private val ideas = listOf(
        Idea(1, "Radium im Alltag", icon = "🧪", board = "pinned", pinOrder = 1, slug = "radium", sat = 70, research = r("""{"satLabel":"Busy","verdict":"v","videos":[],"todo":"t"}"""),
            addedAt = "2026-12-01T08:00:00Z"),
        Idea(2, "Neuralese: Wenn KIs in ihrer eigenen Sprache denken", titleEn = "Neuralese", icon = "🧠", board = "pinned", pinOrder = 2, slug = "neuralese", suggested = true, sat = 15,
            research = r("""{"satLabel":"Wide open"}"""), addedAt = "2026-12-08T08:00:00Z"),
        Idea(3, "Deine Wetter-App weiß, wo du schläfst", titleEn = "Your weather app knows where you sleep", icon = "📍", slug = "location-data", suggested = true, sat = 20,
            research = location, addedAt = "2026-12-14T07:45:09Z"),
        Idea(4, "Prediction Markets: Wetten auf die Zukunft", titleEn = "Prediction markets", icon = "🎲", slug = "prediction-markets", suggested = true, sat = 65,
            research = r("""{"satLabel":"Crowded"}"""), addedAt = "2026-12-10T08:00:00Z", board = "backlogged"),
        Idea(5, "Der Bezahlkumpel und andere Datenfreunde", body = "Idee aus dem Auto", board = "pinned", pinOrder = 3, addedAt = "2026-12-14T10:00:00Z"),
        Idea(6, "NFTs, drei Jahre danach", icon = "🖼️", slug = "nfts", suggested = true, sat = 80, research = r("""{"satLabel":"Saturated"}"""), board = "discarded", addedAt = "2026-12-02T08:00:00Z"),
    )
    private val setup: TestModels.() -> Unit = { this.ideas.preset(IdeasState(hasKey = true, items = this@ScreenshotV28Test.ideas, loaded = true, prevSeen = "2026-12-13T20:00:00Z")) }

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h1500dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, SettingsUi(hasKey = true), m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, env, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun listLight() = shot("1_ideas", false, NavInit(MainTab.Ideas))
    @Test fun listDark() = shot("1_ideas", true, NavInit(MainTab.Ideas))
    @Test fun detailLight() = shot("2_idea_detail", false, NavInit(MainTab.Ideas, sub = "idea:3"), tall = true)
    @Test fun detailDark() = shot("2_idea_detail", true, NavInit(MainTab.Ideas, sub = "idea:3"), tall = true)
}
