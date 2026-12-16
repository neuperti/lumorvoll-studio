package de.neuperti.studiostats.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.time.Instant
import java.time.LocalDate

/**
 * What the Post detail screen was opened for: a row of the Posts tab (stats.json numbers), a plan item of Upcoming (no numbers),
 * or a server post ([serverId], from the content detail). Plain and serializable so it survives rotation.
 */
@Serializable
data class PostRef(
    val platform: String,
    val url: String? = null,
    val title: String? = null,
    val type: String? = null,
    /** Day (yyyy-MM-dd, Berlin) or ISO instant of publishing / planning. */
    val date: String? = null,
    val time: String? = null,
    val serverId: Long? = null,
    val plan: Boolean = false,
    val views: Double? = null,
    val reach: String? = null,
    val likes: Double? = null,
    val comments: Double? = null,
    val shares: Double? = null,
    val saves: Double? = null,
    val follows: Double? = null,
    val avgWatch: String? = null,
)

private val refJson = Json { ignoreUnknownKeys = true; explicitNulls = false }
fun PostRef.encode(): String = refJson.encodeToString(this)
fun decodePostRef(s: String?): PostRef? = s?.let { runCatching { refJson.decodeFromString<PostRef>(it) }.getOrNull() }

fun Post.toRef() = PostRef(platform, url?.takeIf { it.isNotBlank() }, title, type, published, null, null, false, views, reachText, likes, comments, shares, saves, follows, avgWatch)
fun Upcoming.toRef() = PostRef(platform, null, title, type, date, time, null, true)
fun ApiPost.toRef() = PostRef(platform, url?.takeIf { it.isNotBlank() }, title, type, publishedAt, null, id)

/** The Berlin calendar day (yyyy-MM-dd) of a plain date or an ISO instant; null if neither. */
fun berlinDay(s: String?): String? {
    if (s.isNullOrBlank()) return null
    if (s.length <= 10) return parseDate(s)?.toString()
    return runCatching { Instant.parse(s).atZone(BERLIN).toLocalDate().toString() }.getOrNull() ?: parseDate(s)?.toString()
}

/** Identity of a post's link: youtube video id, instagram shortcode, else host (without www.) + path (without trailing slash). Null for blank or unusable urls. */
fun postUrlKey(url: String?): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val uri = runCatching { URI(if ("://" in raw) raw else "https://$raw") }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
    val path = (uri.rawPath ?: "").trimEnd('/')
    val segs = path.split('/').filter { it.isNotEmpty() }
    if (host == "youtu.be") return segs.firstOrNull()?.let { "yt:$it" }
    if (host.endsWith("youtube.com")) {
        val v = (uri.rawQuery ?: "").split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
        if (segs.firstOrNull() == "watch" && !v.isNullOrEmpty()) return "yt:$v"
        if (segs.size >= 2 && segs[0] in setOf("shorts", "live", "embed", "v")) return "yt:${segs[1]}"
    }
    if (host.endsWith("instagram.com")) {
        val i = segs.indexOfFirst { it in setOf("reel", "reels", "p", "tv") }
        if (i >= 0 && i + 1 < segs.size) return "ig:${segs[i + 1]}"
    }
    return host + path
}

/** Lowercase, emoji and punctuation removed, whitespace collapsed. */
fun normTitle(t: String?): String =
    (t ?: "").lowercase().filter { it.isLetterOrDigit() || it.isWhitespace() }.trim().replace(Regex("\\s+"), " ")

private fun titlesMatch(a: String?, b: String?): Boolean {
    val x = normTitle(a); val y = normTitle(b)
    return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.startsWith(y) || y.startsWith(x))
}

/**
 * Finds the server post a tapped item stands for: by url first, else same platform + same Berlin day + matching title,
 * else same platform + same Berlin day if only one post was published that day. Null if nothing fits.
 */
fun matchServerPost(platform: String, url: String?, title: String?, dateBerlin: String?, posts: List<ApiPost>): ApiPost? {
    postUrlKey(url)?.let { key -> posts.firstOrNull { postUrlKey(it.url) == key }?.let { return it } }
    val day = berlinDay(dateBerlin) ?: return null
    val sameDay = posts.filter { it.platform == platform && berlinDay(it.publishedAt) == day }
    sameDay.firstOrNull { titlesMatch(it.title, title) }?.let { return it }
    return sameDay.singleOrNull()
}

/**
 * The content item a post belongs to when no server post of its own platform matched: a server post on any platform
 * with the same title (closest publish day wins), else a content item with that title. Titles must be at least 8 characters.
 */
fun findContentId(title: String?, dateBerlin: String?, posts: List<ApiPost>, content: List<ContentItem>): Long? {
    if (normTitle(title).length < 8) return null
    fun dist(p: ApiPost): Long {
        val a = runCatching { java.time.LocalDate.parse(dateBerlin) }.getOrNull() ?: return 0
        val b = berlinDay(p.publishedAt)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return 9999
        return kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(a, b))
    }
    posts.filter { it.contentId != null && !it.hidden && titlesMatch(it.title, title) }.minByOrNull { dist(it) }?.let { return it.contentId }
    return content.firstOrNull { it.deletedAt == null && titlesMatch(it.title, title) }?.id
}
