package de.neuperti.studiostats.data

import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Another content item that looks like the same video: [posts] are its posts (all would be linked to the open item), [platforms] where it is. */
data class MergeCandidate(val item: ContentItem, val platforms: List<String>, val posts: List<ApiPost>)

const val MERGE_DURATION_TOLERANCE_S = 1
const val MERGE_WINDOW_DAYS = 14L

private fun ApiPost.videoSeconds(): Int? = durationS?.takeIf { it > 0 }
private fun ApiPost.publishedInstant(): Instant? = runCatching { Instant.parse(publishedAt!!) }.getOrNull()

private fun matches(a: ApiPost, b: ApiPost): Boolean {
    val da = a.videoSeconds() ?: return false
    val db = b.videoSeconds() ?: return false
    val ta = a.publishedInstant() ?: return false
    val tb = b.publishedInstant() ?: return false
    return abs(da - db) <= MERGE_DURATION_TOLERANCE_S && Duration.between(ta, tb).abs() <= Duration.ofDays(MERGE_WINDOW_DAYS)
}

/**
 * Content items (of [rows], posts from [allPosts]) that have a video post of the same length (+-1 s) published within 14 days of one
 * of [open]'s video posts, and that are on at least one platform [open] is not on. Durations of 0 or null are ignored. Newest first.
 */
fun mergeCandidates(open: ContentDetail?, rows: List<ContentRow>, allPosts: List<ApiPost>): List<MergeCandidate> {
    if (open == null) return emptyList()
    val mine = open.posts.filter { it.videoSeconds() != null }
    if (mine.isEmpty()) return emptyList()
    val myPlatforms = open.posts.map { it.platform }.toSet()
    val byContent = allPosts.filter { it.contentId != null && !it.hidden }.groupBy { it.contentId }
    return rows.filter { it.item.id != open.id }.mapNotNull { r ->
        val ps = byContent[r.item.id].orEmpty()
        val platforms = ps.map { it.platform }.distinct()
        if (platforms.none { it !in myPlatforms }) return@mapNotNull null
        if (ps.none { b -> mine.any { a -> matches(a, b) } }) return@mapNotNull null
        MergeCandidate(r.item, platforms, ps) to r.newest
    }.sortedByDescending { it.second }.map { it.first }
}
