@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.compact
import de.neuperti.studiostats.data.platformColor

fun platformLabel(key: String) = when (key) {
    "youtube" -> "YouTube"; "linkedin" -> "LinkedIn"; "peertube" -> "PeerTube"; "dailymotion" -> "Dailymotion"
    else -> key.replaceFirstChar { it.uppercase() }
}

fun count(v: Long?): String = compact(v?.toDouble())

/** Platform colour, lifted a little in dark mode so dark brand colours (LinkedIn blue) stay readable. */
@Composable
fun platformTint(key: String): Color {
    val c = platformColor(key)
    return if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) lerp(c, Color.White, 0.22f) else c
}

/** Extra bottom space for lists on screens without a bottom bar (the navigation bar inset), so content scrolls under it. */
val LocalBottomInset = compositionLocalOf { 0.dp }

@Composable
internal fun listPad(extraBottom: Dp = 0.dp) = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp + extraBottom + LocalBottomInset.current)

// ---------- loading placeholders ----------

/** Moving highlight over a placeholder block. */
@Composable
fun Modifier.shimmer(): Modifier {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val hi = MaterialTheme.colorScheme.surfaceContainerHighest
    val x by rememberInfiniteTransition(label = "shimmer").animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "x")
    return drawWithCache {
        val brush = Brush.linearGradient(listOf(base, hi, base), Offset(size.width * x, 0f), Offset(size.width * (x + 1f), size.height))
        onDrawBehind { drawRect(brush) }
    }
}

@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, height: Dp = 14.dp, widthFraction: Float = 1f) {
    Box(modifier.fillMaxWidth(widthFraction).height(height).clip(MaterialTheme.shapes.extraSmall).shimmer())
}

/** [count] card-shaped placeholders while a list loads for the first time. */
@Composable
fun SkeletonCards(count: Int = 4, height: Dp = 76.dp, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().height(height).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonBlock(height = 16.dp, widthFraction = 0.7f)
                    SkeletonBlock(height = 12.dp, widthFraction = 0.4f)
                }
            }
        }
    }
}

// ---------- states ----------

/** Shown instead of server data while no API key is stored. */
@Composable
fun ConnectCard(what: String, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Connect your server in Settings", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(what, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Button(onOpenSettings) { Text("Open Settings") }
            }
        }
    }
}

@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** Empty / note state: a soft icon bubble, one headline and an optional line. */
@Composable
fun CenterNote(title: String, body: String? = null, icon: ImageVector? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(64.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
    }
}

/** A big number with a muted label above. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surfaceContainerHigh, sub: String? = null, subColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
             icon: androidx.compose.ui.graphics.vector.ImageVector? = null, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val cardColors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else container)
    val border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    if (onClick != null) Card(onClick, modifier.semantics { this.selected = selected }, colors = cardColors, border = border) { StatTileBody(label, value, sub, subColor, icon) }
    else Card(modifier, colors = cardColors, border = border) { StatTileBody(label, value, sub, subColor, icon) }
}

@Composable
private fun StatTileBody(label: String, value: String, sub: String?, subColor: Color, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    run {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (icon != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                androidx.compose.material3.Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            } else
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = subColor, maxLines = 1)
        }
    }
}
