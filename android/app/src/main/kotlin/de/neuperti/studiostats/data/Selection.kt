package de.neuperti.studiostats.data

/**
 * Multi-select state of a list. Selection mode is "at least one item selected": entering selects the first item,
 * deselecting the last one leaves the mode.
 */
data class Selection<K>(val selected: Set<K> = emptySet()) {
    val active get() = selected.isNotEmpty()
    val size get() = selected.size
    operator fun contains(k: K) = k in selected

    fun enter(k: K) = Selection(setOf(k))
    fun toggle(k: K) = Selection(if (k in selected) selected - k else selected + k)
    fun selectAll(all: Collection<K>) = Selection(all.toSet())
    fun exit() = Selection<K>()
    /** Forgets items that are no longer in the list. */
    fun retain(existing: Collection<K>) = Selection(selected.intersect(existing.toSet()))
}
