package dev.agentbrowser.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.App
import dev.agentbrowser.settings.AppSettings
import dev.agentbrowser.settings.SecretStore
import java.util.concurrent.TimeUnit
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
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings

/** What the engine does to keep sites from following the user around. */
@RunWith(AndroidJUnit4::class)
class PrivacyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as App
    private val server = MockWebServer()
    private lateinit var controller: BrowserController

    private fun page(body: String) = MockResponse().setHeader("content-type", "text/html; charset=utf-8")
        .setBody("<!doctype html><html><head><meta charset=\"utf-8\"><title>t</title></head><body>$body</body></html>")

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when {
                // A link to another site, as from a newsletter or a social network: the engine strips those.
                request.path!!.startsWith("/from") ->
                    page("<a id=\"go\" href=\"http://localhost:${server.port}/to?utm_source=mail&fbclid=abc&keep=1\">go</a>")
                else -> page("hello")
            }
        }
        server.start()
        instrumentation.runOnMainSync { controller = app.browser }
    }

    @After fun stop() {
        instrumentation.runOnMainSync { controller.setPrivacy(Privacy()) }
        server.shutdown()
    }

    private fun open(path: String): RecordedRequest {
        val url = "http://127.0.0.1:${server.port}$path"
        instrumentation.runOnMainSync { controller.load(url) }
        return requestFor(path.substringBefore('?'))
    }

    private fun requestFor(prefix: String): RecordedRequest {
        while (true) {
            val request = server.takeRequest(30, TimeUnit.SECONDS) ?: error("No request for $prefix")
            if (request.path!!.startsWith(prefix)) return request
        }
    }

    @Test fun everyProtectionIsOnUntilTurnedOff() {
        val name = "privacy-test"
        val context = instrumentation.targetContext
        context.getSharedPreferences(name, 0).edit().clear().commit()
        val settings = AppSettings(context, SecretStore(), name)
        assertEquals(Privacy(), settings.privacy.value)
        assertTrue(settings.privateTabs.value)
        settings.setPrivacy(Privacy(strictTracking = false, stripTracking = false, httpsOnly = false, doNotTrack = false))
        settings.setPrivateTabs(false)
        val reopened = AppSettings(context, SecretStore(), name)
        assertEquals(Privacy(strictTracking = false, stripTracking = false, httpsOnly = false, doNotTrack = false), reopened.privacy.value)
        assertFalse(reopened.privateTabs.value)
    }

    @Test fun theEngineRunsWithStrictProtection() {
        val settings = controller.runtime.settings
        val blocking = settings.contentBlocking
        assertEquals(ContentBlocking.EtpLevel.STRICT, blocking.enhancedTrackingProtectionLevel)
        assertEquals(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS, blocking.cookieBehavior)
        assertEquals(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS, blocking.cookieBehaviorPrivateMode)
        assertTrue(blocking.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING != 0)
        assertTrue(blocking.antiTrackingCategories and ContentBlocking.AntiTracking.CRYPTOMINING != 0)
        assertTrue(blocking.antiTrackingCategories and ContentBlocking.AntiTracking.CONTENT != 0)
        assertEquals(true, settings.fingerprintingProtection)
        assertEquals(GeckoRuntimeSettings.HTTPS_ONLY, settings.allowInsecureConnections)
        instrumentation.runOnMainSync { controller.setPrivacy(Privacy(strictTracking = false, httpsOnly = false)) }
        assertEquals(ContentBlocking.EtpLevel.DEFAULT, blocking.enhancedTrackingProtectionLevel)
        assertEquals(GeckoRuntimeSettings.ALLOW_ALL, settings.allowInsecureConnections)
    }

    // Turning it off applies to normal tabs; the engine always sends it from private ones.
    @Test fun sitesAreAskedNotToTrackUntilTurnedOff() {
        var tab: Tab? = null
        instrumentation.runOnMainSync { tab = controller.newTab(private = false) }
        assertEquals("1", open("/a?t=${System.nanoTime()}").getHeader("Sec-GPC"))
        instrumentation.runOnMainSync { controller.setPrivacy(Privacy(doNotTrack = false)) }
        assertNull(open("/b?t=${System.nanoTime()}").getHeader("Sec-GPC"))
        instrumentation.runOnMainSync { controller.close(tab!!.id) }
    }

    @Test fun trackingTagsAreLeftOutOfLinks() {
        open("/from?t=${System.nanoTime()}")
        runBlocking {
            withTimeout(30_000) {
                while (!controller.pageDriver.snapshot().text.contains("go")) delay(200)
            }
            controller.pageDriver.click(Regex("""\[(\d+)] link "go"""").find(controller.pageDriver.snapshot().text)!!.groupValues[1].toInt())
        }
        assertEquals("/to?keep=1", requestFor("/to").path)
    }

    // A link another app hands over has no site behind it for the engine to compare with, so the app strips it.
    @Test fun trackingTagsAreLeftOutOfLinksFromOtherApps() {
        instrumentation.runOnMainSync { controller.openLink("http://127.0.0.1:${server.port}/shared?fbclid=abc&keep=2") }
        assertEquals("/shared?keep=2", requestFor("/shared").path)
    }
}
