@file:OptIn(ExperimentalMaterial3Api::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.Analyst
import de.neuperti.studiostats.data.weekLabel

/** Lists longer than this are collapsed behind "Show all". */
const val BULLET_LIMIT = 3

/** Bullet list; more than [limit] entries are collapsed with a "Show all" / "Show less" toggle (state kept per [stateKey]). */
@Composable
fun BulletList(items: List<String>, stateKey: String, limit: Int = BULLET_LIMIT) {
    var all by rememberSaveable(stateKey) { mutableStateOf(false) }
    val shown = if (all || items.size <= limit) items else items.take(limit)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { t ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text(t, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (items.size > limit) TextButton({ all = !all }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(if (all) "Show less" else "Show all ${items.size}")
        }
    }
}

/** The Analyst's weekly takeaways: week chips (newest selected first), summary, then what the numbers show, lessons and decisions. */
@Composable
fun AnalystCard(weeks: List<Analyst>) {
    if (weeks.isEmpty()) return
    var sel by rememberSaveable { mutableIntStateOf(0) }
    val a = weeks[sel.coerceIn(0, weeks.lastIndex)]
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Insights, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Analyst's takeaways", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (weeks.size > 1) FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                weeks.forEachIndexed { i, w -> FilterChip(i == sel, { sel = i }, { Text(weekLabel(w.week)) }) }
            }
            a.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            a.summary?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            listOf("What the numbers show" to a.shows, "Lessons" to a.lessons, "Decisions" to a.decisions).forEach { (head, list) ->
                if (list.isNotEmpty()) {
                    Text(head, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    BulletList(list, "${a.week}/$head")
                }
            }
        }
    }
}
