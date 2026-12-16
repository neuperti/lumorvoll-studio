package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class UpcomingCheckTest {
    private fun post(platform: String, title: String, at: String) = ApiPost(id = 1, platform = platform, title = title, publishedAt = at)
    private val ig = Upcoming("2026-12-15", "18:05", "instagram", "Ist KI männlich?", "short")
    private val li = Upcoming("2026-12-15", "10:30", "linkedin", "Ist KI männlich?", "short")
    private val pf = Upcoming("2026-12-15", "18:05", "pixelfed", "Ist KI männlich?", "short")

    @Test fun pixelfedAndMastodonMoveTo1740() {
        assertEquals("17:40", pf.effective().time)
        assertEquals("17:40", pf.copy(platform = "mastodon").effective().time)
        assertEquals("18:05", ig.effective().time)
    }

    @Test fun futureIsUnknown() =
        assertEquals(PostCheck.Unknown, ig.check(Instant.parse("2026-12-15T16:00:00Z"), emptyList(), listOf(ig)))

    @Test fun noServerDataIsUnknown() =
        assertEquals(PostCheck.Unknown, ig.check(Instant.parse("2026-12-15T20:00:00Z"), null, listOf(ig)))

    @Test fun confirmedByTitle() =
        assertEquals(PostCheck.Confirmed, ig.check(Instant.parse("2026-12-15T17:30:00Z"),
            listOf(post("instagram", "Ist KI männlich? 🤖 #KI", "2026-12-15T17:05:30Z")), listOf(ig)))

    @Test fun confirmedByCountWhenTitleDiffers() =
        assertEquals(PostCheck.Confirmed, ig.check(Instant.parse("2026-12-15T17:30:00Z"),
            listOf(post("instagram", "Something else entirely", "2026-12-15T17:05:30Z")), listOf(ig)))

    @Test fun pendingThenMissingForPolledPlatform() {
        val other = listOf(post("instagram", "Yesterday's reel", "2026-12-14T17:05:00Z"))
        assertEquals(PostCheck.Pending, ig.check(Instant.parse("2026-12-15T17:40:00Z"), other, listOf(ig)))   // 35 min after 18:05 Berlin
        assertEquals(PostCheck.Missing, ig.check(Instant.parse("2026-12-15T18:10:00Z"), other, listOf(ig)))   // 65 min after
    }

    @Test fun linkedinCheckedWithinTheHour() {
        val old = listOf(post("linkedin", "Older post", "2026-12-01T09:30:00Z"))
        assertEquals(PostCheck.Pending, li.check(Instant.parse("2026-12-15T10:00:00Z"), old, listOf(li)))   // 11:00 Berlin, 30 min after
        assertEquals(PostCheck.Missing, li.check(Instant.parse("2026-12-15T10:31:00Z"), old, listOf(li)))   // 61 min after
    }

    @Test fun pixelfedCheckedFrom1740() =
        assertEquals(PostCheck.Missing, pf.effective().check(Instant.parse("2026-12-15T17:45:00Z"), listOf(post("pixelfed", "Older post", "2026-12-01T16:40:00Z")), listOf(pf)))

    @Test fun placeholderIsNotChecked() {
        val c = Upcoming("2026-12-10", "18:05", "instagram", "Karussell (Platzhalter)", "Karussell (Platzhalter)")
        assertEquals(PostCheck.Unknown, c.check(Instant.parse("2026-12-15T17:00:00Z"), listOf(post("instagram", "x", "2026-12-01T10:00:00Z")), listOf(c)))
    }

    @Test fun platformWithoutAnyServerPostsIsUnknown() {
        val loops = Upcoming("2026-12-13", "18:05", "loops", "Ist der digitale Euro die Zukunft?", "short")
        assertEquals(PostCheck.Unknown, loops.check(Instant.parse("2026-12-15T17:00:00Z"), listOf(post("instagram", "x", "2026-12-13T17:05:00Z")), listOf(loops)))
    }

    @Test fun latePostCountsAsPosted() {
        val loops = Upcoming("2026-12-13", "18:05", "loops", "Ist der digitale Euro die Zukunft?", "short")
        assertEquals(PostCheck.Confirmed, loops.check(Instant.parse("2026-12-15T17:00:00Z"),
            listOf(post("loops", "Ist der digitale Euro die Zukunft? #Euro", "2026-12-14T10:15:00Z")), listOf(loops)))
    }

    @Test fun mastodonBoostConfirmedThroughItsContentItem() {
        val m = Upcoming("2026-12-13", "18:05", "mastodon", "Ist der digitale Euro die Zukunft?", "Boost")
        val posts = listOf(
            ApiPost(1, 7, platform = "pixelfed", title = "Ist der digitale Euro die Zukunft? 💶", publishedAt = "2026-12-13T16:40:00Z"),
            ApiPost(2, 7, platform = "mastodon", title = "Boost: something", type = "boost", publishedAt = "2026-12-14T10:39:00Z"),
        )
        assertEquals(PostCheck.Confirmed, m.check(Instant.parse("2026-12-15T17:00:00Z"), posts, listOf(m)))
    }

    @Test fun mastodonBoostWithInternalNameUsesItsPixelfedRow() {
        val pfRow = Upcoming("2026-12-13", "18:05", "pixelfed", "Ist der digitale Euro die Zukunft?", "short")
        val m = Upcoming("2026-12-13", "18:05", "mastodon", "Digitaler Euro Deep Dive 04", "Boost")
        val posts = listOf(
            ApiPost(1, 7, platform = "pixelfed", title = "Was wäre, wenn …", publishedAt = "2026-12-13T16:40:00Z"),
            ApiPost(2, 7, platform = "mastodon", title = "Was wäre, wenn …", type = "boost", publishedAt = "2026-12-14T10:39:00Z"),
        )
        assertEquals(PostCheck.Confirmed, m.check(Instant.parse("2026-12-15T17:00:00Z"), posts, listOf(pfRow, m)))
    }

    @Test fun mastodonBoostFoundThroughSameDayPostOnAnotherPlatform() {
        val pfRow = Upcoming("2026-12-13", "18:05", "pixelfed", "Ist der digitale Euro die Zukunft?", "short")
        val m = Upcoming("2026-12-13", "18:05", "mastodon", "Digitaler Euro Deep Dive 04", "Boost")
        val posts = listOf(
            ApiPost(1, 23, platform = "youtube", title = "Ist der digitale Euro die Zukunft? 🔮", publishedAt = "2026-12-13T18:00:00Z"),
            ApiPost(2, 23, platform = "pixelfed", title = "Hook A", publishedAt = "2026-12-13T18:43:00Z"),
            ApiPost(3, 24, platform = "pixelfed", title = "Hook B", publishedAt = "2026-12-13T18:44:00Z"),
            ApiPost(4, 23, platform = "mastodon", title = "Hook A", type = "boost", publishedAt = "2026-12-14T10:39:00Z"),
        )
        assertEquals(PostCheck.Confirmed, m.check(Instant.parse("2026-12-15T17:00:00Z"), posts, listOf(pfRow, m)))
    }
}
