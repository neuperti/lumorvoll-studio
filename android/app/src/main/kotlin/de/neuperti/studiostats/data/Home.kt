package de.neuperti.studiostats.data

import java.time.Instant
import java.time.LocalDate

/** Unanswered comments: the total and the count per platform (most first). */
data class CommentSummary(val total: Int, val perPlatform: List<Pair<String, Int>>, val latest: List<Comment> = emptyList())

fun commentSummary(comments: List<Comment>, serverTotal: Int?): CommentSummary? {
    val open = comments.filter { !it.answered && !it.hiddenInApp && !it.authorIsMe }
    val total = serverTotal ?: open.size
    if (total <= 0) return null
    return CommentSummary(total, open.groupingBy { it.platform }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }),
        latest = open.sortedByDescending { it.createdAt.orEmpty() }.take(3))
}

/** The next gig that is still on (soonest first). */
fun nextGig(gigs: List<Gig>, today: LocalDate): Gig? = gigs.forFilter(GigFilter.Upcoming, today).firstOrNull()

/** Formats whose deadline falls in the next [days] days and that are not dealt with yet; soonest first. */
fun formatDeadlines(formats: List<SciFormat>, today: LocalDate, days: Long = 14): List<SciFormat> =
    formats.filter { f ->
        f.isOpen(today) && f.myStatus !in setOf("applied", "accepted", "rejected") &&
            f.deadlineDay?.let { it >= today && it <= today.plusDays(days) } == true
    }.sortedWith(compareBy<SciFormat> { it.deadlineDay }.thenBy { it.name.lowercase() })

/** A best performer of the last days. [contentId] is set for server content (opens its detail). */
data class TopItem(val title: String, val views: Long, val platforms: List<String>, val contentId: Long? = null)

/** Content whose newest post is at most [days] days old, by views. */
fun topContent(rows: List<ContentRow>, now: Instant, days: Long = 7, n: Int = 3): List<TopItem> {
    val from = now.minusSeconds(days * 86400)
    return rows.filter { r -> runCatching { Instant.parse(r.newest) >= from }.getOrDefault(false) && r.views > 0 }
        .sortedByDescending { it.views }.take(n).map { TopItem(it.item.title, it.views, it.platforms, it.item.id) }
}

/** Fallback without a server key: the stats.json posts published in the last [days] days, by views. */
fun topPosts(d: Dashboard, today: LocalDate, days: Long = 7, n: Int = 3): List<TopItem> =
    d.latestPosts().filter { p -> parseDate(p.published)?.let { it > today.minusDays(days) && it <= today } == true && (p.views ?: 0.0) > 0 }
        .sortedByDescending { it.views }.take(n).map { TopItem(it.firstLine, it.views!!.toLong(), listOf(it.platform)) }

/** Pinned ideas in pin order. */
fun pinnedIdeas(ideas: List<Idea>, hidden: Set<Long> = emptySet()): List<Idea> =
    ideas.filter { it.board == "pinned" && it.id !in hidden && it.deletedAt == null }.sortedBy { it.pinOrder ?: Int.MAX_VALUE }
