package de.neuperti.studiostats.data

/** The four Kanban columns of the Ideas tab, in Luca's order. [action] is what `POST /v1/ideas/board` needs to move an idea there. */
enum class IdeaColumn(val title: String, val hint: String, val action: String, val board: String) {
    Inbox("Inbox", "New from the research run or added by you, not sorted yet.", "unpin", "none"),
    Pinned("Pinned", "Your shortlist: the ideas you'll make next.", "pin", "pinned"),
    Backlog("Backlog", "Worth keeping, but not now.", "backlog", "backlogged"),
    Archive("Archive", "Set aside. Move back out any time.", "discard", "discarded"),
}

/** pinned -> Pinned, backlogged -> Backlog, discarded -> Archive, everything else -> Inbox. */
fun Idea.column(): IdeaColumn = when (board) {
    "pinned" -> IdeaColumn.Pinned
    "backlogged" -> IdeaColumn.Backlog
    "discarded" -> IdeaColumn.Archive
    else -> IdeaColumn.Inbox
}

fun columnOfAction(action: String): IdeaColumn = IdeaColumn.entries.firstOrNull { it.action == action } ?: if (action == "restore") IdeaColumn.Backlog else IdeaColumn.Inbox

enum class IdeaSort(val label: String) {
    Newest("Newest"), Oldest("Oldest"), HighestScore("Highest score"), LeastCrowded("Least crowded first"), TitleAZ("Title A–Z");

    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: Newest }
}

private fun Idea.added(): String = (addedAt ?: createdAt).orEmpty()

fun List<Idea>.sortedBy(sort: IdeaSort): List<Idea> = when (sort) {
    IdeaSort.Newest -> sortedByDescending { it.added() }
    IdeaSort.Oldest -> sortedWith(compareBy<Idea> { it.added().isEmpty() }.thenBy { it.added() })
    IdeaSort.HighestScore -> sortedWith(compareByDescending<Idea> { it.score != null }.thenByDescending { it.score ?: 0.0 }.thenByDescending { it.added() })
    IdeaSort.LeastCrowded -> sortedWith(compareBy<Idea> { it.sat == null }.thenBy { it.sat ?: 0 }.thenByDescending { it.added() })
    IdeaSort.TitleAZ -> sortedBy { it.title.lowercase() }
}

/** How crowded YouTube already is for an idea (research `sat`, 0-100): three levels, word only on cards. */
enum class SatLevel(val word: String, val bars: Int) {
    Open("Open field", 1), Some("Some competition", 2), Crowded("Crowded", 3);

    companion object { fun of(sat: Int): SatLevel = if (sat <= 30) Open else if (sat <= 60) Some else Crowded }
}

fun satExplanation(sat: Int) = "How many YouTube videos already cover this topic: $sat of 100 (from the research run)."
