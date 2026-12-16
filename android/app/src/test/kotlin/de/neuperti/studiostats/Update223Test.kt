package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Version 2.23: Home tab, Analyst takeaways, merge suggestions, time-aware Upcoming. */
class Update223Test {
    // ---- Home tab ----

    @Test fun homeIsTheFirstAndDefaultTab() {
        assertEquals(MainTab.Home, MainTab.entries.first())
        assertEquals(MainTab.Home, NavInit().main)
        assertEquals(listOf("Home", "Stats", "Comments", "Ideas", "Gigs"), MainTab.entries.map { it.title })
        MainTab.entries.forEach { assertNotSame(NavIcons.filled(it), NavIcons.outlined(it)) }
    }

    @Test fun homeCardsPickWhatMatters() {
        val today = LocalDate.of(2026, 12, 14)
        val gigs = listOf(Gig(1, date = "2026-12-20", title = "Later"), Gig(2, date = "2026-12-16", title = "Soon"), Gig(3, date = "2026-12-10", title = "Past"), Gig(4, date = "2026-12-15", title = "Off", status = "cancelled"))
        assertEquals("Soon", nextGig(gigs, today)?.title)
        val formats = listOf(
            SciFormat(1, name = "In 5 days", deadline = "2026-12-19"), SciFormat(2, name = "In 20 days", deadline = "2027-01-03"),
            SciFormat(3, name = "Applied", deadline = "2026-12-16", myStatus = "applied"), SciFormat(4, name = "Tomorrow", deadline = "2026-12-15"), SciFormat(5, name = "Passed", deadline = "2026-12-01"),
        )
        assertEquals(listOf("Tomorrow", "In 5 days"), formatDeadlines(formats, today).map { it.name })
        val now = Instant.parse("2026-12-14T12:00:00Z")
        val rows = Sample.rows
        val top = topContent(rows, now)
        assertTrue(top.size <= 3 && top.zipWithNext().all { (a, b) -> a.views >= b.views })
        assertTrue(top.none { it.title == "Studio tour 2026" })   // newest post is 25 days old
        val c = commentSummary(Sample.comments, null)!!
        assertEquals(Sample.comments.size, c.total)
        assertEquals(listOf("instagram" to 2, "youtube" to 2, "mastodon" to 1), c.perPlatform)
        assertNull(commentSummary(emptyList(), 0))
    }

    // ---- Analyst ----

    @Test fun analystParsesWithAndWithoutTheField() {
        val withIt = parseDashboard("""{"analyst":[{"week":"2026-W50","title":"T","summary":"S","shows":["a"],"lessons":["b","c"],"decisions":["d"],"future":1},{"week":"2026-W49"}],"unknown":true}""")!!
        assertEquals(listOf("2026-W50", "2026-W49"), withIt.analyst.map { it.week })
        assertEquals("S", withIt.analyst[0].summary)
        assertEquals(listOf("b", "c"), withIt.analyst[0].lessons)
        assertTrue(withIt.analyst[1].shows.isEmpty() && withIt.analyst[1].summary == null)
        assertTrue(parseDashboard("""{"weeks":["2026-W50"]}""")!!.analyst.isEmpty())
        assertTrue(parseDashboard("""{"analyst":null}""")!!.analyst.isEmpty())
        val fixture = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!
        assertEquals("2026-W50", fixture.analyst.first().week)
        assertTrue(fixture.analyst.first().decisions.size >= 2)
    }

    // ---- merge suggestions ----

    private fun post(id: Long, cid: Long?, pf: String, dur: Int?, published: String) =
        ApiPost(id, cid, "auto", pf, "x$id", null, "t$id", "video", published, durationS = dur)

    private fun item(id: Long) = ContentItem(id, "Item $id", kind = "short")

    @Test fun mergeCandidatesMatchLengthWindowAndPlatform() {
        val open = ContentDetail(1, "Open", posts = listOf(post(10, 1, "youtube", 52, "2026-12-10T10:00:00Z"), post(11, 1, "linkedin", null, "2026-12-10T10:00:00Z")))
        val all = listOf(
            post(10, 1, "youtube", 52, "2026-12-10T10:00:00Z"),
            post(20, 2, "instagram", 53, "2026-12-12T10:00:00Z"),      // +1 s: match
            post(30, 3, "instagram", 54, "2026-12-12T10:00:00Z"),      // 2 s: no
            post(40, 4, "instagram", 52, "2026-11-01T10:00:00Z"),      // 40 days apart: no
            post(50, 5, "youtube", 52, "2026-12-11T10:00:00Z"),        // same platform only: no
            post(60, 6, "instagram", 0, "2026-12-11T10:00:00Z"),       // 0 s: ignored
            post(70, 7, "instagram", null, "2026-12-11T10:00:00Z"),    // no duration: ignored
            post(80, 8, "dailymotion", 51, "2026-12-24T10:00:00Z"),    // exactly 14 days: match
            post(81, 8, "youtube", null, "2026-12-24T10:00:00Z"),
            post(90, 9, "instagram", 52, "2026-12-24T10:00:01Z"),      // just over 14 days: no
            post(100, 10, "pixelfed", 52, ""),            // no usable date: no
        )
        val rows = contentRows((1L..10L).map(::item), all)
        assertEquals(setOf(2L, 8L), mergeCandidates(open, rows, all).map { it.item.id }.toSet())
        assertEquals(listOf("instagram"), mergeCandidates(open, rows, all).first { it.item.id == 2L }.platforms)
        // an open item without any video length has no candidates; neither does a missing detail
        assertTrue(mergeCandidates(open.copy(posts = listOf(post(10, 1, "youtube", 0, "2026-12-10T10:00:00Z"))), rows, all).isEmpty())
        assertTrue(mergeCandidates(null, rows, all).isEmpty())
        // once the candidate's platforms are all on the open item it is no longer offered
        val open2 = open.copy(posts = open.posts + post(12, 1, "instagram", 52, "2026-12-10T10:00:00Z"))
        assertFalse(mergeCandidates(open2, rows, all).any { it.item.id == 2L })
    }

    // ---- upcoming past / future ----

    private fun u(date: String, time: String?, title: String = "x") = Upcoming(date, time, "instagram", title)

    @Test fun upcomingSplitsAtTheFixedClockInBerlinTime() {
        // 14 Dec 22:45 UTC = 23:45 in Berlin
        val now = Instant.parse("2026-12-14T22:45:00Z")
        val items = listOf(u("2026-12-14", "23:30", "late past"), u("2026-12-14", "23:55", "late next"), u("2026-12-14", "10:00", "morning"), u("2026-12-15", "00:05", "after midnight"), u("2026-12-13", "18:05", "yesterday"))
        val plan = planUpcoming(items, LocalDate.of(2026, 12, 14), now)
        assertEquals(listOf("yesterday"), plan.earlier.map { it.title })
        assertEquals(listOf("2026-12-14", "2026-12-15"), plan.days.map { it.date })
        assertEquals(listOf("morning", "late past"), plan.days[0].past.map { it.title })
        assertEquals(listOf("late next"), plan.days[0].next.map { it.title })
        assertEquals(listOf("after midnight"), plan.days[1].next.map { it.title })
        assertEquals("in 10 min", untilText(items[1].instant()!!, now))
    }

    @Test fun upcomingUsesTheBerlinClockNotUtcAndThePhoneDateForDays() {
        // 23:30 UTC on the 14th is already 00:30 on the 15th in Berlin
        val now = Instant.parse("2026-12-14T23:30:00Z")
        val items = listOf(u("2026-12-14", "23:50", "a"), u("2026-12-15", "00:15", "b"), u("2026-12-15", "00:45", "c"))
        val berlinPhone = planUpcoming(items, LocalDate.of(2026, 12, 15), now)
        assertEquals(listOf("a"), berlinPhone.earlier.map { it.title })
        assertEquals(listOf("b"), berlinPhone.days.single().past.map { it.title })
        assertEquals(listOf("c"), berlinPhone.days.single().next.map { it.title })
        // a phone still on the 14th (UTC) sees "a" as posted today and the 15th as tomorrow
        val utcPhone = planUpcoming(items, LocalDate.of(2026, 12, 14), now)
        assertTrue(utcPhone.earlier.isEmpty())
        assertEquals(listOf("a"), utcPhone.days[0].past.map { it.title })
        assertEquals(listOf("b"), utcPhone.days[1].past.map { it.title })
        assertEquals("Today · Mon 14 Dec", dayHeader("2026-12-14", LocalDate.of(2026, 12, 14)))
        assertEquals("Tomorrow · Tue 15 Dec", dayHeader("2026-12-15", LocalDate.of(2026, 12, 14)))
        assertEquals("Wed 16 Dec", dayHeader("2026-12-16", LocalDate.of(2026, 12, 14)))
    }

    @Test fun relativeTimeAndItemsWithoutATime() {
        val now = Instant.parse("2026-12-14T15:45:00Z")                       // 16:45 Berlin
        assertEquals("in 2 h 15 min", untilText(u("2026-12-14", "19:00").instant()!!, now))
        assertEquals("in 3 h", untilText(u("2026-12-14", "19:45").instant()!!, now))
        assertEquals("", untilText(u("2026-12-14", "10:00").instant()!!, now))
        assertFalse(u("2026-12-14", null).isPast(now))                       // no time: the day is still running
        assertTrue(u("2026-12-13", null).isPast(now))
    }
}

class PlatformOrderTest {
    @org.junit.Test
    fun presentByViewsThenMissingInFixedOrder() {
        val r = de.neuperti.studiostats.data.platformsWithMissing(de.neuperti.studiostats.data.ContentKind.Short, listOf("youtube", "instagram"))
        org.junit.Assert.assertEquals(
            listOf("youtube" to true, "instagram" to true, "mastodon" to false, "dailymotion" to false, "pixelfed" to false, "loops" to false), r)
        val l = de.neuperti.studiostats.data.platformsWithMissing(de.neuperti.studiostats.data.ContentKind.Long, listOf("dailymotion"))
        org.junit.Assert.assertEquals(listOf("dailymotion" to true, "youtube" to false, "mastodon" to false, "peertube" to false), l)
    }
}
