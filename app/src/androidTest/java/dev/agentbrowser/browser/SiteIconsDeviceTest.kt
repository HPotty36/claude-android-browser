package dev.agentbrowser.browser

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Start-page icons come from the site itself and are kept, so it is asked once. */
@RunWith(AndroidJUnit4::class)
class SiteIconsDeviceTest {
    private val server = MockWebServer()
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "icons-test-${System.nanoTime()}")
    private val asked = mutableListOf<String>()

    private val png: ByteArray = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0F6B5C.toInt()) }
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request.path!! }
                return when (request.path) {
                    "/" -> MockResponse().setHeader("content-type", "text/html")
                        .setBody("""<html><head><link rel="apple-touch-icon" href="/touch.png"></head></html>""")
                    "/touch.png" -> MockResponse().setHeader("content-type", "image/png").setBody(Buffer().write(png))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun stop() {
        server.shutdown()
        dir.deleteRecursively()
    }

    @Test fun theSitesTouchIconIsFetchedSquaredAndKept() = runBlocking {
        val url = server.url("/").toString()
        val icon = SiteIcons(dir).icon(url)
        assertNotNull(icon)
        assertEquals(96 to 96, icon!!.width to icon.height)
        assertTrue(File(dir, iconFileName(url)!!).exists())
        // Another start of the app reads it from the file instead of asking the site again.
        val before = asked.size
        assertNotNull(SiteIcons(dir).icon(url))
        assertEquals(before, asked.size)
    }

    @Test fun aSiteWithoutAnIconIsNotAskedAgainStraightAway() = runBlocking {
        val url = server.url("/nothing/").toString()
        assertNull(SiteIcons(dir).icon(url))
        val before = asked.size
        assertNull(SiteIcons(dir).icon(url))
        assertEquals(before, asked.size)
    }
}
