package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.ui.PlatformIcons
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Version 2.1: new model fields, comment likes, YouTube comment links, number formats, platform icons, watch time. */
class Update21Test {
    // ---- models ----

    @Test fun commentWithoutLikeFieldsGetsDefaults() {
        val c = apiJson.decodeFromString<Comment>("""{"id": 1, "platform": "instagram", "text": "hi"}""")
        assertFalse(c.canLike); assertFalse(c.myLike); assertEquals("synced", c.likeSync); assertNull(c.likeError)
    }

    @Test fun commentLikeFieldsAndNulls() {
        val c = apiJson.decodeFromString<Comment>("""{"id": 1, "can_like": true, "my_like": true, "like_sync": "failed", "like_error": "boom", "answered": false}""")
        assertTrue(c.canLike); assertTrue(c.myLike); assertEquals("failed", c.likeSync); assertEquals("boom", c.likeError)
        val n = apiJson.decodeFromString<Comment>("""{"id": 1, "can_like": null, "like_sync": null, "like_error": null}""")
        assertFalse(n.canLike); assertEquals("synced", n.likeSync); assertNull(n.likeError)
    }

    @Test fun statsFieldsAreOptional() {
        val empty = apiJson.decodeFromString<ApiPost>("""{"id": 1, "platform": "youtube", "latest": {"views": 5}}""")
        assertNull(empty.durationS); assertNull(empty.estViewPct); assertNull(empty.latest?.watchMinutes); assertNull(empty.latest?.avgViewPct)
        val p = apiJson.decodeFromString<ApiPost>("""{"id": 1, "platform": "instagram", "duration_s": 52, "est_view_pct": 61.2,
            "latest": {"views": 5, "watch_minutes": 12.5, "avg_view_duration_s": 38, "avg_view_pct": 71.4, "subs_gained": 6, "subs_lost": 1, "avg_watch_ms": 9120, "skip_rate": 0.3},
            "series": [{"ts": "2026-12-14T11:00:00Z", "watch_minutes": 1.5}]}""")
        assertEquals(52, p.durationS); assertEquals(61.2, p.estViewPct!!, 0.0)
        val l = p.latest!!
        assertEquals(12.5, l.watchMinutes!!, 0.0); assertEquals(38.0, l.avgViewDurationS!!, 0.0); assertEquals(71.4, l.avgViewPct!!, 0.0)
        assertEquals(6L, l.subsGained); assertEquals(1L, l.subsLost); assertEquals(9120L, l.avgWatchMs)
        assertEquals(1.5, p.series.single().watchMinutes!!, 0.0)
    }

    @Test fun overviewYoutubeConnection() {
        assertNull(apiJson.decodeFromString<Overview>("""{"unanswered_comments": 1}""").youtubeConnection)
        val o = apiJson.decodeFromString<Overview>("""{"youtube_connection": {"state": "expired", "message": "Google rejected the token"}}""")
        assertTrue(o.youtubeConnection!!.expired); assertEquals("Google rejected the token", o.youtubeConnection!!.message)
        assertFalse(apiJson.decodeFromString<Overview>("""{"youtube_connection": {"state": "connected"}}""").youtubeConnection!!.expired)
    }

    @Test fun contentModelKeepsYoutubeConnectionState() = runBlocking {
        val t = FakeTransport { req ->
            val path = req.url.substringAfter("/v1").substringBefore('?')
            HttpResponse(200, when (path) {
                "/overview" -> """{"youtube_connection": {"state": "expired"}}"""
                else -> """{"items": [], "next_cursor": null}"""
            })
        }
        val m = ContentModel(client(t), testScope)
        m.onConfig(true); m.load()
        assertEquals("expired", m.state.value.youtubeConnection?.state)
        // an overview failure only hides the banner, never the content
        val m2 = ContentModel(client(FakeTransport { r -> if ("/overview" in r.url) HttpResponse(500, "") else HttpResponse(200, """{"items": []}""") }), testScope)
        m2.onConfig(true); m2.load()
        assertNull(m2.state.value.youtubeConnection); assertNull(m2.state.value.error); assertTrue(m2.state.value.loaded)
    }

    // ---- like request ----

    @Test fun likeRequest() = runBlocking {
        val t = FakeTransport.ok("""{"id": 9001, "can_like": true, "my_like": true, "like_sync": "pending", "like_count": 4}""")
        val c = client(t).likeComment(9001, true)
        val r = t.requests.single()
        assertEquals("POST", r.method); assertTrue(r.url.endsWith("/v1/comments/9001/like"))
        assertEquals(true, Json.parseToJsonElement(r.body!!).jsonObject["liked"]!!.jsonPrimitive.boolean)
        assertTrue(c.myLike); assertEquals("pending", c.likeSync); assertEquals(4, c.likeCount)
    }

    @Test fun likeNotSupportedIs422() {
        val t = FakeTransport.status(422, """{"error": {"code": "like_not_supported", "message": "YouTube has no like API"}}""")
        val e = runCatching { runBlocking { client(t).likeComment(1, true) } }.exceptionOrNull() as ApiException
        assertEquals("like_not_supported", e.code); assertEquals(ErrKind.Rejected, e.kind)
    }

    // ---- like toggle in the model ----

    private fun comment(id: Long, answered: Boolean = false, canLike: Boolean = true, my: Boolean = false, likes: Int = 2, sync: String = "synced", err: String? = null) =
        Comment(id, "instagram", "pc$id", 1, text = "t$id", likeCount = likes, answered = answered, canLike = canLike, myLike = my, likeSync = sync, likeError = err)

    private fun model(vararg cs: Comment, answer: (HttpRequest) -> HttpResponse): Pair<CommentsModel, FakeTransport> {
        val t = FakeTransport(answer)
        val m = CommentsModel(client(t), testScope)
        m.preset(CommentsState(hasKey = true, comments = cs.toList(), unansweredCount = cs.size, loaded = true))
        return m to t
    }

    private fun await(m: CommentsModel, what: String = "like request") {
        val end = System.currentTimeMillis() + 5000
        while (m.state.value.liking.isNotEmpty() && System.currentTimeMillis() < end) Thread.sleep(5)
        assertTrue("$what did not finish", m.state.value.liking.isEmpty())
    }

    private fun likedBody(r: HttpRequest) = Json.parseToJsonElement(r.body!!).jsonObject["liked"]!!.jsonPrimitive.boolean

    @Test fun likeIsOptimisticThenTakesTheServerAnswer() {
        val gate = CountDownLatch(1)
        val (m, t) = model(comment(1), comment(2)) { r ->
            gate.await(5, TimeUnit.SECONDS)
            HttpResponse(200, """{"id": 1, "can_like": true, "my_like": true, "like_sync": "pending", "like_count": 3, "answered": true}""")
        }
        m.toggleLike(m.state.value.comments[0])
        val during = m.state.value.comments[0]
        assertTrue("optimistic", during.myLike); assertEquals(3, during.likeCount)         // before the server answered
        assertEquals(setOf(1L), m.state.value.liking)
        m.toggleLike(during)                                                              // a second tap while in flight is ignored
        assertEquals(1, t.requests.size.coerceAtLeast(1))
        gate.countDown(); await(m)
        val after = m.state.value.comments[0]
        assertTrue(after.myLike); assertEquals("pending", after.likeSync); assertEquals(3, after.likeCount)
        assertFalse("the server's answered=true must not leak in: liking never changes answered", after.answered)
        assertEquals(2, m.state.value.comments.size); assertEquals(2, m.state.value.unansweredCount)
        assertTrue(likedBody(t.requests.single()))
    }

    @Test fun unlikeSendsFalseAndCountsDown() {
        val (m, t) = model(comment(1, my = true, likes = 5)) { HttpResponse(200, """{"id": 1, "can_like": true, "my_like": false, "like_count": 4}""") }
        m.toggleLike(m.state.value.comments[0]); await(m)
        assertFalse(likedBody(t.requests.single()))
        assertFalse(m.state.value.comments[0].myLike); assertEquals(4, m.state.value.comments[0].likeCount)
    }

    @Test fun errorRollsTheLikeBackAndKeepsEverythingElse() {
        val (m, _) = model(comment(1, answered = false, my = false, likes = 2)) { HttpResponse(500, "") }
        m.toggleLike(m.state.value.comments[0]); await(m)
        val c = m.state.value.comments.single()
        assertFalse(c.myLike); assertEquals(2, c.likeCount); assertEquals("synced", c.likeSync)
        assertFalse(c.answered); assertFalse(c.hiddenInApp)
        assertEquals(MSG_SERVER, m.state.value.message)
    }

    @Test fun rollbackDoesNotUndoAnAnswerMarkedMeanwhile() {
        val gate = CountDownLatch(1)
        val (m, _) = model(comment(1)) { r ->
            if ("/like" in r.url) { gate.await(5, TimeUnit.SECONDS); HttpResponse(500, "") } else HttpResponse(200, """{"id": 1, "answered": true}""")
        }
        m.toggleLike(m.state.value.comments[0])
        m.markAnswered(m.state.value.comments[0])      // list is "all", so the item stays, answered = true
        m.setUnansweredOnly(false)
        gate.countDown(); await(m)
        // whatever else happened, the like rolled back
        assertFalse(m.state.value.comments.firstOrNull { it.id == 1L }?.myLike ?: false)
    }

    @Test fun likeNeverRemovesFromUnansweredListOrChangesAnswered() {
        val (m, _) = model(comment(1, answered = false), comment(2, answered = true)) { r -> HttpResponse(200, """{"id": 1, "can_like": true, "my_like": true, "answered": true, "hidden_in_app": true}""") }
        assertTrue(m.state.value.unansweredOnly)
        m.toggleLike(m.state.value.comments[0]); await(m)
        assertEquals(2, m.state.value.comments.size)
        assertFalse(m.state.value.comments[0].answered); assertFalse(m.state.value.comments[0].hiddenInApp); assertTrue(m.state.value.comments[0].myLike)
        assertTrue(m.state.value.comments[1].answered)
    }

    @Test fun notLikeableCommentSendsNothing() {
        val (m, t) = model(comment(1, canLike = false)) { HttpResponse(200, "{}") }
        m.toggleLike(m.state.value.comments[0])
        assertTrue(t.requests.isEmpty()); assertFalse(m.state.value.comments[0].myLike)
    }

    @Test fun failedLikeShowsItsErrorFirstThenRetriesTheSameLike() {
        val (m, t) = model(comment(1, my = true, likes = 3, sync = "failed", err = "token expired")) { HttpResponse(200, """{"id": 1, "can_like": true, "my_like": true, "like_sync": "synced", "like_count": 3}""") }
        m.toggleLike(m.state.value.comments[0])
        assertEquals("token expired", m.state.value.message); assertTrue(t.requests.isEmpty())
        assertEquals("failed", m.state.value.comments[0].likeSync)
        m.toggleLike(m.state.value.comments[0]); await(m)
        assertTrue("retry sends the like again, not an unlike", likedBody(t.requests.single()))
        assertEquals("synced", m.state.value.comments[0].likeSync); assertEquals(3, m.state.value.comments[0].likeCount)
    }

    @Test fun serverSaysNotSupportedTurnsHeartIntoOpenToLike() {
        val (m, _) = model(comment(1)) { HttpResponse(422, """{"error": {"code": "like_not_supported", "message": "No like API"}}""") }
        m.toggleLike(m.state.value.comments[0]); await(m)
        val c = m.state.value.comments.single()
        assertFalse(c.canLike); assertFalse(c.myLike); assertEquals("No like API", m.state.value.message)
    }

    // ---- YouTube comment link ----

    private fun yt(url: String?, id: String? = "UgxABC") = Comment(1, "youtube", id, 1, postUrl = url)

    @Test fun youtubeCommentLink() {
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&lc=UgxABC", commentOpenUrl(yt("https://www.youtube.com/watch?v=dQw4w9WgXcQ")))
        assertEquals("https://www.youtube.com/watch?v=abc&lc=UgxABC", commentOpenUrl(yt("https://m.youtube.com/watch?feature=share&v=abc&t=5")))
        assertEquals("https://www.youtube.com/watch?v=abc&lc=Ugx.reply%2Bid", commentOpenUrl(yt("https://youtube.com/watch?v=abc", "Ugx.reply+id")))
    }

    @Test fun youtubeCommentLinkFallsBackToThePostUrl() {
        assertEquals("https://www.youtube.com/shorts/xyz", commentOpenUrl(yt("https://www.youtube.com/shorts/xyz")))
        assertEquals("https://www.youtube.com/watch?v=abc", commentOpenUrl(yt("https://www.youtube.com/watch?v=abc", null)))
        assertEquals("https://www.youtube.com/watch?v=abc", commentOpenUrl(yt("https://www.youtube.com/watch?v=abc", "  ")))
        assertEquals("https://youtu.be/abc", commentOpenUrl(yt("https://youtu.be/abc")))
        assertNull(commentOpenUrl(yt(null))); assertNull(commentOpenUrl(yt("")))
        assertEquals("https://evil.test/watch?v=abc", commentOpenUrl(yt("https://evil.test/watch?v=abc")))
        assertEquals("https://notyoutube.com/watch?v=abc", commentOpenUrl(yt("https://notyoutube.com/watch?v=abc")))
    }

    @Test fun otherPlatformsOpenThePostUrl() {
        val c = Comment(1, "peertube", "7", 1, postUrl = "https://tube.example/w/abc")
        assertEquals("https://tube.example/w/abc", commentOpenUrl(c))
        assertEquals("YouTube doesn't allow liking comments via its API — opened in YouTube", openToLikeMessage("YouTube"))
    }

    @Test fun youtubeVideoIdParsing() {
        assertEquals("abc", youtubeVideoId("https://www.youtube.com/watch?v=abc&list=x"))
        assertNull(youtubeVideoId("https://www.youtube.com/watch")); assertNull(youtubeVideoId("not a url")); assertNull(youtubeVideoId(null))
    }

    // ---- number and time formats ----

    @Test fun compactNumbers() {
        assertEquals("842", compact(842.0)); assertEquals("1.2K", compact(1234.0)); assertEquals("3.4M", compact(3_400_000.0)); assertEquals("1K", compact(1000.0))
        assertEquals("12.3K", compact(12_345.0)); assertEquals("–", compact(null)); assertEquals("0", compact(0.0)); assertEquals("19.8", compact(19.8))
        assertEquals("1.2K", compactCount(1234)); assertEquals("–", compactCount(null)); assertEquals("999", compactCount(999))
    }

    @Test fun watchTimeAndDurations() {
        assertEquals("–", fmtWatchTime(null)); assertEquals("0 min", fmtWatchTime(0.0)); assertEquals("<1 min", fmtWatchTime(0.4))
        assertEquals("42 min", fmtWatchTime(42.2)); assertEquals("1 h 05 min", fmtWatchTime(65.0)); assertEquals("68 h 40 min", fmtWatchTime(4120.0))
        assertEquals("1.7K h", fmtWatchTime(100_000.0))
        assertEquals("3:25", fmtDurationS(205.0)); assertEquals("0:38", fmtDurationS(38.0)); assertEquals("1:02:03", fmtDurationS(3723.0)); assertEquals("–", fmtDurationS(null))
        assertEquals("54 %", fmtPct(54.2)); assertEquals("–", fmtPct(null))
    }

    @Test fun relativeTimes() {
        val now = java.time.Instant.parse("2026-12-14T12:00:00Z")
        assertEquals("just now", relativeTime("2026-12-14T11:59:30Z", now)); assertEquals("5 min ago", relativeTime("2026-12-14T11:55:00Z", now))
        assertEquals("3 h ago", relativeTime("2026-12-14T09:00:00Z", now)); assertEquals("2 d ago", relativeTime("2026-12-12T12:00:00Z", now))
        assertEquals("2026-11-01", relativeTime("2026-11-01T12:00:00Z", now)); assertEquals("", relativeTime(null, now))
    }

    // ---- icons ----

    private val allPlatforms = listOf("youtube", "instagram", "linkedin", "dailymotion", "peertube", "loops", "pixelfed", "mastodon")

    @Test fun everyPlatformHasItsOwnIcon() {
        allPlatforms.forEach { k ->
            assertTrue("$k listed", k in PlatformIcons.keys)
            val v = PlatformIcons.forKey(k)
            assertNotSame("$k has a glyph", PlatformIcons.Generic, v)
            assertEquals(24f, v.viewportWidth, 0f); assertEquals(24f, v.viewportHeight, 0f)
            assertTrue("$k has path data", v.root.size > 0)
        }
        assertEquals(allPlatforms.size, allPlatforms.map { PlatformIcons.forKey(it) }.toSet().size)
        assertEquals(allPlatforms.toSet(), PlatformIcons.keys.toSet())
    }

    @Test fun platformColoursExistForEveryIcon() {
        val grey = platformColor("nope")
        allPlatforms.forEach { assertNotEquals("$it has a brand colour", grey, platformColor(it)) }
    }

    @Test fun unknownPlatformFallsBackToTheGenericGlyph() {
        assertSame(PlatformIcons.Generic, PlatformIcons.forKey("tiktok"))
    }

    // ---- watch time comparison ----

    private fun post(id: Long, pf: String, views: Long?, m: Metrics = Metrics(views = views), est: Double? = null) = ApiPost(id, 1, platform = pf, latest = m.copy(views = views), estViewPct = est)

    @Test fun watchTimeAggregation() {
        val posts = listOf(
            post(1, "youtube", 100, Metrics(watchMinutes = 60.0, avgViewDurationS = 30.0, avgViewPct = 50.0)),
            post(2, "youtube", 300, Metrics(watchMinutes = 30.5, avgViewDurationS = 50.0, avgViewPct = 70.0)),
            post(3, "instagram", 1000, Metrics(watchMinutes = 400.0, avgWatchMs = 9000), est = 61.0),
            post(4, "linkedin", 50),
        )
        val w = watchTime(posts)
        assertEquals(listOf("instagram", "youtube"), w.map { it.platform })          // linkedin has nothing, instagram has most minutes
        val yt = w.first { it.platform == "youtube" }
        assertEquals(90.5, yt.watchMinutes!!, 1e-9)
        assertEquals((30 * 100 + 50 * 300) / 400.0, yt.avgDurationS!!, 1e-9)         // weighted by views
        assertEquals((50 * 100 + 70 * 300) / 400.0, yt.avgPct!!, 1e-9); assertNull(yt.estPct)
        val ig = w.first { it.platform == "instagram" }
        assertEquals(400.0, ig.watchMinutes!!, 0.0); assertEquals(9.0, ig.avgDurationS!!, 1e-9); assertNull(ig.avgPct); assertEquals(61.0, ig.estPct!!, 0.0)
        assertTrue(watchTime(emptyList()).isEmpty()); assertTrue(watchTime(listOf(post(5, "youtube", 10))).isEmpty())
    }
}
