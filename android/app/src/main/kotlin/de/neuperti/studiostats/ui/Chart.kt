package de.neuperti.studiostats.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import de.neuperti.studiostats.data.compact
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** One chart line. [platform] (key) makes the legend show the platform glyph instead of a dot and name. */
class Series(val name: String, val color: Color, val values: List<Double?>, val platform: String? = null)

/** Rounds a max up to a "nice" axis maximum (1, 2, 2.5, 5, 10 x 10^n). */
internal fun niceMax(v: Double): Double {
    if (v <= 0) return 1.0
    val p = 10.0.pow(floor(log10(v)))
    val f = v / p
    val n = when { f <= 1 -> 1.0; f <= 2 -> 2.0; f <= 2.5 -> 2.5; f <= 5 -> 5.0; else -> 10.0 }
    return n * p
}

/** Line chart: x = categories (weeks), one line per series. Null values break the line. */
@Composable
fun LineChart(labels: List<String>, series: List<Series>, modifier: Modifier = Modifier, log: Boolean = false,
              height: androidx.compose.ui.unit.Dp = 240.dp, dots: Boolean = true, maxXLabels: Int = Int.MAX_VALUE) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = TextStyle(color = axisColor, fontSize = 11.sp)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val rawMax = series.flatMap { it.values }.filterNotNull().maxOrNull() ?: 0.0
        // log scale: axis in decades (0, 1, 10, 100 ...), values mapped with log10(v + 1)
        val decades = if (log) maxOf(1, kotlin.math.ceil(log10(rawMax + 1)).toInt()) else 0
        val maxV = if (log) decades.toDouble() else niceMax(rawMax)
        val ticks = if (log) decades else 4
        fun tickValue(t: Int) = if (log) (if (t == 0) 0.0 else 10.0.pow(t)) else maxV * t / ticks
        fun scale(v: Double) = if (log) log10(maxOf(v, 0.0) + 1) else v
        val yLabels = (0..ticks).map { measurer.measure(compact(tickValue(it)), labelStyle) }
        val left = yLabels.maxOf { it.size.width } + 8.dp.toPx()
        val right = 12.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = 22.dp.toPx()
        val w = size.width - left - right
        val h = size.height - top - bottom
        fun x(i: Int) = if (labels.size <= 1) left + w / 2 else left + w * i / (labels.size - 1)
        fun y(v: Double) = (top + h * (1 - scale(v) / maxV)).toFloat()

        // grid + y labels
        for (t in 0..ticks) {
            val yy = (top + h * (1 - (if (log) t.toDouble() else maxV * t / ticks) / maxV)).toFloat()
            drawLine(gridColor, Offset(left, yy), Offset(left + w, yy), strokeWidth = 1.dp.toPx())
            val l = yLabels[t]
            drawText(l, topLeft = Offset(left - 6.dp.toPx() - l.size.width, yy - l.size.height / 2f))
        }
        // x labels
        val every = if (labels.size > maxXLabels) kotlin.math.ceil((labels.size - 1).toDouble() / (maxXLabels - 1)).toInt().coerceAtLeast(1) else 1
        labels.forEachIndexed { i, s ->
            if (i % every != 0) return@forEachIndexed
            val l = measurer.measure(s, labelStyle)
            val xx = (x(i) - l.size.width / 2f).coerceIn(left - 4.dp.toPx(), size.width - l.size.width.toFloat())
            drawText(l, topLeft = Offset(xx, top + h + 5.dp.toPx()))
        }
        // lines + points
        series.forEach { s ->
            var path = Path(); var open = false
            s.values.forEachIndexed { i, v ->
                if (v == null) { open = false; return@forEachIndexed }
                if (!open) { path.moveTo(x(i), y(v)); open = true } else path.lineTo(x(i), y(v))
            }
            drawPath(path, s.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (dots) s.values.forEachIndexed { i, v -> if (v != null) drawCircle(s.color, 4.dp.toPx(), Offset(x(i), y(v))) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Legend(series: List<Series>, hidden: List<String> = emptyList(), modifier: Modifier = Modifier, onToggle: (String) -> Unit = {}) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        series.forEach {
            val off = it.name in hidden
            Row(
                Modifier.clip(RoundedCornerShape(10.dp)).clickable { onToggle(it.name) }.padding(horizontal = 8.dp, vertical = 8.dp).alpha(if (off) 0.35f else 1f)
                    .semantics { contentDescription = if (off) "${it.name}, hidden" else it.name },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                if (it.platform != null) PlatformIcon(it.platform, size = 20.dp, tint = it.color, describe = false)
                else {
                    Box(Modifier.size(10.dp).background(it.color, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(it.name, style = MaterialTheme.typography.labelMedium, textDecoration = if (off) TextDecoration.LineThrough else null)
                }
            }
        }
    }
}
