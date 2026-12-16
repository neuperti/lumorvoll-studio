package de.neuperti.studiostats.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first

/** Urls hidden from the Nextcloud-based lists (their rows have no server ids). */
interface HiddenUrlStore {
    suspend fun load(): Set<String>
    suspend fun save(urls: Set<String>)
}

class MemoryHiddenUrlStore(private var urls: Set<String> = emptySet()) : HiddenUrlStore {
    override suspend fun load() = urls
    override suspend fun save(urls: Set<String>) { this.urls = urls }
}

private val HIDDEN_URLS = stringSetPreferencesKey("hidden_urls")

class DataStoreHiddenUrlStore(private val store: DataStore<Preferences>) : HiddenUrlStore {
    override suspend fun load(): Set<String> = store.data.first()[HIDDEN_URLS] ?: emptySet()
    override suspend fun save(urls: Set<String>) { store.edit { if (urls.isEmpty()) it.remove(HIDDEN_URLS) else it[HIDDEN_URLS] = urls } }
}

/** Same url, whatever the surrounding whitespace or a trailing slash. */
fun normUrl(u: String): String = u.trim().trimEnd('/')

/** Is this url (compared without trailing slash) in the set of hidden urls? */
fun isUrlHidden(url: String?, hidden: Set<String>): Boolean = !url.isNullOrBlank() && hidden.isNotEmpty() && hidden.any { normUrl(it) == normUrl(url) }

fun Post.isHiddenBy(hidden: Set<String>) = isUrlHidden(url, hidden)

/** The dashboard without the hidden posts. Platform totals (weekly) come from stats.json and stay as they are. */
fun Dashboard.withoutHidden(hidden: Set<String>): Dashboard = if (hidden.isEmpty()) this else copy(posts = posts.filterNot { it.isHiddenBy(hidden) })

/** Live history entries (one per post) minus the hidden ones. */
fun LiveFile.withoutHidden(hidden: Set<String>): LiveFile =
    if (hidden.isEmpty()) this else copy(items = items.filterNot { e -> isUrlHidden(e.url, hidden) })
