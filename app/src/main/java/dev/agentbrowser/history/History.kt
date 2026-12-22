package dev.agentbrowser.history

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.mozilla.geckoview.GeckoSession.HistoryDelegate

/** A page in the history: where it is, what it is called, when it was last opened and how often. */
data class HistoryEntry(val url: String, val title: String, val visitedAt: Long, val visits: Int)

/** The longest address kept. Longer ones carry data rather than lead somewhere, and Android cannot read back a huge row. */
private const val MAX_URL = 8_000

/**
 * Whether opening [url] goes into the history: a page the user went to, in a normal tab. Frames inside a page,
 * the first hop of a redirect and pages that failed to load are not; a private tab leaves nothing behind.
 */
fun shouldRecord(url: String, flags: Int, private: Boolean): Boolean {
    if (private || url.length > MAX_URL) return false
    if ((flags and HistoryDelegate.VISIT_TOP_LEVEL) == 0) return false
    val skipped = HistoryDelegate.VISIT_REDIRECT_SOURCE or HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT or HistoryDelegate.VISIT_UNRECOVERABLE_ERROR
    if ((flags and skipped) != 0) return false
    return url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
}

/** A page offered while an address is typed. */
data class Suggestion(val title: String, val url: String, val bookmarked: Boolean)

/** The address without its scheme and "www.", which people type or leave out as they like. */
private fun bare(url: String): String = url.lowercase().substringAfter("://").removePrefix("www.")

/** The most of what is typed that is searched for: a pasted text can be longer than the database takes. */
const val MAX_QUERY = 200

/** What to look for in the history for what is typed in the address bar. */
fun historyQuery(typed: String): String = bare(typed.trim()).take(MAX_QUERY)

/**
 * Pages to offer for what is typed in the address bar, from [bookmarks] (title to address) and [history]: those
 * whose address starts with it first, then those whose title or address has it anywhere; bookmarks before other
 * pages, then the most visited. Each address is offered once.
 */
fun addressSuggestions(
    query: String,
    bookmarks: List<Pair<String, String>>,
    history: List<HistoryEntry>,
    limit: Int = 6,
): List<Suggestion> {
    val typed = historyQuery(query)
    if (typed.isEmpty()) return emptyList()
    data class Candidate(val suggestion: Suggestion, val visits: Int, val visitedAt: Long)
    val byUrl = linkedMapOf<String, Candidate>()
    bookmarks.forEach { (title, url) -> byUrl[url] = Candidate(Suggestion(title, url, bookmarked = true), 0, 0) }
    history.forEach { entry ->
        val known = byUrl[entry.url]
        byUrl[entry.url] = if (known != null) {
            known.copy(visits = entry.visits, visitedAt = entry.visitedAt)
        } else {
            Candidate(Suggestion(entry.title.ifBlank { entry.url }, entry.url, bookmarked = false), entry.visits, entry.visitedAt)
        }
    }
    fun rank(candidate: Candidate): Int? {
        val address = bare(candidate.suggestion.url)
        return when {
            address.startsWith(typed) -> 0
            candidate.suggestion.title.lowercase().contains(typed) || address.contains(typed) -> 1
            else -> null
        }
    }
    return byUrl.values
        .mapNotNull { candidate -> rank(candidate)?.let { it to candidate } }
        .sortedWith(
            compareBy<Pair<Int, Candidate>> { it.first }
                .thenByDescending { it.second.suggestion.bookmarked }
                .thenByDescending { it.second.visits }
                .thenByDescending { it.second.visitedAt },
        )
        .take(limit)
        .map { it.second.suggestion }
}

/** The heading a visit is listed under. */
sealed interface VisitDay {
    data object Today : VisitDay
    data object Yesterday : VisitDay
    data class On(val date: LocalDate) : VisitDay
}

fun visitDay(visitedAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): VisitDay {
    val day = Instant.ofEpochMilli(visitedAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (day) {
        today -> VisitDay.Today
        today.minusDays(1) -> VisitDay.Yesterday
        else -> VisitDay.On(day)
    }
}
