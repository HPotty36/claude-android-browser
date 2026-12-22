package dev.agentbrowser.page

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.MainActivity
import dev.agentbrowser.browser.BrowserController
import dev.agentbrowser.translate.TextItem
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.system.measureTimeMillis

/**
 * Pages that keep drawing after they load, as news sites do: a header that appears late, a paragraph a script
 * draws again with the same words, text added later.
 */
@RunWith(AndroidJUnit4::class)
class LivePageTranslationTest {
    private val server = MockWebServer()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var controller: BrowserController
    private lateinit var screen: ActivityScenario<MainActivity>

    private val page = """
        <!doctype html><html lang="ja"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>t</title>
        <script>
          function redraw() {
            const old = document.getElementById("top");
            const copy = document.createElement("p");
            copy.id = "top";
            copy.textContent = "今日は晴れです。";
            old.replaceWith(copy);
          }
          function add() {
            const p = document.createElement("p");
            p.textContent = "新しい段落です。";
            document.getElementById("top").after(p);
          }
          function change() { document.getElementById("top").firstChild.nodeValue = "明日は雨です。"; }
          function busy() {
            let left = 15;
            const timer = setInterval(() => {
              document.getElementById("count").textContent = String(left);
              if (--left < 0) clearInterval(timer);
            }, 100);
          }
        </script></head><body>
        <p id="top">今日は晴れです。</p>
        <button translate="no" aria-label="redraw" onclick="redraw()">R</button>
        <button translate="no" aria-label="add" onclick="add()">A</button>
        <button translate="no" aria-label="change" onclick="change()">C</button>
        <button translate="no" aria-label="busy" onclick="busy()">B</button><span id="count"></span>
        <div style="height:4000px"></div>
        <p id="far">遠くの段落です。</p>
        </body></html>
    """.trimIndent()

    private val korean = mapOf("今日は晴れです。" to "오늘은 맑습니다.", "遠くの段落です。" to "먼 단락입니다.")

    @Before fun open() {
        screen = ActivityScenario.launch(MainActivity::class.java)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setHeader("content-type", "text/html; charset=utf-8").setBody(page)
        }
        server.start()
        val app = instrumentation.targetContext.applicationContext as App
        instrumentation.runOnMainSync { controller = app.browser }
        val url = server.url("/live?t=${System.nanoTime()}").toString()
        instrumentation.runOnMainSync { controller.load(url) }
        runBlocking { withTimeout(60_000) { while (controller.pageDriver.snapshot().url != url) delay(300) } }
    }

    @After fun close() {
        screen.close()
        server.shutdown()
    }

    private val driver get() = controller.current.value.driver

    private suspend fun press(label: String) {
        val ref = Regex("""\[(\d+)] button "$label"""").find(controller.pageDriver.snapshot().text)!!.groupValues[1]
        controller.pageDriver.click(ref.toInt())
    }

    private suspend fun pageText() = controller.pageDriver.snapshot().text.substringAfter("--- page text ---")

    private suspend fun translateAll(): List<TextItem> {
        val items = driver.collect()
        driver.apply(items.map { TextItem(it.id, korean.getValue(it.text.trim())) })
        return items
    }

    // Text far down the page is translated when the user gets near it, not before: most of a long page is never read.
    @Test fun onlyTextNearTheScreenIsReadOutAndWhatIsOnScreenIsMarked() = runBlocking {
        val items = driver.collect()
        assertEquals(listOf("今日は晴れです。"), items.map { it.text.trim() })
        assertTrue(items.single().onScreen)
    }

    @Test fun textScrolledNearIsReportedAndReadOut() = runBlocking {
        translateAll()
        val reported = async(start = CoroutineStart.UNDISPATCHED) { driver.changes.first() }
        // A phone on its side shows half as much of the page, so it takes twice the scrolling.
        repeat(20) { controller.pageDriver.scroll("down") }
        withTimeout(5_000) { reported.await() }
        assertEquals(listOf("遠くの段落です。"), driver.collect().map { it.text.trim() })
    }

    @Test fun textThePageDrawsAgainGetsItsTranslationBackWithoutAsking() = runBlocking {
        translateAll()
        press("redraw")
        withTimeout(5_000) { while ("오늘은 맑습니다." !in pageText()) delay(200) }
        assertEquals(emptyList<TextItem>(), driver.collect())
    }

    @Test fun newTextIsReportedAndReadOutAlone() = runBlocking {
        translateAll()
        val reported = async(start = CoroutineStart.UNDISPATCHED) { driver.changes.first() }
        press("add")
        withTimeout(5_000) { reported.await() }
        assertEquals(listOf("新しい段落です。"), driver.collect().map { it.text.trim() })
    }

    @Test fun textChangedAfterItWasTranslatedIsReadAgain() = runBlocking {
        translateAll()
        press("change")
        assertEquals(listOf("明日は雨です。"), driver.collect().map { it.text.trim() })
    }

    // A news page redraws parts of itself right after it loads; reading it before that wastes the translation.
    @Test fun settlingWaitsUntilThePageStopsChanging() = runBlocking {
        press("busy")
        val took = measureTimeMillis { driver.awaitQuiet() }
        assertTrue("settled after $took ms", took in 800..3_500)
    }

    @Test fun aQuietPageSettlesAtOnce() = runBlocking {
        val took = measureTimeMillis { driver.awaitQuiet() }
        assertTrue("settled after $took ms", took < 700)
    }

    @Test fun showingTheOriginalAlsoUndoesTextPutBackFromMemory() = runBlocking {
        translateAll()
        press("redraw")
        withTimeout(5_000) { while ("오늘은 맑습니다." !in pageText()) delay(200) }
        driver.restore()
        val text = pageText()
        assertTrue(text, "今日は晴れです。" in text && "遠くの段落です。" in text)
        assertFalse(text, "오늘은" in text || "먼 단락" in text)
    }
}
