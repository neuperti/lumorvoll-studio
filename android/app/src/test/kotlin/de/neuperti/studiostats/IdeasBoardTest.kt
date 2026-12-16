package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class IdeasBoardTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun model(t: FakeTransport) = IdeasModel(client(t), IdeasCache(File(tmp.root, "ideas.json")), testScope)
    private fun wait(cond: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!cond() && System.currentTimeMillis() < end) Thread.sleep(10); assertTrue("timeout", cond()) }

    private val items = listOf(
        Idea(1, "Zebra", board = "pinned", pinOrder = 1, score = 5.0, sat = 80, addedAt = "2026-12-01T00:00:00Z"),
        Idea(2, "apfel", board = "none", score = 9.0, sat = 10, addedAt = "2026-12-03T00:00:00Z"),
        Idea(3, "Mango", board = "backlogged", sat = 40, addedAt = "2026-12-02T00:00:00Z"),
        Idea(4, "Birne", board = "discarded", addedAt = "2026-11-30T00:00:00Z"),
        Idea(5, "Kiwi", board = "weird", sat = 40, score = 7.0, addedAt = "2026-12-04T00:00:00Z"),
    )

    @Test fun boardStateMapsToColumns() {
        assertEquals(listOf(IdeaColumn.Pinned, IdeaColumn.Inbox, IdeaColumn.Backlog, IdeaColumn.Archive, IdeaColumn.Inbox), items.map { it.column() })
        assertEquals(listOf("unpin", "pin", "backlog", "discard"), IdeaColumn.entries.map { it.action })
        assertEquals(listOf("Inbox", "Pinned", "Backlog", "Archive"), IdeaColumn.entries.map { it.title })
    }

    @Test fun sortsAndColumnsInTheState() {
        assertEquals(listOf(5L, 2L, 3L, 1L, 4L), items.sortedBy(IdeaSort.Newest).map { it.id })
        assertEquals(listOf(4L, 1L, 3L, 2L, 5L), items.sortedBy(IdeaSort.Oldest).map { it.id })
        assertEquals(listOf(2L, 5L, 1L), items.sortedBy(IdeaSort.HighestScore).map { it.id }.take(3))
        assertEquals(listOf(2L, 5L, 3L, 1L), items.sortedBy(IdeaSort.LeastCrowded).map { it.id }.take(4)); assertEquals(4L, items.sortedBy(IdeaSort.LeastCrowded).last().id)
        assertEquals(listOf("apfel", "Birne", "Kiwi", "Mango", "Zebra"), items.sortedBy(IdeaSort.TitleAZ).map { it.title })
        val s = IdeasState(items = items, sort = IdeaSort.TitleAZ)
        assertEquals(listOf(2L, 5L), s.columnItems(IdeaColumn.Inbox).map { it.id }); assertEquals(2, s.columnCount(IdeaColumn.Inbox))
        assertEquals(1, s.copy(query = "kiw").columnCount(IdeaColumn.Inbox))
    }

    @Test fun saturationLevelsFollowTheSpec() {
        assertEquals(listOf(SatLevel.Open, SatLevel.Open, SatLevel.Some, SatLevel.Some, SatLevel.Crowded), listOf(0, 30, 31, 60, 61).map { SatLevel.of(it) })
        assertEquals(listOf(1, 2, 3), SatLevel.entries.map { it.bars })
        assertEquals("How many YouTube videos already cover this topic: 42 of 100 (from the research run).", satExplanation(42))
    }

    @Test fun sortIsRemembered() {
        val cache = IdeasCache(File(tmp.root, "sort.json"))
        IdeasModel(client(FakeTransport.offline()), cache, testScope).setSort(IdeaSort.LeastCrowded)
        assertEquals(IdeaSort.LeastCrowded, IdeasModel(client(FakeTransport.offline()), cache, testScope).state.value.sort)
    }

    @Test fun movingIsOptimisticUsesTheColumnActionAndMovesAllTogether() {
        val t = FakeTransport { r -> if (r.url.contains("/ideas/board")) HttpResponse(200, "{}") else HttpResponse(200, """{"items":[],"next_cursor":null}""") }
        val m = model(t); m.preset(IdeasState(hasKey = true, loaded = true, items = items))
        m.toggleSelect(1); m.toggleSelect(3)
        m.moveSelected(IdeaColumn.Inbox)
        assertEquals(listOf("none", "none"), m.state.value.items.filter { it.id in setOf(1L, 3L) }.map { it.board })
        assertTrue(m.state.value.selection.isEmpty())
        wait { t.requests.any { it.url.endsWith("/ideas/board") } }
        val body = t.requests.first { it.url.endsWith("/ideas/board") }.body!!
        assertTrue(body, body.contains("\"unpin\"") && body.contains("1") && body.contains("3"))
        assertEquals(1, t.requests.count { it.url.endsWith("/ideas/board") })
    }

    @Test fun movingRollsBackWhenTheServerRefuses() {
        val t = FakeTransport { r -> if (r.url.contains("/ideas/board")) HttpResponse(500, "") else HttpResponse(200, """{"items":[],"next_cursor":null}""") }
        val m = model(t); m.preset(IdeasState(hasKey = true, loaded = true, items = items))
        m.moveTo(listOf(2L), IdeaColumn.Archive)
        wait { m.state.value.message != null }
        assertEquals("none", m.state.value.items.first { it.id == 2L }.board)
        assertEquals(items.map { it.board }, m.state.value.items.map { it.board })
    }

    @Test fun movingToTheCurrentColumnSendsNothing() {
        val t = FakeTransport.offline()
        val m = model(t); m.preset(IdeasState(hasKey = true, loaded = true, items = items))
        m.moveTo(listOf(1L), IdeaColumn.Pinned)
        assertTrue(t.requests.isEmpty())
    }

    @Test fun captureCreatesWithIconThenMovesIfNotPinned() = runBlocking {
        val t = FakeTransport { r ->
            when {
                r.method == "POST" && r.url.endsWith("/ideas") -> HttpResponse(201, """{"id":77,"title":"Neu","icon":"🚀","board":"pinned","pin_order":3}""")
                r.url.endsWith("/ideas/board") -> HttpResponse(200, "{}")
                r.url.contains("/ideas?") -> HttpResponse(200, """{"items":[{"id":77,"title":"Neu","icon":"🚀","board":"backlogged"}],"next_cursor":null}""")
                else -> HttpResponse(200, """{"items":[],"next_cursor":null}""")
            }
        }
        val m = model(t); m.preset(IdeasState(hasKey = true, loaded = true, items = items))
        assertTrue(m.capture(IdeaDraft("Neu", "Hook", icon = "🚀"), IdeaColumn.Backlog))
        val create = t.requests.first { it.method == "POST" && it.url.endsWith("/ideas") }.body!!
        assertTrue(create, create.contains("\"icon\":\"🚀\""))
        assertTrue(t.requests.first { it.url.endsWith("/ideas/board") }.body!!.contains("backlog"))
        assertEquals(IdeaColumn.Backlog, m.state.value.items.first { it.id == 77L }.column())
    }

    @Test fun capturePinnedNeedsNoMoveAndFailureRollsBack() = runBlocking {
        val ok = FakeTransport { r -> if (r.method == "POST") HttpResponse(201, """{"id":78,"title":"x","board":"pinned"}""") else HttpResponse(200, """{"items":[],"next_cursor":null}""") }
        val m = model(ok); m.preset(IdeasState(hasKey = true, loaded = true, items = items))
        assertTrue(m.capture(IdeaDraft("x"), IdeaColumn.Pinned))
        assertTrue(ok.requests.none { it.url.endsWith("/ideas/board") })
        val bad = model(FakeTransport.status(500)); bad.preset(IdeasState(hasKey = true, loaded = true, items = items))
        assertFalse(bad.capture(IdeaDraft("y"), IdeaColumn.Inbox))
        assertEquals(items, bad.state.value.items)
    }
}
