package de.neuperti.studiostats

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ModelsTest {
    @get:Rule val tmp = TemporaryFolder()

    // ---- encrypted key ----

    private val scopes = mutableListOf<kotlinx.coroutines.Job>()
    private fun settings(cipher: SecretCipher = testCipher(), file: File = File(tmp.root, "s.preferences_pb")): ApiSettings {
        val job = kotlinx.coroutines.SupervisorJob().also { scopes += it }
        return ApiSettings(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }, cipher)
    }

    @Test fun keyIsStoredEncryptedAndRoundTrips() = runBlocking {
        val cipher = testCipher()
        val file = File(tmp.root, "s.preferences_pb")
        val s = settings(cipher, file)
        assertNull(s.apiKey()); assertFalse(s.hasKey.first()); assertEquals(DEFAULT_SERVER, s.serverUrl.first())
        s.save("https://my.server/", KEY)
        assertEquals(KEY, s.apiKey()); assertTrue(s.hasKey.first()); assertEquals("https://my.server", s.serverUrl.first())
        assertEquals(ApiConfig("https://my.server", KEY), s.config())
        val raw = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse("plain key on disk", KEY in raw); assertFalse(KEY.toByteArray().let { b -> String(b) in raw })
        // saving without a key keeps the old one
        s.save("https://other.server", null)
        assertEquals(KEY, s.apiKey()); assertEquals("https://other.server", s.serverUrl.first())
        s.clearKey(); assertNull(s.apiKey()); assertFalse(s.hasKey.first())
    }

    @Test fun undecryptableKeyCountsAsMissing() = runBlocking {
        val file = File(tmp.root, "s.preferences_pb")
        settings(testCipher(), file).save(DEFAULT_SERVER, KEY)
        scopes.forEach { it.cancel() }; Thread.sleep(200)
        // new store over the same file with a different keystore key (e.g. after a restore on a new phone)
        assertNull(settings(testCipher(), file).apiKey())
    }

    @Test fun encryptionIsRandomised() {
        val c = testCipher()
        val a = c.encrypt("abc".toByteArray()); val b = c.encrypt("abc".toByteArray())
        assertFalse(a.contentEquals(b)); assertEquals("abc", String(c.decrypt(a)))
    }

    // ---- comments ----

    private fun commentsModel(t: FakeTransport) = CommentsModel(client(t), testScope, pollMs = 10, newKey = run { var n = 0; { "key-${++n}-0000000" } })

    @Test fun replyDraftKeepsItsKeyAcrossRetriesAndNewSheetGetsNewKey() = runBlocking {
        var n = 0
        val t = FakeTransport { if (n++ == 0) throw IOException("x") else HttpResponse(201, fixture("reply_created.json")) }
        val m = commentsModel(t)
        val c = Comment(id = 9001, platform = "instagram", text = "hi")
        m.openReply(c); m.setReplyText("  Thanks!  ")
        assertFalse(m.send())
        assertEquals("Offline", m.state.value.reply?.error); assertFalse(m.state.value.reply!!.sending)
        assertTrue(m.send())
        assertEquals(listOf("key-1-0000000", "key-1-0000000"), t.requests.map { it.headers["Idempotency-Key"] })
        assertNull(m.state.value.reply); assertEquals("queued", m.state.value.outbox[9001]?.status)
        m.openReply(c)
        assertEquals("key-2-0000000", m.state.value.reply?.key)
    }

    @Test fun emptyOrTooLongReplyIsNotSent() = runBlocking {
        val t = FakeTransport.ok(fixture("reply_created.json"))
        val m = commentsModel(t)
        m.openReply(Comment(id = 1)); assertFalse(m.send())
        m.setReplyText("x".repeat(MAX_REPLY + 1)); assertFalse(m.send())
        assertTrue(t.requests.isEmpty())
    }

    @Test fun loadFillsCommentsCountAndOutbox() = runBlocking {
        val t = FakeTransport.routes("GET /comments" to fixture("comments_list.json"), "GET /overview" to fixture("overview.json"), "GET /outbox" to fixture("outbox_list.json"))
        val m = commentsModel(t)
        m.onConfigNoRefresh(true)
        m.load()
        val s = m.state.value
        assertEquals(2, s.comments.size); assertEquals(7, s.unansweredCount); assertEquals(listOf("instagram", "youtube"), s.platforms)
        assertEquals("sending", s.outbox[9100]?.status); assertEquals("failed", s.outbox[9001]?.status)
        m.setPlatform("youtube"); assertEquals(listOf(9100L), m.state.value.visible.map { it.id })
    }

    @Test fun markAnsweredRemovesOptimisticallyAndRollsBackOnError() = runBlocking {
        val list = fixture("comments_list.json")
        var fail = false
        val t = FakeTransport { r ->
            when {
                r.url.contains("/mark") -> if (fail) HttpResponse(500, "") else HttpResponse(200, fixture("comment_marked.json"))
                r.url.contains("/comments") -> HttpResponse(200, list)
                r.url.contains("/overview") -> HttpResponse(200, fixture("overview.json"))
                else -> HttpResponse(200, """{"items":[]}""")
            }
        }
        val m = commentsModel(t); m.onConfigNoRefresh(true); m.load()
        val first = m.state.value.comments[0]
        m.markAnswered(first)
        assertEquals(listOf(9100L), m.state.value.comments.map { it.id }); assertEquals(6, m.state.value.unansweredCount)
        await { t.requests.any { it.url.endsWith("/comments/9001/mark") } }
        Thread.sleep(200)   // let the first (successful) call finish
        fail = true
        m.hide(m.state.value.comments[0])
        assertTrue(m.state.value.comments.isEmpty())
        await { m.state.value.message == "Server error" }
        assertEquals(listOf(9100L), m.state.value.comments.map { it.id })   // rolled back
        assertEquals(6, m.state.value.unansweredCount)
    }

    // ---- ideas ----

    private fun ideas(t: FakeTransport, cache: IdeasCache = IdeasCache(File(tmp.root, "ideas.json"))) = IdeasModel(client(t), cache, testScope).also { it.onConfigNoRefresh(true) }

    @Test fun ideasSyncCachesAndIncrementalDropsDeleted() = runBlocking {
        val cache = IdeasCache(File(tmp.root, "ideas.json"))
        val full = fixture("ideas_list.json").let { apiJson.decodeFromString<Page<Idea>>(it) }.let { p -> """{"items":[${apiJson.encodeToString(Idea.serializer(), p.items[0])}],"next_cursor":null,"server_time":"2026-12-14T12:00:00.123Z"}""" }
        val m = ideas(FakeTransport.ok(full), cache)
        m.sync()
        assertEquals(listOf(4L), m.state.value.items.map { it.id })
        // cached: a new model shows it at once, without any request
        val t2 = FakeTransport.ok(fixture("ideas_list.json"))
        val m2 = IdeasModel(client(t2), cache, testScope)
        assertEquals(listOf(4L), m2.state.value.items.map { it.id }); assertTrue(t2.requests.isEmpty())
        m2.onConfigNoRefresh(true); m2.sync()
        assertTrue("incremental since", "since=2026-12-14T12%3A00%3A00.123Z" in t2.requests.single().url)
        assertEquals(listOf(4L), m2.state.value.items.map { it.id })   // idea 3 is soft-deleted and was never shown
        val dropped = listOf(Idea(4, "x")).applySync(listOf(Idea(4, "x", deletedAt = "2026-12-14T00:00:00Z"), Idea(5, "new", updatedAt = "2026-12-14T01:00:00Z")))
        assertEquals(listOf(5L), dropped.map { it.id })
    }

    @Test fun saveFailureRollsBackAndKeepsEditorOpen() = runBlocking {
        val m = ideas(FakeTransport.offline())
        assertFalse(m.saveNow(null, IdeaDraft("New one")))
        assertTrue(m.state.value.items.isEmpty()); assertEquals("Offline", m.state.value.message); assertFalse(m.state.value.saving)
    }

    @Test fun createAndPatchReplaceWithServerCopyAndRefresh() = runBlocking {
        var renamed = false
        val t = FakeTransport { r ->
            when (r.method) {
                "POST" -> HttpResponse(201, fixture("idea.json"))
                "PATCH" -> { renamed = true; HttpResponse(200, fixture("idea.json").replace("Lightroom vs. Capture One speed test", "Renamed")) }
                else -> HttpResponse(200, fixture("ideas_list.json").let { if (renamed) it.replace("Lightroom vs. Capture One speed test", "Renamed") else it })
            }
        }
        val m = ideas(t)
        assertTrue(m.saveNow(null, IdeaDraft("Lightroom vs. Capture One speed test")))
        assertEquals(listOf(4L), m.state.value.items.map { it.id }); assertEquals("GET", t.requests.last().method)   // refreshed after save
        assertTrue(m.saveNow(4, IdeaDraft("Renamed")))
        assertEquals("Renamed", m.state.value.items.single().title)
    }

    @Test fun deleteWithUndoOnlyCallsServerOnCommit() = runBlocking {
        val t = FakeTransport.ok(fixture("idea.json"))
        val m = ideas(t)
        m.preset(m.state.value.copy(items = listOf(Idea(4, "x"), Idea(5, "y"))))
        m.hide(4); assertEquals(listOf(5L), m.state.value.visible.map { it.id })
        m.undoDelete(4); assertEquals(2, m.state.value.visible.size); assertTrue(t.requests.isEmpty())
        m.hide(4); m.commitDelete(4)
        await { m.state.value.items.size == 1 }
        assertEquals("DELETE", t.requests.single().method); assertEquals(listOf(5L), m.state.value.items.map { it.id })
    }

    @Test fun filterAndSearch() {
        val s = IdeasState(items = listOf(Idea(1, "Presets", tags = listOf("video"), board = "pinned"), Idea(2, "Tripods", niche = "gear", titleEn = "Stands")))
        assertEquals(listOf(1L), s.copy(section = IdeaSection.Pinned).visible.map { it.id }); assertEquals(listOf(2L), s.copy(query = "GEAR").visible.map { it.id })
        assertEquals(listOf(1L), s.copy(query = "vid").visible.map { it.id }); assertEquals(listOf(2L), s.copy(query = "stand").visible.map { it.id })
        assertEquals(1, s.count(IdeaSection.Backlog)); assertEquals(2, s.count(null))
    }

    @Test fun ideaSectionsFollowTheDashboard() {
        val prev = "2026-12-14T08:00:00Z"
        val pinned = Idea(1, "a", board = "pinned", suggested = true, pinOrder = 2)
        val pinned2 = Idea(6, "f", board = "pinned", pinOrder = 1)
        val new = Idea(2, "b", suggested = true, addedAt = "2026-12-14T09:00:00Z")
        val old = Idea(3, "c", suggested = true, addedAt = "2026-12-13T09:00:00Z")
        val backlogged = Idea(4, "d", suggested = true, board = "backlogged", addedAt = "2026-12-14T09:30:00Z")
        val gone = Idea(5, "e", board = "discarded")
        assertEquals(listOf(IdeaSection.Pinned, IdeaSection.New, IdeaSection.Backlog, IdeaSection.Backlog, IdeaSection.Archive),
            listOf(pinned, new, old, backlogged, gone).map { it.section(prev) })
        val g = IdeasState(items = listOf(old, gone, new, pinned, backlogged, pinned2), prevSeen = prev).grouped
        assertEquals(listOf(IdeaSection.Pinned, IdeaSection.New, IdeaSection.Backlog, IdeaSection.Archive), g.map { it.first })
        assertEquals(listOf(6L, 1L), g[0].second.map { it.id }); assertEquals(listOf(4L, 3L), g[2].second.map { it.id })
    }

    @Test fun ideasMultiSelectSendsOneBoardRequest() = runBlocking {
        val t = FakeTransport { r -> if (r.url.contains("/ideas/board")) HttpResponse(200, "{}") else HttpResponse(200, """{"items":[],"next_cursor":null}""") }
        val m = ideas(t)
        m.preset(IdeasState(hasKey = true, loaded = true, items = listOf(Idea(1, "a"), Idea(2, "b"), Idea(3, "c", board = "pinned", pinOrder = 4))))
        m.toggleSelect(1); m.toggleSelect(2); m.toggleSelect(2); m.toggleSelect(3)
        assertEquals(setOf(1L, 3L), m.state.value.selection)
        m.boardSelected("pin")
        assertTrue(m.state.value.selection.isEmpty())
        assertEquals(listOf("pinned", "none", "pinned"), m.state.value.items.map { it.board })
        assertEquals(listOf(5, null, 4), m.state.value.items.map { it.pinOrder })   // newly pinned goes last, already pinned keeps its place
        await { t.requests.any { it.url.endsWith("/ideas/board") } }
        assertEquals(1, t.requests.count { it.url.endsWith("/ideas/board") })
    }

    @Test fun ideasSelectAllTakesTheListOnScreen() {
        val m = ideas(FakeTransport.offline())
        m.preset(IdeasState(hasKey = true, loaded = true, items = listOf(Idea(1, "a"), Idea(2, "b", board = "discarded"), Idea(3, "c", board = "pinned", pinOrder = 1))))
        m.setSection(IdeaSection.Pinned); m.selectAll()
        assertEquals(setOf(3L), m.state.value.selection)
        m.exitSelection(); m.setSection(null); m.selectAll()
        assertEquals(setOf(1L, 2L, 3L), m.state.value.selection)
    }

    @Test fun commentsMultiSelectMarksEach() = runBlocking {
        val list = fixture("comments_list.json")
        val t = FakeTransport { r ->
            when {
                r.url.contains("/mark") -> HttpResponse(200, fixture("comment_marked.json"))
                r.url.contains("/comments") -> HttpResponse(200, list)
                r.url.contains("/overview") -> HttpResponse(200, fixture("overview.json"))
                else -> HttpResponse(200, """{"items":[]}""")
            }
        }
        val m = commentsModel(t); m.onConfigNoRefresh(true); m.load()
        m.selectAll()
        assertEquals(m.state.value.comments.size, m.state.value.selection.size)
        val n = m.state.value.comments.size
        m.markSelected(answered = true)
        assertTrue(m.state.value.comments.isEmpty()); assertTrue(m.state.value.selection.isEmpty())
        await { t.requests.count { it.url.endsWith("/mark") } == n }
    }

    // ---- content ----

    @Test fun contentLoadsListAndPostsAndFixesGroupings() = runBlocking {
        val t = FakeTransport.routes(
            "GET /content" to fixture("content_list.json"), "GET /posts" to fixture("posts_list.json"),
            "GET /content/12" to fixture("content_detail.json"), "POST /posts/301/link" to fixture("post_detail.json"))
        val m = ContentModel(client(t), testScope); m.onConfigNoRefresh(true)
        m.load()
        assertEquals(8210L, m.state.value.rows.single().views); assertEquals(listOf("instagram"), m.state.value.rows.single().platforms)
        m.openContent(12); m.loadDetail()
        assertEquals(2, m.state.value.detail.data?.posts?.size)
        m.setRange("all")
        await { t.requests.any { it.url.endsWith("/content/12?range=all") } }
        m.unlinkPost(m.state.value.detail.data!!.posts[0])
        await { m.state.value.message == "Post unlinked" && !m.state.value.detail.busy }
        // second load is incremental
        m.load()
        assertTrue(t.requests.filter { it.url.contains("/content?") }.last().url.contains("since="))
    }
}

private fun await(ms: Long = 5000, cond: () -> Boolean) {
    val end = System.currentTimeMillis() + ms
    while (!cond() && System.currentTimeMillis() < end) Thread.sleep(10)
    assertTrue("timed out", cond())
}

// Models launch a refresh when the key appears; these tests drive loading by hand.
private fun CommentsModel.onConfigNoRefresh(k: Boolean) = preset(state.value.copy(hasKey = k))
private fun IdeasModel.onConfigNoRefresh(k: Boolean) = preset(state.value.copy(hasKey = k))
private fun ContentModel.onConfigNoRefresh(k: Boolean) = preset(state.value.copy(hasKey = k))
