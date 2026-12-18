package dev.agentbrowser.site

import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.MainActivity
import dev.agentbrowser.browser.BrowserController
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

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
          function locate() {
            navigator.geolocation.getCurrentPosition(() => out("located"), (e) => out("location error " + e.code), { timeout: 8000 });
          }
        </script></head><body>
        <p id="out">ready</p>
        <button aria-label="camera" onclick="camera()">C</button>
        <button aria-label="locate" onclick="locate()">L</button>
        </body></html>
    """.trimIndent()

    @Before fun open() {
        // Android's own question is answered here; what is tested is the browser's question to the user.
        val packageName = instrumentation.targetContext.packageName
        listOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .forEach { instrumentation.uiAutomation.grantRuntimePermission(packageName, it) }
        screen = ActivityScenario.launch(MainActivity::class.java)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setHeader("content-type", "text/html; charset=utf-8").setBody(page)
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
        val url = server.url("/ask?t=${System.nanoTime()}").toString()
        instrumentation.runOnMainSync { controller.load(url) }
        runBlocking { withTimeout(60_000) { while (controller.pageDriver.snapshot().url != url) delay(300) } }
    }

    @After fun close() {
        app.sitePermissions.asks.value.forEach { it.refuse() }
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
        ask.allow(preferredCamera(ask.cameras), null)
        assertEquals("camera on 1", said("camera"))
    }

    @Test fun theSameSiteAskingAgainInTheSameTabIsAnsweredAsBefore() = runBlocking {
        press("camera")
        val ask = asked<SiteAsk.Media>()
        ask.allow(preferredCamera(ask.cameras), null)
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
}
