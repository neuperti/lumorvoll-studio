package de.neuperti.studiostats.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// Pure rules behind the new-gig sheet, the edit form, the gig detail and the comment author line.

/** A quick date choice of the new-gig sheet. */
data class DateChip(val label: String, val date: LocalDate)

/** "next Fri" and "next Sat" (the first such day after [today], so on a Friday it is a week away) and "+1 week". */
fun dateChips(today: LocalDate): List<DateChip> = listOf(
    DateChip("next Fri", today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY))),
    DateChip("next Sat", today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))),
    DateChip("+1 week", today.plusWeeks(1)),
)

const val DEFAULT_GIG_TIME = "19:00"

private val URL_ONLY = Regex("""^(https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)

/** Result of typing/pasting into the title: [moved] is true when the text was a link and went to [link]. */
data class PastedUrl(val title: String, val link: String, val moved: Boolean)

/**
 * A title that is only a web link is not a title: it moves to the event link field (an already filled link is kept, the pasted one is dropped
 * then, but the title is still cleared) and the title starts empty. Anything else stays.
 */
fun movePastedUrl(title: String, link: String): PastedUrl {
    val t = title.trim()
    if (!URL_ONLY.matches(t)) return PastedUrl(title, link, false)
    val url = if (t.startsWith("www.", true)) "https://$t" else t
    return PastedUrl("", link.ifBlank { url }, true)
}

/** A place picked from earlier gigs. */
data class VenueSuggestion(val venue: String, val city: String, val address: String) {
    /** "Venue, City" as shown in the field. */
    val label get() = listOf(venue, city).filter { it.isNotBlank() }.joinToString(", ")
}

/** "Urania, Berlin" -> venue "Urania", city "Berlin" (split at the last comma); without a comma it is all venue. */
fun splitVenueCity(s: String): Pair<String, String> {
    val i = s.lastIndexOf(',')
    return if (i < 0) s.trim() to "" else s.substring(0, i).trim() to s.substring(i + 1).trim()
}

/**
 * Up to [max] places from earlier gigs, most recent gig first, one per venue+city (case-insensitive), matching what is typed
 * ([query] empty = all). A place that is exactly what is typed is not offered again. The address comes from the most recent gig that had one.
 */
fun venueSuggestions(gigs: List<Gig>, query: String, max: Int = 4): List<VenueSuggestion> {
    val q = query.trim()
    val sorted = gigs.filter { !it.venue.isNullOrBlank() }.sortedWith(compareByDescending<Gig> { it.date }.thenByDescending { it.id })
    val seen = LinkedHashMap<String, VenueSuggestion>()
    for (g in sorted) {
        val v = g.venue!!.trim(); val c = g.city.orEmpty().trim()
        val key = (v + "|" + c).lowercase()
        val a = g.address.orEmpty().trim()
        val old = seen[key]
        if (old == null) seen[key] = VenueSuggestion(v, c, a) else if (old.address.isEmpty() && a.isNotEmpty()) seen[key] = old.copy(address = a)
    }
    return seen.values.filter { s -> q.isEmpty() || s.label.contains(q, true) }
        .filter { s -> !s.label.equals(q, true) }.take(max)
}

/** The known organiser a stored organizer value stands for: the key ("science-and-stories") or its label ("Science & Stories"). */
fun organizerOfField(value: String?): Organizer? {
    val o = value?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return Organizer.KEYS[o] ?: Organizer.entries.firstOrNull { it.label.lowercase() == o }
        ?: when { "science" in o && "stories" in o -> Organizer.ScienceStories; o.replace(" ", "") == "scienceslam.de" -> Organizer.ScienceSlamDe; else -> null }
}

/** What goes into the organizer field for a known organiser. */
fun Organizer.key(): String = Organizer.KEYS.entries.first { it.value == this }.key

/** Header summary of a folded edit section: what is filled, or "Nothing set". */
fun foldSummary(vararg parts: Pair<String, String?>): String =
    parts.mapNotNull { (label, v) -> v?.trim()?.takeIf { it.isNotEmpty() }?.let { if (label.isEmpty()) it else "$label: $it" } }.joinToString(" · ").ifEmpty { "Nothing set" }

fun mapsDirectionsUrl(q: String) = "https://www.google.com/maps/dir/?api=1&destination=" + java.net.URLEncoder.encode(q, "UTF-8")

// ---------- comment authors ----------

/** How an author is shown: [primary] always, [subtitle] (the @handle) only when it adds something. */
data class AuthorLine(val primary: String, val subtitle: String?)

/**
 * "@handle once": when name and handle are the same ignoring "@" and case (Instagram only gives the username), show "@handle" once;
 * otherwise the name with "@handle" as subtitle. Missing name -> "@handle"; missing both -> [fallback].
 */
fun authorLine(name: String?, handle: String?, fallback: String = "Unknown"): AuthorLine {
    val n = name?.trim().orEmpty()
    val h = handle?.trim()?.removePrefix("@")?.trim().orEmpty()
    return when {
        h.isEmpty() -> AuthorLine(n.ifEmpty { fallback }, null)
        n.isEmpty() || n.removePrefix("@").trim().equals(h, ignoreCase = true) -> AuthorLine("@$h", null)
        else -> AuthorLine(n, "@$h")
    }
}
