package de.neuperti.studiostats.data

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** Whether a planned post whose time has passed really went up, judged from the server's posts. */
enum class PostCheck { Confirmed, Pending, Missing, Dismissed, Unknown }

/** Platforms the server only learns about from the Mac Mini's daily push (about 06:12 Berlin), not by polling. Loops is polled since server update 26; LinkedIn is checked by the Mac Mini 1-31 min after each slot (since 15 Dec), so none is left. */
val DAILY_PUSH_PLATFORMS: Set<String> = emptySet()

/** Platforms the server polls itself (every 10 min; Pixelfed every 30 min). */
private val POLLED = setOf("youtube", "instagram", "mastodon", "pixelfed", "dailymotion", "peertube", "loops", "linkedin")

/** How long after a polled platform's slot a missing post still counts as "checking". */
val POLL_GRACE: Duration = Duration.ofMinutes(60)

/**
 * The time a post really goes up. The plan gives Pixelfed and Mastodon the Instagram slot (18:05),
 * but the daily mirror run posts them at 17:40 Berlin.
 */
fun Upcoming.effective(): Upcoming =
    if (platform in setOf("pixelfed", "mastodon") && normalizeTime(time ?: "") == "18:05") copy(time = "17:40") else this

/**
 * [posts] are the server's posts (null when there is no server key or they haven't loaded).
 * Confirmed: a post on that platform and Berlin day matches the title, or the day has at least as many posts on that
 * platform as planned items up to this one. Pending: not found yet, but still inside the grace time (60 min for polled
 * platforms; LinkedIn until 08:00 Berlin the next day, after the morning push). Missing: grace time over.
 */
fun Upcoming.check(now: Instant, posts: List<ApiPost>?, plan: List<Upcoming>): PostCheck {
    if (posts == null) return PostCheck.Unknown
    val at = instant() ?: return PostCheck.Unknown
    if (at > now) return PostCheck.Unknown
    if (platform !in POLLED && platform !in DAILY_PUSH_PLATFORMS) return PostCheck.Unknown
    if (isPlaceholder()) return PostCheck.Unknown
    // a platform the server holds no posts of yet (Loops before its first push) can't be checked
    if (posts.none { it.platform == platform }) return PostCheck.Unknown
    val day = berlinDay(date) ?: return PostCheck.Unknown
    val planDay = parseDate(day) ?: return PostCheck.Unknown
    val sameDay = posts.filter { it.platform == platform && berlinDay(it.publishedAt) == day }
    if (sameDay.any { titleMatches(it.title, title) }) return PostCheck.Confirmed
    // posted a day early or up to 3 days late (backfills): same platform, matching title, or for Mastodon boosts
    // the same content item as a post with that title
    fun near(p: ApiPost) = berlinDay(p.publishedAt)?.let(::parseDate)?.let { !it.isBefore(planDay.minusDays(1)) && !it.isAfter(planDay.plusDays(3)) } == true
    val nearby = posts.filter { it.platform == platform && near(it) }
    if (nearby.any { titleMatches(it.title, title) }) return PostCheck.Confirmed
    val items = posts.filter { it.contentId != null && near(it) && titleMatches(it.title, title) }.mapNotNull { it.contentId }.toSet()
    if (items.isNotEmpty() && nearby.any { it.contentId in items }) return PostCheck.Confirmed
    // a Mastodon boost row may carry only the internal name ("Digitaler Euro Deep Dive 04"): take the post that its
    // Pixelfed / PeerTube row of the same day stands for, and look for a Mastodon post on the same content item
    if (platform == "mastodon") {
        val siblings = plan.filter { it.date == date && it.platform in setOf("pixelfed", "peertube") }
        val ids = siblings.mapNotNull { sib ->
            val onDay = posts.filter { it.platform == sib.platform && berlinDay(it.publishedAt) == day }
            (onDay.firstOrNull { titleMatches(it.title, sib.title) } ?: onDay.singleOrNull())?.contentId
                // else any same-day post on any platform with that title (the YouTube short of the same video)
                ?: posts.firstOrNull { it.contentId != null && berlinDay(it.publishedAt) == day && titleMatches(it.title, sib.title) }?.contentId
        }.toSet()
        if (ids.isNotEmpty() && nearby.any { it.contentId in ids }) return PostCheck.Confirmed
    }
    val plannedUpToThis = plan.map { it.effective() }
        .filter { it.platform == platform && it.date == date && (it.instant() ?: at) <= at }.size
    if (plannedUpToThis in 1..sameDay.size) return PostCheck.Confirmed
    val deadline = if (platform in DAILY_PUSH_PLATFORMS)
        (parseDate(date) ?: return PostCheck.Unknown).plusDays(1).atTime(LocalTime.of(8, 0)).atZone(BERLIN).toInstant()
    else at.plus(POLL_GRACE)
    return if (now < deadline) PostCheck.Pending else PostCheck.Missing
}

/** Plan rows that only hold a slot ("Karussell (Platzhalter)") are no post. */
fun Upcoming.isPlaceholder(): Boolean =
    listOf(title, type).any { it?.contains("platzhalter", ignoreCase = true) == true || it?.contains("placeholder", ignoreCase = true) == true }

private fun titleMatches(a: String?, b: String?): Boolean {
    val x = normTitle(a); val y = normTitle(b)
    return x.length >= 8 && y.length >= 8 && (x == y || x.startsWith(y) || y.startsWith(x))
}

/** Identity of a plan row for remembering a dismissed warning: platform, day and time. */
fun Upcoming.warnKey(): String = "$platform|$date|${normalizeTime(time ?: "") ?: time.orEmpty()}"

/** Applies the warnings the user dismissed: a dismissed Missing row is shown as Dismissed (grey, no banner). */
fun PostCheck.dismissedIf(u: Upcoming, dismissed: Set<String>): PostCheck =
    if (this == PostCheck.Missing && u.warnKey() in dismissed) PostCheck.Dismissed else this
