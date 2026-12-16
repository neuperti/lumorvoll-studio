package de.neuperti.studiostats.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Home as HomeOutlined
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Bottom bar icons: a filled glyph for the selected tab and an outlined one (2 dp stroke) for the others. */
object NavIcons {
    private const val BARS = "M5 9.2h3V19H5zM10.6 5h2.8v14h-2.8zM16.2 13H19v6h-2.8z"
    private const val BUBBLE = "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z"
    private const val BULB = "M12 2C8.14 2 5 5.14 5 9c0 2.38 1.19 4.47 3 5.74V17c0 .55.45 1 1 1h6c.55 0 1-.45 1-1v-2.26c1.81-1.27 3-3.36 3-5.74 0-3.86-3.14-7-7-7zM9 21c0 .55.45 1 1 1h4c.55 0 1-.45 1-1v-1H9z"
    private const val BULB_LINE = "M12 3.4c-3.1 0-5.6 2.5-5.6 5.6 0 2.1 1.1 3.9 2.8 4.9.2.1.3.4.3.6V16.6h5v-2.1c0-.2.1-.5.3-.6 1.7-1 2.8-2.8 2.8-4.9 0-3.1-2.5-5.6-5.6-5.6zM9.6 20.2h4.8"

    private fun filled(name: String, d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(d), fill = SolidColor(Color.Black)).build()
    private fun line(name: String, d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

    private val statsFilled by lazy { filled("stats", BARS) }
    private val statsLine by lazy { line("statsLine", BARS) }
    private val commentsFilled by lazy { filled("comments", BUBBLE) }
    private val commentsLine by lazy { line("commentsLine", "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM7 8h10M7 12h6") }
    private val ideasFilled by lazy { filled("ideas", BULB) }
    private val ideasLine by lazy { line("ideasLine", BULB_LINE) }

    fun filled(t: MainTab) = when (t) { MainTab.Home -> Icons.Filled.Home; MainTab.Stats -> statsFilled; MainTab.Comments -> commentsFilled; MainTab.Ideas -> ideasFilled; MainTab.Gigs -> Icons.Filled.Mic }
    fun outlined(t: MainTab) = when (t) { MainTab.Home -> Icons.Outlined.HomeOutlined; MainTab.Stats -> statsLine; MainTab.Comments -> commentsLine; MainTab.Ideas -> ideasLine; MainTab.Gigs -> Icons.Outlined.Mic }
}
