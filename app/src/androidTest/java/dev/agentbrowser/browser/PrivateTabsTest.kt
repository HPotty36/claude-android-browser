package dev.agentbrowser.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

/** Tabs that keep nothing once closed, and clearing what normal tabs kept. */
@RunWith(AndroidJUnit4::class)
class PrivateTabsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as App
    private val server = MockWebServer()
    private lateinit var controller: BrowserController
    private val opened = mutableListOf<Long>()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when {
                    request.path!!.startsWith("/popup") -> "<script>window.open('/child')</script>"
                    else -> "<p>hello</p>"
                }
                return MockResponse().setHeader("content-type", "text/html; charset=utf-8")
                    .setHeader("set-cookie", "visit=1; Max-Age=3600; Path=/")
                    .setBody("<!doctype html><html><head><meta charset=\"utf-8\"><title>t</title></head><body>$body</body></html>")
            }
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
    }

    @After fun stop() {
        instrumentation.runOnMainSync {
            controller.setPrivateTabs(true)
            opened.forEach { controller.close(it) }
        }
        server.shutdown()
    }

    private fun newTab(private: Boolean? = null): Tab {
        lateinit var tab: Tab
        instrumentation.runOnMainSync { tab = if (private == null) controller.newTab() else controller.newTab(private = private) }
        opened += tab.id
        return tab
    }

    private fun open(path: String): RecordedRequest {
        val url = server.url(path).toString()
        instrumentation.runOnMainSync { controller.load(url) }
        runBlocking { withTimeout(30_000) { while (controller.pageDriver.snapshot().url != url) delay(200) } }
        while (true) {
            val request = server.takeRequest(10, TimeUnit.SECONDS) ?: error("No request for $path")
            if (request.path == path) return request
        }
    }

    @Test fun newTabsArePrivateUntilTurnedOff() {
        assertTrue(newTab().private)
        instrumentation.runOnMainSync { controller.setPrivateTabs(false) }
        assertFalse(newTab().private)
        assertTrue(newTab(private = true).private)
    }

    // The page script that lets Claude and translation read the page runs in private tabs too.
    @Test fun aPrivateTabsPageCanBeRead() = runBlocking {
        newTab(private = true)
        open("/read?t=${System.nanoTime()}")
        assertTrue(controller.pageDriver.snapshot().text.contains("hello"))
    }

    // Each kind of tab has a conversation of its own, and neither may read or press anything in the other's tabs.
    @Test fun thePrivateConversationCannotReachANormalTab() = runBlocking {
        newTab(private = false)
        open("/normal?t=${System.nanoTime()}")
        assertTrue(controller.pageDriverFor(private = false).snapshot().text.contains("hello"))
        val reached = runCatching { controller.pageDriverFor(private = true).snapshot() }
        assertTrue(reached.exceptionOrNull() is IllegalStateException)
    }

    // A window a private page opens is private too; otherwise the page could carry what it knows out of it.
    @Test fun aWindowOpenedFromAPrivateTabIsPrivate() = runBlocking {
        val tab = newTab(private = true)
        val before = controller.tabs.value.size
        // The app blocks windows a page opens by itself; this one is let through so the new tab can be checked.
        tab.session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onPopupPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.PopupPrompt) =
                GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        }
        val url = server.url("/popup?t=${System.nanoTime()}").toString()
        instrumentation.runOnMainSync {
            tab.session.load(GeckoSession.Loader().uri(url).flags(GeckoSession.LOAD_FLAGS_ALLOW_POPUPS))
        }
        withTimeout(10_000) { while (controller.tabs.value.size == before) delay(100) }
        val child = controller.tabs.value.last()
        opened += child.id
        assertTrue(child.private)
    }

    @Test fun clearingBrowsingDataForgetsCookies() {
        newTab(private = false)
        open("/first?t=1")
        assertEquals("visit=1", open("/second?t=2").getHeader("Cookie"))
        val done = CompletableDeferred<Unit>()
        instrumentation.runOnMainSync { controller.clearBrowsingData { done.complete(Unit) } }
        runBlocking { withTimeout(10_000) { done.await() } }
        assertNull(open("/third?t=3").getHeader("Cookie"))
    }
}
