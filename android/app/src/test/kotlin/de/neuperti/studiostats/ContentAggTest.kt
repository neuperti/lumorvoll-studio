package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ContentAggTest {
    private val detail = apiJson.decodeFromString<ContentDetail>(fixture("content_detail.json"))

    @Test fun perPlatformAggregation() {
        val a = aggregate(detail)
        assertEquals(listOf("instagram", "youtube"), a.platforms.map { it.platform })
        assertEquals(8210L, a.platforms[0].views); assertEquals(412L, a.platforms[0].likes); assertEquals(19L, a.platforms[0].comments)
        assertEquals(910L, a.platforms[1].views)
        assertEquals(9120L, a.views); assertEquals(455L, a.likes); assertEquals(23L, a.comments)
    }

    @Test fun matchesServerTotals() {
        val a = aggregate(detail)
        assertEquals(detail.totals.all["views"], a.views); assertEquals(detail.totals.all["likes"], a.likes)
        a.platforms.forEach { assertEquals(detail.totals.byPlatform[it.platform]?.get("views"), it.views) }
    }

    @Test fun twoPostsOnOnePlatformAreSummed() {
        val p = detail.posts[0]
        val a = aggregate(listOf(p, p.copy(id = 999, latest = p.latest?.copy(views = 100, likes = null))))
        assertEquals(1, a.platforms.size); assertEquals(8310L, a.views); assertEquals(412L, a.likes); assertEquals(2, a.platforms[0].posts)
        assertEquals(0L, aggregate(listOf(p.copy(latest = null))).views)
    }

    @Test fun seriesPerPlatformSumsPostsAndFallsBackToLikes() {
        val p = detail.posts[0]
        val second = p.copy(id = 998, series = listOf(Metrics(ts = "2026-12-14T11:45:00Z", views = 10), Metrics(ts = "2026-12-14T11:50:00Z", views = 20)))
        val s = platformSeries(listOf(p, second, detail.posts[1])).associateBy { it.platform }
        val ig = s.getValue("instagram")
        // t=11:40: 8100 + 0, 11:45: 8100 + 10, 11:50: 8210 + 20
        assertEquals(listOf(8100.0, 8110.0, 8230.0), ig.points.map { it.v })
        assertEquals(3, ig.points.size); assertEquals("views", ig.metric)
        assertEquals(isoMinute("2026-12-14T11:40:00Z"), ig.points[0].t)
        val likesOnly = detail.posts[1].copy(series = detail.posts[1].series.map { it.copy(views = null) })
        val l = platformSeries(listOf(likesOnly)).single()
        assertEquals("likes", l.metric); assertEquals(listOf(41.0, 43.0), l.points.map { it.v })
        assertTrue(platformSeries(listOf(p.copy(series = emptyList()))).isEmpty())
    }

    @Test fun chartWindow() {
        val s = platformSeries(detail.posts)
        val to = isoMinute("2026-12-14T12:00:00.123Z")!!
        assertEquals((to - 48 * 60) to to, chartWindow(s, "48h", "2026-12-14T12:00:00.123Z"))
        assertEquals(isoMinute("2026-12-14T11:40:00Z")!! to to, chartWindow(s, "all", "2026-12-14T12:00:00.123Z"))
        assertNull(chartWindow(emptyList(), "7d", null))
    }

    private val content = listOf(
        ContentItem(1, "Alpha preset", kind = "short", createdAt = "2026-12-01T00:00:00.000Z"),
        ContentItem(2, "Beta workflow", kind = "long", createdAt = "2026-12-02T00:00:00.000Z"),
        ContentItem(3, "Gamma empty", createdAt = "2026-12-03T00:00:00.000Z"),
    )
    private val posts = listOf(
        ApiPost(1, 1, platform = "instagram", publishedAt = "2026-12-10T10:00:00Z", latest = Metrics(views = 100)),
        ApiPost(2, 1, platform = "youtube", publishedAt = "2026-12-11T10:00:00Z", latest = Metrics(views = 50)),
        ApiPost(3, 2, platform = "youtube", publishedAt = "2026-12-05T10:00:00Z", latest = Metrics(views = 900)),
        ApiPost(4, null, platform = "youtube", latest = Metrics(views = 5)),
    )

    @Test fun rowsSearchAndSort() {
        val rows = contentRows(content, posts)
        assertEquals(150L, rows[0].views); assertEquals(listOf("instagram", "youtube").sorted(), rows[0].platforms.sorted()); assertEquals(0L, rows[2].views)
        assertEquals(listOf("Alpha preset", "Beta workflow", "Gamma empty"), rows.filterSort("", ContentSort.Newest).map { it.item.title })
        assertEquals(listOf("Beta workflow", "Alpha preset", "Gamma empty"), rows.filterSort("", ContentSort.Views).map { it.item.title })
        assertEquals(listOf("Alpha preset"), rows.filterSort(" PRESET ", ContentSort.Views).map { it.item.title })
    }

    @Test fun incrementalMerge() {
        val merged = content.mergeById(listOf(content[0].copy(title = "Alpha v2"), ContentItem(4, "New"))) { it.id }
        assertEquals(listOf("Alpha v2", "Beta workflow", "Gamma empty", "New"), merged.map { it.title })
    }

    @Test fun relativeTimes() {
        val now = Instant.parse("2026-12-14T12:00:00Z")
        assertEquals("just now", relativeTime("2026-12-14T11:59:30Z", now)); assertEquals("5 min ago", relativeTime("2026-12-14T11:55:00Z", now))
        assertEquals("3 h ago", relativeTime("2026-12-14T09:00:00Z", now)); assertEquals("2 d ago", relativeTime("2026-12-12T11:00:00Z", now))
        assertEquals("2026-11-01", relativeTime("2026-11-01T11:00:00Z", now)); assertEquals("", relativeTime(null, now))
    }

    @Test fun tags() {
        assertEquals(listOf("a", "b c", "d"), parseTags(" a, #b c ,,a, d "))
    }
}
