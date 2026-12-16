package de.neuperti.studiostats.ui

/** `lumorvoll-studio://<section>[/<id>]`, as opened by the home-screen widgets. */
data class DeepLink(val section: String, val id: Long? = null)

const val DEEP_LINK_SCHEME = "lumorvoll-studio"

fun deepLinkUri(section: String, id: Long? = null): String = "$DEEP_LINK_SCHEME://$section" + (id?.let { "/$it" } ?: "")

private val SECTIONS = setOf("home", "upcoming", "comments", "gigs", "formats", "overview", "content", "ideas", "history", "posts", "settings")

/** Null for anything that is not one of our links; an id that is not a number is dropped (the section still opens). */
fun parseDeepLink(uri: String?): DeepLink? {
    val s = uri?.trim() ?: return null
    if (!s.startsWith("$DEEP_LINK_SCHEME://", ignoreCase = true)) return null
    val rest = s.substring(DEEP_LINK_SCHEME.length + 3).substringBefore('?').substringBefore('#').trim('/')
    val section = rest.substringBefore('/').lowercase()
    if (section !in SECTIONS) return null
    return DeepLink(section, rest.substringAfter('/', "").substringBefore('/').toLongOrNull())
}

/** Where a link leads: tab, optional sub-tab, optional detail ([sub] as in NavInit) and a comment to reply to. */
data class NavTarget(val main: MainTab, val stats: StatsTab? = null, val gigs: GigsTab? = null, val sub: String? = null, val replyTo: Long? = null)

/** The ids of what is loaded, so a link to something that is not there opens its list instead of an empty editor. */
data class KnownIds(val gigs: Set<Long> = emptySet(), val formats: Set<Long> = emptySet(), val ideas: Set<Long> = emptySet(), val comments: Set<Long> = emptySet())

fun DeepLink.target(known: KnownIds = KnownIds()): NavTarget? = when (section) {
    "home" -> NavTarget(MainTab.Home)
    "upcoming" -> NavTarget(MainTab.Stats, stats = StatsTab.Upcoming)
    "overview" -> NavTarget(MainTab.Stats, stats = StatsTab.Overview)
    "history" -> NavTarget(MainTab.Stats, stats = StatsTab.History)
    "posts" -> NavTarget(MainTab.Stats, stats = StatsTab.Posts)
    "content" -> NavTarget(MainTab.Stats, stats = StatsTab.Content, sub = id?.let { "content:$it" })
    "comments" -> NavTarget(MainTab.Comments, replyTo = id?.takeIf { it in known.comments })
    "ideas" -> NavTarget(MainTab.Ideas, sub = id?.takeIf { it in known.ideas }?.let { "idea:$it" })
    "gigs" -> NavTarget(MainTab.Gigs, gigs = GigsTab.Gigs, sub = id?.takeIf { it in known.gigs }?.let { "gig:$it" })
    "formats" -> NavTarget(MainTab.Gigs, gigs = GigsTab.Formats, sub = id?.takeIf { it in known.formats }?.let { "format:$it" })
    "settings" -> NavTarget(MainTab.Home, sub = "settings")
    else -> null
}
