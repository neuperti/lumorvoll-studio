package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.timeTicks
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class HistoryTest {
    private val sample get() = javaClass.getResource("/live.json")!!.readText()
    private val file get() = parseLive(sample)!!
    private val utc = ZoneId.of("UTC")
    private val base = 29953680L   // 2026-12-14 04:00 UTC, a full hour

    @Test fun parsesSample() {
        val f = file
        assertEquals(1, f.schema)
        assertEquals(2, f.accounts.size)
        assertEquals(4, f.items.size)
        assertEquals(29954222L, f.lastMinute)
        val reel = f.items[0]
        assertEquals("reel", reel.type)
        assertEquals(1302.0, reel.num("views")!!, 0.0)
        assertEquals(12000.0, reel.num("ig_reels_avg_watch_time")!!, 0.0)
        assertEquals(120, reel.points("views").size)
        assertNull(reel.num("follows"))                       // absent stays null, not 0
        assertEquals("Video", f.items[1].typeLabel)            // YouTube: no type
        assertNull(f.items[1].num("privacy"))                  // text value is not a number
        assertEquals(672.0, f.accounts[0].num("followers_count")!!, 0.0)
        assertEquals(1012, f.accounts[1].points("subscribers").size)
        assertEquals("Last snapshot 13:02 (7 min ago)", snapshotHeader(f, Instant.ofEpochSecond(29954229L * 60), utc))
    }

    @Test fun badContentIsNull() {
        assertNull(parseLive(""))
        assertNull(parseLive("not json"))
        assertNull(parseLive("""{"schema":1}"""))
        assertNotNull(parseLive("""{"items":[{"id":"1","unknown":5,"series":{"views":[[1,2],[null,3]]}}]}"""))
    }

    @Test fun shareLinkUrls() {
        val dav = "https://h.example/public.php/dav/files/TOK/"
        // folder link, with and without /download and trailing slash
        for (l in listOf("https://h.example/s/TOK", "https://h.example/s/TOK/", "https://h.example/s/TOK/download", " https://h.example/s/TOK/download/ ")) {
            assertEquals(listOf(dav + "stats.json", "https://h.example/s/TOK/download"), statsUrls(l))
            assertEquals(dav + "live.json", historyUrl(l, null))
            assertEquals("https://h.example/s/TOK", normalizeShareLink(l))
        }
        // file link of the 1.0 app is migrated to the share link
        assertEquals(DEFAULT_SHARE, normalizeShareLink("https://nx27839.your-storageshare.de/s/w8xsiYfnbcaycoe/download"))
        // override: /s/TOKEN becomes /s/TOKEN/download, blank override is ignored
        assertEquals("https://h.example/s/LIVE/download", historyUrl("https://h.example/s/TOK", "https://h.example/s/LIVE"))
        assertEquals("https://h.example/s/LIVE/download", historyUrl("https://h.example/s/TOK", "https://h.example/s/LIVE/download"))
        assertEquals(dav + "live.json", historyUrl("https://h.example/s/TOK", "  "))
        // sub-path installations
        assertEquals("https://h.example/nc/public.php/dav/files/TOK/live.json", historyUrl("https://h.example/nc/s/TOK", null))
    }

    @Test fun gain24h() {
        val f = file; val to = f.lastMinute!!
        assertEquals(1292.0, f.items[0].gain24(to)!!, 1e-9)
        assertEquals(116.0, f.items[1].gain24(to)!!, 1e-9)
        assertEquals(86.25, f.items[2].gain24(to)!!, 1e-9)    // sparse daily points: interpolated start, last point is older than "to"
        assertEquals(0.0, f.items[3].gain24(to)!!, 1e-9)
        assertNull(Entry().gain24(to))                        // no series: unknown, not 0
        // trending order = gain in 24 h
        assertEquals(listOf(0, 1, 2, 3), f.items.sorted(HSort.Trending, to).map { f.items.indexOf(it) })
        assertEquals(listOf(2, 1, 0, 3), f.items.sorted(HSort.Views, to).map { f.items.indexOf(it) })
    }

    @Test fun gainStartsAtFirstPointWhenSeriesIsYounger() {
        val p = listOf(Pt(1000, 5.0), Pt(1100, 15.0))
        assertEquals(10.0, p.gain(0, 1100)!!, 0.0)
        assertEquals(5.0, p.gain(1050, 1100)!!, 1e-9)         // interpolated border
        assertNull(p.gain(2000, 3000))                        // nothing in range
        assertNull(listOf(Pt(1, 1.0)).gain(0, 10))
    }

    @Test fun perHourBucketsWithGapAndNegativeStep() {
        val pts = listOf(Pt(base + 30, 100.0), Pt(base + 50, 120.0), Pt(base + 230, 300.0), Pt(base + 240, 290.0), Pt(base + 300, 360.0))
        val h = pts.hourlyGain(base, base + 300, utc).associate { it.start to it.gain }
        assertEquals(setOf(base, base + 60, base + 120, base + 180, base + 240), h.keys)
        assertEquals(30.0, h[base]!!, 1e-9)           // 20 (30..50) + 10 of the long step (50..60)
        assertEquals(60.0, h[base + 60]!!, 1e-9)      // the 180-minute step is spread evenly
        assertEquals(60.0, h[base + 120]!!, 1e-9)
        assertEquals(50.0, h[base + 180]!!, 1e-9)     // 180..230; the negative step 230..240 is skipped
        assertEquals(70.0, h[base + 240]!!, 1e-9)
        assertEquals(270.0, h.values.sum(), 1e-9)
    }

    @Test fun peakAndLabel() {
        val pts = listOf(Pt(base + 30, 100.0), Pt(base + 50, 120.0), Pt(base + 230, 300.0), Pt(base + 240, 290.0), Pt(base + 300, 360.0))
        val peak = pts.hourlyGain(base, base + 300, utc).peak()!!
        assertEquals(base + 240, peak.start)
        assertEquals(70.0, peak.gain, 1e-9)
        assertEquals("Picked up: Mon 14, 08:00–09:00 (+70/h)", peakLabel(peak, utc))
        assertEquals("Picked up: Mon 14, 09:00–10:00 (+70/h)", peakLabel(peak, ZoneId.of("Europe/Berlin")))
        assertNull(listOf(Pt(base, 5.0), Pt(base + 60, 5.0)).hourlyGain(base, base + 60, utc).peak())   // flat: no peak
        assertEquals("+1.2K", fmtGain(1234.0))
    }

    @Test fun hoursNotCoveredByReadingsStayAbsent() {
        val pts = listOf(Pt(base + 130, 1.0), Pt(base + 150, 3.0))
        assertEquals(listOf(base + 120), pts.hourlyGain(base, base + 300, utc).map { it.start })
    }

    @Test fun rangeFiltering() {
        val f = file; val to = f.lastMinute!!
        assertEquals(to - 24 * 60, HRange.H24.from(to, 5))
        assertEquals(to - 168 * 60, HRange.D7.from(to, 5))
        assertEquals(5L, HRange.All.from(to, 5))
        val views = f.items[0].points("views")
        val w24 = views.window(HRange.H24.from(to, null), to)
        assertEquals(views.first().t, w24.first().t)          // series is younger than 24 h: starts at first point
        val w2 = views.window(to - 60, to)
        assertEquals(to - 60, w2.first().t)                   // border interpolated on a real point here
        assertTrue(w2.all { it.t in (to - 60)..to })
        assertEquals(listOf("instagram"), f.items.filtered(HFilter.Instagram).map { it.platform }.distinct())
        assertEquals(1, f.items.filtered(HFilter.YouTube).size)
        assertEquals(4, f.items.filtered(HFilter.All).size)
        assertEquals(29940472L, earliest(f.accounts + f.items))
    }

    @Test fun timeTickLabels() {
        val to = 29954222L
        val short = timeTicks(to - 48 * 60, to, utc)
        assertTrue(short.size in 3..6 && short.all { Regex("\\d\\d:00").matches(it.second) })
        assertTrue(short.zipWithNext().all { (a, b) -> a.first < b.first })
        val long = timeTicks(to - 7 * 1440, to, utc)
        assertTrue(long.all { Regex("[A-Z][a-z]{2} \\d{1,2}").matches(it.second) })
    }

    @Test fun formatting() {
        assertEquals("0:12", fmtWatch(12000.0))
        assertEquals("40.5 %", fmtPercent(40.5))
        assertEquals("Sun 13 Dec, 18:05", fmtPublished("2026-12-13T17:05:08Z", ZoneId.of("Europe/Berlin")))
    }
}
