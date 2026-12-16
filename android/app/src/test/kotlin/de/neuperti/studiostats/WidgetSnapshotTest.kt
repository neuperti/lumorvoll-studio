package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.*
import de.neuperti.studiostats.vm.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class WidgetSnapshotTest {
    private val now = Instant.parse("2026-12-14T12:00:00Z")          // 13:00 Berlin, a Monday
    private val today = LocalDate.parse("2026-12-14")
    private val zone = ZoneId.of("Europe/Berlin")

    private fun w(week: String, pf: String, views: Double?, followers: Double?, gained: Double? = null, inter: Double? = null, watch: Double? = null) =
        Weekly(week, pf, views = views, followers = followers, followersGained = gained, interactions = inter, watchH = watch)

    private val dash = Dashboard(
        weeks = listOf("2026-W47", "2026-W48", "2026-W49", "2026-W50"), latestWeek = "2026-W50",
        platforms = listOf(Platform("youtube"), Platform("instagram")),
        weekly = listOf(
            w("2026-W47", "instagram", 0.0, 100.0), w("2026-W47", "youtube", 0.0, 50.0),
            w("2026-W48", "instagram", 1000.0, 110.0), w("2026-W48", "youtube", 500.0, 52.0),
            w("2026-W49", "instagram", 2000.0, 120.0, 12.0, 80.0, null), w("2026-W49", "youtube", 1000.0, 60.0, 3.0, 20.0, 10.0),
            w("2026-W50", "instagram", 3000.0, 130.0, 14.0, 90.0, null), w("2026-W50", "youtube", 1500.0, 66.0, 6.0, 30.0, 14.5),
        ),
        upcoming = listOf(
            Upcoming("2026-12-14", "09:00", "youtube", "Morning short", "short"),
            Upcoming("2026-12-14", "18:05", "instagram", "Evening reel\nsecond line", "reel"),
            Upcoming("2026-12-14", "20:00", "linkedin", "Late text", "text"),
            Upcoming("2026-12-15", "10:00", "linkedin", "Tomorrow", "text"),
        ),
    )

    private fun fmt(id: Long, deadline: String?, my: String = "new", name: String = "Format $id", est: Boolean = false) =
        SciFormat(id, "f$id", name, deadline = deadline, myStatus = my, zulaessig = "ja", url = "https://www.example.org/call", deadlineEstimated = est, addedOn = "2026-12-10")

    private fun gig(id: Long, date: String, time: String? = "19:00", hotel: String? = null) = Gig(id, "u$id", date, startTime = time, title = "Gig $id", venue = "Hall", city = "Berlin", hotel = hotel)

    private fun build(
        d: Dashboard? = dash, cs: ContentState = ContentState(), ms: CommentsState = CommentsState(comments = Sample.comments, loaded = true),
        gs: GigsState = GigsState(), fs: FormatsState = FormatsState(), ids: IdeasState = IdeasState(),
        dismissed: Set<String> = emptySet(),
    ) = buildWidgetSnapshot(d, cs, ms, gs, fs, ids, today, now, zone, dismissed)

    @Test fun emptyAppIsNotLoaded() {
        val s = build(null, ContentState(), CommentsState(), GigsState(), FormatsState(), IdeasState())
        assertFalse(s.loaded)
        assertTrue(s.todayPosts.isEmpty() && s.gigs.isEmpty() && s.apply == null && s.kpis.isEmpty())
        assertEquals(listOf(0, 0, 0, 0), s.ideaCounts)
    }

    @Test fun todayPostsAndNext() {
        val s = build()
        assertTrue(s.loaded)
        assertEquals(listOf("09:00", "18:05", "20:00"), s.todayPosts.map { it.time })
        assertEquals(listOf("done", "upcoming", "upcoming"), s.todayPosts.map { it.state })   // no server posts: the 09:00 slot can't be checked
        assertEquals("Evening reel", s.todayPosts[1].title)
        assertEquals("2026-12-14T17:05:00Z", s.todayPosts[1].at)
        assertEquals(listOf("18:05", "20:00", "10:00"), s.nextPosts.map { it.time })
        assertEquals("instagram", s.nextPosts.first().platform)
    }

    @Test fun missingPostIsFlaggedAndDismissable() {
        val posts = listOf(ApiPost(id = 1, platform = "youtube", title = "Something old", publishedAt = "2026-12-12T09:00:00Z"))
        val cs = ContentState(hasKey = true, loaded = true, posts = posts)
        val later = Instant.parse("2026-12-14T12:00:00Z")
        val s = buildWidgetSnapshot(dash, cs, CommentsState(), GigsState(), FormatsState(), IdeasState(), today, later, zone)
        assertEquals("missing", s.todayPosts.first().state)
        val key = dash.upcoming.first().warnKey()
        val s2 = buildWidgetSnapshot(dash, cs, CommentsState(), GigsState(), FormatsState(), IdeasState(), today, later, zone, setOf(key))
        assertEquals("dismissed", s2.todayPosts.first().state)
    }

    @Test fun commentsSummary() {
        val s = build()
        assertEquals(5, s.commentTotal)
        assertEquals(listOf("instagram" to 2, "youtube" to 2, "mastodon" to 1), s.commentPlatforms.map { it.platform to it.count })
        assertEquals(9001L, s.comments.first().id)                       // newest first
        assertEquals("Why I stopped using presets", s.comments.first().post)
        // the server total wins over the loaded list, answered / mine / hidden ones are left out
        val ms = CommentsState(comments = Sample.comments.map { it.copy(answered = it.id == 9001L) } + Sample.comments[0].copy(id = 1, authorIsMe = true), unansweredCount = 11, loaded = true)
        val s2 = build(ms = ms)
        assertEquals(11, s2.commentTotal)
        assertFalse(s2.comments.any { it.id == 9001L || it.id == 1L })
    }

    @Test fun gigsUpcomingOnly() {
        val gs = GigsState(items = listOf(gig(1, "2026-12-01"), gig(3, "2026-12-20", "20:00", hotel = "Hotel X"), gig(2, "2026-12-16"), gig(9, "2026-12-17").copy(status = "cancelled")), today = today, loaded = true, hidden = setOf())
        val s = build(gs = gs)
        assertEquals(listOf(2L, 3L), s.gigs.map { it.id })
        val g = s.gigs.last()
        assertEquals("Sun", g.weekday); assertEquals(20, g.dayNumber); assertEquals("Sun 20 Dec · 20:00", g.`when`)
        assertEquals("Hall, Berlin", g.place); assertEquals("Hotel X", g.hotel)
        assertEquals(0xEC4899L, g.color)
        val org = build(gs = gs.copy(items = listOf(gig(5, "2026-12-16").copy(organizer = "scienceslam.de"))))
        assertEquals(0x319D55L, org.gigs.single().color)
        assertTrue(build(gs = gs.copy(hidden = setOf(2L, 3L))).gigs.isEmpty())
    }

    @Test fun applyNextAndDeadlines() {
        val fs = FormatsState(items = listOf(fmt(1, "2026-12-30"), fmt(2, "2026-12-20", name = "Soon", est = true), fmt(3, "2026-12-10"), fmt(4, null, my = "applied"), fmt(5, "2026-12-16", my = "applied")), today = today, loaded = true)
        val s = build(fs = fs)
        assertEquals("Soon", s.apply?.name)
        assertEquals(6, s.apply?.deadlineDays); assertTrue(s.apply!!.estimated)
        assertEquals("example.org", s.apply?.host)
        assertEquals("Deadline in 6 days.", s.apply?.reason)
        assertEquals(listOf("Soon"), s.deadlines.map { it.name })          // 12-30 is beyond 14 days, the applied one is dealt with
        assertEquals(6, s.deadlines.single().days)
        assertEquals(listOf("Format 1", "Soon"), s.newFormats)
    }

    @Test fun kpisWeeklyLiveAndWatch() {
        val s = build()
        assertEquals("2026-W50", s.week)
        assertEquals(listOf("views", "followers", "newFollowers", "interactions"), s.kpis.map { it.symbol })
        assertEquals(4500.0, s.kpis[0].value); assertEquals(1500.0, s.kpis[0].change)
        assertEquals(196.0, s.kpis[1].value)
        assertEquals(listOf("2026-W48", "2026-W49", "2026-W50"), s.weekly.map { it.week })     // the leading zero week is dropped
        assertEquals(listOf(1500.0, 3000.0, 4500.0), s.weekly.map { it.value })
        assertEquals(listOf("instagram", "youtube"), s.live.map { it.platform })              // platform order
        assertEquals(130.0, s.live[0].followers); assertEquals(10.0, s.live[0].change7d)
        assertEquals(14.5, s.watch?.hours)
    }

    @Test fun topContentAndIdeas() {
        val s = build(cs = ContentState(rows = Sample.rows, loaded = true))
        assertEquals("Why I stopped using presets", s.top.first().title)
        assertTrue(s.top.size in 1..6)
        val ideas = listOf(
            Idea(1, "Pinned B", board = "pinned", pinOrder = 2, icon = "🎬"), Idea(2, "Pinned A", board = "pinned", pinOrder = 1), Idea(3, "Inbox", board = "none"),
            Idea(4, "Later", board = "backlogged"), Idea(5, "Gone", board = "discarded"), Idea(6, "Deleted", board = "pinned", deletedAt = "2026-12-01T00:00:00Z"),
            Idea(7, "New", board = "none", suggested = true, addedAt = "2026-12-14T08:00:00Z"),
        )
        val t = build(ids = IdeasState(items = ideas, prevSeen = "2026-12-13T00:00:00Z", loaded = true))
        assertEquals(listOf("Pinned A", "Pinned B"), t.pinned.map { it.title })
        assertEquals("💡", t.pinned[0].emoji); assertEquals("🎬", t.pinned[1].emoji)
        assertEquals(2, t.pinnedCount)
        assertEquals(listOf(2, 2, 1, 1), t.ideaCounts)           // Inbox (3, 7), Pinned, Backlog, Archive
        assertEquals(1, t.newIdeas)
    }

    @Test fun jsonRoundTrip() {
        val s = build(cs = ContentState(rows = Sample.rows, loaded = true), gs = GigsState(items = listOf(gig(2, "2026-12-16")), today = today),
            fs = FormatsState(items = listOf(fmt(1, "2026-12-20")), today = today))
        val back = parseWidgetSnapshot(s.toJson())
        assertEquals(s, back)
        assertNull(parseWidgetSnapshot("not json")); assertNull(parseWidgetSnapshot(null))
        // unknown keys and missing keys are fine
        assertEquals(3, parseWidgetSnapshot("""{"commentTotal":3,"future":true}""")?.commentTotal)
    }

    @Test fun writesOnlyWhenContentChanged() {
        val f = File.createTempFile("widgets", ".json").apply { delete() }
        val s = build()
        assertTrue(writeWidgetSnapshotIfChanged(f, s))
        assertFalse(writeWidgetSnapshotIfChanged(f, s.copy(generated = "2030-01-01T00:00:00Z")))     // only `generated` differs
        assertEquals(s, parseWidgetSnapshot(f.readText()))
        assertTrue(writeWidgetSnapshotIfChanged(f, s.copy(commentTotal = 99)))
        assertEquals(99, parseWidgetSnapshot(f.readText())?.commentTotal)
        f.delete()
    }
}

class ApplyNextTest {
    private val today = LocalDate.parse("2026-12-14")
    private fun fmt(id: Long, name: String, deadline: String?, my: String = "new", zul: String = "ja", missing: Boolean = false, research: String = "active") =
        SciFormat(id, "f$id", name, deadline = deadline, myStatus = my, zulaessig = zul, missing = missing, researchState = research)

    @Test fun pinnedFirstThenDeadlineThenName() {
        val l = listOf(fmt(1, "Zeta", "2026-12-20"), fmt(2, "Beta", null), fmt(3, "Alpha", null), fmt(4, "Pinned late", "2027-03-01", my = "interesting"), fmt(5, "Gamma", "2026-12-16"))
        val c = applyNextCandidates(l, today)
        assertEquals(listOf("Pinned late", "Gamma", "Zeta", "Alpha", "Beta"), c.map { it.format.name })
        assertEquals(listOf(true, false, false, false, false), c.map { it.pinned })
    }

    @Test fun reasons() {
        val c = applyNextCandidates(listOf(fmt(1, "A", "2026-12-20"), fmt(2, "B", null), fmt(3, "C", "2026-12-15", my = "interesting"), fmt(4, "D", "2026-12-14")), today).associateBy { it.format.name }
        assertEquals("Deadline in 6 days.", c["A"]!!.reason)
        assertEquals("No fixed deadline: apply any time.", c["B"]!!.reason)
        assertEquals("Pinned by you. Deadline in 1 day.", c["C"]!!.reason)
        assertEquals("Deadline today.", c["D"]!!.reason)
    }

    @Test fun filtersOutTheRest() {
        val l = listOf(
            fmt(1, "past", "2026-12-01"), fmt(2, "dismissed", null, my = "dismissed"), fmt(3, "applied", null, my = "applied"), fmt(4, "applying", null, my = "applying"),
            fmt(5, "not eligible", null, zul = "nein"), fmt(6, "missing", null, missing = true), fmt(7, "removed", null, research = "removed"), fmt(8, "ok", null),
        )
        assertEquals(listOf("ok"), applyNextCandidates(l, today).map { it.format.name })
        assertTrue(applyNextCandidates(emptyList(), today).isEmpty())
    }
}

class DeepLinkTest {
    @Test fun parses() {
        assertEquals(DeepLink("comments"), parseDeepLink("lumorvoll-studio://comments"))
        assertEquals(DeepLink("gigs", 42), parseDeepLink("lumorvoll-studio://gigs/42"))
        assertEquals(DeepLink("formats", 7), parseDeepLink("lumorvoll-studio://formats/7/"))
        assertEquals(DeepLink("overview"), parseDeepLink("LUMORVOLL-STUDIO://Overview?x=1"))
        assertEquals(DeepLink("content"), parseDeepLink("lumorvoll-studio://content/abc"))
        assertNull(parseDeepLink("https://example.org/gigs/1")); assertNull(parseDeepLink("lumorvoll-studio://nowhere")); assertNull(parseDeepLink(null)); assertNull(parseDeepLink(""))
    }

    @Test fun buildsUris() {
        assertEquals("lumorvoll-studio://gigs/5", deepLinkUri("gigs", 5))
        assertEquals("lumorvoll-studio://ideas", deepLinkUri("ideas"))
        assertEquals(DeepLink("comments", 9), parseDeepLink(deepLinkUri("comments", 9)))
    }

    @Test fun targets() {
        val known = KnownIds(gigs = setOf(42), formats = setOf(7), ideas = setOf(3), comments = setOf(9))
        assertEquals(NavTarget(MainTab.Stats, stats = StatsTab.Upcoming), DeepLink("upcoming").target(known))
        assertEquals(NavTarget(MainTab.Stats, stats = StatsTab.Overview), DeepLink("overview").target(known))
        assertEquals(NavTarget(MainTab.Stats, stats = StatsTab.Content), DeepLink("content").target(known))
        assertEquals(NavTarget(MainTab.Stats, stats = StatsTab.Content, sub = "content:12"), DeepLink("content", 12).target(known))
        assertEquals(NavTarget(MainTab.Gigs, gigs = GigsTab.Gigs, sub = "gig:42"), DeepLink("gigs", 42).target(known))
        assertEquals(NavTarget(MainTab.Gigs, gigs = GigsTab.Gigs), DeepLink("gigs", 43).target(known))          // unknown gig: the list, never an empty editor
        assertEquals(NavTarget(MainTab.Gigs, gigs = GigsTab.Formats, sub = "format:7"), DeepLink("formats", 7).target(known))
        assertEquals(NavTarget(MainTab.Comments, replyTo = 9), DeepLink("comments", 9).target(known))
        assertEquals(NavTarget(MainTab.Comments), DeepLink("comments", 10).target(known))
        assertEquals(NavTarget(MainTab.Ideas, sub = "idea:3"), DeepLink("ideas", 3).target(known))
        assertEquals(NavTarget(MainTab.Ideas), DeepLink("ideas").target(known))
    }
}
