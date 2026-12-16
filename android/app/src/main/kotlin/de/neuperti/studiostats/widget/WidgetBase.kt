package de.neuperti.studiostats.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import de.neuperti.studiostats.data.WidgetSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * One home-screen widget: a card with a tinted icon, a title and a body that depends on the size family.
 * Reads only the snapshot file the app wrote (never the server).
 */
abstract class StudioWidget(
    private val sizes: Set<DpSize>,
    private val title: String,
    private val shortTitle: String,
    private val icon: String,
    private val tint: Color,
    private val section: String,
) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(sizes)

    /** Null when there is something to show, else the one-line empty text. */
    open fun emptyText(s: WidgetSnapshot, now: Instant): String? = null
    open fun emptyIcon(): String = "check"
    /** Text in the header's trailing corner. */
    open fun trailing(s: WidgetSnapshot, now: Instant): String? = null
    /** Red trailing text and a reddish card. */
    open fun alert(s: WidgetSnapshot, now: Instant): Boolean = false
    /** Where a tap on the card (outside of rows) leads: section and optional id. */
    open fun target(s: WidgetSnapshot, fam: Fam): Pair<String, Long?> = section to null
    @Composable abstract fun Body(s: WidgetSnapshot, fam: Fam, size: DpSize, now: Instant)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = withContext(Dispatchers.IO) { WidgetStore.read(context) }
        provideContent {
            GlanceTheme(colors = if (Build.VERSION.SDK_INT >= 31) GlanceTheme.colors else WidgetColors) { Root(snap, LocalSize.current, Instant.now()) }
        }
    }

    @Composable
    fun Root(snap: WidgetSnapshot?, size: DpSize, now: Instant) {
        val fam = famOf(size)
        val small = fam == Fam.S
        val head = if (small) shortTitle else title
        if (snap == null || !snap.loaded) {
            Card(tint, icon, head, small, GlanceModifier.link(section)) { EmptyLine("sparkle", "Open the app once to load data", tint) }
            return
        }
        val (sec, id) = target(snap, fam)
        val empty = emptyText(snap, now)
        val alert = empty == null && alert(snap, now)
        Card(tint, icon, head, small, GlanceModifier.link(sec, id), trailing = if (empty == null) trailing(snap, now) else null,
            trailingTint = if (alert) tintProvider(Tints.Red) else null, alert = alert) {
            if (empty != null) EmptyLine(emptyIcon(), empty, tint) else Body(snap, fam, size, now)
        }
    }
}
