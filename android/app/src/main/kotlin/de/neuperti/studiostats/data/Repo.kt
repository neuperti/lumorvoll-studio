package de.neuperti.studiostats.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

internal val Context.dataStore by preferencesDataStore("settings")
private val OLD_URL_KEY = stringPreferencesKey("data_url")   // 1.0: single-file link ending in /download
private val SHARE_KEY = stringPreferencesKey("share_link")
private val HISTORY_KEY = stringPreferencesKey("history_link")

sealed interface FetchResult {
    data class Ok(val data: Dashboard) : FetchResult
    data object Empty : FetchResult              // reachable but empty / invalid content
    data class Failed(val message: String) : FetchResult
}

sealed interface HistoryResult {
    data class Ok(val file: LiveFile) : HistoryResult
    data object NotShared : HistoryResult        // HTTP 404
    data object Empty : HistoryResult
    data class Failed(val message: String) : HistoryResult
}

private class Reply(val code: Int, val body: String)

class Repo(private val ctx: Context) {
    private val statsCache get() = File(ctx.filesDir, "stats-cache.json")
    private val historyCache get() = File(ctx.filesDir, "live-cache.json")

    val shareLink: Flow<String> = ctx.dataStore.data.map { p -> p[SHARE_KEY] ?: p[OLD_URL_KEY]?.let(::normalizeShareLink) ?: DEFAULT_SHARE }
    val historyLink: Flow<String> = ctx.dataStore.data.map { it[HISTORY_KEY] ?: "" }

    suspend fun saveLinks(share: String, history: String) {
        ctx.dataStore.edit {
            it.remove(OLD_URL_KEY)
            val s = normalizeShareLink(share)
            if (s.isBlank() || s == DEFAULT_SHARE) it.remove(SHARE_KEY) else it[SHARE_KEY] = s
            if (history.isBlank()) it.remove(HISTORY_KEY) else it[HISTORY_KEY] = history.trim()
        }
    }

    /** Cached data plus the time it was stored (file mtime). */
    suspend fun loadCache(): Pair<Dashboard, Long>? = withContext(Dispatchers.IO) {
        val f = statsCache
        if (!f.exists()) return@withContext null
        parseDashboard(f.readText())?.takeIf { !it.isEmpty }?.let { it to f.lastModified() }
    }

    suspend fun loadHistoryCache(): Pair<LiveFile, Long>? = withContext(Dispatchers.IO) {
        val f = historyCache
        if (!f.exists()) return@withContext null
        parseLive(f.readText())?.let { it to f.lastModified() }
    }

    /** stats.json from the shared folder; on any 4xx (single-file share, no folder access) the link itself is tried. */
    suspend fun fetchStats(shareLink: String): FetchResult = withContext(Dispatchers.IO) {
        try {
            var reply: Reply? = null
            for (u in statsUrls(shareLink)) {
                reply = get(u, parseShare(shareLink)?.token)
                if (reply.code !in 400..499) break
            }
            val r = reply!!
            if (r.code !in 200..299) return@withContext FetchResult.Failed("Server answered HTTP ${r.code}")
            val data = parseDashboard(r.body)
            if (data == null || data.isEmpty) FetchResult.Empty
            else {
                statsCache.writeText(r.body)
                FetchResult.Ok(data)
            }
        } catch (e: Exception) {
            FetchResult.Failed(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
        }
    }

    suspend fun fetchHistory(shareLink: String, override: String): HistoryResult = withContext(Dispatchers.IO) {
        try {
            val url = historyUrl(shareLink, override) ?: return@withContext HistoryResult.NotShared
            val token = if (override.isBlank()) parseShare(shareLink)?.token else null
            val r = get(url, token)
            when {
                r.code == 404 -> HistoryResult.NotShared
                r.code !in 200..299 -> HistoryResult.Failed("Server answered HTTP ${r.code}")
                else -> parseLive(r.body)?.also { historyCache.writeText(r.body) }?.let { HistoryResult.Ok(it) } ?: HistoryResult.Empty
            }
        } catch (e: Exception) {
            HistoryResult.Failed(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
        }
    }

    /** Public Nextcloud WebDAV wants the share token as user name and an empty password. */
    private fun get(url: String, davToken: String?): Reply {
        val conn = URL(url.trim()).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", "StudioStats/2.1")
        conn.setRequestProperty("Accept", "application/json")
        if (davToken != null && "/public.php/dav/" in url) {
            conn.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString("$davToken:".toByteArray()))
        }
        try {
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            return Reply(code, body)
        } finally {
            conn.disconnect()
        }
    }
}
