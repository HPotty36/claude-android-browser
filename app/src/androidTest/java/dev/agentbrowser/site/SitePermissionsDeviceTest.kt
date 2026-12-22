package dev.agentbrowser.site

import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.MainActivity
import dev.agentbrowser.browser.BrowserController
import dev.agentbrowser.page.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** A page asking for the camera or the user's location: the user is asked, and the answer reaches the page. */
@RunWith(AndroidJUnit4::class)
class SitePermissionsDeviceTest {
    private val server = MockWebServer()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as App
    private lateinit var controller: BrowserController
    private lateinit var screen: ActivityScenario<MainActivity>

    private val page = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>t</title>
        <script>
          let turns = 0;
          function out(text) { document.getElementById("out").textContent = text; }
          async function camera() {
            try {
              const stream = await navigator.mediaDevices.getUserMedia({ video: true });
              stream.getTracks().forEach((track) => track.stop());
              out("camera on " + (++turns));
            } catch (e) { out("camera refused " + e.name); }
          }
          async function both() {
            try {
              const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: true });
              const kinds = stream.getTracks().map((track) => track.kind).sort().join(" ");
              stream.getTracks().forEach((track) => track.stop());
              out("both on " + kinds);
            } catch (e) { out("both refused " + e.name); }
          }
          async function back() {
            try {
              const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" } });
              const label = stream.getVideoTracks()[0].label;
              stream.getTracks().forEach((track) => track.stop());
              out("back on " + label);
            } catch (e) { out("back refused " + e.name); }
          }
          async function many() {
            const ask = () => navigator.mediaDevices.getUserMedia({ video: true }).then(() => "on", () => "refused");
            out("many " + (await Promise.all([ask(), ask(), ask()])).join(" "));
          }
          async function places() {
            const ask = () => new Promise((done) => navigator.geolocation.getCurrentPosition(() => done("on"), (e) => done(e.code)));
            out("places " + (await Promise.all([ask(), ask(), ask()])).join(" "));
          }
          function locate() {
            navigator.geolocation.getCurrentPosition(() => out("located"), (e) => out("location error " + e.code), { timeout: 8000 });
          }
        </script></head><body>
        <p id="out">ready</p>
        <button aria-label="camera" onclick="camera()">C</button>
        <button aria-label="locate" onclick="locate()">L</button>
        <button aria-label="both" onclick="both()">B</button>
        <button aria-label="back" onclick="back()">K</button>
        <button aria-label="many" onclick="many()">M</button>
        <button aria-label="places" onclick="places()">P</button>
        </body></html>
    """.trimIndent()

    @Before fun open() {
        // Android's own question is answered here; what is tested is the browser's question to the user.
        val packageName = instrumentation.targetContext.packageName
        listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .forEach { instrumentation.uiAutomation.grantRuntimePermission(packageName, it) }
        screen = ActivityScenario.launch(MainActivity::class.java)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // The same server under its other name is another site to the browser.
                val other = "http://127.0.0.1:${server.port}/part"
                val body = when (request.path.orEmpty().substringBefore('?')) {
                    "/framing" -> """<!doctype html><title>f</title><p>framing</p><iframe src="$other" allow="geolocation"></iframe>"""
                    "/part" -> """<!doctype html><script>navigator.geolocation.getCurrentPosition(() => {}, () => {})</script>"""
                    else -> page
                }
                return MockResponse().setHeader("content-type", "text/html; charset=utf-8").setBody(body)
            }
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
        runBlocking { load("/ask") }
    }

    private suspend fun load(path: String): String {
        val url = "http://localhost:${server.port}$path?t=${System.nanoTime()}"
        instrumentation.runOnMainSync { controller.load(url) }
        arrived(url)
        return url
    }

    private suspend fun arrived(url: String) = withTimeout(60_000) {
        while (controller.pageDriver.snapshot().url != url || controller.current.value.progress.value < 100) delay(300)
    }

    @After fun close() {
        // Closing the tab answers whatever its page still asks, and keeps it from asking the next test.
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
        screen.close()
        server.shutdown()
    }

    private suspend fun press(label: String) {
        val ref = Regex("""\[(\d+)] button "$label"""").find(controller.pageDriver.snapshot().text)!!.groupValues[1]
        controller.pageDriver.click(ref.toInt())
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

    private suspend inline fun <reified T : SiteAsk> asked(): T =
        withTimeout(15_000) { app.sitePermissions.asks.first { it.isNotEmpty() }.first() } as T

    @Test fun theCameraIsOnceTheUserAllowsIt() = runBlocking {
        press("camera")
        val ask = asked<SiteAsk.Media>()
        assertTrue("cameras: ${ask.cameras}", ask.cameras.isNotEmpty())
        assertEquals(emptyList<MediaDevice>(), ask.microphones)
        ask.allow(preferredCamera(ask.cameras))
        assertEquals("camera on 1", said("camera"))
    }

    @Test fun theSameSiteAskingAgainInTheSameTabIsAnsweredAsBefore() = runBlocking {
        press("camera")
        val ask = asked<SiteAsk.Media>()
        ask.allow(preferredCamera(ask.cameras))
        assertEquals("camera on 1", said("camera"))
        press("camera")
        assertEquals("camera on 2", said("camera on 2"))
        assertEquals(emptyList<SiteAsk>(), app.sitePermissions.asks.value)
    }

    @Test fun aBlockedCameraIsRefusedToThePage() = runBlocking {
        press("camera")
        asked<SiteAsk.Media>().refuse()
        assertEquals("camera refused NotAllowedError", said("camera"))
    }

    @Test fun theUsersLocationIsGivenOnceAllowed() = runBlocking {
        press("locate")
        val ask = asked<SiteAsk.Access>()
        assertEquals(SiteAccess.LOCATION, ask.access)
        ask.allow()
        // Indoors the phone may not find itself in time; what matters is that the page was not refused.
        val answer = said("locat")
        assertTrue(answer, answer == "located" || answer == "location error 2" || answer == "location error 3")
    }

    @Test fun aBlockedLocationIsRefusedToThePage() = runBlocking {
        press("locate")
        asked<SiteAsk.Access>().refuse()
        assertEquals("location error 1", said("locat"))
    }

    // An online exam's check: the engine gives a page that asked for both either both or nothing.
    @Test fun aPageAskingForTheCameraAndTheMicrophoneGetsBoth() = runBlocking {
        press("both")
        val ask = asked<SiteAsk.Media>()
        assertEquals(setOf(SiteAccess.CAMERA, SiteAccess.MICROPHONE), ask.wants)
        ask.allow()
        assertEquals("both on audio video", said("both"))
    }

    @Test fun aBlockedCameraIsNotAskedForAgainUntilThePageIsReloaded() = runBlocking {
        press("camera")
        asked<SiteAsk.Media>().block()
        assertEquals("camera refused NotAllowedError", said("camera"))
        press("back")
        assertEquals("back refused NotAllowedError", said("back"))
        assertEquals(emptyList<SiteAsk>(), app.sitePermissions.asks.value)
        val url = controller.url.value
        instrumentation.runOnMainSync { controller.reload() }
        delay(1_000)
        arrived(url)
        press("camera")
        asked<SiteAsk.Media>().refuse()
        assertEquals("camera refused NotAllowedError", said("camera"))
    }

    // Tapping outside the question by mistake must not lock the user out of an exam.
    @Test fun aQuestionPutAsideCanBeAskedAgain() = runBlocking {
        press("camera")
        asked<SiteAsk.Media>().refuse()
        assertEquals("camera refused NotAllowedError", said("camera"))
        press("both")
        asked<SiteAsk.Media>().allow()
        assertEquals("both on audio video", said("both"))
    }

    // The engine puts these to the user one after the other, so only blocking keeps the rest away.
    @Test fun blockingTheCameraSettlesTheRequestsWaitingBehindIt() = runBlocking {
        press("many")
        asked<SiteAsk.Media>().block()
        assertEquals("many refused refused refused", said("many"))
        assertEquals(emptyList<SiteAsk>(), app.sitePermissions.asks.value)
    }

    @Test fun oneAnswerSettlesTheSameQuestionAskedManyTimes() = runBlocking {
        press("places")
        asked<SiteAsk.Access>()
        delay(2_000)
        asked<SiteAsk.Access>().refuse()
        assertEquals("places 1 1 1", said("places"))
        assertEquals(emptyList<SiteAsk>(), app.sitePermissions.asks.value)
    }

    // A page's button for switching cameras names the one it wants; an earlier choice of the front one must not decide it.
    @Test fun aPageAskingForTheBackCameraIsOfferedIt() = runBlocking {
        press("camera")
        val first = asked<SiteAsk.Media>()
        assertEquals("cameras: ${first.cameras}", CameraFacing.FRONT, preferredCamera(first.cameras)?.let { facingOf(it.name) })
        first.allow()
        assertEquals("camera on 1", said("camera"))
        press("back")
        val ask = asked<SiteAsk.Media>()
        assertEquals("cameras: ${ask.cameras}", CameraFacing.BACK, preferredCamera(ask.cameras)?.let { facingOf(it.name) })
        ask.allow()
        val answer = said("back")
        assertTrue(answer, answer.startsWith("back on") && "back" in answer.removePrefix("back on"))
    }

    @Test fun theQuestionNamesTheSiteAndNothingOfTheEnginesOwn() = runBlocking {
        assertTrue("tabs are private unless asked otherwise", controller.current.value.private)
        press("locate")
        assertEquals(Asker("http://localhost:${server.port}", "localhost"), asked<SiteAsk.Access>().asker)
    }

    @Test fun aPartOfThePageAskingIsSaidToBeOne() = runBlocking {
        load("/framing")
        assertEquals(Asker("http://localhost:${server.port}", "localhost", part = "127.0.0.1"), asked<SiteAsk.Access>().asker)
    }

    // "While the tab is open" has to be true of the engine too, which writes such answers down for good.
    @Test fun nothingAllowedInATabIsKeptOnceItCloses() = runBlocking {
        val url = "http://localhost:${server.port}/ask?t=${System.nanoTime()}"
        instrumentation.runOnMainSync { controller.newTab(url, private = false) }
        arrived(url)
        press("locate")
        asked<SiteAsk.Access>().allow()
        said("locat")
        withTimeout(10_000) { while (keptFor(url).isEmpty()) delay(200) }
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
        withTimeout(10_000) { while (keptFor(url).isNotEmpty()) delay(200) }

        instrumentation.runOnMainSync { controller.newTab(url, private = false) }
        arrived(url)
        press("locate")
        asked<SiteAsk.Access>().refuse()
        assertEquals("location error 1", said("locat"))
        instrumentation.runOnMainSync { controller.close(controller.current.value.id) }
    }

    /** What the engine has written down as allowed or denied for the site at [url]. */
    private suspend fun keptFor(url: String): List<Int> = withContext(Dispatchers.Main) {
        controller.runtime.storageController.allPermissions.await().orEmpty()
            .filter { originOf(it.uri) == originOf(url) && it.value != ContentPermission.VALUE_PROMPT }
            .map { it.permission }
    }
}
