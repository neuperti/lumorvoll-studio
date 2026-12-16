package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ApiTest {
    // ---- parsing every response shape ----

    @Test fun overview() = runBlocking {
        val o = client(FakeTransport.ok(fixture("overview.json"))).overview()
        assertEquals(7, o.unansweredComments); assertEquals(2, o.outboxPending)
        val ig = o.platforms.single()
        assertEquals("instagram", ig.platform); assertEquals(1520L, ig.followers); assertNull(ig.totalViews)
        assertEquals(4L, ig.change24h?.followers); assertNull(ig.change7d)
        assertEquals(true, o.lastCron?.ok)
    }

    @Test fun contentList() = runBlocking {
        val r = client(FakeTransport.ok(fixture("content_list.json"))).content()
        val c = r.items.single()
        assertEquals(12L, c.id); assertEquals("short", c.kind); assertEquals(3, c.postsCount); assertNull(c.notes)
        assertEquals("2026-12-14T12:00:00.123Z", r.serverTime)
    }

    @Test fun contentDetail() = runBlocking {
        val d = client(FakeTransport.ok(fixture("content_detail.json"))).contentDetail(12, "7d")
        assertEquals("7d", d.range); assertEquals(2, d.posts.size)
        val ig = d.posts[0]
        assertEquals("instagram", ig.platform); assertEquals(8210L, ig.latest?.views); assertNull(ig.latest?.reposts); assertEquals(0.31, ig.latest?.skipRate!!, 1e-9)
        assertEquals(2, ig.series.size); assertEquals("auto", ig.linkSource)
        assertEquals(9120L, d.totals.all["views"]); assertEquals(8210L, d.totals.byPlatform["instagram"]?.get("views"))
    }

    @Test fun postsList() = runBlocking {
        val p = client(FakeTransport.ok(fixture("posts_list.json"))).posts().items.single()
        assertEquals(1830L, p.gain24h); assertEquals(12L, p.contentId); assertEquals("reel", p.type); assertEquals("hot", p.tier)
    }

    @Test fun linkPostResponseAndRequest() = runBlocking {
        val t = FakeTransport.ok(fixture("post_detail.json"))
        val p = client(t).linkPost(301, null)
        assertNull(p.contentId); assertEquals("manual", p.linkSource); assertEquals("views", p.hourly?.metric); assertEquals(240.0, p.hourly?.peak?.perHour!!, 0.0)
        val r = t.requests.single()
        assertEquals("POST", r.method); assertTrue(r.url.endsWith("/v1/posts/301/link"))
        assertEquals(JsonNull, Json.parseToJsonElement(r.body!!).jsonObject["content_id"])
        client(t).linkPost(301, 12)
        assertEquals(12, Json.parseToJsonElement(t.requests[1].body!!).jsonObject["content_id"]!!.jsonPrimitive.int)
    }

    @Test fun commentsList() = runBlocking {
        val t = FakeTransport.ok(fixture("comments_list.json"))
        val c = client(t).comments(unansweredOnly = true, platform = "youtube").items
        assertEquals(2, c.size)
        assertEquals("anna.photo", c[0].authorName); assertEquals(3, c[0].likeCount); assertFalse(c[0].answered); assertNull(c[0].parentPlatformCommentId)
        assertEquals("https://www.instagram.com/reel/ABC123/", c[0].postUrl)
        val u = t.requests.single().url
        assertTrue(u, "status=unanswered" in u && "platform=youtube" in u)
    }

    @Test fun markComment() = runBlocking {
        val t = FakeTransport.ok(fixture("comment_marked.json"))
        val c = client(t).markComment(9001, answered = true)
        assertTrue(c.answered)
        val body = Json.parseToJsonElement(t.requests.single().body!!).jsonObject
        assertEquals(setOf("answered"), body.keys); assertTrue(body["answered"]!!.jsonPrimitive.boolean)
        client(t).markComment(9001, hidden = true)
        assertEquals(setOf("hidden"), Json.parseToJsonElement(t.requests[1].body!!).jsonObject.keys)
    }

    @Test fun replyCreated() = runBlocking {
        val t = FakeTransport { HttpResponse(201, fixture("reply_created.json")) }
        val o = client(t).reply(9001, "Thanks!", "key-12345678")
        assertEquals(55L, o.id); assertEquals("queued", o.status); assertEquals("server", o.route); assertEquals(0, o.attempts)
        assertEquals("anna.photo", o.comment?.authorHandle); assertTrue(o.inFlight)
        assertEquals("Thanks!", Json.parseToJsonElement(t.requests.single().body!!).jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test fun outbox() = runBlocking {
        val o = client(FakeTransport.ok(fixture("outbox_list.json"))).outbox()
        assertEquals(listOf("sending", "failed"), o.map { it.status }); assertEquals("worker", o[0].route)
        assertEquals("Graph API error 190", o[1].lastError); assertFalse(o[1].inFlight)
    }

    @Test fun outboxRetryAndCancelUseOwnPaths() = runBlocking {
        val t = FakeTransport.ok(fixture("reply_created.json"))
        client(t).retryOutbox(55); client(t).cancelOutbox(55)
        assertTrue(t.requests[0].url.endsWith("/v1/outbox/55/retry")); assertTrue(t.requests[1].url.endsWith("/v1/outbox/55/cancel"))
    }

    @Test fun ideasListWithDeletedAndSingle() = runBlocking {
        val r = client(FakeTransport.ok(fixture("ideas_list.json"))).ideas("2026-12-14T00:00:00.000Z")
        assertEquals(2, r.items.size)
        val i = r.items[0]
        assertEquals(listOf("video", "comparison"), i.tags); assertEquals(7.5, i.score!!, 0.0); assertNull(i.sourceUrl); assertEquals("claude", i.source)
        assertNotNull(r.items[1].deletedAt)
        val one = client(FakeTransport.ok(fixture("idea.json"))).createIdea(IdeaDraft("x"))
        assertEquals(4L, one.id); assertEquals("app", one.updatedBy)
    }

    @Test fun unknownAndMissingFieldsDoNotCrash() = runBlocking {
        val c = client(FakeTransport.ok("""{"items":[{"id":1,"title":"t","brand_new_field":{"a":1},"tags":null,"posts_count":null}],"server_time":null}""")).content()
        assertEquals("t", c.items.single().title); assertEquals(0, c.items.single().postsCount)
        val i = client(FakeTransport.ok("""{"items":[{"id":1,"title":"t","tags":null,"score":null,"extra":null}]}""")).ideas()
        assertEquals(emptyList<String>(), i.items.single().tags)
    }

    @Test fun paging() = runBlocking {
        var n = 0
        val t = FakeTransport { HttpResponse(200, if (n++ == 0) fixture("content_list_page1.json") else fixture("content_list.json")) }
        val r = client(t).content(since = "2026-12-01T00:00:00Z")
        assertEquals(2, r.items.size); assertEquals(2, t.requests.size)
        assertTrue(t.requests[0].url.contains("since=2026-12-01T00%3A00%3A00Z")); assertFalse("cursor=" in t.requests[0].url)
        assertTrue(t.requests[1].url.contains("cursor=MTAw"))
    }

    // ---- request building ----

    @Test fun urlBuilding() {
        assertEquals("https://a.test/v1/content", buildUrl("https://a.test", "/content"))
        assertEquals("https://a.test/v1/content", buildUrl("https://a.test/", "/content"))
        assertEquals("https://a.test/v1/content", buildUrl("a.test", "/content"))
        assertEquals("https://a.test/v1/content", buildUrl("https://a.test/v1/", "/content"))
        assertEquals("https://a.test/v1/comments?status=unanswered&limit=500", buildUrl("https://a.test", "/comments", listOf("status" to "unanswered", "platform" to null, "limit" to "500")))
        assertEquals("https://a.test/v1/ideas?since=2026-12-14T12%3A00%3A00.123Z", buildUrl("https://a.test", "/ideas", listOf("since" to "2026-12-14T12:00:00.123Z")))
        assertEquals("https://a.test/v1/posts?q=a+b%26c", buildUrl("https://a.test", "/posts", listOf("q" to "a b&c")))
    }

    @Test fun requestHeadersAndRanges() = runBlocking {
        val t = FakeTransport.ok(fixture("content_detail.json"))
        client(t).contentDetail(12, "48h")
        val r = t.requests.single()
        assertEquals("GET", r.method); assertEquals("https://studio.example.test/v1/content/12?range=48h", r.url)
        assertEquals("Bearer $KEY", r.headers["Authorization"]); assertNull(r.body)
    }

    @Test fun ideaBodyClearsEmptyTexts() {
        val b = ideaBody(IdeaDraft(" Title ", "", "planned", listOf("a", "b"), " ", "src", ""))
        assertEquals("Title", b["title"]!!.jsonPrimitive.content); assertEquals(JsonNull, b["body"]); assertEquals(JsonNull, b["niche"]); assertEquals(JsonNull, b["source_url"])
        assertEquals("planned", b["status"]!!.jsonPrimitive.content); assertEquals(2, b["tags"]!!.jsonArray.size); assertEquals("src", b["source"]!!.jsonPrimitive.content)
    }

    @Test fun ideaWritesUseRightVerbsAndPaths() = runBlocking {
        val t = FakeTransport.ok(fixture("idea.json"))
        val c = client(t)
        c.createIdea(IdeaDraft("a")); c.updateIdea(4, IdeaDraft("a")); c.deleteIdea(4)
        assertEquals(listOf("POST", "PATCH", "DELETE"), t.requests.map { it.method })
        assertTrue(t.requests[1].url.endsWith("/v1/ideas/4")); assertNull(t.requests[2].body)
    }

    // ---- error mapping ----

    private fun failure(t: HttpTransport, key: String? = KEY): ApiException = runBlocking {
        try { client(t, key).overview(); fail("expected ApiException"); error("unreachable") } catch (e: ApiException) { e }
    }

    @Test fun unauthorized() {
        val e = failure(FakeTransport.status(401, fixture("error_401.json")))
        assertEquals(ErrKind.Unauthorized, e.kind); assertEquals("Server key missing or wrong: check Settings", e.message); assertEquals("unauthorized", e.code)
    }

    @Test fun missingKeyNeverCallsTheServer() {
        val t = FakeTransport.ok("{}")
        val e = failure(t, key = null)
        assertEquals("Server key missing or wrong: check Settings", e.message); assertTrue(t.requests.isEmpty())
        assertEquals(ErrKind.NoKey, failure(t, key = "  ").kind)
    }

    @Test fun offlineAndServerErrors() {
        assertEquals("Offline", failure(FakeTransport.offline()).message)
        assertEquals("Server error", failure(FakeTransport.status(500, """{"error":{"code":"internal","message":"Internal error"}}""")).message)
        assertEquals("Server error", failure(FakeTransport.status(503, "<html>down</html>")).message)
    }

    @Test fun otherErrorsShowServerMessage() {
        assertEquals("title is required", failure(FakeTransport.status(422, fixture("error_422.json"))).message)
        assertEquals("Request failed (HTTP 404)", failure(FakeTransport.status(404, "not json")).message)
        assertTrue(failure(FakeTransport.status(429, "")).message!!.startsWith("Too many"))
    }

    @Test fun garbageBodyIsParseError() {
        val e = failure(FakeTransport.ok("<html>"))
        assertEquals(ErrKind.Parse, e.kind)
    }

    @Test fun keyNeverAppearsInErrorsOrUrls() {
        val t = FakeTransport.status(401, fixture("error_401.json"))
        val e = failure(t)
        assertFalse(KEY in e.message!!); assertTrue(t.requests.none { KEY in it.url })
    }

    // ---- idempotency ----

    @Test fun sameKeyIsSentOnRetry() = runBlocking {
        var n = 0
        val t = FakeTransport { if (n++ == 0) throw java.io.IOException("timeout") else HttpResponse(201, fixture("reply_created.json")) }
        val c = client(t)
        assertEquals("Offline", try { c.reply(9001, "Thanks!", "abc-12345678"); "" } catch (e: ApiException) { e.message })
        c.reply(9001, "Thanks!", "abc-12345678")
        assertEquals(listOf("abc-12345678", "abc-12345678"), t.requests.map { it.headers["Idempotency-Key"] })
    }
}
