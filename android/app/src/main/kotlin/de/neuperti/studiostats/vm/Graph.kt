package de.neuperti.studiostats.vm

import android.content.Context
import de.neuperti.studiostats.data.*
import de.neuperti.studiostats.data.dataStore
import java.io.File

/** Process-wide singletons: settings (with the encrypted key), the API client and the ideas cache. */
class AppGraph(ctx: Context) {
    val settings = ApiSettings(ctx.dataStore, androidKeyStoreCipher())
    val api = ApiClient(config = { settings.config() })
    val hiddenUrls = DataStoreHiddenUrlStore(ctx.dataStore)
    val ideasCache = IdeasCache(File(ctx.filesDir, "ideas-cache.json"))
    val gigsCache = GigsCache(File(ctx.filesDir, "gigs-cache.json"))
    val formatsCache = FormatsCache(File(ctx.filesDir, "formats-cache.json"))
}

object Graph {
    @Volatile private var g: AppGraph? = null
    fun get(ctx: Context): AppGraph = g ?: synchronized(this) { g ?: AppGraph(ctx.applicationContext).also { g = it } }
}
