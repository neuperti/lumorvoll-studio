package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AnalystServerTest {
    private val body = """{"items":[{"week":"2026-W50","title":"2026-W50 (7 to 13 Dec 2026): weekly summary","period_start":"2026-12-07","period_end":"2026-12-13",
        "summary":"Four planned shorts went out.","shows":["The AfD reel"],"lessons":["Producer: keep 18:05"],"decisions":[],
        "created_at":"2026-12-15T22:40:00.000Z","updated_at":"2026-12-15T22:40:00.000Z"}],"server_time":"2026-12-15T22:41:00Z"}"""

    @Test fun parsesServerWeeks() = runBlocking {
        val t = FakeTransport.ok(body)
        val a = client(t).analyst()
        assertEquals("2026-W50", a.single().week); assertEquals(listOf("Producer: keep 18:05"), a.single().lessons)
        assertTrue(t.requests.single().url.contains("/v1/analyst?limit=8"))
    }

    @Test fun serverWeeksReplaceStatsJsonOnlyWhenPresent() {
        val d = Dashboard(analyst = listOf(Analyst(week = "2026-W49")))
        assertEquals("2026-W50", d.withAnalyst(listOf(Analyst(week = "2026-W50")))!!.analyst.single().week)
        assertEquals("2026-W49", d.withAnalyst(null)!!.analyst.single().week)
        assertEquals("2026-W49", d.withAnalyst(emptyList())!!.analyst.single().week)
        assertNull((null as Dashboard?).withAnalyst(listOf(Analyst(week = "x"))))
    }
}
