@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.GigsModel
import de.neuperti.studiostats.vm.GigsState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class GigsTab(val title: String) { Gigs("Gigs"), Formats("Formats");
    val icon get() = if (this == Gigs) Icons.Default.Mic else Icons.Default.Campaign }

private val wdFmt = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val dmFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
internal fun SmallPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Surface(color = bg, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

// ---------- list ----------

@Composable
fun GigsListScreen(s: GigsState, model: GigsModel, onOpen: (Gig) -> Unit, onOpenSettings: () -> Unit) {
    if (!s.hasKey && s.items.isEmpty()) {
        ConnectCard("Your gigs live on your server. It needs your server's app key.", onOpenSettings)
        return
    }
    val groups = s.grouped
    PullToRefreshBox(s.loading, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(s.query, model::setQuery, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search gigs") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (s.query.isNotEmpty()) IconButton({ model.setQuery("") }) { Icon(Icons.Default.Clear, "Clear") } })
            }
            item {
                FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    GigFilter.entries.forEach { f ->
                        val n = s.count(f)
                        if (f != GigFilter.Cancelled || n > 0 || s.filter == f) FilterChip(s.filter == f, { model.setFilter(f) }, { Text("${f.title} $n") })
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(true, false).forEach { pub ->
                        FilterChip(s.visibility == pub, { model.toggleVisibility(pub) }, { Text("${if (pub) "Public" else "Private"} ${s.countVisibility(pub)}") },
                            leadingIcon = { Icon(if (pub) Icons.Default.Public else Icons.Default.Lock, null, Modifier.size(16.dp)) })
                    }
                }
            }
            if (groups.isEmpty()) item {
                when {
                    !s.loaded -> SkeletonCards(5)
                    s.items.isEmpty() -> CenterNote("No gigs yet", "Gigs from your calendar, website and emails appear here. Tap New gig to add one.", Icons.Default.Mic)
                    s.query.isNotBlank() -> CenterNote("No gigs match", icon = Icons.Default.Search)
                    s.visibility != null -> CenterNote(if (s.visibility) "No public gigs here" else "No private gigs here", icon = Icons.Default.Event)
                    else -> CenterNote(when (s.filter) { GigFilter.Upcoming -> "No upcoming gigs"; GigFilter.Past -> "No past gigs"; GigFilter.Cancelled -> "No cancelled gigs" }, icon = Icons.Default.Event)
                }
            }
            groups.forEach { (ym, list) ->
                item(key = "h-$ym") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtMonth(ym), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text("${list.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { g -> GigCard(g, s.today, onClick = { onOpen(g) }) }
            }
        }
    }
}

private fun timeText(g: Gig): String? {
    val t = when {
        g.startTime != null && g.endTime != null && g.endDate.isNullOrBlank() -> "${g.startTime}–${g.endTime}"
        g.startTime != null -> g.startTime
        else -> null
    }
    val until = parseDay(g.endDate)?.takeIf { it != g.day }?.let { "until ${it.format(dmFmt)}" }
    return listOfNotNull(t, until).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun GigCard(g: Gig, today: LocalDate, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val cancelled = g.isCancelled()
    val day = g.day
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick).alpha(if (cancelled) 0.6f else 1f)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val org = Organizer.of(g)
            Surface(color = org?.let { Color(it.argb) } ?: if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small, modifier = Modifier.width(54.dp)) {
                val fg = org?.let { Color(it.onArgb) } ?: if (day == today) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
                Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day?.dayOfMonth?.toString() ?: "?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = fg)
                    Text(day?.format(wdFmt)?.uppercase(Locale.ENGLISH) ?: "", style = MaterialTheme.typography.labelSmall, color = fg)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(g.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (cancelled) TextDecoration.LineThrough else null)
                val place = listOfNotNull(g.venue?.takeIf { it.isNotBlank() }, g.city?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                timeText(g)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                val type = g.type?.takeIf { it.isNotBlank() }
                if (type != null || g.status != "confirmed") Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    type?.let { SmallPill(it, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant) }
                    when (g.status) {
                        "requested" -> SmallPill("requested", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                        "cancelled" -> SmallPill("cancelled", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                org?.let { OrganizerLogo(it, 30.dp) }
                Icon(if (g.public) Icons.Default.Public else Icons.Default.Lock, if (g.public) "Public" else "Private", Modifier.size(18.dp), tint = muted)
            }
        }
    }
}

@Composable
fun OrganizerLogo(o: Organizer, size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(if (o == Organizer.ScienceStories) de.neuperti.studiostats.R.drawable.org_science_stories else de.neuperti.studiostats.R.drawable.org_scienceslam_de),
        o.label, Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (o == Organizer.ScienceSlamDe) Color.White else Color(o.argb)))
}

// ---------- details (like a calendar entry) ----------

private val longDayFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)

/** Read-only details of a gig. Hero, one button row, then only the cards that have content; the rest is folded into "More details". */
@Composable
fun GigDetail(g: Gig, modifier: Modifier = Modifier, today: LocalDate = berlinToday(), onEdit: () -> Unit = {}, onSetPublic: (Boolean) -> Unit = {}) {
    val open = openUrl()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val org = Organizer.of(g)
    val past = g.isPast(today)
    val day = g.day
    val venueQ = mapQuery(g.address, g.venue, g.city)
    val hotelQ = mapQuery(g.hotelAddress, g.hotel, g.city)
    val link = g.link?.takeIf { it.isNotBlank() }
    fun maps(url: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.alpha(if (past) 0.6f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val tileBg = org?.let { Color(it.argb) } ?: MaterialTheme.colorScheme.primaryContainer
                val tileFg = org?.let { Color(it.onArgb) } ?: MaterialTheme.colorScheme.onPrimaryContainer
                Surface(color = tileBg, shape = MaterialTheme.shapes.medium, modifier = Modifier.width(64.dp)) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day?.month?.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)?.uppercase(Locale.ENGLISH) ?: "", style = MaterialTheme.typography.labelSmall, color = tileFg)
                        Text(day?.dayOfMonth?.toString() ?: "?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = tileFg)
                        Text(day?.format(wdFmt)?.uppercase(Locale.ENGLISH) ?: "", style = MaterialTheme.typography.labelSmall, color = tileFg)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(dateLine(g), style = MaterialTheme.typography.bodyMedium, color = muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (past) SmallPill("Past", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (day != null && !g.isCancelled()) SmallPill(countdown(g.lastDay?.takeIf { day < today && it >= today }?.let { today } ?: day, today), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        when (g.status) {
                            "requested" -> SmallPill("requested", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                            "cancelled" -> SmallPill("cancelled", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
            Text(g.title, style = MaterialTheme.typography.headlineSmall, textDecoration = if (g.isCancelled()) TextDecoration.LineThrough else null)
            listOfNotNull(g.venue?.takeIf { it.isNotBlank() }, g.city?.takeIf { it.isNotBlank() }).joinToString(", ").takeIf { it.isNotEmpty() }
                ?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            // first tap on the small line offers the switch, the second (on the button) makes it
            var offer by remember(g.id, g.public) { mutableStateOf(false) }
            Row(Modifier.clickable { offer = !offer }.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                org?.let { OrganizerLogo(it, 18.dp) }
                val line = listOfNotNull(org?.label ?: g.organizer?.takeIf { it.isNotBlank() }, g.type?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = muted)
                Icon(if (g.public) Icons.Default.Public else Icons.Default.Lock, null, Modifier.size(14.dp), tint = muted)
                Text(if (g.public) "Public" else "Private", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            if (offer) FilledTonalButton({ offer = false; onSetPublic(!g.public) }) {
                Icon(if (g.public) Icons.Default.Lock else Icons.Default.Public, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (g.public) "Make private" else "Make public")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pad = PaddingValues(horizontal = 8.dp)
            FilledTonalButton({ venueQ?.let { maps(mapsDirectionsUrl(it)) } }, Modifier.weight(1f), enabled = venueQ != null, contentPadding = pad) {
                Icon(Icons.Default.Directions, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Directions", maxLines = 1)
            }
            OutlinedButton({ open(link) }, Modifier.weight(1f), enabled = link != null, contentPadding = pad) {
                Icon(Icons.Default.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Event page", maxLines = 1)
            }
            OutlinedButton(onEdit, Modifier.weight(1f), contentPadding = pad) {
                Icon(Icons.Default.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Edit", maxLines = 1)
            }
        }
        g.address?.takeIf { it.isNotBlank() }?.let { a -> InfoCard(Icons.Default.Place, "Address") { Text(a, style = MaterialTheme.typography.bodyLarge) } }
        if (!g.hotel.isNullOrBlank() || !g.hotelAddress.isNullOrBlank()) InfoCard(Icons.Default.Hotel, "Hotel") {
            g.hotel?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            g.hotelAddress?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
            if (hotelQ != null) TextButton({ maps(mapsSearchUrl(hotelQ)) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Default.Directions, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open in Google Maps")
            }
        }
        g.contact?.takeIf { it.isNotBlank() }?.let { c -> InfoCard(Icons.Default.Person, "Contact") { Text(linkified(c, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) } }
        val more = listOfNotNull(
            g.notes?.takeIf { it.isNotBlank() }?.let { "Notes" to it }, link?.let { "Link" to it },
            g.source?.takeIf { it.isNotBlank() }?.let { "Source" to it }, "ID" to g.id.toString(),
            g.updatedAt?.takeIf { it.isNotBlank() }?.let { "Updated" to it.replace('T', ' ').substringBefore('.').removeSuffix("Z") },
        )
        var moreOpen by rememberSaveable(g.id) { mutableStateOf(false) }
        Column {
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { moreOpen = !moreOpen }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("More details", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Icon(if (moreOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = muted)
            }
            if (moreOpen) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                more.forEach { (k, v) ->
                    Column {
                        Text(k, style = MaterialTheme.typography.labelSmall, color = muted)
                        Text(linkified(v, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                content()
            }
        }
    }
}

private fun dateLine(g: Gig): String {
    val d = g.day ?: return g.date
    val last = g.lastDay
    val days = if (last != null && last != d) "${d.format(longDayFmt)} – ${last.format(longDayFmt)}" else d.format(longDayFmt)
    val t = when {
        g.startTime != null && g.endTime != null -> "${g.startTime}–${g.endTime}"
        g.startTime != null -> "from ${g.startTime}"
        else -> null
    }
    return listOfNotNull(days, t).joinToString(" · ")
}

@Composable
private fun gigColor(g: Gig): Color = when (g.status) {
    "cancelled" -> MaterialTheme.colorScheme.error
    "requested" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun DetailRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, sub: String?, onClick: (() -> Unit)? = null, linkStyle: Boolean = false,
                      linkify: Boolean = false, extra: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (linkify) Text(linkified(text, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            else Text(text, style = MaterialTheme.typography.bodyLarge, color = if (linkStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            extra?.let { Spacer(Modifier.height(6.dp)); it() }
        }
    }
}

/** A small Google map for [query] (no API key: the embed view); tapping it, or the button, opens Google Maps. */
@Composable
private fun MapCard(query: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val openMaps = {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(mapsSearchUrl(query)))) }
        Unit
    }
    // no map preview (Luca, 15 Dec): just the button that opens the place in Google Maps
    TextButton(openMaps, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Icon(Icons.Default.Directions, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open in Google Maps")
    }
}

/** Text with e-mail addresses (mailto:), phone numbers (tel:) and web links made tappable. */
fun linkified(text: String, color: Color): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    val style = androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = color, textDecoration = TextDecoration.Underline))
    var at = 0
    for (m in contactLinks(text)) {
        append(text.substring(at, m.start))
        withLink(androidx.compose.ui.text.LinkAnnotation.Url(m.url, style)) { append(text.substring(m.start, m.end)) }
        at = m.end
    }
    append(text.substring(at))
}

private fun isRobolectric() = android.os.Build.FINGERPRINT == "robolectric"

// ---------- editor ----------

private fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.fromPickerMillis(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun DateField(label: String, value: String, onPick: (String) -> Unit, modifier: Modifier = Modifier, isError: Boolean = false, error: String? = null, clearable: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(value.let { parseDay(it)?.let { d -> fmtDay(d) } ?: it }, {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = { Text(label) }, isError = isError,
            supportingText = { if (error != null) Text(error) },
            trailingIcon = {
                if (clearable && value.isNotEmpty()) IconButton({ onPick("") }) { Icon(Icons.Default.Clear, "Clear") }
                else Icon(Icons.Default.Event, null)
            })
        Box(Modifier.matchParentSize().padding(end = if (clearable && value.isNotEmpty()) 48.dp else 0.dp).clickable { open = true })
    }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (parseDay(value) ?: LocalDate.now()).toPickerMillis())
        DatePickerDialog(onDismissRequest = { open = false },
            confirmButton = { TextButton({ st.selectedDateMillis?.let { onPick(it.fromPickerMillis().toString()) }; open = false }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } }) { DatePicker(st) }
    }
}

@Composable
internal fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val bad = normalizeTime(value) == null
    OutlinedTextField(value, onChange, modifier, singleLine = true, label = { Text(label) }, placeholder = { Text("HH:MM") }, isError = bad,
        supportingText = { if (bad) Text("Use HH:MM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

