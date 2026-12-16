package de.neuperti.studiostats.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One suggestion for "Apply next": the format, why it comes up, and whether the user pinned it. */
data class ApplyCandidate(val format: SciFormat, val reason: String, val pinned: Boolean)

/** Days from [today] to the format's deadline, or null when it has none. */
fun SciFormat.daysToDeadline(today: LocalDate): Int? = deadlineDay?.let { ChronoUnit.DAYS.between(today, it).toInt() }

/** "Deadline in N days." / "No fixed deadline: apply any time.", prefixed "Pinned by you." for pinned formats. */
fun applyReason(f: SciFormat, today: LocalDate): String {
    val base = when (val n = f.daysToDeadline(today)) {
        null -> "No fixed deadline: apply any time."
        0 -> "Deadline today."
        1 -> "Deadline in 1 day."
        else -> "Deadline in $n days."
    }
    return if (f.isPinned()) "Pinned by you. $base" else base
}

/**
 * Formats worth applying to, best first (the deterministic fallback of the Mac app): open today, not gone from the
 * research, status new or interesting; pinned first, then nearest deadline (none last), then name.
 */
fun applyNextCandidates(formats: List<SciFormat>, today: LocalDate): List<ApplyCandidate> =
    formats.filter { it.isOpen(today) && !it.missing && it.myStatus in setOf("new", "interesting") }
        .sortedWith(compareBy<SciFormat> { if (it.isPinned()) 0 else 1 }
            .thenBy { it.deadlineDay?.toEpochDay() ?: Long.MAX_VALUE }
            .thenBy { it.name.lowercase() })
        .map { ApplyCandidate(it, applyReason(it, today), it.isPinned()) }
