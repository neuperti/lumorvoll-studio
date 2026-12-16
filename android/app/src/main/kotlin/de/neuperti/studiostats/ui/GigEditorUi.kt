@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.data.*
import java.time.LocalDate

/** Organiser chips (the known organisers in their colours) plus "Other…" with a free name. Known ones are stored as their key. */
@Composable
internal fun OrganizerPicker(value: String, onChange: (String) -> Unit) {
    val known = organizerOfField(value)
    var other by rememberSaveable { mutableStateOf(known == null && value.isNotBlank()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Organiser", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Organizer.entries.forEach { o ->
                FilterChip(known == o, { other = false; onChange(if (known == o) "" else o.key()) }, { Text(o.label) },
                    leadingIcon = { OrganizerLogo(o, 20.dp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(o.argb), selectedLabelColor = Color(o.onArgb)))
            }
            FilterChip(known == null && (other || value.isNotBlank()), { if (other || (known == null && value.isNotBlank())) { other = false; onChange("") } else other = true }, { Text("Other…") })
        }
        if (known == null && (other || value.isNotBlank()))
            OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Organiser name") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
    }
}

/** A folded section whose header shows what is filled. */
@Composable
internal fun FoldSection(title: String, summary: String, modifier: Modifier = Modifier, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    OutlinedCard(modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun TypeField(type: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }, modifier) {
        OutlinedTextField(type, onChange, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable), label = { Text("Type") }, singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) { GIG_TYPES.forEach { t -> DropdownMenuItem({ Text(t) }, { onChange(t); open = false }) } }
    }
}

@Composable
internal fun StatusRow(status: String, onChange: (String) -> Unit) {
    Text("Status", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        GIG_STATUSES.forEachIndexed { i, st ->
            SegmentedButton(status == st, { onChange(st) }, SegmentedButtonDefaults.itemShape(i, GIG_STATUSES.size), label = { Text(st.replaceFirstChar { it.uppercase() }, maxLines = 1) })
        }
    }
}

@Composable
internal fun PublicRow(public: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onChange(!public) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Public", style = MaterialTheme.typography.bodyLarge)
            Text("Shown on your website and synced to calendar and Obsidian", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(public, onChange)
    }
}

/** Venue ("Venue, City" in one field) with up to four suggestions from earlier gigs. Picking one fills [onAddress] when the address is still empty. */
@Composable
internal fun VenueCityField(value: String, onChange: (String) -> Unit, gigs: List<Gig>, address: String, onAddress: (String) -> Unit) {
    val sugg = remember(gigs, value) { venueSuggestions(gigs, value) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Venue, City") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        if (sugg.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sugg.forEach { s ->
                SuggestionChip({ onChange(s.label); if (address.isBlank() && s.address.isNotBlank()) onAddress(s.address) }, { Text(s.label, maxLines = 1) },
                    icon = { Icon(Icons.Default.History, null, Modifier.size(16.dp)) })
            }
        }
    }
}

// ---------- new gig ----------

/** The compact new-gig form (content of the bottom sheet). */
@Composable
fun NewGigForm(gigs: List<Gig>, today: LocalDate, saving: Boolean, onSave: (GigDraft) -> Unit, modifier: Modifier = Modifier, startOpen: Boolean = false) {
    var title by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var moved by rememberSaveable { mutableStateOf(false) }
    var date by rememberSaveable { mutableStateOf("") }
    var withTime by rememberSaveable { mutableStateOf(false) }
    var time by rememberSaveable { mutableStateOf(DEFAULT_GIG_TIME) }
    var venueCity by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var organizer by rememberSaveable { mutableStateOf("") }
    var public by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(startOpen) }
    var hotel by rememberSaveable { mutableStateOf("") }
    var hotelAddress by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("confirmed") }
    var notes by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(title, {
            val r = movePastedUrl(it, link)
            title = r.title; link = r.link; if (r.moved) moved = true
        }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("What's the gig?") }, textStyle = MaterialTheme.typography.titleLarge,
            isError = tried && title.isBlank(), supportingText = {
                if (moved) Text("That was a link, so it went to the event link (Add details).") else if (tried && title.isBlank()) Text("Title is required")
            }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            dateChips(today).forEach { c -> FilterChip(date == c.date.toString(), { date = c.date.toString() }, { Text(c.label) }) }
        }
        DateField("Date *", date, { date = it }, Modifier.fillMaxWidth(), isError = tried && parseDay(date) == null, error = if (tried && parseDay(date) == null) "Pick a date" else null)
        if (withTime) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            TimeField("Start time", time, { time = it }, Modifier.weight(1f))
            IconButton({ withTime = false }) { Icon(Icons.Default.Close, "Remove time") }
        } else AssistChip({ withTime = true; if (time.isBlank()) time = DEFAULT_GIG_TIME }, { Text("Add time") }, leadingIcon = { Icon(Icons.Default.Schedule, null, Modifier.size(18.dp)) })
        VenueCityField(venueCity, { venueCity = it }, gigs, address) { address = it }
        OrganizerPicker(organizer) { organizer = it }
        PublicRow(public) { public = it }
        TextButton({ details = !details }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Icon(if (details) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null); Spacer(Modifier.width(6.dp)); Text("Add details")
        }
        if (details) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Event link") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Venue address") }, singleLine = true)
            OutlinedTextField(hotel, { hotel = it }, Modifier.fillMaxWidth(), label = { Text("Hotel") }, singleLine = true)
            OutlinedTextField(hotelAddress, { hotelAddress = it }, Modifier.fillMaxWidth(), label = { Text("Hotel address") }, singleLine = true)
            OutlinedTextField(contact, { contact = it }, Modifier.fillMaxWidth(), label = { Text("Contact") }, minLines = 1, maxLines = 3)
            TypeField(type, { type = it })
            StatusRow(status) { status = it }
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 3, maxLines = 8, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
        Button({
            tried = true
            val st = if (withTime) normalizeTime(time) else ""
            if (title.isNotBlank() && parseDay(date) != null && st != null) {
                val (v, c) = splitVenueCity(venueCity)
                onSave(GigDraft(title = title, date = date, startTime = st, venue = v, city = c, type = type, status = status, public = public, link = link, contact = contact,
                    notes = notes, address = address, hotel = hotel, hotelAddress = hotelAddress, organizer = organizer))
            }
        }, Modifier.fillMaxWidth(), enabled = !saving) { Text(if (saving) "Saving…" else "Save gig") }
    }
}

/** Modal bottom sheet around [NewGigForm]. */
@Composable
fun NewGigSheet(gigs: List<Gig>, today: LocalDate, saving: Boolean, onSave: (GigDraft) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("New gig", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
        NewGigForm(gigs, today, saving, onSave)
    }
}

// ---------- edit ----------

/** Edit form: essentials always open, the rest in folded sections that show what is filled. Save runs the model's optimistic save; on failure the fields stay as typed. */
@Composable
fun GigEditor(gig: Gig?, saving: Boolean, today: LocalDate, onSave: (GigDraft) -> Unit, modifier: Modifier = Modifier, gigs: List<Gig> = emptyList(), startOpen: Boolean = false) {
    val start = remember(gig?.id) { gig?.let { GigDraft.of(it) } ?: GigDraft(date = today.toString()) }
    val k = gig?.id
    var title by rememberSaveable(k) { mutableStateOf(start.title) }
    var date by rememberSaveable(k) { mutableStateOf(start.date) }
    var startTime by rememberSaveable(k) { mutableStateOf(start.startTime) }
    var endDate by rememberSaveable(k) { mutableStateOf(start.endDate) }
    var endTime by rememberSaveable(k) { mutableStateOf(start.endTime) }
    var venue by rememberSaveable(k) { mutableStateOf(start.venue) }
    var city by rememberSaveable(k) { mutableStateOf(start.city) }
    var address by rememberSaveable(k) { mutableStateOf(start.address) }
    var hotel by rememberSaveable(k) { mutableStateOf(start.hotel) }
    var hotelAddress by rememberSaveable(k) { mutableStateOf(start.hotelAddress) }
    var organizer by rememberSaveable(k) { mutableStateOf(start.organizer) }
    var type by rememberSaveable(k) { mutableStateOf(start.type) }
    var status by rememberSaveable(k) { mutableStateOf(start.status) }
    var public by rememberSaveable(k) { mutableStateOf(start.public) }
    var link by rememberSaveable(k) { mutableStateOf(start.link) }
    var contact by rememberSaveable(k) { mutableStateOf(start.contact) }
    var notes by rememberSaveable(k) { mutableStateOf(start.notes) }
    var tried by rememberSaveable(k) { mutableStateOf(false) }
    val endBeforeStart = endDate.isNotEmpty() && parseDay(endDate) != null && parseDay(date) != null && parseDay(endDate)!! < parseDay(date)!!
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title *") }, isError = tried && title.isBlank(),
            supportingText = { if (tried && title.isBlank()) Text("Title is required") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        DateField("Date *", date, { date = it }, Modifier.fillMaxWidth(), isError = tried && parseDay(date) == null, error = if (tried && parseDay(date) == null) "Date is required" else null)
        TimeField("Start time", startTime, { startTime = it }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(venue, { venue = it }, Modifier.weight(1f), label = { Text("Venue") }, singleLine = true)
            OutlinedTextField(city, { city = it }, Modifier.weight(1f), label = { Text("City") }, singleLine = true)
        }
        OrganizerPicker(organizer) { organizer = it }
        PublicRow(public) { public = it }
        FoldSection("Times & dates", foldSummary("Ends" to endTime, "until" to parseDay(endDate)?.let { fmtDay(it) }), startOpen = startOpen || endBeforeStart) {
            TimeField("End time", endTime, { endTime = it }, Modifier.fillMaxWidth())
            DateField("End date (multi-day)", endDate, { endDate = it }, Modifier.fillMaxWidth(), isError = endBeforeStart, error = if (endBeforeStart) "Ends before it starts" else null, clearable = true)
        }
        FoldSection("Address & hotel", foldSummary("" to address, "Hotel" to hotel, "Hotel address" to hotelAddress), startOpen = startOpen) {
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Venue address") }, singleLine = true)
            OutlinedTextField(hotel, { hotel = it }, Modifier.fillMaxWidth(), label = { Text("Hotel") }, singleLine = true)
            OutlinedTextField(hotelAddress, { hotelAddress = it }, Modifier.fillMaxWidth(), label = { Text("Hotel address") }, singleLine = true)
        }
        FoldSection("Status & type", foldSummary("" to type, "" to status), startOpen = startOpen) {
            TypeField(type, { type = it })
            StatusRow(status) { status = it }
        }
        FoldSection("Link, contact & notes", foldSummary("Link" to siteHost(link), "Contact" to contact.lineSequence().firstOrNull(), "Notes" to notes.lineSequence().firstOrNull()), startOpen = startOpen) {
            OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Link") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(contact, { contact = it }, Modifier.fillMaxWidth(), label = { Text("Contact") }, minLines = 1, maxLines = 3)
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 3, maxLines = 10, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
        Button({
            tried = true
            val st = normalizeTime(startTime); val en = normalizeTime(endTime)
            if (title.isNotBlank() && parseDay(date) != null && st != null && en != null && !endBeforeStart)
                onSave(GigDraft(title, date, st, endDate, en, venue, city, type, status, public, link, contact, notes, address, hotel, hotelAddress, organizer))
        }, Modifier.fillMaxWidth(), enabled = !saving) { Text(if (saving) "Saving…" else "Save") }
    }
}
