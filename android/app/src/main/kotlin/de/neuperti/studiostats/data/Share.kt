package de.neuperti.studiostats.data

const val DEFAULT_SHARE = "https://nx27839.your-storageshare.de/s/w8xsiYfnbcaycoe"

private val shareRe = Regex("""^(https?://[^/?#]+(?:/[^?#]*?)?)/s/([A-Za-z0-9]+)(?:/download)?/?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)

/** Nextcloud public share: [base] is "https://HOST" (plus a sub-path if any), [token] the share token. */
data class Share(val base: String, val token: String) {
    val link get() = "$base/s/$token"
    val download get() = "$link/download"
    fun davFile(name: String) = "$base/public.php/dav/files/$token/$name"
}

/** Parses https://HOST/s/TOKEN, with or without a trailing /download or slash. Null if it is not a share link. */
fun parseShare(link: String): Share? = shareRe.matchEntire(link.trim())?.let { Share(it.groupValues[1], it.groupValues[2]) }

/** Old settings stored the single-file link ".../s/TOKEN/download": turn it (or any share form) into the plain share link. */
fun normalizeShareLink(saved: String): String = parseShare(saved)?.link ?: saved.trim()

/** Where to look for stats.json: the shared folder first, then the link itself as a single-file share. */
fun statsUrls(shareLink: String): List<String> = parseShare(shareLink)?.let { listOf(it.davFile("stats.json"), it.download) } ?: listOf(shareLink.trim())

/** The history file: the override link if set (a /s/TOKEN link becomes /s/TOKEN/download), else live.json in the shared folder. */
fun historyUrl(shareLink: String, override: String?): String? {
    val o = override?.trim().orEmpty()
    if (o.isNotEmpty()) return parseShare(o)?.download ?: o
    return parseShare(shareLink)?.davFile("live.json")
}
