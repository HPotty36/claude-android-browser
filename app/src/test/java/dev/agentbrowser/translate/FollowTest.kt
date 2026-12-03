package dev.agentbrowser.translate

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A translated page that draws new text later keeps being translated. */
class FollowTest {
    /**
     * A page whose untranslated text is whatever [waiting] holds; text put back leaves it. Each read first makes
     * the next of [upcoming] happen, as a page changes between one report and the next.
     */
    private class LivePage : TranslatablePage {
        val waiting = mutableListOf<TextItem>()
        val applied = mutableMapOf<Int, String>()
        val upcoming = ArrayDeque<() -> Unit>()
        override suspend fun collect(maxChars: Int): List<TextItem> {
            upcoming.removeFirstOrNull()?.invoke()
            var size = 0
            return waiting.takeWhile { size += it.text.length; size <= maxChars }
        }
        override suspend fun apply(items: List<TextItem>) {
            items.forEach { item -> applied[item.id] = item.text; waiting.removeAll { it.id == item.id } }
        }
        override suspend fun restore() = Unit
    }

    private class Client(val fails: (String) -> Boolean = { false }) : TranslationClient {
        val calls = mutableListOf<List<String>>()
        override suspend fun translate(texts: List<String>, target: TranslateTarget): List<String> {
            calls += texts
            if (texts.any(fails)) throw IllegalStateException("no")
            return texts.map { "<$it>" }
        }
    }

    private var state: TranslationState = TranslationState.Translated
        set(value) {
            field = value
            states += value
        }
    private val states = mutableListOf<TranslationState>()

    /** Follows [page] through [changes], each reported once; the run ends when the reports do. */
    private suspend fun follow(page: LivePage, client: Client, vararg changes: () -> Unit, maxChars: Int = 1_000) {
        val reports = Channel<Unit>(Channel.UNLIMITED)
        for (change in changes) {
            page.upcoming += change
            reports.send(Unit)
        }
        reports.close()
        Translator(client).follow(page, { TranslateTarget.KOREAN }, reports, { state }, { state = it }, pauseMs = 0, maxChars = maxChars)
    }

    @Test fun textThePageAddsIsTranslated() = runBlocking {
        val page = LivePage()
        val client = Client()
        follow(page, client, { page.waiting += TextItem(1, "new") })
        assertEquals(mapOf(1 to "<new>"), page.applied)
        assertEquals(TranslationState.Translated, state)
    }

    // The ring in the address bar shows while new text is being translated, so a paragraph still in Japanese is
    // not mistaken for one that will stay that way.
    @Test fun theAddressBarShowsWorkWhileNewTextIsTranslated() = runBlocking {
        val page = LivePage()
        follow(page, Client(), { page.waiting += TextItem(1, "new") })
        assertEquals(listOf(TranslationState.Working(0, 1), TranslationState.Working(1, 1), TranslationState.Translated), states)
    }

    @Test fun aReportWithNothingNewAsksNothing() = runBlocking {
        val client = Client()
        follow(LivePage(), client, {})
        assertTrue(client.calls.isEmpty())
        assertEquals(TranslationState.Translated, state)
        assertTrue(states.isEmpty())
    }

    // Asking again on every change for text that fails would cost the user each time the page moves.
    @Test fun textThatCannotBeTranslatedMarksThePageAndEndsFollowing() = runBlocking {
        val page = LivePage()
        val client = Client(fails = { it == "bad" })
        follow(page, client, { page.waiting += TextItem(1, "bad") }, { page.waiting += TextItem(2, "good") })
        assertEquals(1, client.calls.size)
        assertEquals(TranslationState.PartlyTranslated(missed = 1), state)
    }

    // The run before missed some text: the next report asks for it again with the new text.
    @Test fun aPartlyTranslatedPageThatGetsEverythingIsTranslated() = runBlocking {
        state = TranslationState.PartlyTranslated(missed = 1)
        val page = LivePage().apply { waiting += TextItem(1, "missed") }
        follow(page, Client(), { page.waiting += TextItem(2, "new") })
        assertEquals(mapOf(1 to "<missed>", 2 to "<new>"), page.applied)
        assertEquals(TranslationState.Translated, state)
    }

    @Test fun aPageShownInItsOwnLanguageIsNotFollowed() = runBlocking {
        state = TranslationState.Off
        val page = LivePage()
        val client = Client()
        follow(page, client, { page.waiting += TextItem(1, "new") })
        assertTrue(client.calls.isEmpty())
    }

    // A page that never stops adding text (a live feed) is translated up to a point, not without end.
    @Test fun followingStopsOnceItsShareOfTextIsSpent() = runBlocking {
        val page = LivePage()
        val client = Client()
        follow(
            page, client,
            { page.waiting += TextItem(1, "abcd") },
            { page.waiting += TextItem(2, "efgh") },
            maxChars = 6,
        )
        assertEquals(listOf(listOf("abcd")), client.calls)
        assertEquals(mapOf(1 to "<abcd>"), page.applied)
    }
}
