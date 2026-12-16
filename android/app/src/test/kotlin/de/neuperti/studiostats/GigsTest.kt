package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class GigsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val today = LocalDate.of(2026, 12, 14)

    private fun gig(id: Long, date: String, status: String = "confirmed", time: String? = null, endDate: String? = null) =
        Gig(id, "u$id", date, time, endDate, null, "Gig $id", status = status)

    private fun fmt(id: Long, deadline: String? = null, z: String = "ja", my: String = "new", research: String = "active", added: String? = null) =
        SciFormat(id, "f$id", "Format $id", "Wettbewerb", "mittel", z, deadline = deadline, myStatus = my, researchState = research, addedOn = added)

    @Test fun parsesGigAndFormatJson() {
        val g = apiJson.decodeFromString<Page<Gig>>("""{"items":[{"id":7,"uid":"abc","date":"2027-01-23","start_time":"19:30","end_date":null,"end_time":"22:00","title":"Science Slam Hamburg",
            "venue":"Uebel & Gefährlich","city":"Hamburg","type":"slam","status":"confirmed","public":true,"link":"https://example.test","contact":null,"notes":"Soundcheck 17:00",
            "source":"sanity","external":{"sanity":"x1"},"created_at":"2026-12-01T10:00:00Z","updated_at":"2026-12-02T10:00:00Z","updated_by":"sync","deleted_at":null,"future_field":1}],"next_cursor":null,"server_time":"2026-12-14T12:00:00.123Z"}""").items.single()
        assertEquals("Science Slam Hamburg", g.title); assertEquals("19:30", g.startTime); assertTrue(g.public); assertEquals(LocalDate.of(2027, 1, 23), g.day); assertEquals("sanity", g.source)
        val f = apiJson.decodeFromString<Page<SciFormat>>("""{"items":[{"id":3,"fid":"republica-27","name":"re:publica 27 CfP","kategorie":"Konferenz","prestige":"hoch","zulaessig":"ja","was":"Konferenz","bewerbung":"Online",
            "deadline":"2027-01-05","deadline_estimated":true,"deadline_text":"Anfang Januar","event_text":"Mai 2027","url":"https://re-publica.com","added_on":"2026-12-10","research_state":"active","missing":false,
            "my_status":"interesting","my_notes":null,"my_updated_at":null,"updated_at":"2026-12-10T08:00:00Z"}],"server_time":"2026-12-14T12:00:00Z"}""").items.single()
        assertEquals("re:publica 27 CfP", f.name); assertTrue(f.deadlineEstimated); assertEquals("interesting", f.myStatus); assertEquals(LocalDate.of(2027, 1, 5), f.deadlineDay)
    }

    @Test fun upcomingPastCancelledAndSorting() {
        val all = listOf(gig(1, "2026-12-20"), gig(2, "2026-12-14", time = "20:00"), gig(3, "2026-12-13"), gig(4, "2027-01-10"), gig(5, "2026-12-14", time = "10:00"),
            gig(6, "2026-12-25", status = "cancelled"), gig(7, "2026-12-12", endDate = "2026-12-15"), gig(8, "2026-11-01", status = "requested"))
        assertEquals(listOf(7L, 5L, 2L, 1L, 4L), all.forFilter(GigFilter.Upcoming, today).map { it.id })   // 7 is a multi-day gig still running today
        assertEquals(listOf(3L, 8L), all.forFilter(GigFilter.Past, today).map { it.id })                     // newest first
        assertEquals(listOf(6L), all.forFilter(GigFilter.Cancelled, today).map { it.id })
    }

    @Test fun groupsByMonthInListOrder() {
        val g = listOf(gig(1, "2026-12-20"), gig(2, "2026-12-28"), gig(3, "2027-01-10")).groupByMonth()
        assertEquals(listOf("December 2026", "January 2027"), g.map { fmtMonth(it.first) }); assertEquals(listOf(2, 1), g.map { it.second.size })
        val past = listOf(gig(1, "2026-12-01"), gig(2, "2026-11-30")).forFilter(GigFilter.Past, today).groupByMonth()
        assertEquals(listOf("December 2026", "November 2026"), past.map { fmtMonth(it.first) })
    }

    @Test fun gigStateCountsSearchAndHidden() {
        val s = GigsState(items = listOf(gig(1, "2026-12-20"), gig(2, "2026-12-01"), gig(3, "2026-12-30", status = "cancelled")), today = today)
        assertEquals(1, s.count(GigFilter.Upcoming)); assertEquals(1, s.count(GigFilter.Past)); assertEquals(1, s.count(GigFilter.Cancelled))
        assertEquals(emptyList<Long>(), s.copy(hidden = setOf(1L)).visible.map { it.id })
        assertEquals(emptyList<Long>(), s.copy(query = "zzz").visible.map { it.id })
    }

    @Test fun timeValidation() {
        assertEquals("09:30", normalizeTime("9:30")); assertEquals("", normalizeTime("  ")); assertNull(normalizeTime("25:00")); assertNull(normalizeTime("12.30"))
    }

    @Test fun formatFiltersAndDeadlineSort() {
        val all = listOf(
            fmt(1, "2027-01-05"), fmt(2, null), fmt(3, "2026-12-20"), fmt(4, "2026-11-01"), fmt(5, "2026-12-30", z = "nein"), fmt(6, "2027-02-01", my = "dismissed"),
            fmt(7, "2027-03-01", my = "applying"), fmt(8, "2027-04-01", research = "removed"), fmt(9, "2026-12-14", my = "interesting"), fmt(10, "2026-10-01", my = "applied"),
        )
        assertEquals(listOf(9L, 3L, 1L, 7L, 2L), all.forFilter(FormatFilter.Open, today).map { it.id })
        assertEquals(listOf(9L, 7L, 10L), all.forFilter(FormatFilter.Interesting, today).map { it.id })
        assertEquals(listOf(9L, 3L, 5L, 1L, 6L, 7L, 2L, 4L, 10L), all.forFilter(FormatFilter.All, today).map { it.id })   // removed stays out; past deadlines last, most recent first
    }

    @Test fun newBadgeAndSoonDeadline() {
        assertTrue(fmt(1, added = "2026-11-20").isNew(today)); assertFalse(fmt(1, added = "2026-10-01").isNew(today)); assertFalse(fmt(1, added = null).isNew(today))
        assertTrue(fmt(1, "2026-12-28").deadlineSoon(today)); assertFalse(fmt(1, "2027-01-05").deadlineSoon(today)); assertFalse(fmt(1, "2026-12-01").deadlineSoon(today))
        assertEquals("★★★", fmtPrestige("hoch"))
    }

    // ---- model ----

    private fun gigs(t: HttpTransport, cache: GigsCache = GigsCache(File(tmp.root, "gigs.json"))) = GigsModel(client(t), cache, testScope).also { it.preset(it.state.value.copy(hasKey = true)) }
    private fun formats(t: HttpTransport) = FormatsModel(client(t), FormatsCache(File(tmp.root, "formats.json")), testScope).also { it.preset(it.state.value.copy(hasKey = true)) }

    private fun gigJson(id: Long, title: String, deleted: String? = null) =
        """{"id":$id,"uid":"u$id","date":"2026-12-20","title":"$title","status":"confirmed","public":false,"deleted_at":${deleted?.let { "\"$it\"" }}}"""

    @Test fun gigSyncCachesAndIncrementalDropsDeleted() = runBlocking {
        val cache = GigsCache(File(tmp.root, "gigs.json"))
        val m = gigs(FakeTransport.ok("""{"items":[${gigJson(1, "A")},${gigJson(2, "B")}],"next_cursor":null,"server_time":"2026-12-14T12:00:00.123Z"}"""), cache)
        m.sync()
        assertEquals(listOf(1L, 2L), m.state.value.items.map { it.id })
        val t2 = FakeTransport.ok("""{"items":[${gigJson(2, "B", "2026-12-14T13:00:00Z")},${gigJson(3, "C")}],"next_cursor":null,"server_time":"2026-12-14T14:00:00Z"}""")
        val m2 = GigsModel(client(t2), cache, testScope)
        assertEquals(2, m2.state.value.items.size); assertTrue(t2.requests.isEmpty())   // cache shows at once
        m2.preset(m2.state.value.copy(hasKey = true)); m2.sync()
        assertTrue("since" in t2.requests.single().url)
        assertEquals(listOf(1L, 3L), m2.state.value.items.map { it.id })
    }

    @Test fun gigSaveFailureRollsBack() = runBlocking {
        val m = gigs(FakeTransport.offline())
        assertFalse(m.saveNow(null, GigDraft(title = "New", date = "2026-12-20")))
        assertTrue(m.state.value.items.isEmpty()); assertEquals("Offline", m.state.value.message); assertFalse(m.state.value.saving)
        m.preset(m.state.value.copy(items = listOf(gig(1, "2026-12-20"))))
        assertFalse(m.saveNow(1, GigDraft(title = "Renamed", date = "2026-12-21")))
        assertEquals("Gig 1", m.state.value.items.single().title)
    }

    @Test fun gigCreateAndPatchSendBodyAndReplaceWithServerCopy() = runBlocking {
        val t = FakeTransport { r -> HttpResponse(if (r.method == "POST") 201 else 200, gigJson(9, "Server copy")) }
        val m = gigs(t)
        assertTrue(m.saveNow(null, GigDraft(title = " New ", date = "2026-12-20", public = true, venue = "")))
        val body = t.requests.single().body!!
        assertTrue("\"title\":\"New\"" in body && "\"public\":true" in body && "\"venue\":null" in body)
        assertEquals(listOf(9L), m.state.value.items.map { it.id }); assertEquals("Server copy", m.state.value.items.single().title)
        assertTrue(m.saveNow(9, GigDraft(title = "X", date = "2026-12-20")))
        assertEquals("PATCH", t.requests.last().method); assertTrue(t.requests.last().url.endsWith("/v1/gigs/9"))
    }

    @Test fun gigDeleteWithUndoOnlyCallsServerOnCommit() {
        val t = FakeTransport.ok(gigJson(1, "A"))
        val m = gigs(t)
        m.preset(m.state.value.copy(items = listOf(gig(1, "2026-12-20"), gig(2, "2026-12-21")), today = today))
        m.hide(1); assertEquals(listOf(2L), m.state.value.visible.map { it.id })
        m.undoDelete(1); assertEquals(2, m.state.value.visible.size); assertTrue(t.requests.isEmpty())
        m.hide(1); m.commitDelete(1)
        val end = System.currentTimeMillis() + 5000
        while (m.state.value.items.size != 1 && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals("DELETE", t.requests.single().method); assertEquals(listOf(2L), m.state.value.items.map { it.id })
    }

    @Test fun formatPatchIsOptimisticAndRollsBack() = runBlocking {
        val bad = formats(FakeTransport.offline())
        bad.preset(bad.state.value.copy(items = listOf(fmt(1))))
        assertFalse(bad.saveNow(1, "applying", "note"))
        assertEquals("new", bad.state.value.items.single().myStatus); assertNull(bad.state.value.items.single().myNotes); assertEquals("Offline", bad.state.value.message)

        val t = FakeTransport.ok("""{"id":1,"fid":"f1","name":"Format 1","my_status":"applying","my_notes":"note","research_state":"active"}""")
        val ok = formats(t)
        ok.preset(ok.state.value.copy(items = listOf(fmt(1))))
        assertTrue(ok.saveNow(1, "applying", "note"))
        assertEquals("PATCH", t.requests.single().method); assertTrue("\"my_status\":\"applying\"" in t.requests.single().body!!)
        assertEquals("applying", ok.state.value.items.single().myStatus)
    }

    @Test fun formatPinnedSectionComesFirstAndSelectionBulkSetsStatus() = runBlocking {
        val t = FakeTransport { r -> HttpResponse(200, """{"id":${r.url.substringAfterLast('/')},"fid":"f","name":"F","my_status":"applied","my_notes":"keep","research_state":"active"}""") }
        val m = formats(t)
        m.preset(m.state.value.copy(today = today, filter = FormatFilter.All, items = listOf(fmt(1, "2027-01-05"), fmt(2, "2026-12-20", my = "interesting"), fmt(3, "2026-12-18"), fmt(4, "2027-03-01", my = "interesting"))))
        assertEquals(listOf(2L, 4L), m.state.value.pinned.map { it.id })
        assertEquals(listOf(2L, 4L, 3L, 1L), m.state.value.ordered.map { it.id })
        m.toggleSelect(3); m.toggleSelect(1); m.toggleSelect(3)
        assertEquals(setOf(1L), m.state.value.selection)
        m.selectAll(); assertEquals(setOf(1L, 2L, 3L, 4L), m.state.value.selection)
        m.exitSelection(); assertTrue(m.state.value.selection.isEmpty())
        m.toggleSelect(1); m.toggleSelect(3)
        m.setStatusSelected("applied")
        assertTrue(m.state.value.selection.isEmpty())
        assertEquals(listOf("applied", "interesting", "applied", "interesting"), m.state.value.items.map { it.myStatus })
        val end = System.currentTimeMillis() + 3000
        while (t.requests.size < 2 && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals(2, t.requests.size); assertTrue(t.requests.all { it.method == "PATCH" && "\"my_status\":\"applied\"" in it.body!! })
        assertEquals(setOf("/formats/1", "/formats/3"), t.requests.map { it.url.substringBefore('?').substring(it.url.indexOf("/formats/")) }.toSet())
    }

    @Test fun formatBulkFailureReloadsAndSaysSo() = runBlocking {
        val m = formats(FakeTransport.offline())
        m.preset(m.state.value.copy(today = today, items = listOf(fmt(1), fmt(2))))
        m.toggleSelect(1); m.toggleSelect(2); m.setStatusSelected("dismissed")
        val end = System.currentTimeMillis() + 3000
        while (m.state.value.message != "2 of 2 not saved" && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals("2 of 2 not saved", m.state.value.message)
    }

    @Test fun siteHostAndCountdown() {
        assertEquals("falling-walls.com", siteHost("https://www.falling-walls.com/lab?x=1"))
        assertNull(siteHost(null)); assertNull(siteHost(""))
        assertEquals("in 28 days", countdown(today.plusDays(28), today)); assertEquals("tomorrow", countdown(today.plusDays(1), today))
    }

    @Test fun contactLinksFindMailPhoneAndWeb() {
        val t = "Sebastian Ranke, ranke@science-and-stories.de, +49 162 3474852, https://example.test/x. Room 12, 2027"
        val l = contactLinks(t)
        assertEquals(listOf("mailto:ranke@science-and-stories.de", "tel:+491623474852", "https://example.test/x"), l.map { it.url })
        assertEquals("+49 162 3474852", t.substring(l[1].start, l[1].end))
        assertTrue(contactLinks("Soundcheck 18:30, 7 min slot").isEmpty())
        assertTrue(mapsEmbedHtml("Karlstorbahnhof, Heidelberg").contains("<iframe src=\"https://maps.google.com/maps?q=Karlstorbahnhof%2C+Heidelberg&z=15&output=embed\""))
    }

    @Test fun publicPrivateFilter() {
        val today = LocalDate.of(2026, 12, 14)
        val st = GigsState(hasKey = true, loaded = true, today = today, items = listOf(
            Gig(1, "a", "2026-12-20", title = "Slam", public = true), Gig(2, "b", "2026-12-21", title = "Firmenfeier"), Gig(3, "c", "2026-11-01", title = "Old", public = true)))
        assertEquals(1, st.countVisibility(true)); assertEquals(1, st.countVisibility(false))
        assertEquals(listOf(1L), st.copy(visibility = true).visible.map { it.id })
        assertEquals(listOf(2L), st.copy(visibility = false).visible.map { it.id })
        assertEquals(1, st.copy(visibility = true).count(GigFilter.Past))
    }

    @Test fun organizerFromLinkOrContact() {
        assertEquals(Organizer.ScienceStories, Organizer.of(Gig(1, title = "x", link = "https://www.science-slam.com/termine/heidelberg/x")))
        assertEquals(Organizer.ScienceStories, Organizer.of(Gig(1, title = "x", contact = "ranke@science-and-stories.de")))
        assertEquals(Organizer.ScienceSlamDe, Organizer.of(Gig(1, title = "x", link = "https://scienceslam.de/events")))
        assertNull(Organizer.of(Gig(1, title = "x", link = "https://example.test")))
        assertEquals(Organizer.ScienceSlamDe, Organizer.of(Gig(1, title = "x", organizer = "scienceslam.de", link = "https://www.science-slam.com/x")))   // the field wins
        assertNull(Organizer.of(Gig(1, title = "x", organizer = "Stadtwerke Leipzig", link = "https://www.science-slam.com/x")))
    }

}
