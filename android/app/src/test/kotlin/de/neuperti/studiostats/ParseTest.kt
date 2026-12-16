package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import org.junit.Assert.*
import org.junit.Test

class ParseTest {
    private val sample get() = javaClass.getResource("/data.json")!!.readText()

    @Test fun parsesSampleFile() {
        val d = parseDashboard(sample)!!
        assertEquals("2026-W50", d.latestWeek)
        assertEquals(8, d.platforms.size)
        assertEquals(14, d.weekly.size)
        assertEquals(74, d.posts.size)
        assertEquals(49, d.upcoming.size)
        assertEquals(3, d.analyst.size)          // "links" in the file is an unknown key now and ignored
        assertFalse(d.isEmpty)
        assertTrue(d.weekly.any { it.interactions == null })       // null stays null, not 0
        assertTrue(d.posts.any { it.reachText == "3.6K impressions" })
    }

    @Test fun latestReadingPerPostAndFirstLine() {
        val d = parseDashboard(sample)!!
        val latest = d.latestPosts()
        assertTrue(latest.size <= d.posts.size)
        assertEquals(latest.size, latest.map { it.platform to (it.url ?: it.title) }.distinct().size)
        assertTrue(latest.all { !it.firstLine.contains('\n') })
    }

    @Test fun kpiTotals() {
        val d = parseDashboard(sample)!!
        val views = d.kpi("Views") { it.views }
        val expected = d.weekly.filter { it.week == "2026-W50" }.mapNotNull { it.views }.sum()
        assertEquals(expected, views.total!!, 0.001)
    }

    @Test fun emptyAndInvalidContentIsGraceful() {
        assertNull(parseDashboard(""))
        assertNull(parseDashboard("   \n"))
        assertNull(parseDashboard("<html>not json</html>"))
        assertNull(parseDashboard("[1,2,3]"))
        assertTrue(parseDashboard("{}")!!.isEmpty)
    }

    @Test fun unknownAndMissingFieldsDoNotCrash() {
        val d = parseDashboard("""{"future":1,"weekly":[{"week":"2027-W01","platform":"x","views":null,"extra":"y"}],"posts":[{"title":null,"reach":"12 viewers"}]}""")
        assertNotNull(d)
        assertEquals(1, d!!.weekly.size)
        assertNull(d.weekly[0].views)
        assertEquals("12 viewers", d.posts[0].reachText)
    }

    @Test fun formatting() {
        assertEquals("–", compact(null))
        assertEquals("842", compact(842.0))
        assertEquals("2.1K", compact(2081.0))
        assertEquals("12K", compact(12000.0))
        assertEquals("1.3M", compact(1_300_000.0))
        assertEquals("19.8", compact(19.8))
        assertEquals("Mon 14 Dec", fmtDate("2026-12-14"))
    }
}
