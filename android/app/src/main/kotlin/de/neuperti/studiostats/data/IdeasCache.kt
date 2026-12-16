package de.neuperti.studiostats.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
data class IdeasSnapshot(val serverTime: String? = null, val items: List<Idea> = emptyList(), val seenAt: String? = null, val sort: String? = null)

/** Ideas kept in one JSON file so the tab works offline and shows instantly. */
class IdeasCache(private val file: File) {
    fun load(): IdeasSnapshot = runCatching { apiJson.decodeFromString<IdeasSnapshot>(file.readText()) }.getOrDefault(IdeasSnapshot())

    fun save(s: IdeasSnapshot) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(apiJson.encodeToString(s))
            tmp.renameTo(file)
        }
    }
}

/** Applies an incremental `since` answer: soft-deleted ideas are removed, the rest replaces or is added. */
fun List<Idea>.applySync(changes: List<Idea>): List<Idea> {
    val deleted = changes.filter { it.deletedAt != null }.map { it.id }.toSet()
    return filter { it.id !in deleted }.mergeById(changes.filter { it.deletedAt == null }) { it.id }.sortedByDescending { it.updatedAt.orEmpty() }
}
