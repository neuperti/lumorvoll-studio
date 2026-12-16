package de.neuperti.studiostats.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Lenient parser for all API responses: unknown keys are ignored, null for a non-null field falls back to its default. */
val apiJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false; encodeDefaults = true }

@Serializable
data class Page<T>(
    val items: List<T> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("server_time") val serverTime: String? = null,
)

@Serializable
data class ErrorEnvelope(val error: ErrorBody? = null)

@Serializable
data class ErrorBody(val code: String? = null, val message: String? = null)

/** One reading of a post (also used for the `latest` field and each `series` point). */
@Serializable
data class Metrics(
    val ts: String? = null,
    val views: Long? = null,
    val reach: Long? = null,
    val likes: Long? = null,
    val comments: Long? = null,
    val shares: Long? = null,
    val saves: Long? = null,
    val reposts: Long? = null,
    @SerialName("avg_watch_ms") val avgWatchMs: Long? = null,
    @SerialName("skip_rate") val skipRate: Double? = null,
    // YouTube Analytics (lags 1-3 days) and Instagram reels (watch_minutes only); all optional
    @SerialName("watch_minutes") val watchMinutes: Double? = null,
    @SerialName("avg_view_duration_s") val avgViewDurationS: Double? = null,
    @SerialName("avg_view_pct") val avgViewPct: Double? = null,
    @SerialName("subs_gained") val subsGained: Long? = null,
    @SerialName("subs_lost") val subsLost: Long? = null,
)

@Serializable
data class HourGainDto(val hour: String? = null, val gain: Double = 0.0, val hours: Int = 1, @SerialName("per_hour") val perHour: Double = 0.0)

@Serializable
data class Hourly(val metric: String? = null, val gains: List<HourGainDto> = emptyList(), val peak: HourGainDto? = null)

@Serializable
data class ApiPost(
    val id: Long = 0,
    @SerialName("content_id") val contentId: Long? = null,
    @SerialName("link_source") val linkSource: String? = null,
    val platform: String = "",
    @SerialName("platform_post_id") val platformPostId: String? = null,
    val url: String? = null,
    val title: String? = null,
    val type: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("first_seen_at") val firstSeenAt: String? = null,
    @SerialName("last_polled_at") val lastPolledAt: String? = null,
    val tier: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val latest: Metrics? = null,
    @SerialName("duration_s") val durationS: Int? = null,
    /** Instagram only: estimated average % viewed (from the YouTube length), can be off or above 100. */
    @SerialName("est_view_pct") val estViewPct: Double? = null,
    @SerialName("gain_24h") val gain24h: Long? = null,
    // only in GET /content/{id}, GET /posts/{id} and the link response
    val range: String? = null,
    val series: List<Metrics> = emptyList(),
    val hourly: Hourly? = null,
    @SerialName("server_time") val serverTime: String? = null,
    /** Hidden from statistics (set from the app); the server leaves such posts out of lists unless include_hidden=1. */
    val hidden: Boolean = false,
)

@Serializable
data class ContentItem(
    val id: Long = 0,
    val title: String = "",
    val slug: String? = null,
    val kind: String = "other",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("posts_count") val postsCount: Int = 0,
    @SerialName("deleted_at") val deletedAt: String? = null,
    val hidden: Boolean = false,
    @SerialName("planned_platforms") val plannedPlatforms: List<String> = emptyList(),
)

@Serializable
data class Totals(
    @SerialName("by_platform") val byPlatform: Map<String, Map<String, Long>> = emptyMap(),
    val all: Map<String, Long> = emptyMap(),
)

@Serializable
data class ContentDetail(
    val id: Long = 0,
    val title: String = "",
    val slug: String? = null,
    val kind: String = "other",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val range: String? = null,
    val posts: List<ApiPost> = emptyList(),
    val totals: Totals = Totals(),
    @SerialName("server_time") val serverTime: String? = null,
    val hidden: Boolean = false,
)

/** Answer of POST /posts/hide and /content/hide. [notFound] holds ids or urls the server did not know. */
@Serializable
data class HideResult(val updated: Int = 0, @SerialName("not_found") val notFound: List<JsonElement> = emptyList())

@Serializable
data class Comment(
    val id: Long = 0,
    val platform: String = "",
    @SerialName("platform_comment_id") val platformCommentId: String? = null,
    @SerialName("post_id") val postId: Long = 0,
    @SerialName("post_title") val postTitle: String? = null,
    @SerialName("post_url") val postUrl: String? = null,
    @SerialName("parent_platform_comment_id") val parentPlatformCommentId: String? = null,
    @SerialName("author_name") val authorName: String? = null,
    @SerialName("author_handle") val authorHandle: String? = null,
    @SerialName("author_is_me") val authorIsMe: Boolean = false,
    val text: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("like_count") val likeCount: Int = 0,
    val answered: Boolean = false,
    @SerialName("hidden_in_app") val hiddenInApp: Boolean = false,
    @SerialName("fetched_at") val fetchedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    // likes (all optional): can_like false means the platform has no like API
    @SerialName("can_like") val canLike: Boolean = false,
    @SerialName("my_like") val myLike: Boolean = false,
    @SerialName("like_sync") val likeSync: String = "synced",     // synced | pending | failed
    @SerialName("like_error") val likeError: String? = null,
)

@Serializable
data class OutboxComment(
    val platform: String? = null,
    @SerialName("platform_comment_id") val platformCommentId: String? = null,
    @SerialName("parent_platform_comment_id") val parentPlatformCommentId: String? = null,
    val text: String? = null,
    @SerialName("author_handle") val authorHandle: String? = null,
    @SerialName("post_platform_id") val postPlatformId: String? = null,
    @SerialName("post_url") val postUrl: String? = null,
)

@Serializable
data class OutboxItem(
    val id: Long = 0,
    @SerialName("comment_id") val commentId: Long = 0,
    val text: String = "",
    val status: String = "queued",     // queued | sending | sent | failed | cancelled
    val route: String = "server",      // server | worker
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val attempts: Int = 0,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("sent_platform_comment_id") val sentPlatformCommentId: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
    val comment: OutboxComment? = null,
) {
    val inFlight get() = status == "queued" || status == "sending"
}

@Serializable
data class Changes(val followers: Long? = null, val following: Long? = null, @SerialName("posts_count") val postsCount: Long? = null, @SerialName("total_views") val totalViews: Long? = null)

@Serializable
data class OverviewPlatform(
    val platform: String = "",
    val ts: String? = null,
    val followers: Long? = null,
    val following: Long? = null,
    @SerialName("posts_count") val postsCount: Long? = null,
    @SerialName("total_views") val totalViews: Long? = null,
    @SerialName("change_24h") val change24h: Changes? = null,
    @SerialName("change_7d") val change7d: Changes? = null,
)

@Serializable
data class LastCron(@SerialName("started_at") val startedAt: String? = null, @SerialName("finished_at") val finishedAt: String? = null, val ok: Boolean? = null)

/** State of the YouTube OAuth connection on the server: connected | expired | not_connected. */
@Serializable
data class YoutubeConnection(
    val state: String = "not_connected",
    val message: String? = null,
    @SerialName("channel_title") val channelTitle: String? = null,
) {
    val expired get() = state == "expired"
}

@Serializable
data class Overview(
    val platforms: List<OverviewPlatform> = emptyList(),
    @SerialName("unanswered_comments") val unansweredComments: Int = 0,
    @SerialName("outbox_pending") val outboxPending: Int = 0,
    @SerialName("last_cron") val lastCron: LastCron? = null,
    @SerialName("youtube_connection") val youtubeConnection: YoutubeConnection? = null,
    @SerialName("server_time") val serverTime: String? = null,
)

/** GET /overview/series: hourly or daily gains per platform (Berlin buckets) for the Overview chart. */
@Serializable
data class OverviewSeries(
    val bucket: String = "day",
    val days: Int = 0,
    val buckets: List<String> = emptyList(),
    val series: List<BucketSeries> = emptyList(),
)

@Serializable
data class BucketSeries(
    val platform: String = "",
    val views: List<Double?>? = null,
    val interactions: List<Double?>? = null,
    @SerialName("watch_hours") val watchHours: List<Double?>? = null,
    val followers: List<Double?>? = null,
)

@Serializable
data class Idea(
    val id: Long = 0,
    val title: String = "",
    val body: String? = null,
    val status: String = "inbox",
    val tags: List<String> = emptyList(),
    val niche: String? = null,
    val source: String? = null,
    @SerialName("source_url") val sourceUrl: String? = null,
    val score: Double? = null,
    val extra: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    // from the Video ideas tool (update 6)
    val slug: String? = null,
    @SerialName("title_en") val titleEn: String? = null,
    val icon: String? = null,
    val suggested: Boolean = false,
    @SerialName("added_at") val addedAt: String? = null,
    val sat: Int? = null,
    val board: String = "none",
    @SerialName("pin_order") val pinOrder: Int? = null,
    @SerialName("board_at") val boardAt: String? = null,
    val research: JsonObject? = null,
    @SerialName("research_at") val researchAt: String? = null,
)

val IDEA_STATUSES = listOf("inbox", "researching", "planned", "done", "dropped")

/** Editable idea fields (what the editor sends). */
data class IdeaDraft(
    val title: String = "",
    val body: String = "",
    val status: String = "inbox",
    val tags: List<String> = emptyList(),
    val niche: String = "",
    val source: String = "",
    val sourceUrl: String = "",
    val icon: String = "",
) {
    companion object {
        fun of(i: Idea) = IdeaDraft(i.title, i.body.orEmpty(), i.status, i.tags, i.niche.orEmpty(), i.source.orEmpty(), i.sourceUrl.orEmpty(), i.icon.orEmpty())
    }
}

/** "a, b ,c" -> [a, b, c]: trimmed, blanks and duplicates dropped. */
fun parseTags(s: String): List<String> = s.split(',', '\n').map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinct()
