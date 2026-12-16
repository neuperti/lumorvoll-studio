@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin as OutlinedPushPin
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.FormatsModel
import de.neuperti.studiostats.vm.FormatsState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun statusLabel(s: String) = s.replaceFirstChar { it.uppercase() }

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

private enum class Tone { Soon, Normal, Past, None }

private fun tone(f: SciFormat, today: LocalDate): Tone = when {
    f.deadlineDay == null -> Tone.None
    f.deadlineDay!! < today -> Tone.Past
    f.deadlineSoon(today) -> Tone.Soon
    else -> Tone.Normal
}

/** Chip text: "Deadline 12 Jan · in 28 days", "Deadline 15 Feb (estimated) · in 63 days", "Deadline 31 Oct 2026 · passed". */
private fun deadlineChip(f: SciFormat, today: LocalDate): String {
    val d = f.deadlineDay ?: return f.deadlineText?.takeIf { it.isNotBlank() }?.let { "Deadline: $it" } ?: "No deadline known"
    val date = if (d.year == today.year) d.format(dayMonth) else d.format(dayMonth) + " " + d.year
    val end = if (d < today) "passed" else countdown(d, today)
    return "Deadline " + (if (f.deadlineEstimated) "≈" else "") + "$date · $end"
}

@Composable
private fun toneColors(t: Tone): Pair<Color, Color> = when (t) {
    Tone.Soon -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    Tone.Normal -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    Tone.Past, Tone.None -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun statusColors(st: String): Pair<Color, Color> = when (st) {
    "interesting" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    "applying" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    "applied" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    "accepted" -> Color(0xFF2E7D32) to Color.White
    "rejected" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun StatusPill(st: String) { val (bg, fg) = statusColors(st); SmallPill(statusLabel(st), bg, fg) }

private fun eligibility(z: String?): String? = when (z) { "ja" -> "Eligible"; "nein" -> "Not eligible"; null, "" -> null; else -> "Eligibility unclear" }

// ---------- list ----------

@Composable
fun FormatsListScreen(s: FormatsState, model: FormatsModel, onOpen: (SciFormat) -> Unit, onOpenSettings: () -> Unit) {
    if (!s.hasKey && s.items.isEmpty()) {
        ConnectCard("The formats you could apply to are collected on your server. It needs your server's app key.", onOpenSettings)
        return
    }
    val pinned = s.pinned
    val rest = s.unpinned
    val selecting = s.selection.isNotEmpty()
    PullToRefreshBox(s.loading, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 16.dp + LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(s.query, model::setQuery, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search formats") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (s.query.isNotEmpty()) IconButton({ model.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") } })
            }
            item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    FormatFilter.entries.forEach { f -> FilterChip(s.filter == f, { model.setFilter(f) }, { Text("${f.title} ${s.count(f)}") }) }
                }
            }
            if (pinned.isEmpty() && rest.isEmpty()) item {
                when {
                    !s.loaded -> SkeletonCards(5)
                    s.items.isEmpty() -> CenterNote("No formats yet", "The weekly research adds calls and formats you could apply to.", Icons.Default.Campaign)
                    else -> CenterNote("No formats here", icon = Icons.Default.Search)
                }
            }
            if (pinned.isNotEmpty()) {
                item(key = "h-pinned") { SectionHeader("Pinned", pinned.size) }
                items(pinned, key = { it.id }) { f -> FormatCard(f, s.today, f.id in s.selection, selecting, { onOpen(f) }, { model.toggleSelect(f.id) }, { model.togglePin(f) }) }
            }
            if (rest.isNotEmpty()) {
                if (pinned.isNotEmpty()) item(key = "h-rest") { SectionHeader("Other formats", rest.size) }
                items(rest, key = { it.id }) { f -> FormatCard(f, s.today, f.id in s.selection, selecting, { onOpen(f) }, { model.toggleSelect(f.id) }, { model.togglePin(f) }) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FormatCard(f: SciFormat, today: LocalDate, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onToggle: () -> Unit, onPin: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tone = tone(f, today)
    val faded = !selected && (f.myStatus == "dismissed" || tone == Tone.Past)
    Card(Modifier.fillMaxWidth().alpha(if (faded) 0.65f else 1f).selectableRow(selecting, onClick, onToggle), colors = selectableCardColors(selected)) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // the check takes the logo's place, so selecting never changes the card's size
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Default.CheckCircle, "Selected", Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                else SiteLogo(f.url, f.name, 44.dp, colorKey = f.kategorie ?: f.name)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(f.name, style = MaterialTheme.typography.bodyLarge.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, localeList = GERMAN), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(f.kategorie?.takeIf { it.isNotBlank() }, fmtPrestige(f.prestige).takeIf { it.isNotEmpty() }).joinToString(" · ")
                if (meta.isNotEmpty() || f.zulaessig == "nein") Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (f.zulaessig == "nein") Text("not eligible", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    val (bg, fg) = toneColors(tone)
                    Surface(color = bg, shape = MaterialTheme.shapes.small) {
                        Text(deadlineChip(f, today), Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = fg,
                            fontWeight = if (tone == Tone.Soon) FontWeight.SemiBold else null)
                    }
                    if (f.myStatus != "new") StatusPill(f.myStatus)
                    if (f.isNew(today) && f.myStatus == "new") SmallPill("new find", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                }
            }
            IconButton(onPin, Modifier.alpha(if (selecting) 0.3f else 1f), enabled = !selecting) {
                Icon(if (f.isPinned()) IdeaIcons.Pinned else IdeaIcons.Pin, if (f.isPinned()) "Unpin" else "Pin", tint = if (f.isPinned()) MaterialTheme.colorScheme.primary else muted)
            }
        }
    }
}

// ---------- detail ----------

@Composable
private fun FormatRow(icon: ImageVector, title: String, text: String?, sub: String? = null, linkify: Boolean = true, onClick: (() -> Unit)? = null) {
    if (text.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            val st = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp)
            if (linkify) Text(linkified(text, MaterialTheme.colorScheme.primary), style = st, color = MaterialTheme.colorScheme.onSurface)
            else Text(text, style = st, color = MaterialTheme.colorScheme.onSurface)
            sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A format with its research texts, and my status and notes (saved at once for the status, with the button for the notes). */
@Composable
fun FormatDetail(f: SciFormat, today: LocalDate, saving: Boolean, onSave: (status: String, notes: String) -> Unit, modifier: Modifier = Modifier) {
    val open = openUrl()
    var notes by rememberSaveable(f.id) { mutableStateOf(f.myNotes.orEmpty()) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalBottomInset.current).imePadding()) {
        Row(Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SiteLogo(f.url, f.name, 48.dp, colorKey = f.kategorie ?: f.name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(f.name, style = MaterialTheme.typography.headlineSmall.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, localeList = GERMAN), fontSize = 22.sp)
                siteHost(f.url)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    f.kategorie?.takeIf { it.isNotBlank() }?.let { SmallPill(it, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant) }
                    fmtPrestige(f.prestige).takeIf { it.isNotEmpty() }?.let { SmallPill("$it prestige", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer) }
                    if (f.myStatus != "new") StatusPill(f.myStatus)
                    if (f.isNew(today) && f.myStatus == "new") SmallPill("new find", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Row(Modifier.padding(20.dp, 10.dp, 20.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!f.url.isNullOrBlank()) FilledTonalButton({ open(f.url) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Open call page")
            }
            val pinned = f.isPinned()
            if (pinned) Button({ onSave("new", notes) }, enabled = !saving) {
                Icon(Icons.Default.PushPin, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Pinned")
            } else OutlinedButton({ onSave("interesting", notes) }, enabled = !saving) {
                Icon(Icons.Outlined.OutlinedPushPin, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Pin")
            }
        }
        val tone = tone(f, today)
        if (f.deadlineDay != null || !f.deadlineText.isNullOrBlank()) {
            val (bg, fg) = toneColors(tone)
            Surface(Modifier.fillMaxWidth().padding(20.dp, 14.dp, 20.dp, 0.dp), color = bg, contentColor = fg, shape = MaterialTheme.shapes.large) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Event, null, Modifier.size(28.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Deadline", style = MaterialTheme.typography.labelLarge)
                        f.deadlineDay?.let { d ->
                            Text(fmtDay(d), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(if (d < today) "passed (${countdown(d, today)})" else countdown(d, today), if (f.deadlineEstimated) "estimated" else null).joinToString(" · ")
                                .replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyLarge, fontWeight = if (tone == Tone.Soon) FontWeight.SemiBold else null)
                        }
                        f.deadlineText?.takeIf { it.isNotBlank() }?.let { Text(linkified(it, fg), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), modifier = Modifier.padding(top = 2.dp)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        FormatRow(Icons.Default.Info, "What it is", f.was)
        FormatRow(Icons.Default.Edit, "How to apply", f.bewerbung)
        FormatRow(Icons.Default.Event, "Event", f.eventText)
        eligibility(f.zulaessig)?.let { e ->
            FormatRow(when (f.zulaessig) { "ja" -> Icons.Default.CheckCircle; "nein" -> Icons.Default.Block; else -> Icons.AutoMirrored.Filled.HelpOutline }, "Eligibility", e, linkify = false)
        }
        parseDay(f.addedOn)?.let { FormatRow(Icons.Default.Schedule, "Added", fmtDay(it), linkify = false) }
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("My status", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MY_STATUSES.forEach { st -> FilterChip(f.myStatus == st, { if (f.myStatus != st) onSave(st, notes) }, { Text(statusLabel(st)) }, enabled = !saving) }
            }
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("My notes") }, minLines = 3, maxLines = 10,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Button({ onSave(f.myStatus, notes) }, Modifier.fillMaxWidth(), enabled = !saving && notes.trim() != f.myNotes.orEmpty().trim()) { Text(if (saving) "Saving…" else "Save notes") }
        }
    }
}

/** Names are mostly German: hyphenate long compounds there instead of breaking mid-word. */
private val GERMAN = LocaleList("de")
