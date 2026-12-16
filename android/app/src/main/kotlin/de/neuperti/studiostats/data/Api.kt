package de.neuperti.studiostats.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

const val MSG_BAD_KEY = "Server key missing or wrong: check Settings"
const val MSG_OFFLINE = "Offline"
const val MSG_SERVER = "Server error"

data class ApiConfig(val baseUrl: String, val key: String?)

enum class ErrKind { NoKey, Unauthorized, Offline, Server, Rejected, Parse }

/** Every failure of an API call; [message] is shown to the user as is. */
class ApiException(val kind: ErrKind, message: String, val status: Int = 0, val code: String? = null) : Exception(message)

data class HttpRequest(val method: String, val url: String, val headers: Map<String, String>, val body: String?)
data class HttpResponse(val code: Int, val body: String)

/** Blocking transport so tests can fake the network. */
fun interface HttpTransport {
    fun execute(req: HttpRequest): HttpResponse
}

class UrlConnectionTransport : HttpTransport {
    override fun execute(req: HttpRequest): HttpResponse {
        val conn = URL(req.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 25_000
            conn.requestMethod = req.method   // Android's HttpURLConnection accepts PATCH
            req.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (req.body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(req.body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            return HttpResponse(code, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }
}

/** Base URL + "/v1" + [path] + query. Accepts a base with or without scheme, trailing slash or "/v1". Null values are skipped. */
fun buildUrl(base: String, path: String, query: List<Pair<String, String?>> = emptyList()): String {
    var b = base.trim().trimEnd('/')
    if ("://" !in b) b = "https://$b"
    if (b.endsWith("/v1")) b = b.removeSuffix("/v1")
    val q = query.filter { it.second != null }.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v!!)}" }
    return b + "/v1" + path + if (q.isEmpty()) "" else "?$q"
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/** Maps an HTTP error to the message the user sees. */
fun mapHttpError(status: Int, body: String): ApiException {
    val err = runCatching { apiJson.decodeFromString<ErrorEnvelope>(body).error }.getOrNull()
    return when {
        status == 401 -> ApiException(ErrKind.Unauthorized, MSG_BAD_KEY, status, err?.code)
        status >= 500 -> ApiException(ErrKind.Server, MSG_SERVER, status, err?.code)
        status == 429 -> ApiException(ErrKind.Rejected, "Too many failed attempts, try again in a few minutes", status, err?.code)
        else -> ApiException(ErrKind.Rejected, err?.message?.takeIf { it.isNotBlank() } ?: "Request failed (HTTP $status)", status, err?.code)
    }
}

class SyncResult<T>(val items: List<T>, val serverTime: String?)

/** The one API client. All calls are suspend functions that throw [ApiException]. */
class ApiClient(private val config: suspend () -> ApiConfig, private val transport: HttpTransport = UrlConnectionTransport()) {

    private suspend inline fun <reified T> call(
        method: String, path: String, query: List<Pair<String, String?>> = emptyList(), body: JsonObject? = null, headers: Map<String, String> = emptyMap(),
    ): T {
        val cfg = config()
        val key = cfg.key?.takeIf { it.isNotBlank() } ?: throw ApiException(ErrKind.NoKey, MSG_BAD_KEY)
        val h = buildMap {
            put("Authorization", "Bearer $key")
            put("Accept", "application/json")
            put("User-Agent", "StudioStats/2.4")
            if (body != null) put("Content-Type", "application/json; charset=utf-8")
            putAll(headers)
        }
        val res = try {
            withContext(Dispatchers.IO) { transport.execute(HttpRequest(method, buildUrl(cfg.baseUrl, path, query), h, body?.toString())) }
        } catch (e: IOException) {
            throw ApiException(ErrKind.Offline, MSG_OFFLINE)
        } catch (e: IllegalArgumentException) {   // malformed URL typed in Settings
            throw ApiException(ErrKind.Rejected, "Server URL is not valid: check Settings")
        }
        if (res.code !in 200..299) throw mapHttpError(res.code, res.body)
        return try {
            apiJson.decodeFromString<T>(res.body)
        } catch (e: Exception) {
            throw ApiException(ErrKind.Parse, "Unexpected answer from the server", res.code)
        }
    }

    /** All pages of a list endpoint (up to [maxPages]); the server time is the one of the first page. */
    private suspend inline fun <reified T> pages(path: String, query: List<Pair<String, String?>>, maxPages: Int = 10): SyncResult<T> {
        val out = ArrayList<T>()
        var cursor: String? = null
        var time: String? = null
        repeat(maxPages) {
            val p = call<Page<T>>("GET", path, query + ("limit" to "500") + ("cursor" to cursor))
            if (time == null) time = p.serverTime
            out += p.items
            cursor = p.nextCursor
            if (cursor == null) return SyncResult(out, time)
        }
        return SyncResult(out, time)
    }

    suspend fun overview(): Overview = call("GET", "/overview")
    /** Analyst weekly summaries (server update 30), newest week first; 404 before that update is installed. */
    suspend fun analyst(limit: Int = 8): List<Analyst> = call<Page<Analyst>>("GET", "/analyst", listOf("limit" to limit.toString())).items
    suspend fun overviewSeries(bucket: String, days: Int): OverviewSeries = call("GET", "/overview/series", listOf("bucket" to bucket, "days" to days.toString()))

    /** [since] makes it incremental (items updated at or after it, boundary item may repeat). */
    suspend fun content(since: String? = null, includeHidden: Boolean = false): SyncResult<ContentItem> =
        pages("/content", listOf("since" to since, "include_hidden" to if (includeHidden) "1" else null))
    suspend fun contentDetail(id: Long, range: String = "7d"): ContentDetail = call("GET", "/content/$id", listOf("range" to range))

    suspend fun posts(sort: String = "newest", platform: String? = null, contentId: Long? = null, since: String? = null, includeHidden: Boolean = false): SyncResult<ApiPost> =
        pages("/posts", listOf("sort" to sort, "platform" to platform, "content_id" to contentId?.toString(), "since" to since, "include_hidden" to if (includeHidden) "1" else null))

    /** One post with its downsampled series and hourly gains for [range] (48h, 7d, 30d, all). Works for hidden posts too. */
    suspend fun post(id: Long, range: String = "7d"): ApiPost = call("GET", "/posts/$id", listOf("range" to range))

    /** Hides ([hidden] true) or unhides posts by server id and/or by url (Nextcloud rows only know the url). */
    suspend fun hidePosts(ids: List<Long> = emptyList(), urls: List<String> = emptyList(), hidden: Boolean = true): HideResult =
        call("POST", "/posts/hide", body = hidePostsBody(ids, urls, hidden))

    /** Hides or unhides content items together with all their posts. */
    suspend fun hideContent(ids: List<Long>, hidden: Boolean = true): HideResult =
        call("POST", "/content/hide", body = hideContentBody(ids, hidden))

    /** Links the post to a content item, or unlinks it with null. */
    suspend fun linkPost(postId: Long, contentId: Long?): ApiPost =
        call("POST", "/posts/$postId/link", body = buildJsonObject { if (contentId == null) put("content_id", JsonNull) else put("content_id", contentId) })

    suspend fun comments(unansweredOnly: Boolean = true, platform: String? = null): SyncResult<Comment> =
        pages("/comments", listOf("status" to if (unansweredOnly) "unanswered" else "all", "platform" to platform), maxPages = 4)

    suspend fun markComment(id: Long, answered: Boolean? = null, hidden: Boolean? = null): Comment =
        call("POST", "/comments/$id/mark", body = buildJsonObject {
            answered?.let { put("answered", it) }
            hidden?.let { put("hidden", it) }
        })

    /** Likes or un-likes a comment. 422 `like_not_supported` (ErrKind.Rejected) where the platform has no like API. Returns the updated comment. */
    suspend fun likeComment(id: Long, liked: Boolean): Comment =
        call("POST", "/comments/$id/like", body = buildJsonObject { put("liked", liked) })

    /** Queues a reply. Reuse the same [idempotencyKey] when retrying the same reply. */
    suspend fun reply(commentId: Long, text: String, idempotencyKey: String): OutboxItem =
        call("POST", "/comments/$commentId/reply", body = buildJsonObject { put("text", text) }, headers = mapOf("Idempotency-Key" to idempotencyKey))

    suspend fun outbox(): List<OutboxItem> = call<Page<OutboxItem>>("GET", "/outbox", listOf("limit" to "100")).items
    suspend fun retryOutbox(id: Long): OutboxItem = call("POST", "/outbox/$id/retry", body = buildJsonObject { })
    suspend fun cancelOutbox(id: Long): OutboxItem = call("POST", "/outbox/$id/cancel", body = buildJsonObject { })

    /** Without [since]: the not deleted ideas, newest first. With it: changes including soft-deleted ideas. */
    suspend fun ideas(since: String? = null): SyncResult<Idea> = pages("/ideas", listOf("since" to since))
    suspend fun createIdea(d: IdeaDraft): Idea = call("POST", "/ideas", body = ideaBody(d))
    suspend fun updateIdea(id: Long, d: IdeaDraft): Idea = call("PATCH", "/ideas/$id", body = ideaBody(d))
    suspend fun deleteIdea(id: Long): Idea = call("DELETE", "/ideas/$id")
    /** pin | unpin | backlog | discard | restore */
    suspend fun ideaBoard(ids: List<Long>, action: String): JsonObject =
        call("POST", "/ideas/board", body = buildJsonObject { put("ids", JsonArray(ids.map { JsonPrimitive(it) })); put("action", action) })

    /** Gigs: all of them (public and private); with [since] the changes including soft-deleted gigs. */
    suspend fun gigs(since: String? = null): SyncResult<Gig> = pages("/gigs", listOf("since" to since))
    suspend fun createGig(d: GigDraft): Gig = call("POST", "/gigs", body = gigBody(d))
    suspend fun updateGig(id: Long, d: GigDraft): Gig = call("PATCH", "/gigs/$id", body = gigBody(d))
    suspend fun deleteGig(id: Long): Gig = call("DELETE", "/gigs/$id")

    /** Formats found by the weekly research; only my status and notes can be changed from the app. */
    suspend fun formats(since: String? = null): SyncResult<SciFormat> = pages("/formats", listOf("since" to since))
    suspend fun updateFormat(id: Long, status: String, notes: String): SciFormat = call("PATCH", "/formats/$id", body = formatPatchBody(status, notes))
}

/** Empty optional texts are sent as null: that clears them on PATCH and leaves them unset on POST. */
fun ideaBody(d: IdeaDraft): JsonObject = buildJsonObject {
    put("title", d.title.trim())
    put("body", d.body.trim().ifEmpty { null })
    put("status", d.status)
    put("tags", JsonArray(d.tags.map { JsonPrimitive(it) }))
    put("niche", d.niche.trim().ifEmpty { null })
    put("source", d.source.trim().ifEmpty { null })
    put("source_url", d.sourceUrl.trim().ifEmpty { null })
    put("icon", d.icon.trim().ifEmpty { null })
}

/** `ids` and `urls` are left out when empty (the server wants at least one of them). */
fun hidePostsBody(ids: List<Long>, urls: List<String>, hidden: Boolean): JsonObject = buildJsonObject {
    if (ids.isNotEmpty()) put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
    if (urls.isNotEmpty()) put("urls", JsonArray(urls.map { JsonPrimitive(it) }))
    put("hidden", hidden)
}

fun hideContentBody(ids: List<Long>, hidden: Boolean): JsonObject = buildJsonObject {
    put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
    put("hidden", hidden)
}
