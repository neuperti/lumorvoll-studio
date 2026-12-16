package de.neuperti.studiostats

import de.neuperti.studiostats.data.ContentKind
import de.neuperti.studiostats.data.platformsWithMissing
import de.neuperti.studiostats.data.skipPct
import org.junit.Assert.assertEquals
import org.junit.Test

class Update227Test {
    @Test fun linkedinGreyOnlyWhenPlanned() {
        val planned = listOf("instagram", "linkedin", "youtube")
        assertEquals(listOf("youtube" to true, "instagram" to false, "linkedin" to false),
            platformsWithMissing(ContentKind.Short, listOf("youtube"), planned))
        // no plan info: the usual short set, no LinkedIn
        val usual = platformsWithMissing(ContentKind.Short, listOf("youtube")).map { it.first }
        assertEquals(false, "linkedin" in usual)
        // a planned Pixelfed copy brings the Mastodon boost along
        val mirrors = platformsWithMissing(ContentKind.Short, emptyList(), listOf("youtube", "pixelfed")).map { it.first }
        assertEquals(listOf("youtube", "mastodon", "pixelfed"), mirrors)
    }

    @Test fun skipRateIsAPercent() {
        assertEquals(23.9, skipPct(23.9), 1e-9)
        assertEquals(31.0, skipPct(0.31), 1e-9)
    }
}

class ThemeModeTest {
    @Test fun parsesStoredKeys() {
        org.junit.Assert.assertEquals(de.neuperti.studiostats.ui.ThemeMode.Dark, de.neuperti.studiostats.ui.ThemeMode.of("dark"))
        org.junit.Assert.assertEquals(de.neuperti.studiostats.ui.ThemeMode.System, de.neuperti.studiostats.ui.ThemeMode.of(null))
        org.junit.Assert.assertEquals(de.neuperti.studiostats.ui.ThemeMode.System, de.neuperti.studiostats.ui.ThemeMode.of("weird"))
    }
}

class InfoBadgeTest {
    @Test fun ideasBadgeCountsUnseenSuggestions() {
        val ideas = listOf(
            de.neuperti.studiostats.data.Idea(id = 1, suggested = true, addedAt = "2026-12-15T10:00:00Z"),
            de.neuperti.studiostats.data.Idea(id = 2, suggested = true, addedAt = "2026-12-13T10:00:00Z"),            // before the mark
            de.neuperti.studiostats.data.Idea(id = 3, suggested = true, addedAt = "2026-12-15T11:00:00Z", board = "pinned"),
            de.neuperti.studiostats.data.Idea(id = 4, suggested = false, addedAt = "2026-12-15T11:00:00Z"),           // Luca's own
        )
        val s = de.neuperti.studiostats.vm.IdeasState(items = ideas, badgeMark = "2026-12-14T00:00:00Z")
        assertEquals(1, s.unseenCount)
        assertEquals(0, s.copy(badgeMark = "2026-12-15T12:00:00Z").unseenCount)
    }

    @Test fun formatsBadgeCountsNewFindsNotSeen() {
        val today = java.time.LocalDate.of(2026, 12, 15)
        val f = listOf(
            de.neuperti.studiostats.data.SciFormat(id = 1, addedOn = "2026-12-14"),
            de.neuperti.studiostats.data.SciFormat(id = 2, addedOn = "2026-11-01"),
            de.neuperti.studiostats.data.SciFormat(id = 3, addedOn = "2026-12-15", myStatus = "dismissed"),
        )
        val never = de.neuperti.studiostats.vm.FormatsState(items = f, today = today)
        assertEquals(1, never.unseenCount)                       // never opened: only the last 7 days
        assertEquals(1, never.copy(seenIds = setOf(1L)).unseenCount)   // id 2 not seen yet
        assertEquals(0, never.copy(seenIds = setOf(1L, 2L, 3L)).unseenCount)
    }
}

class NoViewsTest {
    @Test fun pixelfedHasNoViews() {
        val a = de.neuperti.studiostats.data.aggregate(listOf(
            de.neuperti.studiostats.data.ApiPost(1, 1, platform = "pixelfed", latest = de.neuperti.studiostats.data.Metrics(views = 0, likes = 1)),
            de.neuperti.studiostats.data.ApiPost(2, 1, platform = "youtube", latest = de.neuperti.studiostats.data.Metrics(views = 5))))
        assertEquals(false, a.platforms.first { it.platform == "pixelfed" }.hasViews)
        assertEquals(true, a.platforms.first { it.platform == "youtube" }.hasViews)
    }
}
