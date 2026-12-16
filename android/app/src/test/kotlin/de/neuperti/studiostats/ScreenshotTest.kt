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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!
    private val dir = System.getProperty("shots.dir") ?: "build/shots"
    private val state = UiState(data = data, fetchedAt = 1_797_250_000_000, loaded = true)
    private val today = LocalDate.of(2026, 12, 14)

    private val models = TestModels()

    private fun app(st: UiState, tab: StatsTab, sub: String? = null, env: Env = Env(today = today)) {
        rule.setContent { StudioTheme(dark = darkNow, dynamic = false) {
            StudioApp(st, SettingsUi(), models.content, models.comments, models.ideas, models.gigs, models.formats, {}, { _, _, _, _ -> }, {}, {}, env, NavInit(MainTab.Stats, tab, sub)) } }
    }
    private var darkNow = false

    private fun shot(name: String, dark: Boolean, state: UiState = this.state, tab: StatsTab = StatsTab.Overview, settings: Boolean = false, tall: Boolean = false) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h2300dp")
        darkNow = dark
        app(state, tab, if (settings) "settings" else null)
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun overviewLight() = shot("1_overview", false, tall = true)
    @Test fun overviewDark() = shot("1_overview", true, tall = true)
    @Test fun postsLight() = shot("2_posts", false, tab = StatsTab.Posts)
    @Test fun postsDark() = shot("2_posts", true, tab = StatsTab.Posts)
    @Test fun upcomingLight() = shot("3_upcoming", false, tab = StatsTab.Upcoming)
    @Test fun upcomingDark() = shot("3_upcoming", true, tab = StatsTab.Upcoming)
    @Test fun settingsLight() = shot("5_settings", false, settings = true)
    @Test fun emptyLight() = shot("6_empty", false, state = UiState(loaded = true, notice = "The data file is empty or not valid yet."))

    // ---- History tab: sample live.json, "now" = its last snapshot ----
    private val file = parseLive(javaClass.getResource("/live.json")!!.readText())!!
    private val now = Instant.ofEpochSecond(file.lastMinute!! * 60 + 7 * 60)
    private val berlin = ZoneId.of("Europe/Berlin")
    private val historyState = state.copy(history = HistoryState(file = file, fetchedAt = 1, loaded = true))

    private fun history(name: String, dark: Boolean, st: UiState = historyState, detail: String? = null) {
        RuntimeEnvironment.setQualifiers("+w393dp-h1250dp")
        darkNow = dark
        app(st, StatsTab.History, detail?.let { "history:$it" }, Env(today, now, berlin))
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    @Test fun historyLight() = history("9_history", false)
    @Test fun historyDark() = history("9_history", true)
    @Test fun historyNotShared() = history("9_history_not_shared", false, state.copy(history = HistoryState(notShared = true, loaded = true)))
    @Test fun detailLight() = history("9_detail", false, detail = file.items[0].key)
    @Test fun detailDark() = history("9_detail", true, detail = file.items[0].key)
    @Test fun detailYoutubeLight() = history("9_detail_youtube", false, detail = file.items[1].key)

    @Test fun oneWeekOnly() {
        val one = data.copy(weeks = listOf("2026-W50"), weekly = data.weekly.filter { it.week == "2026-W50" })
        shot("7_one_week", false, state = state.copy(data = one), tall = true)
    }

    @Test fun logChart() {
        val d = data
        val weeks = d.chartWeeks()
        val keys = d.platforms.map { it.key }
        val series = keys.map { k -> Series(d.platformName(k), platformColor(k), weeks.map { w -> d.row(w, k)?.views }) }.filter { s -> s.values.any { it != null } }
        rule.setContent { StudioTheme(dark = false, dynamic = false) { androidx.compose.material3.Surface { androidx.compose.foundation.layout.Column {
            LineChart(weeks.map(::weekLabel), series, log = true); Legend(series, listOf("Loops")) } } } }
        rule.waitForIdle(); File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/8_chart_log_light.png")
    }
}
