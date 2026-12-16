package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class GigFormTest {
    @Test fun handleShownOnceWhenNameEqualsHandle() {
        assertEquals(AuthorLine("@luca", null), authorLine("luca", "@luca"))
        assertEquals(AuthorLine("@luca", null), authorLine("@Luca", "luca"))
        assertEquals(AuthorLine("@luca_x", null), authorLine(null, "luca_x"))
        assertEquals(AuthorLine("@luca_x", null), authorLine("", "@luca_x"))
    }

    @Test fun nameWithHandleSubtitleOtherwise() {
        assertEquals(AuthorLine("Anna Berg", "@anna"), authorLine("Anna Berg", "anna"))
        assertEquals(AuthorLine("Anna Berg", "@anna"), authorLine("Anna Berg", "@anna"))
        assertEquals(AuthorLine("Anna Berg", null), authorLine("Anna Berg", null))
        assertEquals(AuthorLine("Anna Berg", null), authorLine("Anna Berg", " "))
        assertEquals(AuthorLine("Unknown", null), authorLine(null, null))
        assertEquals(AuthorLine("Someone", null), authorLine(" ", null, "Someone"))
    }

    private fun g(id: Long, date: String, venue: String?, city: String? = null, address: String? = null) =
        Gig(id, "u$id", date, title = "t$id", venue = venue, city = city, address = address)

    @Test fun venueSuggestionsMostRecentFirstMaxFourDeduplicated() {
        val gigs = listOf(
            g(1, "2026-01-01", "Urania", "Berlin", "An der Urania 17"), g(2, "2026-03-01", "Comedia", "Köln"), g(3, "2026-02-01", "urania", "berlin"),
            g(4, "2026-04-01", "Zentrale", "Hamburg"), g(5, "2026-05-01", "Alte Feuerwache", "Leipzig"), g(6, "2026-06-01", "Stage 3", "Berlin"), g(7, "2026-07-01", null),
        )
        val s = venueSuggestions(gigs, "")
        assertEquals(listOf("Stage 3, Berlin", "Alte Feuerwache, Leipzig", "Zentrale, Hamburg", "Comedia, Köln"), s.map { it.label })
        val u = venueSuggestions(gigs, "uran").single()
        assertEquals("urania", u.venue)                          // the most recent spelling
        assertEquals("An der Urania 17", u.address)              // address taken from the gig that had one
        assertTrue(venueSuggestions(gigs, "Stage 3, Berlin").isEmpty())   // exactly what is typed is not offered again
        assertEquals("Köln", splitVenueCity("Comedia, Köln").second)
        assertEquals("Haus, Am Markt" to "Ulm", splitVenueCity("Haus, Am Markt, Ulm"))
        assertEquals("Solo" to "", splitVenueCity("Solo"))
    }

    @Test fun dateChipsFromAFixedDate() {
        val wed = LocalDate.of(2026, 12, 16)   // Wednesday
        assertEquals(listOf("next Fri" to LocalDate.of(2026, 12, 18), "next Sat" to LocalDate.of(2026, 12, 19), "+1 week" to LocalDate.of(2026, 12, 23)),
            dateChips(wed).map { it.label to it.date })
        val fri = LocalDate.of(2026, 12, 18)
        assertEquals(LocalDate.of(2026, 12, 25), dateChips(fri)[0].date)    // on a Friday: a week away
        assertEquals(LocalDate.of(2026, 12, 19), dateChips(fri)[1].date)
        assertEquals(LocalDate.of(2026, 12, 26), dateChips(LocalDate.of(2026, 12, 19))[1].date)
    }

    @Test fun pastedUrlMovesToLinkField() {
        assertEquals(PastedUrl("", "https://x.test/a?b=1", true), movePastedUrl("https://x.test/a?b=1", ""))
        assertEquals(PastedUrl("", "https://www.x.test", true), movePastedUrl("  www.x.test ", ""))
        assertEquals(PastedUrl("", "https://old.test", true), movePastedUrl("https://new.test", "https://old.test"))
        assertEquals(PastedUrl("Slam https://x.test", "", false), movePastedUrl("Slam https://x.test", ""))
        assertEquals(PastedUrl("Science Slam", "l", false), movePastedUrl("Science Slam", "l"))
    }

    @Test fun organiserLabelsAreRecognised() {
        assertEquals(Organizer.ScienceStories, organizerOfField("science-and-stories"))
        assertEquals(Organizer.ScienceStories, organizerOfField("Science & Stories"))
        assertEquals(Organizer.ScienceSlamDe, organizerOfField("scienceslam.de"))
        assertEquals(Organizer.ScienceSlamDe, organizerOfField(" ScienceSlam.de "))
        assertNull(organizerOfField("Stadtwerke Leipzig")); assertNull(organizerOfField(""))
        assertEquals("science-and-stories", Organizer.ScienceStories.key())
    }

    @Test fun foldSummaryShowsWhatIsFilled() {
        assertEquals("Nothing set", foldSummary("Hotel" to "", "" to null))
        assertEquals("Urania · Hotel: Ibis", foldSummary("" to "Urania", "Hotel" to "Ibis", "x" to " "))
    }
}
