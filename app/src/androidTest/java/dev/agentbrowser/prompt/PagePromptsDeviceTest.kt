package dev.agentbrowser.prompt

import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.MainActivity
import dev.agentbrowser.browser.BrowserController
import dev.agentbrowser.page.ActionResult
import java.io.File
import java.util.Base64
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

/** What a page asks the user reaches the user, and the user's answer reaches the page. */
@RunWith(AndroidJUnit4::class)
class PagePromptsDeviceTest {
    private val server = MockWebServer()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as App
    private lateinit var controller: BrowserController
    private lateinit var screen: ActivityScenario<MainActivity>

    private fun page(body: String) = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>t</title>
        <style>.top { position: fixed; top: 0; left: 0; width: 100vw; height: 40vh; font-size: 32px; }</style>
        <script>function out(text) { document.getElementById("out").textContent = text; }</script>
        </head><body><p id="out" style="margin-top: 45vh">ready</p>$body</body></html>
    """.trimIndent()

    private val pages = mapOf(
        "/buttons" to page(
            """
            <button aria-label="alert" onclick="alert('hello'); out('after alert')">A</button>
            <button aria-label="confirm" onclick="out('confirm ' + confirm('sure?'))">C</button>
            <button aria-label="prompt" onclick="out('prompt ' + prompt('name?', 'x'))">P</button>
            <button aria-label="popup" onclick="setTimeout(() => window.open('/buttons?popup'), 0)">W</button>
            <button aria-label="nag" onclick="for (let i = 1; i <= 6; i++) alert('nag ' + i); out('nagging over')">N</button>
            <button aria-label="slynag" onclick="for (let i = 1; i <= 6; i++) { location.hash = i; alert('sly ' + i); } out('sly over')">S</button>
            <button aria-label="popups" onclick="let n = 0; const t = setInterval(() => { window.open('/buttons?popup' + n); if (++n == 12) { clearInterval(t); out('popups over'); } }, 300)">V</button>
            """,
        ),
        "/select" to page(
            """<select class="top" onchange="out('picked ' + this.value)">
                 <option value="a">Apple</option><optgroup label="Fruit"><option value="b">Banana</option></optgroup>
                 <option value="c">Cherry</option></select>""",
        ),
        "/framing" to page("""<iframe src="http://127.0.0.1:PORT/part"></iframe>"""),
        "/part" to page("""<script>alert("you won")</script>"""),
        "/date" to page("""<input class="top" type="date" value="2026-12-19" onchange="out('date ' + this.value)">"""),
        "/file" to page(
            """<input class="top" type="file" onchange="const f = this.files[0]; f.text().then((t) => out('file ' + f.name + ' ' + t))">""",
        ),
    )

    private val signIn = "Basic " + Base64.getEncoder().encodeToString("u:p".toByteArray())

    @Before fun open() {
        screen = ActivityScenario.launch(MainActivity::class.java)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty().substringBefore('?')
                if (path == "/auth") {
                    return if (request.getHeader("Authorization") == signIn) {
                        MockResponse().setHeader("content-type", "text/html").setBody(page("signed in"))
                    } else {
                        MockResponse().setResponseCode(401).setHeader("WWW-Authenticate", "Basic realm=\"test\"").setBody("no")
                    }
                }
                return MockResponse().setHeader("content-type", "text/html; charset=utf-8").setBody((pages[path] ?: page("")).replace("PORT", "${server.port}"))
            }
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
    }

    @After fun close() {
        // Closing the tab answers whatever its page still asks, and keeps it from asking the next test.
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
        screen.close()
        server.shutdown()
    }

    private suspend fun load(path: String): String {
        val url = server.url("$path?t=${System.nanoTime()}").toString()
        instrumentation.runOnMainSync { controller.load(url) }
        withTimeout(60_000) { while (controller.pageDriver.snapshot().url != url || controller.current.value.progress.value < 100) delay(300) }
        return url
    }

    private suspend fun press(label: String) {
        tap(label)
    }

    private suspend fun tap(label: String): ActionResult {
        val ref = Regex("""\[(\d+)] button "$label"""").find(controller.pageDriver.snapshot().text)!!.groupValues[1]
        return controller.pageDriver.click(ref.toInt())
    }

    /** A real tap on the field filling the top of the page: lists, calendars and file pickers open only for one. */
    private fun tapTopOfPage() {
        val metrics = instrumentation.targetContext.resources.displayMetrics
        instrumentation.uiAutomation.executeShellCommand("input tap ${metrics.widthPixels / 2} ${(metrics.heightPixels * 0.15).toInt()}").close()
    }

    private suspend fun said(prefix: String): String = withTimeout(15_000) {
        while (true) {
            val text = controller.pageDriver.snapshot().text.substringAfter("--- page text ---").trim()
            val line = text.lines().firstOrNull { it.startsWith(prefix) }
            if (line != null) return@withTimeout line
            delay(300)
        }
        @Suppress("UNREACHABLE_CODE") ""
    }

    private suspend inline fun <reified T : PagePrompt> asked(): T =
        withTimeout(15_000) { app.pagePrompts.prompts.first { it.isNotEmpty() }.first() } as T

    @Test fun anAlertWaitsForTheUser() = runBlocking {
        load("/buttons")
        launch { press("alert") }
        val alert = asked<PagePrompt.Message>()
        assertEquals("hello", alert.message)
        assertEquals(DialogSource(server.hostName), alert.source)
        alert.ok()
        assertEquals("after alert", said("after"))
    }

    @Test fun aConfirmGetsTheUsersAnswer() = runBlocking {
        load("/buttons")
        launch { press("confirm") }
        asked<PagePrompt.Question>().answer(true)
        assertEquals("confirm true", said("confirm"))
        launch { press("confirm") }
        asked<PagePrompt.Question>().answer(false)
        assertEquals("confirm false", said("confirm false"))
    }

    @Test fun aPromptGetsWhatTheUserTyped() = runBlocking {
        load("/buttons")
        launch { press("prompt") }
        val input = asked<PagePrompt.Input>()
        assertEquals("x", input.defaultValue)
        input.submit("typed")
        assertEquals("prompt typed", said("prompt"))
    }

    @Test fun aListOffersItsOptionsAndGroups() = runBlocking {
        load("/select")
        tapTopOfPage()
        val list = asked<PagePrompt.Options>()
        val labels = list.rows.map { row -> (row as? OptionRow.Option)?.label ?: (row as? OptionRow.Heading)?.label }
        assertEquals(listOf("Apple", "Fruit", "Banana", "Cherry"), labels)
        val cherry = list.rows.filterIsInstance<OptionRow.Option>().first { it.label == "Cherry" }
        list.choose(listOf(cherry.id))
        assertEquals("picked c", said("picked"))
    }

    @Test fun aDateFieldTakesThePickedDay() = runBlocking {
        load("/date")
        tapTopOfPage()
        val date = asked<PagePrompt.DateTime>()
        assertEquals(DateKind.DATE, date.kind)
        assertEquals("2026-12-19", date.value)
        date.set("2027-01-02")
        assertEquals("date 2027-01-02", said("date"))
    }

    @Test fun aFileFieldGetsThePickedFileUnderItsName() = runBlocking {
        load("/file")
        tapTopOfPage()
        val files = asked<PagePrompt.Files>()
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO, FileSource.VIDEO), files.sources)
        val note = savedNote()
        try {
            files.pick(listOf(note))
            assertEquals("file $noteName hello", said("file"))
        } finally {
            instrumentation.targetContext.contentResolver.delete(note, null, null)
        }
        // The page's copy goes when its tab does.
        assertEquals(1, given().size)
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
        withTimeout(5_000) { while (given().isNotEmpty()) delay(100) }
    }

    private val noteName = "agentbrowser-test-${System.nanoTime()}.txt"

    /** A text file in Downloads, as a file picker would hand it over. */
    private fun savedNote(): Uri {
        val resolver = instrumentation.targetContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, noteName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        resolver.openOutputStream(uri)!!.use { it.write("hello".toByteArray()) }
        return uri
    }

    /** The files pages have been given and that are still there. */
    private fun given(): List<File> =
        listOf("uploads", "captures").flatMap { File(instrumentation.targetContext.cacheDir, it).walk().filter(File::isFile) }

    // A picker is another app, and could answer with the address of this one's saved passwords.
    @Test fun theAppsOwnFilesAreNotHandedToAPage() = runBlocking {
        load("/file")
        val context = instrumentation.targetContext
        tapTopOfPage()
        asked<PagePrompt.Files>().pick(listOf(Uri.fromFile(context.getDatabasePath("agentbrowser.db"))))
        withTimeout(5_000) { while (app.pagePrompts.prompts.value.isNotEmpty()) delay(100) }
        tapTopOfPage()
        val files = asked<PagePrompt.Files>()
        val capture = files.newCapture(video = false)
        files.pick(listOf(capture.uri))
        delay(1_500)
        assertTrue(controller.pageDriver.snapshot().text, "ready" in controller.pageDriver.snapshot().text)
    }

    @Test fun aPhotoTakenForThePageReachesIt() = runBlocking {
        load("/file")
        tapTopOfPage()
        val files = asked<PagePrompt.Files>()
        val capture = files.newCapture(video = false)
        // What the camera app does: writes through the link it was given.
        instrumentation.targetContext.contentResolver.openOutputStream(capture.uri)!!.use { it.write("picture".toByteArray()) }
        files.taken(capture)
        val answer = said("file")
        assertTrue(answer, answer.startsWith("file IMG_") && answer.endsWith(".jpg picture"))
    }

    // An advert inside the page saying "you won" must not look like the page saying it.
    @Test fun anAlertFromInsideThePageSaysWhereItIsFrom() = runBlocking {
        val url = "http://localhost:${server.port}/framing"
        instrumentation.runOnMainSync { controller.load(url) }
        val alert = asked<PagePrompt.Message>()
        assertEquals("you won", alert.message)
        assertEquals(DialogSource("127.0.0.1", inside = "localhost"), alert.source)
        alert.ok()
    }

    // The user can take a minute over "Delete?". Claude hears what came of its tap, not that the page is dead.
    @Test fun aTapThatOpensADialogIsWaitedForUntilTheUserAnswers() = runBlocking {
        load("/buttons")
        val tapped = async { tap("confirm") }
        val question = asked<PagePrompt.Question>()
        delay(13_000)
        assertFalse(tapped.isCompleted)
        question.answer(true)
        val result = withTimeout(10_000) { tapped.await() }
        assertTrue("$result", result is ActionResult.Ok && "they have answered it" in result.detail)
        assertEquals("confirm true", said("confirm"))
    }

    @Test fun changingItsAddressDoesNotGetAPageRoundBeingStopped() = runBlocking {
        load("/buttons")
        launch { press("slynag") }
        repeat(2) {
            val nag = asked<PagePrompt.Message>()
            nag.ok()
            withTimeout(5_000) { while (app.pagePrompts.prompts.value.firstOrNull() === nag) delay(50) }
        }
        asked<PagePrompt.Message>().stopPage()
        assertEquals("sly over", said("sly"))
        assertEquals(emptyList<PagePrompt>(), app.pagePrompts.prompts.value)
        // Reloading is the user's own doing, and gives the page its dialogs back.
        val url = controller.url.value
        instrumentation.runOnMainSync { controller.reload() }
        delay(1_000)
        withTimeout(60_000) { while (controller.pageDriver.snapshot().url != url || controller.current.value.progress.value < 100) delay(300) }
        launch { press("alert") }
        asked<PagePrompt.Message>().ok()
        assertEquals("after alert", said("after"))
    }

    @Test fun aPageOpeningWindowAfterWindowAsksOnceAndCanBeBlocked() = runBlocking {
        load("/buttons")
        val before = controller.tabs.value.size
        press("popups")
        val popup = asked<PagePrompt.Popup>()
        delay(1_200)
        assertEquals("one question at a time", listOf<PagePrompt>(popup), app.pagePrompts.prompts.value)
        popup.block()
        assertEquals("popups over", said("popups"))
        assertEquals(emptyList<PagePrompt>(), app.pagePrompts.prompts.value)
        assertEquals(before, controller.tabs.value.size)
    }

    @Test fun aSiteAskingToSignInGetsTheUsersNameAndPassword() = runBlocking {
        val url = server.url("/auth").toString()
        instrumentation.runOnMainSync { controller.load(url) }
        val box = asked<PagePrompt.SignIn>()
        // Over plain HTTP the password can be read on the way, so the question says so.
        assertEquals("http://${server.hostName}", box.site)
        assertTrue(box.needsUsername)
        box.submit("u", "p")
        assertEquals("signed in", said("signed"))
    }

    // Left behind, it lay over the next page, and its button saved nothing.
    @Test fun theOfferToSaveAPasswordGoesWithItsTab(): Unit = runBlocking {
        val url = server.url("/auth").toString()
        instrumentation.runOnMainSync { controller.load(url) }
        asked<PagePrompt.SignIn>().submit("u", "p")
        withTimeout(15_000) { app.loginPrompts.prompt.first { it != null } }
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
        withTimeout(5_000) { app.loginPrompts.prompt.first { it == null } }
    }

    @Test fun aPageThatKeepsShowingDialogsCanBeStopped() = runBlocking {
        load("/buttons")
        launch { press("nag") }
        repeat(2) {
            val nag = asked<PagePrompt.Message>()
            assertFalse(nag.canStopPage)
            nag.ok()
            withTimeout(5_000) { while (app.pagePrompts.prompts.value.firstOrNull() === nag) delay(50) }
        }
        val third = asked<PagePrompt.Message>()
        assertEquals("nag 3", third.message)
        assertTrue(third.canStopPage)
        third.stopPage()
        assertEquals("nagging over", said("nagging"))
        assertEquals(emptyList<PagePrompt>(), app.pagePrompts.prompts.value)
    }

    @Test fun aWindowThePageOpensByItselfWaitsForTheUser() = runBlocking {
        load("/buttons")
        val before = controller.tabs.value.size
        press("popup")
        val popup = asked<PagePrompt.Popup>()
        assertTrue(popup.target.orEmpty(), popup.target.orEmpty().contains("/buttons?popup"))
        popup.open(true)
        withTimeout(15_000) { while (controller.tabs.value.size == before) delay(200) }
        instrumentation.runOnMainSync { controller.close(controller.tabs.value.last().id) }
    }
}
