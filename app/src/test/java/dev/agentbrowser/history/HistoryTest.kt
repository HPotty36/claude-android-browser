package dev.agentbrowser.history

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.HistoryDelegate

class HistoryTest {
    private val top = HistoryDelegate.VISIT_TOP_LEVEL

    @Test fun aPageOpenedInANormalTabIsRemembered() {
        assertTrue(shouldRecord("https://news.example/a", top, private = false))
        assertTrue(shouldRecord("http://plain.example/", top or HistoryDelegate.VISIT_REDIRECT_PERMANENT, private = false))
    }

    // A private tab leaves nothing behind; frames, the hop of a redirect and error pages are not pages the user went to.
    @Test fun whatTheUserDidNotOpenIsNot() {
        assertFalse(shouldRecord("https://news.example/a", top, private = true))
        assertFalse(shouldRecord("https://ads.example/frame", 0, private = false))
        assertFalse(shouldRecord("https://short.example/x", top or HistoryDelegate.VISIT_REDIRECT_SOURCE, private = false))
        assertFalse(shouldRecord("https://short.example/x", top or HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT, private = false))
        assertFalse(shouldRecord("https://down.example/", top or HistoryDelegate.VISIT_UNRECOVERABLE_ERROR, private = false))
        assertFalse(shouldRecord("about:blank", top, private = false))
        assertFalse(shouldRecord("data:text/html,hi", top, private = false))
        assertFalse(shouldRecord("resource://android/assets/start.html", top, private = false))
    }

    private val naver = HistoryEntry("https://www.naver.com/", "NAVER", visitedAt = 10, visits = 5)
    private val guide = HistoryEntry("https://example.com/nav", "Navigation guide", visitedAt = 20, visits = 1)
    private val old = HistoryEntry("https://old.example/", "Old page", visitedAt = 1, visits = 1)

    @Test fun suggestionsPutSitesStartingWithWhatIsTypedFirst() {
        val got = addressSuggestions("nav", bookmarks = listOf("네이버 지도" to "https://map.naver.com/"), history = listOf(guide, naver, old))
        assertEquals(
            listOf(
                Suggestion("NAVER", "https://www.naver.com/", bookmarked = false),
                Suggestion("네이버 지도", "https://map.naver.com/", bookmarked = true),
                Suggestion("Navigation guide", "https://example.com/nav", bookmarked = false),
            ),
            got,
        )
    }

    @Test fun suggestionsMatchTitlesInAnyLanguageAndShowEachAddressOnce() {
        val got = addressSuggestions(
            "지도",
            bookmarks = listOf("네이버 지도" to "https://map.naver.com/"),
            history = listOf(HistoryEntry("https://map.naver.com/", "네이버 지도", 5, 3)),
        )
        assertEquals(listOf(Suggestion("네이버 지도", "https://map.naver.com/", bookmarked = true)), got)
    }

    @Test fun nothingIsSuggestedForNothingTypedAndTheListIsShort() {
        assertEquals(emptyList<Suggestion>(), addressSuggestions("  ", emptyList(), listOf(naver)))
        val many = (1..20).map { HistoryEntry("https://site$it.example/", "Site $it", it.toLong(), 1) }
        assertEquals(6, addressSuggestions("site", emptyList(), many).size)
    }

    @Test fun visitsAreGroupedByDay() {
        val zone = ZoneId.of("Asia/Seoul")
        val now = ZonedDateTime.of(2026, 12, 19, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(VisitDay.Today, visitDay(at(19, 0), now, zone))
        assertEquals(VisitDay.Yesterday, visitDay(at(18, 23), now, zone))
        assertEquals(VisitDay.On(LocalDate.of(2026, 12, 17)), visitDay(at(17, 12), now, zone))
    }
}
