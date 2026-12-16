package de.neuperti.studiostats.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

class TimeSeries(val color: Color, val points: List<Pt>)

/** Axis [min]..[max] with ticks every [step]. */
internal class Axis(val min: Double, val max: Double, val step: Double) {
    val ticks get() = generateSequence(min) { it + step }.takeWhile { it <= max + step / 1000 }.toList()
}

/** A "nice" axis around lo..hi with about [n] intervals. */
internal fun niceAxis(lo: Double, hi: Double, n: Int = 4): Axis {
    val range = (hi - lo).takeIf { it > 0 } ?: max(kotlin.math.abs(hi) * 0.1, 1.0)
    val raw = range / n
    val p = 10.0.pow(floor(log10(raw)))
    val f = raw / p
    val step = max((when { f <= 1 -> 1.0; f <= 2 -> 2.0; f <= 2.5 -> 2.5; f <= 5 -> 5.0; else -> 10.0 }) * p, 1.0)
    var min = floor(lo / step) * step
    var max = ceil(hi / step) * step
    if (max <= min) max = min + step * n
    return Axis(min, max, step)
}

/**
 * Tick positions (minutes) and labels on a real time axis, in local time:
 * ranges up to 48 h get clock-hour ticks ("14:00"), longer ranges day ticks ("Mon 14").
 */
internal fun timeTicks(from: Long, to: Long, zone: ZoneId, maxTicks: Int = 6): List<Pair<Long, String>> {
    val spanH = (to - from) / 60.0
    fun at(m: Long) = Instant.ofEpochSecond(m * 60).atZone(zone)
    val out = ArrayList<Pair<Long, String>>()
    if (spanH <= 48) {
        val step = listOf(1, 2, 3, 4, 6, 12).firstOrNull { spanH / it <= maxTicks } ?: 12
        var t = at(from).truncatedTo(java.time.temporal.ChronoUnit.HOURS)
        while (t.toEpochSecond() / 60 <= to) {
            val m = t.toEpochSecond() / 60
            if (m >= from && t.hour % step == 0) out += m to "%02d:00".format(t.hour)
            t = t.plusHours(1)
        }
    } else {
        val spanD = spanH / 24
        val step = listOf(1, 2, 3, 7, 14, 30, 60, 90, 180, 365, 730).firstOrNull { spanD / it <= maxTicks } ?: 1000
        val f = DateTimeFormatter.ofPattern(if (spanD > 120) "d MMM yy" else "EEE d", Locale.ENGLISH)
        var d = at(from).toLocalDate()
        while (true) {
            val t = d.atStartOfDay(zone)
            val m = t.toEpochSecond() / 60
            if (m > to) break
            if (m >= from && d.toEpochDay() % step == 0L) out += m to t.format(f)
            d = d.plusDays(1)
        }
    }
    return out
}

private class Plot(val left: Float, val top: Float, val w: Float, val h: Float, val from: Long, val to: Long) {
    fun x(t: Long) = left + w * (t - from).toFloat() / max(1L, to - from)
}

/** Grid, y labels (compact numbers) and time tick labels; returns the plot area. */
private fun DrawScope.frame(m: TextMeasurer, axis: Axis, from: Long, to: Long, zone: ZoneId, grid: Color, text: Color): Plot {
    val style = TextStyle(color = text, fontSize = 11.sp)
    val yl = axis.ticks.map { it to m.measure(compact(it), style) }
    val left = yl.maxOf { it.second.size.width } + 8.dp.toPx()
    val p = Plot(left, 8.dp.toPx(), size.width - left - 14.dp.toPx(), size.height - 8.dp.toPx() - 22.dp.toPx(), from, to)
    fun y(v: Double) = (p.top + p.h * (1 - (v - axis.min) / (axis.max - axis.min))).toFloat()
    yl.forEach { (v, l) ->
        drawLine(grid, Offset(p.left, y(v)), Offset(p.left + p.w, y(v)), strokeWidth = 1.dp.toPx())
        drawText(l, topLeft = Offset(p.left - 6.dp.toPx() - l.size.width, y(v) - l.size.height / 2f))
    }
    timeTicks(from, to, zone).forEach { (t, s) ->
        val l = m.measure(s, style)
        val xx = (p.x(t) - l.size.width / 2f).coerceIn(p.left - 4.dp.toPx(), size.width - l.size.width.toFloat())
        drawText(l, topLeft = Offset(xx, p.top + p.h + 5.dp.toPx()))
    }
    return p
}

/** Line chart on a real time axis: x is scaled by timestamp, points are connected in time order. */
@Composable
fun TimeChart(series: List<TimeSeries>, from: Long, to: Long, zone: ZoneId, modifier: Modifier = Modifier, height: Dp = 150.dp) {
    val m = rememberTextMeasurer()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val windows = series.map { it.points.window(from, to) }
        val vals = windows.flatten().map { it.v }
        val axis = if (vals.isEmpty()) niceAxis(0.0, 1.0) else niceAxis(vals.min(), vals.max())
        val p = frame(m, axis, from, to, zone, grid, text)
        fun y(v: Double) = (p.top + p.h * (1 - (v - axis.min) / (axis.max - axis.min))).toFloat()
        series.forEachIndexed { i, s ->
            val w = windows[i]
            if (w.isEmpty()) return@forEachIndexed
            val path = Path()
            w.forEachIndexed { k, pt -> if (k == 0) path.moveTo(p.x(pt.t), y(pt.v)) else path.lineTo(p.x(pt.t), y(pt.v)) }
            drawPath(path, s.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val real = s.points.filter { it.t in from..to }
            if (real.size <= 30) real.forEach { drawCircle(s.color, 3.5.dp.toPx(), Offset(p.x(it.t), y(it.v))) }
        }
    }
}

/** Bars of the gain per clock hour, the peak hour highlighted. */
@Composable
fun HourBars(bars: List<HourGain>, peak: HourGain?, from: Long, to: Long, zone: ZoneId, color: Color, peakColor: Color,
             modifier: Modifier = Modifier, height: Dp = 140.dp) {
    val m = rememberTextMeasurer()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val axis = niceAxis(0.0, bars.maxOfOrNull { it.gain } ?: 1.0)
        val p = frame(m, axis, from, to, zone, grid, text)
        val bw = max(1.dp.toPx(), p.w * 60f / max(1L, to - from) - 1.dp.toPx())
        bars.forEach { b ->
            val hh = (p.h * (b.gain / axis.max)).toFloat()
            val x0 = (p.x(b.start) - bw / 2).coerceIn(p.left, p.left + p.w - bw)
            drawRect(if (b == peak) peakColor else color, Offset(x0, p.top + p.h - hh), Size(bw, hh))
        }
    }
}

/** Tiny line of a series within [from, to] for list rows. */
@Composable
fun Sparkline(points: List<Pt>, from: Long, to: Long, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = points.window(from, to)
        if (w.size < 2) return@Canvas
        val lo = w.minOf { it.v }; val hi = w.maxOf { it.v }
        val pad = 3.dp.toPx()
        val path = Path()
        w.forEachIndexed { i, pt ->
            val x = pad + (size.width - 2 * pad) * (pt.t - from).toFloat() / max(1L, to - from)
            val y = if (hi == lo) size.height / 2 else pad + (size.height - 2 * pad) * (1 - ((pt.v - lo) / (hi - lo)).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
