package de.neuperti.studiostats.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(primary = Color(0xFF1E3A8A), secondary = Color(0xFF5B6B9A), tertiary = Color(0xFFB7791F))
private val Dark = darkColorScheme(primary = Color(0xFFAFC2FF), secondary = Color(0xFFB8C4E8), tertiary = Color(0xFFFFC857))

/** Light or dark: follow the system, or Luca's choice in Settings (15 Dec 2026). */
enum class ThemeMode(val key: String, val label: String) {
    System("system", "System"), Light("light", "Light"), Dark("dark", "Dark");

    @Composable fun isDark(): Boolean = when (this) { System -> isSystemInDarkTheme(); Light -> false; Dark -> true }

    companion object { fun of(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: System }
}

/** The chosen theme, kept in plain preferences (nothing secret). */
object ThemePrefs {
    private var flow: MutableStateFlow<ThemeMode>? = null
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    fun mode(ctx: Context): StateFlow<ThemeMode> =
        flow ?: MutableStateFlow(ThemeMode.of(prefs(ctx).getString("theme", null))).also { flow = it }

    fun set(ctx: Context, mode: ThemeMode) {
        prefs(ctx).edit().putString("theme", mode.key).apply()
        (mode(ctx) as MutableStateFlow).value = mode
    }
}

/** "Not found" warnings in Upcoming that the user dismissed (kept on this phone). */
object DismissedWarnings {
    private var flow: MutableStateFlow<Set<String>>? = null
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    fun keys(ctx: Context): StateFlow<Set<String>> =
        flow ?: MutableStateFlow(prefs(ctx).getStringSet("dismissed_warnings", emptySet())!!.toSet()).also { flow = it }

    fun dismiss(ctx: Context, key: String) {
        val next = keys(ctx).value + key
        prefs(ctx).edit().putStringSet("dismissed_warnings", next).apply()
        (keys(ctx) as MutableStateFlow).value = next
    }
}

/** Whether the app is drawn dark right now (system or chosen). Use this instead of isSystemInDarkTheme(). */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun StudioTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme, shapes = AppShapes, typography = AppTypography, content = content)
    }
}

/** One set of corner radii for the whole app: cards 20, chips and small surfaces 12, sheets 28. */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp),
)

private val base = Typography()

/** Hierarchy: big semibold numbers (display/headline), medium titles, quiet small labels. */
val AppTypography = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(letterSpacing = 0.2.sp),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.3.sp),
)

/** Big number with a muted label above (tiles and KPIs). */
val BigNumber: TextStyle @androidx.compose.runtime.Composable get() = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
