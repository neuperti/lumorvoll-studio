package de.neuperti.studiostats.data

/**
 * What a content item is, and which platforms it should end up on (from the upload plan, Dec 2026):
 * shorts = YouTube + Instagram + their mirrors Dailymotion, Pixelfed, Loops (LinkedIn only for some, so not expected);
 * long videos = YouTube + PeerTube + Dailymotion; carousels = Instagram + Pixelfed; posts have no fixed set.
 * Mastodon boosts the Pixelfed and PeerTube copies; the server files each boost under the item it boosts.
 */
enum class ContentKind(val key: String, val label: String, val expected: List<String>) {
    Short("short", "Short", listOf("youtube", "instagram", "dailymotion", "pixelfed", "loops", "mastodon")),
    Long("long", "Long", listOf("youtube", "peertube", "dailymotion", "mastodon")),
    Carousel("carousel", "Carousel", listOf("instagram", "pixelfed", "mastodon")),
    Post("post", "Post", emptyList()),
    Other("other", "Other", emptyList());

    companion object {
        fun of(key: String?): ContentKind = when (key) {
            "short" -> Short; "long" -> Long; "carousel" -> Carousel; "post", "text" -> Post; else -> Other
        }
    }
}

/** Fixed order for greyed-out (expected but missing) platforms (Luca, 15 Dec 2026). */
val MISSING_ORDER = listOf("instagram", "youtube", "linkedin", "mastodon", "dailymotion", "peertube", "pixelfed", "loops")

/** Luca's default platform order everywhere platforms are listed, unless a value sort (views, ...) decides. */
val PLATFORM_ORDER = MISSING_ORDER

fun platformRank(p: String): Int = PLATFORM_ORDER.indexOf(p).let { if (it < 0) PLATFORM_ORDER.size else it }

/** Sorted into [PLATFORM_ORDER]; unknown platforms keep their relative order at the end. */
fun <T> List<T>.inPlatformOrder(key: (T) -> String): List<T> = sortedBy { platformRank(key(it)) }
fun List<String>.inPlatformOrder(): List<String> = inPlatformOrder { it }

/**
 * Where an item should end up: the platforms the upload plan lists for it when the server knows them (so LinkedIn
 * only for shorts planned there, and no mirrors for shorts from before the mirrors), plus Mastodon when a Pixelfed or
 * PeerTube copy is planned (it boosts those; the plan has no Mastodon rows). Otherwise the kind's usual set.
 */
fun expectedPlatforms(kind: ContentKind, planned: List<String>): List<String> {
    if (planned.isEmpty()) return kind.expected
    val boost = "mastodon" in kind.expected && planned.any { it == "pixelfed" || it == "peertube" }
    return (planned + if (boost) listOf("mastodon") else emptyList()).distinct()
}

/**
 * Platforms to show for an item: where it is, in the order given (most views first), then where it should be but
 * isn't yet, always in MISSING_ORDER.
 */
fun platformsWithMissing(kind: ContentKind, present: List<String>, planned: List<String> = emptyList()): List<Pair<String, Boolean>> {
    val missing = expectedPlatforms(kind, planned).filter { it !in present }.sortedBy { MISSING_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
    return present.distinct().map { it to true } + missing.map { it to false }
}

/** Skip rate as a percent: Instagram reports a percent (23.9), a fraction (0.239) is scaled up. */
fun skipPct(v: Double): Double = if (v > 1.0) v else v * 100
