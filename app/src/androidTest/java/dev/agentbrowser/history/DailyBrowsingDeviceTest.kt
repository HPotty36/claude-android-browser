package dev.agentbrowser.history

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.MainActivity
import dev.agentbrowser.browser.BrowserController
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** History, finding text on a page, and a video going full screen. */
@RunWith(AndroidJUnit4::class)
class DailyBrowsingDeviceTest {
    private val server = MockWebServer()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as App
    private lateinit var controller: BrowserController
    private lateinit var screen: ActivityScenario<MainActivity>

    private val page = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>Fruit stand</title></head><body>
        <button style="position: fixed; top: 0; left: 0; width: 100vw; height: 40vh"
          onclick="document.documentElement.requestFullscreen()">full</button>
        <p style="margin-top: 45vh">apple banana apple cherry</p>
        </body></html>
    """.trimIndent()

    @Before fun open() {
        screen = ActivityScenario.launch(MainActivity::class.java)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setHeader("content-type", "text/html; charset=utf-8").setBody(page)
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
    }

    @After fun close() {
        instrumentation.runOnMainSync { controller.exitFullScreen() }
        screen.close()
        server.shutdown()
    }

    private suspend fun loadIn(private: Boolean): String {
        val url = server.url("/fruit?t=${System.nanoTime()}").toString()
        instrumentation.runOnMainSync { controller.newTab(url, private = private) }
        withTimeout(60_000) {
            while (controller.pageDriver.snapshot().url != url || controller.current.value.progress.value < 100) delay(300)
        }
        return url
    }

    private fun closeCurrent() = instrumentation.runOnMainSync { controller.close(controller.current.value.id) }

    @Test fun aPageInANormalTabIsInTheHistoryUnderItsTitle() = runBlocking {
        val url = loadIn(private = false)
        val entry = withTimeout(10_000) {
            var found: HistoryEntry? = null
            while (found?.title != "Fruit stand") {
                found = app.history.search(url, 5).firstOrNull { it.url == url }
                delay(200)
            }
            found!!
        }
        assertEquals(url, entry.url)
        closeCurrent()
    }

    @Test fun aPageInAPrivateTabIsNot() = runBlocking {
        val url = loadIn(private = true)
        delay(1_500)
        assertEquals(emptyList<HistoryEntry>(), app.history.search(url, 5))
        closeCurrent()
    }

    @Test fun textOnThePageIsFoundOneMatchAtATime() = runBlocking {
        loadIn(private = true)
        val first = controller.find("apple")!!
        assertEquals(2, first.total)
        assertEquals(1, first.current)
        assertEquals(2, controller.find(null)!!.current)
        assertEquals(1, controller.find(null, backwards = true)!!.current)
        assertEquals(0, controller.find("durian")!!.total)
        instrumentation.runOnMainSync { controller.clearFind() }
        closeCurrent()
    }

    @Test fun aVideoCanFillTheScreenAndBackOutOfIt() = runBlocking {
        loadIn(private = true)
        val metrics = instrumentation.targetContext.resources.displayMetrics
        instrumentation.uiAutomation.executeShellCommand("input tap ${metrics.widthPixels / 2} ${(metrics.heightPixels * 0.15).toInt()}").close()
        withTimeout(10_000) { while (!controller.fullScreen.value) delay(100) }
        instrumentation.runOnMainSync { controller.exitFullScreen() }
        withTimeout(10_000) { while (controller.fullScreen.value) delay(100) }
        assertFalse(controller.fullScreen.value)
        closeCurrent()
    }

    // Some sites change their address as they are scrolled; stepping through matches scrolls, and must not end the search.
    @Test fun aPageChangingItsAddressIsStillTheSamePage() = runBlocking {
        loadIn(private = true)
        val tab = controller.current.value
        val pages = tab.pages.value
        val address = tab.url.value
        instrumentation.runOnMainSync { tab.session.loadUri("$address#part-2") }
        withTimeout(10_000) { while (tab.url.value == address) delay(100) }
        delay(500)
        assertEquals(pages, tab.pages.value)
        instrumentation.runOnMainSync { controller.reload() }
        withTimeout(10_000) { while (tab.pages.value == pages) delay(100) }
        closeCurrent()
    }
}
