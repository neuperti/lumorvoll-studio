package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.vm.*
import java.io.File
import java.time.Instant
import kotlin.math.exp

/** Models wired to an offline client: screenshot tests inject state with preset(), nothing touches the network. */
class TestModels {
    val content = ContentModel(client(FakeTransport.offline()), testScope)
    val comments = CommentsModel(client(FakeTransport.offline()), testScope)
    val ideas = IdeasModel(client(FakeTransport.offline()), IdeasCache(File.createTempFile("ideas", ".json").apply { delete() }), testScope)
    val gigs = GigsModel(client(FakeTransport.offline()), GigsCache(File.createTempFile("gigs", ".json").apply { delete() }), testScope)
    val formats = FormatsModel(client(FakeTransport.offline()), FormatsCache(File.createTempFile("formats", ".json").apply { delete() }), testScope)
}

object Sample {
    val now: Instant = Instant.parse("2026-12-14T12:00:00Z")
    private fun iso(i: Instant) = i.toString().let { if (it.length == 17) it.replace("Z", ":00Z") else it }

    private fun p(id: Long, cid: Long, pf: String, type: String, ageH: Long, views: Long?, likes: Long, comments: Long, title: String) = ApiPost(
        id, cid, "auto", pf, "x$id", "https://example.test/$id", title, type, iso(now.minusSeconds(ageH * 3600)), latest = Metrics(iso(now), views, null, likes, comments, shares = if (pf == "instagram") likes / 12 else null, saves = if (pf == "instagram") likes / 8 else null))

    val items = listOf(
        ContentItem(1, "Why I stopped using presets", kind = "short", postsCount = 3, createdAt = "2026-12-10T09:00:00.000Z"),
        ContentItem(2, "Lightroom vs. Capture One: the full speed test", kind = "long", postsCount = 2, createdAt = "2026-12-05T09:00:00.000Z"),
        ContentItem(3, "5 tips for golden hour portraits", kind = "carousel", postsCount = 3, createdAt = "2026-12-08T09:00:00.000Z"),
        ContentItem(4, "Studio tour 2026", kind = "long", postsCount = 3, createdAt = "2026-11-20T09:00:00.000Z"),
        ContentItem(5, "A quick note on tripods", kind = "text", postsCount = 2, createdAt = "2026-12-12T09:00:00.000Z"),
        ContentItem(6, "Culling 1,000 photos in 10 minutes", kind = "short", postsCount = 1, createdAt = "2026-12-13T09:00:00.000Z"),
    )

    val posts = listOf(
        p(11, 1, "instagram", "reel", 20, 8210, 412, 19, "Why I stopped using presets"),
        p(12, 1, "youtube", "short", 19, 910, 43, 4, "Why I stopped using presets"),
        p(13, 1, "mastodon", "status", 18, null, 17, 2, "Why I stopped using presets"),
        p(21, 2, "youtube", "long", 200, 15400, 880, 96, "Lightroom vs. Capture One"),
        p(22, 2, "linkedin", "text", 190, 1200, 40, 5, "Lightroom vs. Capture One"),
        p(31, 3, "instagram", "carousel", 120, 3120, 301, 22, "5 tips for golden hour portraits"),
        p(32, 3, "linkedin", "carousel", 118, 840, 52, 3, "5 tips for golden hour portraits"),
        p(33, 3, "pixelfed", "carousel", 117, null, 41, 1, "5 tips for golden hour portraits"),
        p(41, 4, "youtube", "long", 600, 22800, 1410, 180, "Studio tour 2026"),
        p(42, 4, "peertube", "video", 590, 410, 12, 0, "Studio tour 2026"),
        p(43, 4, "dailymotion", "video", 590, 95, 3, 0, "Studio tour 2026"),
        p(51, 5, "linkedin", "text", 60, 2100, 120, 14, "A quick note on tripods"),
        p(52, 5, "mastodon", "status", 59, null, 64, 9, "A quick note on tripods"),
        p(61, 6, "instagram", "reel", 30, 1450, 99, 7, "Culling 1,000 photos in 10 minutes"),
    )

    val rows get() = contentRows(items, posts)

    /** 7 days of readings every 4 h, saturating growth. */
    private fun series(ageH: Long, last: Long?, likes: Long, comments: Long): List<Metrics> {
        val n = minOf(ageH / 4, 42).toInt()
        return (n downTo 0).map { k ->
            val t = now.minusSeconds(k * 4L * 3600)
            val age = (ageH - k * 4).coerceAtLeast(0).toDouble()
            val f = 1 - exp(-age / 40.0)
            val g = 1 - exp(-ageH / 40.0)
            Metrics(iso(t), last?.let { (it * f / g).toLong() }, null, (likes * f / g).toLong(), (comments * f / g).toLong())
        }
    }

    /** YouTube Analytics / Instagram watch numbers on the detail posts (the 2.1 fields). */
    private fun withWatch(p: ApiPost): ApiPost = when (p.id) {
        11L -> p.copy(estViewPct = 61.2, latest = p.latest?.copy(watchMinutes = 4120.0, avgWatchMs = 9120, skipRate = 0.31))
        12L -> p.copy(durationS = 52, latest = p.latest?.copy(watchMinutes = 612.5, avgViewDurationS = 38.0, avgViewPct = 71.4, subsGained = 6, subsLost = 1))
        else -> p
    }

    val detail: ContentDetail = run {
        val base = posts.take(3).map { it.copy(series = series(if (it.id == 11L) 168 else 150, it.latest?.views, it.latest?.likes ?: 0, it.latest?.comments ?: 0)) } +
            p(14, 1, "linkedin", "text", 17, 2600, 61, 8, "Why I stopped using presets").let { it.copy(series = series(120, 2600, 61, 8)) }
        ContentDetail(1, "Why I stopped using presets", "why", "short", null, "2026-12-10T09:00:00.000Z", "2026-12-14T11:50:03.411Z", "7d",
            base.map { it.copy(url = "https://example.test/${it.id}") }.map(::withWatch), serverTime = "2026-12-14T12:00:00.123Z")
    }

    private fun c(id: Long, pf: String, name: String, handle: String, ageMin: Long, text: String, post: String, likes: Int,
                  canLike: Boolean = false, myLike: Boolean = false, sync: String = "synced", err: String? = null) = Comment(
        id, pf, "c$id", 11, post, if (pf == "youtube") "https://www.youtube.com/watch?v=dQw4w9WgXcQ" else "https://example.test/p", null, name, handle, false, text,
        iso(now.minusSeconds(ageMin * 60)), likes, canLike = canLike, myLike = myLike, likeSync = sync, likeError = err)

    val comments = listOf(
        c(9001, "instagram", "anna.photo", "anna.photo", 108, "Great tip, which preset did you use before?", "Why I stopped using presets", 3, canLike = true, myLike = true),
        c(9100, "youtube", "Bob", "@bob", 150, "Nice video. I have been shooting with the same two presets for years and this made me rethink the whole thing, especially the part about skin tones and how much a preset can hide.", "Why I stopped using presets", 2),
        c(9101, "youtube", "Chiara Rossi", "@chiara", 400, "Could you do a follow-up on batch editing without presets?", "Lightroom vs. Capture One", 0),
        c(9002, "instagram", "mike_lens", "mike_lens", 60 * 20, "Which lens was that?", "5 tips for golden hour portraits", 1, canLike = true, myLike = true, sync = "pending"),
        c(9003, "mastodon", "Jo", "@jo@photo.social", 60 * 30, "Thanks for sharing", "A quick note on tripods", 1, canLike = true, myLike = true, sync = "failed", err = "Mastodon rejected the like: token expired"),
    )

    private fun outbox(id: Long, cid: Long, text: String, status: String, route: String, err: String? = null) =
        OutboxItem(id, cid, text, status, route, attempts = if (status == "failed") 3 else 1, lastError = err)

    val outbox = mapOf(
        9100L to outbox(56, 9100, "Thanks Bob! Skin tones are exactly where it bit me.", "queued", "worker"),
        9001L to outbox(55, 9001, "Thanks! I used VSCO A6 for years.", "failed", "server", "Graph API error 190: token expired"),
    )

    val ideas = listOf(
        Idea(4, "Lightroom vs. Capture One speed test", "Compare export times on the same 200 raw files.", "inbox", listOf("video", "comparison"), "photography", "claude", score = 7.5, updatedAt = "2026-12-14T08:00:00.000Z"),
        Idea(5, "Preset-free editing workflow", "Walk through a full edit with only basic sliders and masks. Compare with the preset version.", "researching", listOf("video", "workflow", "lightroom"), "photography", "app", score = 8.2, updatedAt = "2026-12-13T08:00:00.000Z"),
        Idea(6, "Why I switched my tripod", null, "planned", listOf("gear"), "gear", "app", updatedAt = "2026-12-12T08:00:00.000Z"),
        Idea(7, "Client story: the 400-photo wedding cull", "Long format; needs permission from the couple first.", "planned", listOf("story", "wedding"), "photography", "app", score = 6.0, updatedAt = "2026-12-11T08:00:00.000Z"),
        Idea(8, "Studio tour 2026", null, "done", emptyList(), "behind the scenes", "app", updatedAt = "2026-12-01T08:00:00.000Z"),
        Idea(9, "Ten-minute portrait lighting course", "Too broad for now.", "dropped", listOf("course"), null, "app", updatedAt = "2026-11-28T08:00:00.000Z"),
    )
}
