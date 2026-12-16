@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.IdeasModel
import de.neuperti.studiostats.vm.IdeasState
import kotlinx.coroutines.launch

/** Width from which all four columns sit side by side. */
private val WIDE = 840.dp

private val SortIcon: ImageVector by lazy {
    ImageVector.Builder("sort", 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes("M3,18h6v-2L3,16v2zM3,6v2h18L21,6L3,6zM3,13h12v-2L3,11v2z"), fill = SolidColor(Color.Black)).build()
}

@Composable private fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Column tints: Inbox blue, Pinned teal, Backlog orange, Archive grey. */
@Composable
fun IdeaColumn.tint(): Color {
    val d = isDark()
    return when (this) {
        IdeaColumn.Inbox -> if (d) Color(0xFF6FA0FF) else Color(0.18f, 0.44f, 0.93f)
        IdeaColumn.Pinned -> if (d) Color(0xFF4FD1C5) else Color(0xFF0F8F86)
        IdeaColumn.Backlog -> if (d) Color(0xFFFFB74D) else Color(0xFFD9822B)
        IdeaColumn.Archive -> if (d) Color(0xFFA0A5AD) else Color(0xFF7A7F87)
    }
}

@Composable
fun SatLevel.color(): Color {
    val d = isDark()
    return when (this) {
        SatLevel.Open -> if (d) Color(0xFF4CC27E) else Color(0xFF2E9D5B)
        SatLevel.Some -> if (d) Color(0xFFF0B43C) else Color(0xFFC98A12)
        SatLevel.Crowded -> Color(0xFFD63FB8)   // the app's pink (ContentKind.Short)
    }
}

/** Three small bars filled up to the level. */
@Composable
fun SatBars(level: SatLevel, modifier: Modifier = Modifier) {
    val c = level.color()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (n in 1..3) Box(Modifier.width(4.dp).height((4 + 3 * n).dp).clip(RoundedCornerShape(1.dp)).background(if (n <= level.bars) c else c.copy(alpha = 0.25f)))
    }
}

/** Card chip: bars and the word only, no number. */
@Composable
fun SatChip(sat: Int) {
    val level = SatLevel.of(sat)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SatBars(level)
        Text(level.word, style = MaterialTheme.typography.labelSmall, color = level.color(), fontWeight = FontWeight.Medium)
    }
}

/** Detail: bars, the word and what the number means. */
@Composable
fun SatDetail(sat: Int) {
    val level = SatLevel.of(sat)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SatBars(level, Modifier.height(16.dp))
            Text(level.word, style = MaterialTheme.typography.titleSmall, color = level.color())
        }
        Text(satExplanation(sat), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun IdeasListScreen(s: IdeasState, model: IdeasModel, onOpen: (Idea) -> Unit, onOpenSettings: () -> Unit) {
    if (!s.hasKey && s.items.isEmpty()) {
        ConnectCard("Your ideas live on your server. It needs your server's app key.", onOpenSettings)
        return
    }
    LaunchedEffect(Unit) { model.onVisit() }
    LaunchedEffect(s.items.size) { if (s.loaded) model.markSeen() }
    val cols = IdeaColumn.entries
    var sortMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 8.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(s.query, model::setQuery, Modifier.weight(1f), singleLine = true, placeholder = { Text("Search ideas") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (s.query.isNotEmpty()) IconButton({ model.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") } })
            Box {
                IconButton({ sortMenu = true }) { Icon(SortIcon, "Sort: ${s.sort.label}") }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    IdeaSort.entries.forEach { o ->
                        DropdownMenuItem({ Text(o.label) }, { model.setSort(o); sortMenu = false },
                            trailingIcon = { if (o == s.sort) Icon(Icons.Default.Check, null, Modifier.size(18.dp)) })
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= WIDE) {
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cols.forEach { c ->
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ColumnHeader(c, s.columnCount(c))
                            ColumnList(s, c, model, onOpen)
                        }
                    }
                }
            } else {
                val pager = rememberPagerState(initialPage = s.column.ordinal) { cols.size }
                val scope = rememberCoroutineScope()
                LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { model.setColumn(cols[it]) } }
                LaunchedEffect(s.column) { s.column.ordinal.let { if (pager.settledPage != it && !pager.isScrollInProgress) pager.animateScrollToPage(it) } }
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cols.forEachIndexed { i, c -> Segment(c, s.columnCount(c), pager.currentPage == i, Modifier.weight(1f)) { scope.launch { pager.animateScrollToPage(i) } } }
                    }
                    Text(cols[pager.currentPage].hint, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page -> ColumnList(s, cols[page], model, onOpen) }
                }
            }
        }
    }
    s.moveFor?.let { ids -> MoveSheet(s, ids, model) }
}

@Composable
private fun Segment(c: IdeaColumn, n: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = c.tint()
    Surface(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(12.dp),
        color = if (selected) tint.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, tint) else null) {
        Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(c.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, color = if (selected) tint else MaterialTheme.colorScheme.onSurface, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text("$n", style = MaterialTheme.typography.labelMedium, color = if (selected) tint else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ColumnHeader(c: IdeaColumn, n: Int) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.tint()))
            Text(c.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.tint())
            Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(c.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ColumnList(s: IdeasState, col: IdeaColumn, model: IdeasModel, onOpen: (Idea) -> Unit) {
    val list = remember(s.items, s.hidden, s.query, s.sort, col) { s.columnItems(col) }
    PullToRefreshBox(s.loading, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item {
                when {
                    !s.loaded -> SkeletonCards(5)
                    s.items.isEmpty() -> CenterNote("No ideas yet", "Ideas from your Video ideas tool appear here after its next run. Tap New idea to add your own.", Icons.Default.Star)
                    s.query.isNotBlank() -> CenterNote("No ideas match", icon = Icons.Default.Search)
                    else -> CenterNote("Nothing in ${col.title}", col.hint, Icons.Default.Star)
                }
            }
            items(list, key = { it.id }) { i ->
                IdeaCard(i, col, i.id in s.selection, s.selection.isNotEmpty(), onClick = { onOpen(i) }, onToggle = { model.toggleSelect(i.id) },
                    onMenu = { model.openMove(if (i.id in s.selection) s.selection else setOf(i.id)) })
            }
        }
    }
}

/** Emoji of an idea, title, a short line and the saturation word. Tap opens; the emoji selects; a long press opens "Move to". */
@Composable
private fun IdeaCard(i: Idea, col: IdeaColumn, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onToggle: () -> Unit, onMenu: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val haptic = LocalHapticFeedback.current
    val tint = col.tint()
    val container = if (selected) MaterialTheme.colorScheme.secondaryContainer else tint.copy(alpha = 0.09f).compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    Card(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).combinedClickable(
        onClick = { if (selecting) onToggle() else onClick() },
        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); if (selecting) onToggle() else onMenu() }),
        colors = CardDefaults.cardColors(containerColor = container)) {
        Row(Modifier.padding(start = 6.dp, top = 8.dp, bottom = 10.dp, end = 14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // the check takes the emoji's place, so selecting never changes the card's size
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Default.CheckCircle, "Selected", Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                else Text(i.emoji(), fontSize = 26.sp)
            }
            Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(i.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = i.body?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim() ?: i.titleEn?.takeIf { it.isNotBlank() && it != i.title }
                line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (i.sat != null) SatChip(i.sat)
                else if (i.research == null && line == null) Text(if (i.slug == null) "Your idea · research after the next run" else "Your idea", style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
    }
}

/** "Move to …" for one idea or the whole selection; the current column is marked. */
@Composable
private fun MoveSheet(s: IdeasState, ids: Set<Long>, model: IdeasModel) {
    val ideas = s.items.filter { it.id in ids }
    val current = ideas.map { it.column() }.toSet().singleOrNull()
    ModalBottomSheet({ model.closeMove() }) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(if (ideas.size == 1) "Move to …" else "Move ${ideas.size} ideas to …", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            IdeaColumn.entries.forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { model.moveTo(ids, c) }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(c.tint()))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (c == current) FontWeight.SemiBold else FontWeight.Normal)
                        Text(c.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (c == current) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Current", style = MaterialTheme.typography.labelMedium, color = c.tint()); Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = c.tint())
                    }
                }
            }
            if (ideas.size == 1 && s.selection.isEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Select", Modifier.fillMaxWidth().clickable { model.toggleSelect(ideas[0].id); model.closeMove() }.padding(horizontal = 24.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

// ---------- emoji picker ----------

/** The emoji button of a form: shows the emoji (with a small sparkle when it is a suggestion) and opens the grid with "Auto". */
@Composable
fun EmojiPickerRow(emoji: String, sparkle: Boolean, open: Boolean, onToggle: () -> Unit, onPick: (String) -> Unit, onAuto: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onToggle), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(contentAlignment = Alignment.Center) {
                    Text(emoji, fontSize = 28.sp)
                    if (sparkle) Text("✨", Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 3.dp), fontSize = 11.sp)
                }
            }
            Text(if (sparkle) "Suggested from your title" else "Tap to change the emoji", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            FlowRow(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AssistChip(onAuto, { Text("✨ Auto") }, Modifier.height(40.dp))
                EmojiSuggest.EMOJIS.forEach { e -> Box(Modifier.size(40.dp).clip(CircleShape).clickable { onPick(e) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) } }
            }
        }
    }
}

// ---------- quick capture ----------

/** Compact "new idea" card: emoji, title, notes, "Put it in" (default Pinned). Stays open and keeps the text if saving fails. */
@Composable
fun QuickCaptureSheet(model: IdeasModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(IdeaColumn.Pinned) }
    var manual by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val suggestion = if (manual == null) EmojiSuggest.suggest(title) else null
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EmojiPickerRow(manual ?: suggestion ?: EmojiSuggest.FALLBACK, sparkle = suggestion != null, pickerOpen, { pickerOpen = !pickerOpen },
                onPick = { manual = it; pickerOpen = false }, onAuto = { manual = null; pickerOpen = false })
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.titleLarge, placeholder = { Text("What's the idea?", style = MaterialTheme.typography.titleLarge) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), minLines = 1, maxLines = 3)
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), placeholder = { Text("A line or two: hook, angle, why now") }, minLines = 2, maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Text("Put it in", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(IdeaColumn.Inbox, IdeaColumn.Pinned, IdeaColumn.Backlog).forEach { c ->
                    FilterChip(target == c, { target = c }, { Text(c.title) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.tint().copy(alpha = 0.22f), selectedLabelColor = c.tint()))
                }
            }
            Button({
                busy = true
                scope.launch {
                    val ok = model.capture(IdeaDraft(title.trim(), notes, icon = manual ?: suggestion.orEmpty()), target)
                    busy = false
                    if (ok) { model.setColumn(target); onDismiss() }
                }
            }, Modifier.fillMaxWidth(), enabled = title.isNotBlank() && !busy) { Text(if (busy) "Saving…" else "Add idea") }
        }
    }
}
