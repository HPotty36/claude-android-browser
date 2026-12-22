package dev.agentbrowser.page

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page cannot answer while the user is answering its dialog, and that time is not held against it. */
@OptIn(ExperimentalCoroutinesApi::class)
class DialogWatchTest {
    private val watch = DialogWatch()

    @Test fun aPageThatAnswersInTimeIsHeard() = runTest {
        assertEquals("hi", watch.within(10_000) { delay(3_000); "hi" })
    }

    @Test fun aSilentPageIsGivenUpOn() = runTest {
        assertEquals(null, watch.within(10_000) { CompletableDeferred<String>().await() })
        assertEquals(10_000, currentTime)
    }

    // Claude taps Delete, the page asks "Sure?", and the user takes a minute. Giving up would have Claude tap again.
    @Test fun aPageWaitingForTheUserIsWaitedFor() = runTest {
        val reply = CompletableDeferred<String>()
        launch {
            delay(1_000)
            watch.opened()
            delay(60_000)
            watch.answered()
            delay(500)
            reply.complete("deleted")
        }
        assertEquals("deleted", watch.within(10_000) { reply.await() })
        assertEquals(61_500, currentTime)
    }

    @Test fun thePageHasItsFullTimeAgainOnceTheUserHasAnswered() = runTest {
        val given = async { watch.within(10_000) { CompletableDeferred<String>().await() } }
        delay(9_000)
        watch.opened()
        delay(5_000)
        watch.answered()
        assertEquals(null, given.await())
        assertEquals(24_000, currentTime)
    }

    @Test fun dialogsAreCountedSoAnActionCanSayItMetOne() {
        assertFalse(watch.isOpen)
        val before = watch.shown
        watch.opened()
        assertTrue(watch.isOpen)
        watch.answered()
        assertFalse(watch.isOpen)
        assertEquals(1, watch.shown - before)
        watch.answered()
        assertFalse("an answer too many does not count against the next dialog", watch.isOpen)
        watch.opened()
        assertTrue(watch.isOpen)
    }
}
