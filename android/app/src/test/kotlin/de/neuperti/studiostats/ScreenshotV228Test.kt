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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.neuperti.studiostats.ui.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/** Version 2.28: Appearance switch (System / Light / Dark) in Settings. PNGs in build/shots/v2.28. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class ScreenshotV228Test {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getProperty("shots.dir") ?: "build/shots/v2.28"

    @Test fun switchToDark() {
        rule.setContent {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val mode by ThemePrefs.mode(ctx).collectAsState()
            StudioTheme(dark = mode.isDark(), dynamic = false) {
                androidx.compose.material3.Surface { SettingsScreen(UiState(), SettingsUi(), { _, _, _, _ -> }, {}) }
            }
        }
        rule.waitForIdle()
        File(dir).mkdirs()
        rule.onRoot().captureRoboImage("$dir/1_settings_system.png")
        rule.onNodeWithText("Dark").performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$dir/2_settings_dark.png")
        assertEquals(ThemeMode.Dark, ThemePrefs.mode(androidx.test.core.app.ApplicationProvider.getApplicationContext()).value)
        rule.onNodeWithText("Light").performClick()
        rule.waitForIdle()
        assertEquals(ThemeMode.Light, ThemePrefs.mode(androidx.test.core.app.ApplicationProvider.getApplicationContext()).value)
    }
}
