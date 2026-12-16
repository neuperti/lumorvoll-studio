@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.IdeasModel
import de.neuperti.studiostats.vm.IdeasState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Emoji of an idea: its own icon, else 💡. */
fun Idea.emoji(): String = icon?.takeIf { it.isNotBlank() } ?: "💡"

// ---------- research helpers (the idea object exactly as the Video ideas tool writes it) ----------

fun JsonObject?.str(k: String): String? = (this?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
fun JsonObject?.strings(k: String): List<String> = (this?.get(k) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { s -> s.isNotBlank() } }
/** Positional tuples such as videos [title, channel, confirmed, month, views, url, angle] or hook [text, url]. */
fun JsonObject?.tuples(k: String): List<List<String>> = (this?.get(k) as? JsonArray).orEmpty().mapNotNull { e ->
    (e as? JsonArray)?.map { (it as? JsonPrimitive)?.content.orEmpty() }
}

@Composable
fun IdeaDetail(i: Idea, onBoard: (String) -> Unit, modifier: Modifier = Modifier) {
    val r = i.research
    val open = openUrl()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(i.emoji(), fontSize = 36.sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(i.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                i.titleEn?.takeIf { it.isNotBlank() && it != i.title }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
                Text(listOfNotNull(if (i.suggested) "Suggestion" else "Your idea", r.str("added")?.let { "added $it" }, r.str("checked")?.let { "YouTube checked $it" }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
        // the four stages, current one filled (moves with the same board action as the Kanban)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val cur = i.column()
            IdeaColumn.entries.forEach { c ->
                if (c == cur) Button({}, colors = ButtonDefaults.buttonColors(containerColor = c.tint())) { Text(c.title) }
                else OutlinedButton({ onBoard(c.action) }) { Text(c.title) }
            }
        }
        i.body?.takeIf { it.isNotBlank() }?.let { Block("Notes") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        if (i.sat != null) Block("YouTube saturation") { SatDetail(i.sat) }
        if (r == null) {
            Text("No research yet. The Video ideas tool researches your own ideas on its next run.", style = MaterialTheme.typography.bodyMedium, color = muted)
            return@Column
        }
        r.str("pitch")?.let { Block("Why now") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        r.tuples("hook").takeIf { it.isNotEmpty() }?.let { hooks ->
            Block("Trigger") { hooks.forEach { h -> LinkLine(h.getOrNull(0).orEmpty(), null, h.getOrNull(1)) { open(it) } } }
        }
        r.str("fit")?.let { Block("Fit") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        r.str("format")?.let { Block("Format") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        r.str("verdict")?.let { Block("What exists") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        r.strings("gaps").takeIf { it.isNotEmpty() }?.let { Block("Gaps (nobody has done)") { Bullets(it) } }
        r.strings("covered").takeIf { it.isNotEmpty() }?.let { Block("Already covered") { Bullets(it) } }
        r.tuples("videos").takeIf { it.isNotEmpty() }?.let { vids ->
            Block("Videos (${vids.size})") {
                vids.forEach { v ->
                    val meta = listOf(v.getOrNull(1), v.getOrNull(3), v.getOrNull(4)).filter { !it.isNullOrBlank() && it != "unverified" }.joinToString(" · ")
                    LinkLine(v.getOrNull(0).orEmpty(), listOf(meta, v.getOrNull(6).orEmpty()).filter { it.isNotBlank() }.joinToString("\n"), v.getOrNull(5)) { open(it) }
                }
            }
        }
        r.tuples("older").takeIf { it.isNotEmpty() }?.let { old -> Block("Older works") { old.forEach { o -> LinkLine(o.getOrNull(0).orEmpty(), o.getOrNull(1), o.getOrNull(2)) { open(it) } } } }
        r.tuples("facts").takeIf { it.isNotEmpty() }?.let { f -> Block("Sources") { f.forEach { x -> LinkLine(x.getOrNull(0).orEmpty(), null, x.getOrNull(1)) { open(it) } } } }
        r.strings("writing").takeIf { it.isNotEmpty() }?.let { Block("Writing on the topic") { Bullets(it) } }
        r.str("todo")?.let { Block("Next step") { Text(it, style = MaterialTheme.typography.bodyMedium) } }
    }
}

@Composable
private fun Block(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Bullets(items: List<String>) {
    items.forEach { Row { Text("•  ", style = MaterialTheme.typography.bodyMedium); Text(it, style = MaterialTheme.typography.bodyMedium) } }
}

@Composable
private fun LinkLine(title: String, sub: String?, url: String?, open: (String?) -> Unit) {
    val has = !url.isNullOrBlank()
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).then(if (has) Modifier.clickable { open(url) } else Modifier).padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = if (has) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        sub?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Material "push pin" outlined and filled (Apache 2.0). */
object IdeaIcons {
    /** Material "inventory 2" (backlog) and "unarchive" (restore), Apache 2.0. */
    val Backlog by lazy { icon("backlog", "M20,2H4C3,2 2,2.9 2,4v3.01C2,7.73 2.43,8.35 3,8.7V20c0,1.1 1.1,2 2,2h14c0.9,0 2,-0.9 2,-2V8.7c0.57,-0.35 1,-0.97 1,-1.69V4C22,2.9 21,2 20,2zM15,14H9v-2h6V14zM20,7H4V4l16,0V7z") }
    val Discard by lazy { icon("discard", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM4,12c0,-4.42 3.58,-8 8,-8 1.85,0 3.55,0.63 4.9,1.69L5.69,16.9C4.63,15.55 4,13.85 4,12zM12,20c-1.85,0 -3.55,-0.63 -4.9,-1.69L18.31,7.1C19.37,8.45 20,10.15 20,12c0,4.42 -3.58,8 -8,8z") }
    val Restore by lazy { icon("restore", "M20.55,5.22l-1.39,-1.68C18.88,3.21 18.47,3 18,3H6C5.53,3 5.12,3.21 4.85,3.55L3.46,5.22C3.17,5.57 3,6.01 3,6.5V19c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V6.5C21,6.01 20.83,5.57 20.55,5.22zM12,9.5l5.5,5.5H14v2h-4v-2H6.5L12,9.5zM5.12,5l0.82,-1h12l0.93,1H5.12z") }
    private fun icon(name: String, path: String) = androidx.compose.ui.graphics.vector.ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(androidx.compose.ui.graphics.vector.addPathNodes(path), fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black)).build()
    val Pinned by lazy { icon("pinned", "M16,9V4l1,0c0.55,0 1,-0.45 1,-1v0c0,-0.55 -0.45,-1 -1,-1H7C6.45,2 6,2.45 6,3v0c0,0.55 0.45,1 1,1l1,0v5c0,1.66 -1.34,3 -3,3h0v2h5.97v7l1,1l1,-1v-7H19v-2h0C17.34,12 16,10.66 16,9z") }
    val Pin by lazy { icon("pin", "M14,4v5c0,1.12 0.37,2.16 1,3H9c0.65,-0.86 1,-1.9 1,-3V4H14M17,2H7C6.45,2 6,2.45 6,3c0,0.55 0.45,1 1,1c0,0 0,0 0,0l1,0v5c0,1.66 -1.34,3 -3,3v2h5.97v7l1,1l1,-1v-7H19v-2c0,0 0,0 0,0c-1.66,0 -3,-1.34 -3,-3V4l1,0c0,0 0,0 0,0c0.55,0 1,-0.45 1,-1C18,2.45 17.55,2 17,2L17,2z") }
}

@Composable
private fun Pill(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Surface(color = bg, shape = MaterialTheme.shapes.small) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

// ---------- editor ----------

/** New idea ([idea] null) or edit. Save runs the model's optimistic save; on failure the fields stay as typed and the snackbar explains. */
@Composable
fun IdeaEditor(idea: Idea?, saving: Boolean, onSave: (IdeaDraft) -> Unit, modifier: Modifier = Modifier) {
    val start = remember(idea?.id) { idea?.let { IdeaDraft.of(it) } ?: IdeaDraft() }
    var title by rememberSaveable(idea?.id) { mutableStateOf(start.title) }
    var body by rememberSaveable(idea?.id) { mutableStateOf(start.body) }
    var status by rememberSaveable(idea?.id) { mutableStateOf(start.status) }
    var tags by rememberSaveable(idea?.id) { mutableStateOf(start.tags.joinToString(", ")) }
    var niche by rememberSaveable(idea?.id) { mutableStateOf(start.niche) }
    var source by rememberSaveable(idea?.id) { mutableStateOf(start.source) }
    var sourceUrl by rememberSaveable(idea?.id) { mutableStateOf(start.sourceUrl) }
    var tried by rememberSaveable(idea?.id) { mutableStateOf(false) }
    var manualIcon by rememberSaveable(idea?.id) { mutableStateOf(start.icon.ifBlank { null }) }
    var pickerOpen by rememberSaveable(idea?.id) { mutableStateOf(false) }
    val suggestion = if (manualIcon == null) EmojiSuggest.suggest(title) else null
    val parsed = parseTags(tags)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title *") }, isError = tried && title.isBlank(),
            supportingText = { if (tried && title.isBlank()) Text("Title is required") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        EmojiPickerRow(manualIcon ?: suggestion ?: EmojiSuggest.FALLBACK, sparkle = suggestion != null, pickerOpen, { pickerOpen = !pickerOpen },
            onPick = { manualIcon = it; pickerOpen = false }, onAuto = { manualIcon = null; pickerOpen = false })
        OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 4, maxLines = 10,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tags") }, supportingText = { Text("Separate with commas") }, singleLine = true)
        if (parsed.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            parsed.forEach { Pill("#$it", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        OutlinedTextField(niche, { niche = it }, Modifier.fillMaxWidth(), label = { Text("Niche") }, singleLine = true)
        OutlinedTextField(source, { source = it }, Modifier.fillMaxWidth(), label = { Text("Source") }, singleLine = true)
        OutlinedTextField(sourceUrl, { sourceUrl = it }, Modifier.fillMaxWidth(), label = { Text("Source URL") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Button({
            tried = true
            if (title.isNotBlank()) onSave(IdeaDraft(title, body, status, parsed, niche, source, sourceUrl, manualIcon ?: suggestion.orEmpty()))
        }, Modifier.fillMaxWidth(), enabled = !saving) { Text(if (saving) "Saving…" else "Save") }
    }
}
