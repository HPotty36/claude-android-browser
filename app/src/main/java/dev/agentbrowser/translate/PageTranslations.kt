package dev.agentbrowser.translate

import dev.agentbrowser.browser.Tab
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Where a tab's translation stands. */
sealed interface TranslationState {
    data object Off : TranslationState
    /** [done] of [total] requests have come back; both are 0 while the page is still being read. */
    data class Working(val done: Int, val total: Int) : TranslationState
    data object Translated : TranslationState
    /** Translated, except [missed] pieces whose requests failed; asking again translates just those. */
    data class PartlyTranslated(val missed: Int) : TranslationState
    data object Failed : TranslationState
}

/** Where a tab stands after a run that ended with [result], when it stood at [before] as the run began. */
fun translationOutcome(before: TranslationState, result: TranslationResult): TranslationState {
    val shown = before == TranslationState.Translated || before is TranslationState.PartlyTranslated
    return when {
        result.total == 0 -> if (shown) TranslationState.Translated else TranslationState.Off
        result.translated == result.total -> TranslationState.Translated
        result.translated == 0 && !shown -> TranslationState.Failed
        else -> TranslationState.PartlyTranslated(missed = result.total - result.translated)
    }
}

/** Translates tabs: by itself when a page opens in a foreign language, or when asked. */
class PageTranslations(
    private val translator: Translator,
    private val scope: CoroutineScope,
    private val automatic: () -> Boolean,
    private val target: () -> TranslateTarget,
    private val hasKey: () -> Boolean,
) {
    /** A page finished loading. Translates it if it is in a language the user is not expected to read. */
    fun onPageLoaded(tab: Tab) {
        // Private tabs never send page text out automatically; the user can still translate manually.
        if (tab.private || !automatic() || !hasKey() || tab.translation.value != TranslationState.Off) return
        start(tab) {
            val page = tab.driver.pageLanguage()
            // A sign-in page is left alone: nothing on it is sent anywhere unless the user asks.
            page != null && !page.hasPasswordField && translatesByItself(detectLanguage(page.lang, page.sample))
        }
    }

    /** Translates the tab's page now. False when there is no API key to do it with. */
    fun translate(tab: Tab): Boolean {
        if (!hasKey()) return false
        start(tab) { true }
        return true
    }

    /**
     * Translates the tab's page if [wanted], then goes on translating what the page draws later (a header that
     * appears after loading, a paragraph a script draws again, comments loaded further down) while it is shown
     * translated. The job ends with the page: a new page, the original shown again, or the tab closed.
     */
    private fun start(tab: Tab, wanted: suspend () -> Boolean) {
        val previous = tab.translationJob
        previous?.cancel()
        tab.translationJob = scope.launch {
            previous?.join()
            if (!wanted()) return@launch
            val changes = Channel<Unit>(Channel.CONFLATED)
            // Listening starts before the page is read, so text drawn while the first requests are out is not missed.
            val listening = launch(start = CoroutineStart.UNDISPATCHED) { tab.driver.changes.collect { changes.trySend(Unit) } }
            try {
                run(tab)
                translator.follow(tab.driver, target, changes, { tab.translation.value }, tab::setTranslation)
            } finally {
                listening.cancel()
            }
        }
    }

    fun showOriginal(tab: Tab) {
        val previous = tab.translationJob
        previous?.cancel()
        tab.setTranslation(TranslationState.Off)
        tab.translationJob = scope.launch {
            previous?.join()
            tab.driver.restore()
            tab.setTranslation(TranslationState.Off)
        }
    }

    private suspend fun run(tab: Tab) {
        val before = tab.translation.value
        tab.setTranslation(TranslationState.Working(0, 0))
        val state = try {
            // Text read while the page is still redrawing itself would be translated for nothing.
            tab.driver.awaitQuiet()
            val result = translator.translate(tab.driver, target()) { done, total ->
                tab.setTranslation(TranslationState.Working(done, total))
            }
            translationOutcome(before, result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The page could not be read: what an earlier run put on it is still there.
            if (before is TranslationState.PartlyTranslated) before else TranslationState.Failed
        }
        tab.setTranslation(state)
    }
}
