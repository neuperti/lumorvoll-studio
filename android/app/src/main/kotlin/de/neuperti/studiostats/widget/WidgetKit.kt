package de.neuperti.studiostats.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as GColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import de.neuperti.studiostats.MainActivity
import de.neuperti.studiostats.R
import de.neuperti.studiostats.data.platformColor
import de.neuperti.studiostats.ui.deepLinkUri

// ---------- sizes: the Mac families S 1x1, M 2x1, L 2x2, XL 4x2 as dp ----------

enum class Fam { S, M, L, XL }

val SIZE_S = DpSize(110.dp, 110.dp)
val SIZE_M = DpSize(250.dp, 110.dp)
val SIZE_L = DpSize(250.dp, 250.dp)
val SIZE_XL = DpSize(350.dp, 250.dp)

fun famOf(s: DpSize): Fam = when {
    s.width >= SIZE_XL.width && s.height >= SIZE_XL.height -> Fam.XL
    s.height >= SIZE_L.height -> Fam.L
    s.width >= SIZE_M.width -> Fam.M
    else -> Fam.S
}

/** How many rows of [rowDp] fit under the header in a widget of height [h] (at least 1, at most [max]). */
fun rowsFit(h: Dp, rowDp: Int, max: Int, reserve: Int = 76): Int = ((h.value - reserve) / rowDp).toInt().coerceIn(1, max)

// ---------- colours ----------

/** The app's own light/dark schemes (Theme.kt) for devices without dynamic colour. */
val WidgetColors = ColorProviders(
    light = lightColorScheme(primary = Color(0xFF1E3A8A), secondary = Color(0xFF5B6B9A), tertiary = Color(0xFFB7791F)),
    dark = darkColorScheme(primary = Color(0xFFAFC2FF), secondary = Color(0xFFB8C4E8), tertiary = Color(0xFFFFC857)),
)

object Tints {
    val Teal = Color(0xFF1F9D94)
    val Pink = Color(0xFFEC4899)
    val Orange = Color(0xFFF08A24)
    val Purple = Color(0xFF8E5BE0)
    val Blue = Color(0xFF2F6FED)
    val Red = Color(0xFFE53935)
    val YouTube = Color(0xFFE53935)
}

/** A colour that is lightened on a dark widget background, like platformTint in the app. */
fun tintProvider(c: Color): GColor = ColorProvider(day = c, night = lerp(c, Color.White, 0.22f))
fun softProvider(c: Color): GColor = ColorProvider(day = c.copy(alpha = 0.16f), night = c.copy(alpha = 0.26f))

// ---------- resources ----------

fun iconRes(name: String): Int = when (name) {
    "schedule" -> R.drawable.ic_w_schedule; "forum" -> R.drawable.ic_w_forum; "mic" -> R.drawable.ic_w_mic; "alarm" -> R.drawable.ic_w_alarm
    "insights" -> R.drawable.ic_w_insights; "groups" -> R.drawable.ic_w_groups; "trending" -> R.drawable.ic_w_trending; "watch" -> R.drawable.ic_w_watch
    "visibility" -> R.drawable.ic_w_visibility; "person_add" -> R.drawable.ic_w_person_add; "favorite" -> R.drawable.ic_w_favorite
    "check" -> R.drawable.ic_w_check; "warning" -> R.drawable.ic_w_warning; "hourglass" -> R.drawable.ic_w_hourglass; "sparkle" -> R.drawable.ic_w_sparkle
    "close" -> R.drawable.ic_w_close; "lightbulb" -> R.drawable.ic_w_lightbulb; "pin" -> R.drawable.ic_w_pin; "event" -> R.drawable.ic_w_event
    else -> R.drawable.ic_w_schedule
}

fun platformRes(p: String): Int = when (p) {
    "youtube" -> R.drawable.ic_pf_youtube; "instagram" -> R.drawable.ic_pf_instagram; "mastodon" -> R.drawable.ic_pf_mastodon
    "pixelfed" -> R.drawable.ic_pf_pixelfed; "peertube" -> R.drawable.ic_pf_peertube; "dailymotion" -> R.drawable.ic_pf_dailymotion
    "linkedin" -> R.drawable.ic_pf_linkedin; "loops" -> R.drawable.ic_pf_loops; else -> R.drawable.ic_pf_generic
}

// ---------- links ----------

/** Tapping opens the app at `lumorvoll-studio://<section>[/<id>]`, in the existing task. */
fun openLink(ctx: Context, uri: String): androidx.glance.action.Action =
    actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setClass(ctx, MainActivity::class.java))

@Composable
fun GlanceModifier.link(section: String, id: Long? = null): GlanceModifier = clickable(openLink(LocalContext.current, deepLinkUri(section, id)))

// ---------- text and images ----------

val Muted: GColor @Composable get() = GlanceTheme.colors.onSurfaceVariant
val Ink: GColor @Composable get() = GlanceTheme.colors.onSurface

@Composable
fun T(text: String, size: Int = 13, bold: Boolean = false, color: GColor? = null, lines: Int = 1, modifier: GlanceModifier = GlanceModifier, align: TextAlign? = null) =
    Text(text, modifier, style = TextStyle(color = color ?: Ink, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align), maxLines = lines)

@Composable
fun Ic(name: String, tint: GColor = Muted, size: Dp = 16.dp, modifier: GlanceModifier = GlanceModifier) =
    Image(ImageProvider(iconRes(name)), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable
fun Pf(platform: String, size: Dp = 16.dp, modifier: GlanceModifier = GlanceModifier) =
    Image(ImageProvider(platformRes(platform)), platform, modifier.size(size), colorFilter = ColorFilter.tint(tintProvider(platformColor(platform))))

@Composable fun Gap(h: Int = 6) = Spacer(GlanceModifier.height(h.dp))
@Composable fun GapW(w: Int = 8) = Spacer(GlanceModifier.width(w.dp))

/** A tile (KPI, count) on the secondary surface. */
@Composable
fun Tile(modifier: GlanceModifier = GlanceModifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.background(GlanceTheme.colors.secondaryContainer).cornerRadius(R.dimen.widget_inner_radius).padding(8.dp), content = content)

// ---------- the card ----------

/** Header (tinted icon circle + title + optional trailing text) above [content]; the whole card is one link. */
@Composable
fun Card(
    tint: Color, icon: String, title: String, small: Boolean, link: GlanceModifier, trailing: String? = null, trailingTint: GColor? = null,
    alert: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    val bg = if (alert) ColorProvider(day = Color(0xFFFDECEA), night = Color(0xFF3A1F22)) else GlanceTheme.colors.widgetBackground
    Box(GlanceModifier.fillMaxSize().appWidgetBackground().background(bg).cornerRadius(R.dimen.widget_radius).then(link)) {
        Column(GlanceModifier.fillMaxSize().padding(if (small) 12.dp else 14.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val d = if (small) 24.dp else 28.dp
                Box(GlanceModifier.size(d).background(softProvider(tint)).cornerRadius(d / 2), contentAlignment = Alignment.Center) {
                    Ic(icon, tintProvider(tint), if (small) 14.dp else 16.dp)
                }
                GapW(8)
                T(title, if (small) 12 else 13, bold = true, modifier = GlanceModifier.defaultWeight())
                if (trailing != null) { GapW(6); T(trailing, 12, bold = true, color = trailingTint ?: tintProvider(Tints.Teal)) }
            }
            Gap(if (small) 6 else 8)
            content()
        }
    }
}

@Composable
fun EmptyLine(icon: String, text: String, tint: Color = Tints.Teal) =
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Ic(icon, tintProvider(tint), 18.dp); GapW(8); T(text, 13, color = Muted, lines = 3)
    }

// ---------- charts as a small bitmap ----------

/** Area chart of [values] (oldest first). [axes]: a max label on the left and the first / last label under it. */
fun areaChart(ctx: Context, values: List<Double>, wDp: Int, hDp: Int, lineColor: Int, textColor: Int, axes: Boolean, first: String = "", last: String = ""): Bitmap {
    val dm = ctx.resources.displayMetrics
    val k = dm.density.coerceIn(1f, 2.5f)
    val w = (wDp * k).toInt().coerceAtLeast(16); val h = (hDp * k).toInt().coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    if (values.size < 2) return bmp
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textColor; textSize = 10f * k }
    val left = if (axes) text.measureText(compactAxis(values.max())) + 6f * k else 2f * k
    val bottom = if (axes) h - 14f * k else h - 2f * k
    val top = 8f * k; val right = w - 4f * k
    val max = values.max().takeIf { it > 0 } ?: 1.0
    fun x(i: Int) = left + (right - left) * i / (values.size - 1)
    fun y(v: Double) = bottom - ((bottom - top) * (v / max)).toFloat()
    val line = Path().apply { values.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
    val area = Path(line).apply { lineTo(x(values.size - 1), bottom); lineTo(x(0), bottom); close() }
    c.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (lineColor and 0xFFFFFF) or (0x33 shl 24); style = Paint.Style.FILL })
    c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineColor; style = Paint.Style.STROKE; strokeWidth = 2f * k; strokeJoin = Paint.Join.ROUND })
    if (axes) {
        c.drawText(compactAxis(values.max()), 0f, top + 6f * k, text)
        c.drawText(first, left, h - 2f * k, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText(last, right, h - 2f * k, text)
    }
    return bmp
}

private fun compactAxis(v: Double) = de.neuperti.studiostats.data.compact(v)

fun isDark(ctx: Context) = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

@Composable
fun ChartImage(values: List<Double>, size: DpSize, axes: Boolean, first: String = "", last: String = "", modifier: GlanceModifier = GlanceModifier) {
    val ctx = LocalContext.current
    val dark = isDark(ctx)
    val bmp = areaChart(ctx, values, size.width.value.toInt(), size.height.value.toInt(),
        (if (dark) lerp(Tints.Teal, Color.White, 0.22f) else Tints.Teal).toArgb(), (if (dark) 0xFFC4C7CF else 0xFF5B6070).toInt(), axes, first, last)
    Image(ImageProvider(bmp), null, modifier, contentScale = ContentScale.FillBounds)
}

