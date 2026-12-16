package de.neuperti.studiostats

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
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
import java.time.ZoneId

/** Version 2.0 screens with injected fake data (no network). PNGs go to build/shots/v2. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotV2Test {
    @get:Rule val rule = createComposeRule()

    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2"
    private val berlin = ZoneId.of("Europe/Berlin")
    private val env = Env(java.time.LocalDate.of(2026, 12, 14), Sample.now, berlin)
    private val stats = UiState(data = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!, fetchedAt = 1_797_250_000_000, loaded = true)

    private fun shot(name: String, dark: Boolean, nav: NavInit, tall: Boolean = false, e: Env = env, settings: SettingsUi = SettingsUi(hasKey = true), setup: TestModels.() -> Unit) {
        if (tall) RuntimeEnvironment.setQualifiers("+w393dp-h1500dp")
        val m = TestModels().apply(setup)
        rule.setContent { StudioTheme(dark = dark, dynamic = false) {
            StudioApp(stats, settings, m.content, m.comments, m.ideas, m.gigs, m.formats, {}, { _, _, _, _ -> }, {}, {}, e, nav) } }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val contentList: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true)) }
    private val detail: TestModels.() -> Unit = { content.preset(ContentState(hasKey = true, rows = Sample.rows, loaded = true, detail = DetailState(1, "7d", Sample.detail))) }
    private val comments: TestModels.() -> Unit = { comments.preset(CommentsState(hasKey = true, comments = Sample.comments, outbox = Sample.outbox, unansweredCount = 7, loaded = true)) }
    private val reply: TestModels.() -> Unit = {
        comments.preset(CommentsState(hasKey = true, comments = Sample.comments, outbox = Sample.outbox, unansweredCount = 7, loaded = true,
            reply = ReplyDraft(9100, "k", "Thanks Bob! Skin tones are exactly where it bit me, so I now start every edit from the camera profile.")))
    }
    private val ideas: TestModels.() -> Unit = { ideas.preset(IdeasState(hasKey = true, items = Sample.ideas, loaded = true)) }

    @Test fun contentListLight() = shot("1_stats_content", false, NavInit(MainTab.Stats), setup = contentList)
    @Test fun contentListDark() = shot("1_stats_content", true, NavInit(MainTab.Stats), setup = contentList)
    @Test fun contentDetailLight() = shot("2_content_detail", false, NavInit(sub = "content:1"), tall = true, setup = detail)
    @Test fun contentDetailDark() = shot("2_content_detail", true, NavInit(sub = "content:1"), tall = true, setup = detail)
    @Test fun commentsLight() = shot("3_comments", false, NavInit(MainTab.Comments), setup = comments)
    @Test fun commentsDark() = shot("3_comments", true, NavInit(MainTab.Comments), setup = comments)
    @Test fun replySheetLight() = shot("4_reply_sheet", false, NavInit(MainTab.Comments), e = env.copy(inlineSheet = true), setup = reply)
    @Test fun replySheetDark() = shot("4_reply_sheet", true, NavInit(MainTab.Comments), e = env.copy(inlineSheet = true), setup = reply)
    @Test fun ideasLight() = shot("5_ideas", false, NavInit(MainTab.Ideas), setup = ideas)
    @Test fun ideasDark() = shot("5_ideas", true, NavInit(MainTab.Ideas), setup = ideas)
    @Test fun ideaEditorLight() = shot("6_idea_editor", false, NavInit(MainTab.Ideas, sub = "idea:5"), tall = true, setup = ideas)
    @Test fun ideaEditorDark() = shot("6_idea_editor", true, NavInit(MainTab.Ideas, sub = "idea:5"), tall = true, setup = ideas)
    @Test fun settingsLight() = shot("7_settings", false, NavInit(sub = "settings"), tall = true) {}
    @Test fun settingsDark() = shot("7_settings", true, NavInit(sub = "settings"), tall = true) {}
    @Test fun connectLight() = shot("8_connect_server", false, NavInit(MainTab.Stats), settings = SettingsUi()) {}
    @Test fun connectDark() = shot("8_connect_server", true, NavInit(MainTab.Stats), settings = SettingsUi()) {}
    @Test fun commentsNoKeyLight() = shot("8_connect_comments", false, NavInit(MainTab.Comments), settings = SettingsUi()) {}
}
