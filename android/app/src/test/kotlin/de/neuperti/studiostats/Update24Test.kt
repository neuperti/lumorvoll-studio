package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.NavInit
import de.neuperti.studiostats.ui.StatsTab
import de.neuperti.studiostats.ui.icon
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

/** Version 2.4: single-platform filter, Stats tab order and icons, History from the server. */
class Update24Test {
    private fun item(id: Long, title: String) = ContentItem(id, title, createdAt = "2026-12-0${id}T09:00:00Z")
    private fun post(id: Long, cid: Long?, pf: String, views: Long = 100, hidden: Boolean = false, at: String = "2026-12-10T09:00:00Z") =
        ApiPost(id, cid, platform = platformFor(pf), title = "T$id", publishedAt = at, latest = Metrics(views = views), hidden = hidden)
    private fun platformFor(pf: String) = pf

    private val items = listOf(item(1, "Alpha preset"), item(2, "Beta workflow"), item(3, "Gamma empty"), item(4, "Delta solo"))
    private val posts = listOf(
        post(11, 1, "instagram", 500), post(12, 1, "youtube", 50),                 // two platforms
        post(21, 2, "youtube", 900), post(22, 2, "youtube", 100),                  // two posts, one platform
        post(41, 4, "linkedin", 300), post(42, 4, "mastodon", 5, hidden = true),   // hidden second platform does not count
    )

    // ---- (a) single platform ----

    @Test fun singlePlatformKeepsOnlyItemsOnOnePlatform() {
        val rows = contentRows(items, posts)
        assertEquals(listOf("Beta workflow", "Delta solo"), rows.filterSort("", ContentSort.Newest, singlePlatform = true).map { it.item.title }.sorted())
        assertEquals(4, rows.filterSort("", ContentSort.Newest).size)
    }

    @Test fun hiddenPostsAreIgnoredForTheFilter() {
        val rows = contentRows(items, posts)
        val delta = rows.first { it.item.id == 4L }
        assertEquals(listOf("linkedin"), delta.platforms)
        assertTrue(delta.isSinglePlatform)
        // unhidden, it has two platforms and drops out
        val both = contentRows(items, posts.map { it.copy(hidden = false) }).first { it.item.id == 4L }
        assertFalse(both.isSinglePlatform)
        // an item with no (visible) posts is not "single platform"
        assertFalse(rows.first { it.item.id == 3L }.isSinglePlatform)
    }

    @Test fun singlePlatformCombinesWithSearchAndSort() {
        val rows = contentRows(items, posts)
        assertEquals(listOf("Beta workflow"), rows.filterSort("beta", ContentSort.Views, true).map { it.item.title })
        assertEquals(emptyList<String>(), rows.filterSort("alpha", ContentSort.Views, true).map { it.item.title })
        assertEquals(listOf("Beta workflow", "Delta solo"), rows.filterSort("", ContentSort.Views, true).map { it.item.title })   // 1000 vs 300 views
    }

    @Test fun modelTogglesFilterAndSelectAllFollowsIt() {
        val m = ContentModel(client(FakeTransport.offline()), testScope)
        m.preset(ContentState(hasKey = true, rows = contentRows(items, posts), loaded = true))
        m.setSinglePlatform(true)
        assertTrue(m.state.value.singlePlatform)
        m.selectAllContent()
        assertEquals(setOf(2L, 4L), m.state.value.selection.selected)
        m.setSinglePlatform(false)
        assertFalse(m.state.value.singlePlatform)
    }

    // ---- (b) tabs ----

    @Test fun statsTabsOrderAndDefault() {
        // Luca 14 Dec 22:14: Overview first, and it opens first
        assertEquals(listOf("Overview", "Content", "Upcoming", "History", "Posts"), StatsTab.entries.map { it.title })
        assertEquals(StatsTab.Overview, NavInit().stats)
        assertEquals(StatsTab.Overview, StatsTab.entries.first())
    }

    @Test fun everyTabHasItsOwnIconInBothStates() {
        val filled = StatsTab.entries.map { it.icon(true).name }
        val outlined = StatsTab.entries.map { it.icon(false).name }
        assertEquals(5, filled.toSet().size); assertEquals(5, outlined.toSet().size)
        StatsTab.entries.forEach { assertNotSame(it.icon(true), it.icon(false)) }
    }

    // ---- (d) history from the server ----

    private val detailJson = """{
      "id": 301, "content_id": 12, "platform": "youtube", "title": "Why I stopped using presets", "type": "video", "published_at": "2026-12-13T16:00:00Z",
      "latest": {"ts": "2026-12-14T11:50:00Z", "views": 300},
      "range": "7d",
      "series": [
        {"ts": "2026-12-14T08:00:00Z", "views": 100, "likes": 10, "comments": null, "watch_minutes": 20.5},
        {"ts": "2026-12-14T09:00:00Z", "views": 160, "likes": 12, "comments": null, "watch_minutes": 20.5},
        {"ts": "2026-12-14T11:00:00Z", "views": 300, "likes": 15, "comments": null, "watch_minutes": 31.0},
        {"ts": "bad", "views": 1}
      ],
      "hourly": {"metric": "views", "gains": [
        {"hour": "2026-12-14T08:00:00Z", "gain": 60, "hours": 1, "per_hour": 60.0},
        {"hour": "2026-12-14T09:00:00Z", "gain": 140, "hours": 2, "per_hour": 70.0}],
        "peak": {"hour": "2026-12-14T09:00:00Z", "gain": 140, "hours": 2, "per_hour": 70.0}},
      "server_time": "2026-12-14T12:00:00.123Z"}"""
    private val detail = apiJson.decodeFromString<ApiPost>(detailJson)

    @Test fun seriesMapsToMinutePointsPerMetric() {
        val v = detail.metricPoints(HMetric.Views)
        assertEquals(listOf(100.0, 160.0, 300.0), v.map { it.v })
        assertEquals(isoMinute("2026-12-14T08:00:00Z"), v[0].t)           // the reading with a bad time is dropped
        assertEquals(listOf(20.5, 20.5, 31.0), detail.metricPoints(HMetric.WatchTime).map { it.v })
        assertTrue(detail.metricPoints(HMetric.Comments).isEmpty())
    }

    @Test fun onlyMetricsWithReadingsAreOffered() {
        assertEquals(listOf(HMetric.Views, HMetric.Likes, HMetric.WatchTime), detail.availableMetrics())
        assertTrue(ApiPost(id = 1).availableMetrics().isEmpty())
    }

    @Test fun windowEndsAtTheServerTime() {
        val pts = detail.metricPoints(HMetric.Views)
        val (from, to) = historyWindow(pts, "48h", detail.serverTime)!!
        assertEquals(isoMinute("2026-12-14T12:00:00Z"), to); assertEquals(to - 48 * 60, from)
        assertEquals(pts.first().t, historyWindow(pts, "all", detail.serverTime)!!.first)
        assertNull(historyWindow(emptyList(), "7d", null))
        assertEquals(pts.last().t, historyWindow(pts, "7d", null)!!.second)   // no server time: newest point
    }

    @Test fun hourBarsUseServerGainsForViewsAndSeriesForOtherMetrics() {
        val to = isoMinute("2026-12-14T12:00:00Z")!!
        val (bars, peak) = detail.hourBars(HMetric.Views, to - 168 * 60, to, ZoneId.of("UTC"))
        assertEquals(listOf(60.0, 70.0), bars.map { it.gain })
        assertEquals(isoMinute("2026-12-14T09:00:00Z"), peak?.start); assertEquals(70.0, peak!!.gain, 0.0)
        val (likeBars, likePeak) = detail.hourBars(HMetric.Likes, to - 168 * 60, to, ZoneId.of("UTC"))
        assertTrue(likeBars.isNotEmpty()); assertEquals(likeBars.maxOf { it.gain }, likePeak!!.gain, 0.0)
        assertEquals(2.0, likeBars.sumOf { it.gain } - 3.0, 0.01)   // 10 -> 15 over the series
    }

    @Test fun pickerIsRecentFirstSearchableAndSkipsHidden() {
        val ps = listOf(post(1, 1, "instagram", at = "2026-12-01T00:00:00Z"), post(2, 1, "youtube", at = "2026-12-12T00:00:00Z"), post(3, 1, "youtube", at = "2026-12-08T00:00:00Z", hidden = true),
            post(4, null, "mastodon", at = "2026-12-05T00:00:00Z").copy(publishedAt = null, firstSeenAt = "2026-12-14T00:00:00Z"))
        assertEquals(listOf(4L, 2L, 1L), ps.pickerList("").map { it.id })
        assertEquals(listOf(2L), ps.pickerList("YOU").map { it.id })
        assertEquals(listOf(1L), ps.pickerList("t1").map { it.id })
    }

    private fun server(extra: (HttpRequest) -> HttpResponse? = { null }) = FakeTransport { req ->
        extra(req) ?: when (req.url.substringAfter("/v1").substringBefore('?')) {
            "/content" -> HttpResponse(200, fixture("content_list.json"))
            "/posts" -> HttpResponse(200, fixture("posts_list.json"))
            "/overview" -> HttpResponse(200, fixture("overview.json"))
            "/posts/301" -> HttpResponse(200, fixture("post_detail.json"))
            else -> HttpResponse(404, fixture("error_422.json"))
        }
    }

    @Test fun modelPicksTheNewestPostAndLoadsItsSeriesForTheRange() = runBlocking {
        val t = server()
        val m = ContentModel(client(t), testScope)
        m.onConfig(true); m.settle()
        val h = m.state.value.history
        assertEquals(301L, h.selectedId); assertEquals(301L, h.post?.id)
        assertTrue(t.requests.any { it.url.endsWith("/v1/posts/301?range=7d") })
        m.historySetRange("30d"); m.settle()
        assertTrue(t.requests.any { it.url.endsWith("/v1/posts/301?range=30d") })
        assertEquals("30d", m.state.value.history.range)
        m.historySetMetric(HMetric.Likes); assertEquals(HMetric.Likes, m.state.value.history.metric)
    }

    @Test fun historyErrorIsShownAndKeepsThePicker() = runBlocking {
        val m = ContentModel(client(server { r -> if (r.url.contains("/posts/301")) HttpResponse(500, "") else null }), testScope)
        m.onConfig(true); m.settle()
        val s = m.state.value
        assertEquals(MSG_SERVER, s.history.error); assertNull(s.history.post); assertEquals(1, s.posts.size)
    }

    @Test fun withoutKeyHistoryStateIsEmpty() = runBlocking {
        val m = ContentModel(client(server(), key = null), testScope)
        m.onConfig(false); m.settle()
        assertNull(m.state.value.history.selectedId); assertTrue(m.state.value.posts.isEmpty())
    }
}
