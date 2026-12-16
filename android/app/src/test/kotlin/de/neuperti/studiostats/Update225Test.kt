package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import org.junit.Assert.*
import org.junit.Test

/** Version 2.25: matching a tapped post to its server post (Post detail). */
class Update225Test {
    private fun ap(id: Long, pf: String, url: String?, title: String?, at: String?) = ApiPost(id = id, platform = pf, url = url, title = title, publishedAt = at)

    private val posts = listOf(
        ap(1, "youtube", "https://www.youtube.com/watch?v=AbC_123xyz", "Der digitale Euro einfach erklärt", "2026-12-10T08:00:00Z"),
        ap(2, "instagram", "https://www.instagram.com/reel/DgvE1TChNRo/", "AfD: 15 % der Tweets", "2026-12-09T17:00:00Z"),
        ap(3, "linkedin", "https://www.linkedin.com/feed/update/urn:li:activity:1/", "Warum Firmen KI wie Magie verkaufen 🪄\n\nKleiner Test", "2026-12-08T09:00:00Z"),
        ap(4, "linkedin", null, "Ganz was anderes", "2026-12-12T09:00:00Z"),
        ap(5, "youtube", null, "Another video", "2026-12-11T23:30:00Z"),     // 00:30 Berlin on the 12th
    )

    @Test fun youtubeUrlFormsMatchEachOther() {
        listOf("https://youtu.be/AbC_123xyz", "youtube.com/watch?v=AbC_123xyz&t=5", "https://m.youtube.com/shorts/AbC_123xyz", "HTTPS://YouTube.com/live/AbC_123xyz/")
            .forEach { assertEquals(it, 1L, matchServerPost("youtube", it, null, null, posts)?.id) }
        assertNull(matchServerPost("youtube", "https://youtu.be/other", null, null, posts))
    }

    @Test fun instagramReelAndPostShortcode() {
        assertEquals(2L, matchServerPost("instagram", "https://instagram.com/reel/DgvE1TChNRo", null, null, posts)?.id)
        assertEquals(2L, matchServerPost("instagram", "https://www.instagram.com/p/DgvE1TChNRo/?igsh=x", null, null, posts)?.id)
    }

    @Test fun otherUrlsIgnoreWwwSlashAndHostCase() {
        assertEquals(3L, matchServerPost("linkedin", "https://LinkedIn.com/feed/update/urn:li:activity:1", null, null, posts)?.id)
        assertEquals("example.test/a/b", postUrlKey("http://www.Example.test/a/b/"))
        assertNull(postUrlKey("  "))
    }

    @Test fun titlePrefixOnSameBerlinDay() {
        // plan title is shorter than the server title (emoji and rest of caption), same day
        assertEquals(3L, matchServerPost("linkedin", null, "Warum Firmen KI wie Magie verkaufen", "2026-12-08", posts)?.id)
        // other way round: the plan title is longer than the server title
        assertEquals(1L, matchServerPost("youtube", null, "Der digitale Euro einfach erklärt: die ganze Eurozone", "2026-12-10", posts)?.id)
        assertEquals(3L, matchServerPost("linkedin", null, "warum firmen ki wie magie verkaufen 🪄 kleiner test und mehr", "2026-12-08", posts)?.id)
        // right title, wrong day, two posts that platform on other days: no match
        assertNull(matchServerPost("linkedin", null, "Warum Firmen KI wie Magie verkaufen", "2026-12-09", posts))
    }

    @Test fun singlePostThatDayFallback() {
        assertEquals(4L, matchServerPost("linkedin", null, "Completely different title", "2026-12-12", posts)?.id)
        // UTC day is the 11th, Berlin day is the 12th
        assertEquals(5L, matchServerPost("youtube", null, "Whatever", "2026-12-12", posts)?.id)
        val two = posts + ap(6, "linkedin", null, "Second", "2026-12-12T15:00:00Z")
        assertNull(matchServerPost("linkedin", null, "Completely different title", "2026-12-12", two))
        assertEquals(6L, matchServerPost("linkedin", null, "Second post", "2026-12-12", two)?.id)
    }

    @Test fun noMatch() {
        assertNull(matchServerPost("youtube", null, "Der digitale Euro einfach erklärt", null, posts))
        assertNull(matchServerPost("mastodon", null, "Der digitale Euro einfach erklärt", "2026-12-10", posts))
        assertNull(matchServerPost("youtube", "https://youtu.be/nope", "x", "2026-12-01", emptyList()))
    }

    @Test fun refSurvivesSerialization() {
        val r = Post(platform = "youtube", title = "T", url = "https://youtu.be/x", views = 12.0, likes = 3.0, avgWatch = "0:23").toRef()
        assertEquals(r, decodePostRef(r.encode()))
        assertNull(decodePostRef("garbage"))
        assertEquals("2026-12-14", berlinDay("2026-12-14"))
        assertEquals("2026-12-12", berlinDay("2026-12-11T23:30:00Z"))
    }
}
