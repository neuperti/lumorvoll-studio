package de.neuperti.studiostats.data

import java.net.URI
import java.net.URLEncoder

/** The video id of a youtube.com/watch?v=... URL (also m. and music. hosts), else null. */
fun youtubeVideoId(url: String?): String? {
    val u = runCatching { URI(url?.trim().orEmpty()) }.getOrNull() ?: return null
    val host = u.host?.lowercase() ?: return null
    if (host != "youtube.com" && !host.endsWith(".youtube.com")) return null
    if (u.path?.trimEnd('/') != "/watch") return null
    return u.rawQuery?.split('&')?.map { it.split('=', limit = 2) }
        ?.firstOrNull { it[0] == "v" && it.size == 2 && it[1].isNotBlank() }?.get(1)
}

/**
 * Where "open to like" goes: for YouTube a deep link to the comment
 * (https://www.youtube.com/watch?v=VIDEO&lc=COMMENT) when the post URL is a watch URL and the platform comment id is known,
 * otherwise the post URL (may be null).
 */
fun commentOpenUrl(c: Comment): String? {
    if (c.platform == "youtube") {
        val vid = youtubeVideoId(c.postUrl)
        val cid = c.platformCommentId?.takeIf { it.isNotBlank() }
        if (vid != null && cid != null) return "https://www.youtube.com/watch?v=$vid&lc=${URLEncoder.encode(cid, "UTF-8")}"
    }
    return c.postUrl?.takeIf { it.isNotBlank() }
}

fun openToLikeMessage(platformLabel: String) = "$platformLabel doesn't allow liking comments via its API — opened in $platformLabel"
