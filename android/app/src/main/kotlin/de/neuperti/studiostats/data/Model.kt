package de.neuperti.studiostats.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Everything is nullable/defaulted so unknown or missing fields never crash parsing. */
@Serializable
data class Dashboard(
    val schema: Int? = null,
    val generated: String? = null,
    val today: String? = null,
    val weeks: List<String> = emptyList(),
    @SerialName("latest_week") val latestWeek: String? = null,
    val platforms: List<Platform> = emptyList(),
    val weekly: List<Weekly> = emptyList(),
    val posts: List<Post> = emptyList(),
    val upcoming: List<Upcoming> = emptyList(),
    val analyst: List<Analyst> = emptyList(),   // optional, newest week first
    @SerialName("plan_file") val planFile: String? = null,
    @SerialName("mirror_read_at") val mirrorReadAt: String? = null,
) {
    val isEmpty get() = weekly.isEmpty() && posts.isEmpty() && upcoming.isEmpty() && platforms.isEmpty()
}

@Serializable
data class Platform(
    val key: String = "",
    val name: String? = null,
    val role: String? = null,
    val studio: String? = null,
    val profile: String? = null,
    @SerialName("views_means") val viewsMeans: String? = null,
)

@Serializable
data class Weekly(
    val week: String = "",
    val platform: String = "",
    val views: Double? = null,
    val reach: Double? = null,
    @SerialName("watch_h") val watchH: Double? = null,
    val followers: Double? = null,
    @SerialName("followers_gained") val followersGained: Double? = null,
    val interactions: Double? = null,
    val posts: Double? = null,
    val note: String? = null,
    val partial: Boolean? = null,
    @SerialName("as_of") val asOf: String? = null,
)

@Serializable
data class Post(
    @SerialName("read_on") val readOn: String? = null,
    val week: String? = null,
    val platform: String = "",
    val title: String? = null,
    val type: String? = null,
    val published: String? = null,
    val views: Double? = null,
    val reach: JsonElement? = null, // number OR free text such as "3.6K impressions"
    @SerialName("avg_watch") val avgWatch: String? = null,
    val likes: Double? = null,
    val comments: Double? = null,
    val shares: Double? = null,
    val saves: Double? = null,
    val follows: Double? = null,
    val url: String? = null,
) {
    val firstLine get() = title?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: "(untitled)"
    val reachText get() = (reach as? JsonPrimitive)?.let { p -> p.doubleOrNull?.let(::compact) ?: p.contentOrNull }
}

@Serializable
data class Upcoming(
    val date: String = "",
    val time: String? = null,
    val platform: String = "",
    val title: String? = null,
    val type: String? = null,
    val done: Boolean = false,
)

/** stats.json with the server's Analyst weeks when there are any (they replace the file's copy). */
fun Dashboard?.withAnalyst(a: List<Analyst>?): Dashboard? = if (this == null || a.isNullOrEmpty()) this else copy(analyst = a)

/** The weekly Analyst summary (optional in stats.json, newest first). */
@Serializable
data class Analyst(
    val week: String = "",
    val title: String? = null,
    val summary: String? = null,
    val shows: List<String> = emptyList(),
    val lessons: List<String> = emptyList(),
    val decisions: List<String> = emptyList(),
)

private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

/** Returns null for blank, malformed, or structurally wrong content (never throws). */
fun parseDashboard(text: String): Dashboard? {
    if (text.isBlank()) return null
    return runCatching { json.decodeFromString<Dashboard>(text) }.getOrNull()
}
