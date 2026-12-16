package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.LinkRoute
import de.neuperti.studiostats.ui.linkRoute
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Version 2.3: hiding posts and content, local hidden urls, selection state, link routing. */
class Update23Test {
    private fun body(r: HttpRequest) = Json.parseToJsonElement(r.body!!).jsonObject

    // ---- models and request bodies ----

    @Test fun hiddenDefaultsToFalse() {
        assertFalse(apiJson.decodeFromString<ApiPost>("""{"id": 1}""").hidden)
        assertFalse(apiJson.decodeFromString<ContentItem>("""{"id": 1}""").hidden)
        assertTrue(apiJson.decodeFromString<ContentItem>("""{"id": 1, "hidden": true}""").hidden)
        assertTrue(apiJson.decodeFromString<ApiPost>("""{"id": 1, "hidden": true}""").hidden)
        assertFalse(apiJson.decodeFromString<ApiPost>("""{"id": 1, "hidden": null}""").hidden)
    }

    @Test fun hidePostsBodies() {
        val b = hidePostsBody(listOf(5, 6), emptyList(), true)
        assertEquals(listOf(5L, 6L), b["ids"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertFalse("urls" in b); assertEquals(true, b["hidden"]!!.jsonPrimitive.boolean)
        val u = hidePostsBody(emptyList(), listOf("https://a.test/x"), false)
        assertFalse("ids" in u); assertEquals("https://a.test/x", u["urls"]!!.jsonArray.single().jsonPrimitive.content); assertEquals(false, u["hidden"]!!.jsonPrimitive.boolean)
        val both = hidePostsBody(listOf(1), listOf("u"), true)
        assertTrue("ids" in both && "urls" in both)
        val c = hideContentBody(listOf(3), true)
        assertEquals(setOf("ids", "hidden"), c.keys); assertEquals(3L, c["ids"]!!.jsonArray.single().jsonPrimitive.long)
    }

    @Test fun hideCallsGoToTheRightEndpoints() = runBlocking {
        val t = FakeTransport.ok("""{"updated": 2, "not_found": ["https://gone.test/p"]}""")
        val r = client(t).hidePosts(urls = listOf("https://gone.test/p"), hidden = true)
        assertEquals(2, r.updated); assertEquals(1, r.notFound.size)
        client(t).hideContent(listOf(1, 2), false)
        assertEquals("POST", t.requests[0].method); assertTrue(t.requests[0].url.endsWith("/v1/posts/hide"))
        assertTrue(t.requests[1].url.endsWith("/v1/content/hide")); assertEquals(false, body(t.requests[1])["hidden"]!!.jsonPrimitive.boolean)
        assertEquals("Bearer $KEY", t.requests[0].headers["Authorization"])
    }

    @Test fun includeHiddenQuery() = runBlocking {
        val t = FakeTransport.ok("""{"items": [], "next_cursor": null}""")
        client(t).content(includeHidden = true); client(t).posts(includeHidden = true); client(t).content(); client(t).posts()
        assertTrue("include_hidden=1" in t.requests[0].url); assertTrue("include_hidden=1" in t.requests[1].url)
        assertFalse("include_hidden" in t.requests[2].url); assertFalse("include_hidden" in t.requests[3].url)
    }

    // ---- incremental merge ----

    @Test fun incrementalMergeDropsHiddenAndDeleted() {
        val old = listOf(ContentItem(1, "a"), ContentItem(2, "b"), ContentItem(3, "c"))
        val merged = old.mergeContent(listOf(ContentItem(2, "b", hidden = true), ContentItem(3, "c2"), ContentItem(4, "d"), ContentItem(5, "e", deletedAt = "2026-12-14T00:00:00Z")))
        assertEquals(listOf(1L, 3L, 4L), merged.map { it.id }); assertEquals("c2", merged[1].title)
    }

    @Test fun unhiddenItemComesBackThroughTheMerge() {
        val merged = listOf(ContentItem(1, "a")).mergeContent(listOf(ContentItem(2, "b", hidden = false)))
        assertEquals(listOf(1L, 2L), merged.map { it.id })
    }

    // ---- local hidden urls ----

    private fun dash() = parseDashboard(javaClass.getResource("/data.json")!!.readText())!!

    @Test fun hiddenUrlsFilterThePostsButNotTheTotals() {
        val d = dash()
        val withUrl = d.posts.first { !it.url.isNullOrBlank() }
        val f = d.withoutHidden(setOf(withUrl.url!! + "/"))     // a trailing slash does not matter
        assertTrue(f.posts.none { it.url == withUrl.url })
        assertEquals(d.posts.size - d.posts.count { it.url == withUrl.url }, f.posts.size)
        assertEquals(d.weekly, f.weekly)
        assertTrue(f.latestPosts().none { it.url == withUrl.url })
        assertSame(d, d.withoutHidden(emptySet()))
    }

    @Test fun postsWithoutUrlAreNeverHidden() {
        assertFalse(isUrlHidden(null, setOf("x"))); assertFalse(isUrlHidden("", setOf("")))
        assertTrue(isUrlHidden(" https://a.test/p ", setOf("https://a.test/p/")))
    }

    @Test fun liveHistoryDropsHiddenUrls() {
        val f = LiveFile(items = listOf(Entry(platform = "x", id = "1", url = "https://a.test/1"), Entry(platform = "x", id = "2", url = "https://a.test/2")))
        assertEquals(listOf("2"), f.withoutHidden(setOf("https://a.test/1")).items.map { it.id })
    }

    @Test fun hiddenUrlStoreRoundTrip() = runBlocking {
        val s = MemoryHiddenUrlStore(); s.save(setOf("a", "b")); assertEquals(setOf("a", "b"), s.load())
    }

    // ---- selection ----

    @Test fun selectionEnterToggleAllExit() {
        var s = Selection<Long>()
        assertFalse(s.active)
        s = s.enter(1); assertTrue(s.active); assertEquals(1, s.size)
        s = s.toggle(2); assertEquals(setOf(1L, 2L), s.selected); assertTrue(2L in s)
        s = s.toggle(1); assertEquals(setOf(2L), s.selected)
        s = s.toggle(2); assertFalse(s.active)                   // deselecting the last one leaves selection mode
        s = s.selectAll(listOf(1, 2, 3)); assertEquals(3, s.size)
        assertEquals(setOf(2L), s.retain(listOf(2, 9)).selected)
        assertFalse(s.exit().active)
    }

    // ---- link routing ----

    @Test fun linksOpenInACustomTab() {
        assertEquals(LinkRoute.CustomTab, linkRoute("https://studio.youtube.com/channel/x"))
        assertEquals(LinkRoute.CustomTab, linkRoute("http://pixelfed.example/p/1"))
        assertEquals(LinkRoute.External, linkRoute("https://example.test", customTabsAvailable = false))
        assertEquals(LinkRoute.External, linkRoute("mailto:me@example.test"))
        assertEquals(LinkRoute.None, linkRoute(null)); assertEquals(LinkRoute.None, linkRoute("  "))
    }

    @Test fun openToLikePrefersTheYoutubeApp() {
        val yt = "https://www.youtube.com/watch?v=abc&lc=XYZ"
        assertEquals(LinkRoute.YoutubeApp, linkRoute(yt, preferYoutubeApp = true, youtubeAppInstalled = true))
        assertEquals(LinkRoute.CustomTab, linkRoute(yt, preferYoutubeApp = true, youtubeAppInstalled = false))
        assertEquals(LinkRoute.CustomTab, linkRoute(yt, preferYoutubeApp = false, youtubeAppInstalled = true))   // plain links stay in the app
        assertEquals(LinkRoute.CustomTab, linkRoute("https://www.instagram.com/p/1", preferYoutubeApp = true, youtubeAppInstalled = true))
        assertEquals(LinkRoute.YoutubeApp, linkRoute("https://youtu.be/abc", preferYoutubeApp = true, youtubeAppInstalled = true))
        assertEquals(LinkRoute.External, linkRoute(yt, preferYoutubeApp = true, youtubeAppInstalled = false, customTabsAvailable = false))
    }

    // ---- the model ----

    private fun server(): FakeTransport = FakeTransport { req ->
        val path = req.url.substringAfter("/v1").substringBefore('?')
        when {
            req.method == "POST" && path.endsWith("/hide") -> HttpResponse(200, """{"updated": 1, "not_found": []}""")
            path == "/content" -> HttpResponse(200, fixture("content_list.json"))
            path == "/posts" -> HttpResponse(200, fixture("posts_list.json"))
            path == "/overview" -> HttpResponse(200, fixture("overview.json"))
            else -> HttpResponse(404, fixture("error_422.json"))
        }
    }

    @Test fun hidingContentRemovesItAtOnceAndUndoRestoresIt() = runBlocking {
        val t = server()
        val m = ContentModel(client(t), testScope)
        m.onConfig(true); m.settle()
        assertEquals(listOf(12L), m.state.value.rows.map { it.item.id })
        m.toggleContent(12); assertTrue(m.state.value.selection.active)
        m.hideSelectedContent(); m.settle()
        val s = m.state.value
        assertTrue(s.rows.isEmpty()); assertFalse(s.selection.active)
        assertEquals(1, s.hideEvent?.count); assertEquals(HideKind.Content, s.hideEvent?.kind)
        val hide = t.requests.last { it.url.endsWith("/content/hide") }
        assertEquals(listOf(12L), body(hide)["ids"]!!.jsonArray.map { it.jsonPrimitive.long }); assertEquals(true, body(hide)["hidden"]!!.jsonPrimitive.boolean)
        m.undo(s.hideEvent!!); m.settle()
        assertEquals(1, m.state.value.rows.size)
        val un = t.requests.last { it.url.endsWith("/content/hide") }
        assertEquals(false, body(un)["hidden"]!!.jsonPrimitive.boolean)
    }

    @Test fun refusedHideIsRolledBack() = runBlocking {
        val m = ContentModel(client(FakeTransport { req ->
            val path = req.url.substringAfter("/v1").substringBefore('?')
            when {
                path == "/content/hide" -> HttpResponse(500, "")
                path == "/content" -> HttpResponse(200, fixture("content_list.json"))
                path == "/posts" -> HttpResponse(200, fixture("posts_list.json"))
                else -> HttpResponse(404, fixture("error_422.json"))
            }
        }), testScope)
        m.onConfig(true); m.settle()
        m.toggleContent(12); m.hideSelectedContent(); m.settle()
        assertEquals(1, m.state.value.rows.size); assertEquals(MSG_SERVER, m.state.value.message); assertNull(m.state.value.hideEvent)
    }

    @Test fun hidingNextcloudRowsWorksWithoutAKey() = runBlocking {
        val t = FakeTransport.offline()
        val store = MemoryHiddenUrlStore()
        val m = ContentModel(client(t, key = null), testScope, store)
        m.onConfig(false)
        m.toggleUrl(" https://a.test/1 "); m.toggleUrl("https://a.test/2")
        m.hideSelectedUrls(); m.settle()
        val s = m.state.value
        assertEquals(setOf("https://a.test/1", "https://a.test/2"), s.hiddenUrls); assertFalse(s.urlSelection.active)
        assertEquals(setOf("https://a.test/1", "https://a.test/2"), store.load()); assertTrue(t.requests.isEmpty())
        m.undo(s.hideEvent!!); m.settle()
        assertTrue(m.state.value.hiddenUrls.isEmpty()); assertTrue(store.load().isEmpty())
    }

    @Test fun hidingNextcloudRowsAlsoTellsTheServerByUrl() = runBlocking {
        val t = server()
        val m = ContentModel(client(t), testScope)
        m.onConfig(true); m.settle()
        m.toggleUrl("https://a.test/1"); m.hideSelectedUrls(); m.settle()
        val hide = t.requests.last { it.url.endsWith("/posts/hide") }
        assertEquals("https://a.test/1", body(hide)["urls"]!!.jsonArray.single().jsonPrimitive.content); assertFalse("ids" in body(hide))
    }

    @Test fun selectAllUsesTheFilteredList() = runBlocking {
        val m = ContentModel(client(server()), testScope)
        m.onConfig(true); m.settle()
        m.setQuery("nothing like this"); m.selectAllContent(); assertFalse(m.state.value.selection.active)
        m.setQuery(""); m.selectAllContent(); assertEquals(setOf(12L), m.state.value.selection.selected)
    }

    @Test fun hiddenScreenKeysSkipPostsThatWentWithTheirContent() {
        val h = HiddenState(content = listOf(ContentItem(1, "c", hidden = true)),
            posts = listOf(ApiPost(10, contentId = 1, hidden = true), ApiPost(11, contentId = null, hidden = true), ApiPost(12, url = "https://a.test/1", hidden = true)))
        assertEquals(listOf("c:1", "p:11", "u:https://a.test/1"), hiddenKeysOf(h, setOf("https://a.test/1")))
    }
}
