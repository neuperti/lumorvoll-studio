package de.neuperti.studiostats.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
fun berlinToday(): LocalDate = LocalDate.now(BERLIN)

@Serializable
data class Gig(
    val id: Long = 0,
    val uid: String = "",
    val date: String = "",
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val title: String = "",
    val venue: String? = null,
    val city: String? = null,
    val type: String? = null,
    val status: String = "confirmed",
    val public: Boolean = false,
    val link: String? = null,
    val contact: String? = null,
    val notes: String? = null,
    val source: String? = null,
    val external: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    val address: String? = null,
    val hotel: String? = null,
    @SerialName("hotel_address") val hotelAddress: String? = null,
    val organizer: String? = null,
) {
    val day: LocalDate? get() = parseDay(date)
    /** Last day of the gig (multi-day gigs). */
    val lastDay: LocalDate? get() = parseDay(endDate)?.let { e -> day?.let { d -> if (e < d) d else e } ?: e } ?: day
}

val GIG_STATUSES = listOf("requested", "confirmed", "cancelled")
val GIG_TYPES = listOf("slam", "talk", "workshop", "moderation", "panel", "show", "other")

fun parseDay(s: String?): LocalDate? = runCatching { LocalDate.parse(s!!.trim()) }.getOrNull()

private val timeRe = Regex("""([01]?\d|2[0-3]):([0-5]\d)""")
/** "9:30" -> "09:30"; blank -> "" ; invalid -> null. */
fun normalizeTime(s: String): String? {
    val t = s.trim()
    if (t.isEmpty()) return ""
    val m = timeRe.matchEntire(t) ?: return null
    return m.groupValues[1].padStart(2, '0') + ":" + m.groupValues[2]
}

enum class GigFilter(val title: String) { Upcoming("Upcoming"), Past("Past"), Cancelled("Cancelled") }

fun Gig.isCancelled() = status == "cancelled"
fun Gig.isUpcoming(today: LocalDate) = !isCancelled() && lastDay?.let { it >= today } == true
fun Gig.isPast(today: LocalDate) = !isCancelled() && lastDay?.let { it < today } == true

/** Gigs of a filter: upcoming soonest first, past and cancelled newest first. Dates compare as Berlin calendar days. */
fun List<Gig>.forFilter(f: GigFilter, today: LocalDate): List<Gig> = when (f) {
    GigFilter.Upcoming -> filter { it.isUpcoming(today) }.sortedWith(compareBy<Gig> { it.date }.thenBy { it.startTime.orEmpty() }.thenBy { it.id })
    GigFilter.Past -> filter { it.isPast(today) }.sortedWith(compareByDescending<Gig> { it.date }.thenByDescending { it.startTime.orEmpty() }.thenBy { it.id })
    GigFilter.Cancelled -> filter { it.isCancelled() }.sortedWith(compareByDescending<Gig> { it.date }.thenBy { it.id })
}

/** Consecutive gigs of the list grouped by calendar month. */
fun List<Gig>.groupByMonth(): List<Pair<YearMonth, List<Gig>>> {
    val out = ArrayList<Pair<YearMonth, MutableList<Gig>>>()
    for (g in this) {
        val ym = g.day?.let { YearMonth.from(it) } ?: continue
        if (out.lastOrNull()?.first == ym) out.last().second += g else out += ym to mutableListOf(g)
    }
    return out
}

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val dayFmtLong = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
fun fmtMonth(ym: YearMonth): String = ym.format(monthFmt)
fun fmtDay(d: LocalDate?): String = d?.format(dayFmtLong) ?: "–"

fun Gig.matches(q: String): Boolean {
    val s = q.trim()
    return s.isEmpty() || listOf(title, venue, city, type, notes, contact).any { it?.contains(s, true) == true }
}

/** Editable gig fields (what the editor sends). Dates are ISO, times "HH:MM"; blank optional values are sent as null. */
data class GigDraft(
    val title: String = "",
    val date: String = "",
    val startTime: String = "",
    val endDate: String = "",
    val endTime: String = "",
    val venue: String = "",
    val city: String = "",
    val type: String = "",
    val status: String = "confirmed",
    val public: Boolean = false,
    val link: String = "",
    val contact: String = "",
    val notes: String = "",
    val address: String = "",
    val hotel: String = "",
    val hotelAddress: String = "",
    val organizer: String = "",
) {
    companion object {
        fun of(g: Gig) = GigDraft(g.title, g.date, g.startTime.orEmpty(), g.endDate.orEmpty(), g.endTime.orEmpty(), g.venue.orEmpty(), g.city.orEmpty(),
            g.type.orEmpty(), g.status, g.public, g.link.orEmpty(), g.contact.orEmpty(), g.notes.orEmpty(), g.address.orEmpty(), g.hotel.orEmpty(), g.hotelAddress.orEmpty(), g.organizer.orEmpty())
    }
}

fun gigBody(d: GigDraft): JsonObject = buildJsonObject {
    put("title", d.title.trim())
    put("date", d.date.trim())
    put("start_time", d.startTime.trim().ifEmpty { null })
    put("end_date", d.endDate.trim().ifEmpty { null })
    put("end_time", d.endTime.trim().ifEmpty { null })
    put("venue", d.venue.trim().ifEmpty { null })
    put("city", d.city.trim().ifEmpty { null })
    put("address", d.address.trim().ifEmpty { null })
    put("hotel", d.hotel.trim().ifEmpty { null })
    put("hotel_address", d.hotelAddress.trim().ifEmpty { null })
    put("organizer", d.organizer.trim().ifEmpty { null })
    put("type", d.type.trim().ifEmpty { null })
    put("status", d.status)
    put("public", d.public)
    put("link", d.link.trim().ifEmpty { null })
    put("contact", d.contact.trim().ifEmpty { null })
    put("notes", d.notes.trim().ifEmpty { null })
}

// ---------------- formats (science communication calls found by the weekly research) ----------------

@Serializable
data class SciFormat(
    val id: Long = 0,
    val fid: String = "",
    val name: String = "",
    val kategorie: String? = null,
    val prestige: String? = null,
    val zulaessig: String? = null,
    val was: String? = null,
    val bewerbung: String? = null,
    val deadline: String? = null,
    @SerialName("deadline_estimated") val deadlineEstimated: Boolean = false,
    @SerialName("deadline_text") val deadlineText: String? = null,
    @SerialName("event_text") val eventText: String? = null,
    val url: String? = null,
    @SerialName("added_on") val addedOn: String? = null,
    @SerialName("research_state") val researchState: String = "active",
    val missing: Boolean = false,
    @SerialName("my_status") val myStatus: String = "new",
    @SerialName("my_notes") val myNotes: String? = null,
    @SerialName("my_updated_at") val myUpdatedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val deadlineDay: LocalDate? get() = parseDay(deadline)
}

val MY_STATUSES = listOf("new", "interesting", "applying", "applied", "accepted", "rejected", "dismissed")

enum class FormatFilter(val title: String) { Open("Open"), Interesting("Interesting/applying"), All("All") }

private fun SciFormat.researchHidden() = researchState == "removed" || researchState == "excluded"

fun SciFormat.isOpen(today: LocalDate): Boolean =
    !researchHidden() && zulaessig != "nein" && myStatus != "dismissed" && (deadlineDay?.let { it >= today } ?: true)
fun SciFormat.isInteresting(): Boolean = !researchHidden() && myStatus in setOf("interesting", "applying", "applied")

/** Soonest upcoming deadline first, then formats without a deadline, then past deadlines (most recent first). */
fun List<SciFormat>.sortedByDeadline(today: LocalDate): List<SciFormat> = sortedWith(
    compareBy<SciFormat> { f -> f.deadlineDay.let { if (it == null) 1 else if (it >= today) 0 else 2 } }
        .thenBy { f -> f.deadlineDay.let { d -> if (d == null) 0L else if (d >= today) d.toEpochDay() else -d.toEpochDay() } }
        .thenBy { it.name.lowercase() })

fun List<SciFormat>.forFilter(f: FormatFilter, today: LocalDate): List<SciFormat> = when (f) {
    FormatFilter.Open -> filter { it.isOpen(today) }
    FormatFilter.Interesting -> filter { it.isInteresting() }
    FormatFilter.All -> filter { !it.researchHidden() }
}.sortedByDeadline(today)

fun SciFormat.matches(q: String): Boolean {
    val s = q.trim()
    return s.isEmpty() || listOf(name, kategorie, was, bewerbung).any { it?.contains(s, true) == true }
}

fun SciFormat.isPinned(): Boolean = myStatus == "interesting"

/** Host of a URL without "www.", lower case; null when there is none. Used for favicons. */
fun siteHost(url: String?): String? {
    val u = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val h = runCatching { java.net.URI(if ("://" in u) u else "https://$u").host }.getOrNull()?.lowercase()?.removePrefix("www.")
    return h?.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }
}

/** "today", "tomorrow", "in 28 days", "in 3 months", "5 days ago" ... */
fun countdown(day: LocalDate, today: LocalDate): String {
    val n = java.time.temporal.ChronoUnit.DAYS.between(today, day)
    return when {
        n == 0L -> "today"; n == 1L -> "tomorrow"; n == -1L -> "yesterday"
        n in 2..90 -> "in $n days"
        n > 90 -> "in ${n / 30} months"
        n >= -90 -> "${-n} days ago"
        else -> "${-n / 30} months ago"
    }
}

fun SciFormat.isNew(today: LocalDate): Boolean = parseDay(addedOn)?.let { it <= today && it >= today.minusDays(31) } == true
fun SciFormat.deadlineSoon(today: LocalDate): Boolean = deadlineDay?.let { it >= today && it <= today.plusDays(14) } == true

fun fmtPrestige(p: String?): String = when (p) { "hoch" -> "★★★"; "mittel" -> "★★"; "niedrig" -> "★"; else -> "" }

fun formatPatchBody(status: String, notes: String): JsonObject = buildJsonObject {
    put("my_status", status)
    put("my_notes", notes.trim().ifEmpty { null })
}

// ---------------- caches ----------------

@Serializable
data class GigsSnapshot(val serverTime: String? = null, val items: List<Gig> = emptyList())

@Serializable
data class FormatsSnapshot(val serverTime: String? = null, val items: List<SciFormat> = emptyList(), val seenIds: List<Long>? = null)

private fun writeAtomic(file: File, text: String) {
    runCatching {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(file)
    }
}

class GigsCache(private val file: File) {
    fun load(): GigsSnapshot = runCatching { apiJson.decodeFromString<GigsSnapshot>(file.readText()) }.getOrDefault(GigsSnapshot())
    fun save(s: GigsSnapshot) = writeAtomic(file, apiJson.encodeToString(s))
}

class FormatsCache(private val file: File) {
    fun load(): FormatsSnapshot = runCatching { apiJson.decodeFromString<FormatsSnapshot>(file.readText()) }.getOrDefault(FormatsSnapshot())
    fun save(s: FormatsSnapshot) = writeAtomic(file, apiJson.encodeToString(s))
}

/** Incremental `since` answer: soft-deleted gigs are removed, the rest replaces or is added. */
fun List<Gig>.applyGigSync(changes: List<Gig>): List<Gig> {
    val deleted = changes.filter { it.deletedAt != null }.map { it.id }.toSet()
    return filter { it.id !in deleted }.mergeById(changes.filter { it.deletedAt == null }) { it.id }
}

fun List<SciFormat>.applyFormatSync(changes: List<SciFormat>): List<SciFormat> = mergeById(changes) { it.id }


/** What to search a map for: the street address if there is one, else name + city. Null when there is nothing to show. */
fun mapQuery(address: String?, name: String?, city: String?): String? =
    address?.trim()?.takeIf { it.isNotEmpty() }?.let { a -> if (city.isNullOrBlank() || a.contains(city.trim(), true)) a else "$a, ${city.trim()}" }
        ?: listOfNotNull(name?.trim()?.takeIf { it.isNotEmpty() }, city?.trim()?.takeIf { it.isNotEmpty() }).takeIf { it.isNotEmpty() && !name.isNullOrBlank() }?.joinToString(", ")

fun mapsSearchUrl(q: String) = "https://www.google.com/maps/search/?api=1&query=" + java.net.URLEncoder.encode(q, "UTF-8")
fun mapsEmbedUrl(q: String) = "https://maps.google.com/maps?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&z=15&output=embed"

/** The embed view only works inside an iframe, so the WebView loads this small page around it. */
fun mapsEmbedHtml(q: String) = """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>""" +
    """<body style="margin:0;padding:0;overflow:hidden"><iframe src="${mapsEmbedUrl(q)}" style="border:0;position:absolute;top:0;left:0;width:100%;height:100%" """ +
    """loading="eager" referrerpolicy="no-referrer-when-downgrade"></iframe></body></html>"""

data class TextLink(val start: Int, val end: Int, val url: String)

private val EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
private val WEB = Regex("""https?://[^\s,;]+""")
private val PHONE = Regex("""(?<![\w@.])\+?\d[\d ()/.-]{5,}\d""")

/** E-mail addresses, web links and phone numbers (at least 7 digits) in [text], in order, not overlapping. */
fun contactLinks(text: String): List<TextLink> {
    val out = mutableListOf<TextLink>()
    fun free(r: IntRange) = out.none { r.first < it.end && it.start <= r.last }
    EMAIL.findAll(text).forEach { out += TextLink(it.range.first, it.range.last + 1, "mailto:" + it.value) }
    WEB.findAll(text).forEach { if (free(it.range)) out += TextLink(it.range.first, it.range.last + 1, it.value.trimEnd('.', ')')) }
    PHONE.findAll(text).forEach { m ->
        val digits = m.value.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 7 && free(m.range)) out += TextLink(m.range.first, m.range.last + 1, "tel:$digits")
    }
    return out.sortedBy { it.start }
}

/** Slam organisers with their own look: Science & Stories (science-slam.com, yellow) and scienceslam.de (green). */
enum class Organizer(val label: String, val argb: Long, val onArgb: Long) {
    ScienceStories("Science & Stories", 0xFFFFED00, 0xFF111111),
    ScienceSlamDe("scienceslam.de", 0xFF319D55, 0xFFFFFFFF);

    companion object {
        /** Keys stored in the gig's organizer field for the two known organisers. */
        val KEYS = mapOf("science-and-stories" to ScienceStories, "scienceslam.de" to ScienceSlamDe)

        /** The gig's organizer field first; when it is empty, guessed from link, contact or notes. Another organiser's name gives null. */
        fun of(g: Gig): Organizer? {
            g.organizer?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { o ->
                return KEYS[o] ?: when { "science" in o && "stories" in o -> ScienceStories; o.replace(" ", "") == "scienceslam.de" -> ScienceSlamDe; else -> null }
            }
            val t = listOfNotNull(g.link, g.contact, g.notes).joinToString(" ").lowercase()
            return when {
                "science-slam.com" in t || "science-and-stories" in t -> ScienceStories
                "scienceslam.de" in t -> ScienceSlamDe
                else -> null
            }
        }
    }
}
