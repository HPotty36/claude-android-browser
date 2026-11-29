package dev.agentbrowser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

/**
 * Where a page's icon may be, best first: its touch icon (large and square), then its other icons by size, then
 * the site's /favicon.ico. Pictures the app cannot draw (SVG) and data or script addresses are left out.
 */
fun iconCandidates(html: String, pageUrl: String): List<String> {
    class Found(val url: String, val touch: Boolean, val size: Int)
    val found = Jsoup.parse(html, pageUrl).select("link[rel][href]").mapNotNull { link ->
        val rel = link.attr("rel").lowercase().split(Regex("\\s+"))
        val touch = "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel
        if (!touch && "icon" !in rel) return@mapNotNull null
        val url = link.absUrl("href").takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return@mapNotNull null
        if ("svg" in link.attr("type").lowercase() || url.substringBefore('?').lowercase().endsWith(".svg")) return@mapNotNull null
        val size = link.attr("sizes").lowercase().split(' ').mapNotNull { it.substringBefore('x').toIntOrNull() }.maxOrNull() ?: 0
        Found(url, touch, size)
    }
    val ordered = found.sortedWith(compareByDescending<Found> { it.touch }.thenByDescending { it.size }).map { it.url }
    val site = runCatching { URI(pageUrl).let { "${it.scheme}://${it.rawAuthority}/favicon.ico" } }.getOrNull()
    return (ordered + listOfNotNull(site)).distinct()
}

/** The file a site's icon is kept in: one per host and port. */
fun iconFileName(pageUrl: String): String? {
    val uri = runCatching { URI(pageUrl) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val name = if (uri.port > 0) "${host}_${uri.port}" else host
    return name.replace(Regex("[^a-z0-9._-]"), "_") + ".png"
}

private const val ICON_PX = 96
private const val RETRY_MS = 24 * 60 * 60 * 1000L

/**
 * Icons for bookmarks on the start page, fetched from each site itself (no icon service sees the list) and kept
 * in [dir]. A site without one is not asked again for a day.
 */
class SiteIcons(
    private val dir: File,
    private val http: OkHttpClient = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build(),
) {
    private val loaded = ConcurrentHashMap<String, ImageBitmap>()

    /** The icon already kept for [pageUrl]'s site, without asking the site for one. */
    suspend fun cached(pageUrl: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val name = iconFileName(pageUrl) ?: return@withContext null
        loaded[name] ?: File(dir, name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap()?.also { loaded[name] = it }
    }

    /** [pageUrl]'s site icon, asked of the site the first time. */
    suspend fun icon(pageUrl: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val name = iconFileName(pageUrl) ?: return@withContext null
        loaded[name]?.let { return@withContext it }
        val file = File(dir, name)
        val missing = File(dir, "$name.missing")
        val bitmap = when {
            file.exists() -> BitmapFactory.decodeFile(file.path)
            missing.exists() && System.currentTimeMillis() - missing.lastModified() < RETRY_MS -> null
            else -> fetch(pageUrl).also { fetched ->
                dir.mkdirs()
                if (fetched == null) {
                    missing.writeText("")
                } else {
                    file.outputStream().use { fetched.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    missing.delete()
                }
            }
        } ?: return@withContext null
        bitmap.asImageBitmap().also { loaded[name] = it }
    }

    private fun get(url: String, limit: Long): Pair<String, ByteArray>? = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            if (body.contentLength() > limit) return null
            response.request.url.toString() to body.source().let { source ->
                source.request(limit)
                source.buffer.readByteArray(minOf(source.buffer.size, limit))
            }
        }
    }.getOrNull()

    private fun fetch(pageUrl: String): Bitmap? {
        val (finalUrl, page) = get(pageUrl, 512 * 1024) ?: (pageUrl to ByteArray(0))
        for (candidate in iconCandidates(String(page, Charsets.UTF_8), finalUrl)) {
            val (_, bytes) = get(candidate, 1024 * 1024) ?: continue
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            if (decoded.width < 16 || decoded.height < 16) continue
            return square(decoded)
        }
        return null
    }

    /**
     * The icon fitted into a square, so every tile on the start page lines up. One drawn on a clear background
     * gets a white one: a dark logo would vanish on the dark theme's tiles.
     */
    private fun square(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val clear = listOf(0 to 0, source.width - 1 to 0, 0 to source.height - 1, source.width - 1 to source.height - 1)
            .count { (x, y) -> android.graphics.Color.alpha(source.getPixel(x, y)) < 128 } >= 3
        if (clear) out.eraseColor(android.graphics.Color.WHITE)
        val scale = ICON_PX.toFloat() / maxOf(source.width, source.height)
        val w = (source.width * scale).toInt()
        val h = (source.height * scale).toInt()
        val left = (ICON_PX - w) / 2
        val top = (ICON_PX - h) / 2
        Canvas(out).drawBitmap(source, null, Rect(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Android 14; Mobile; rv:140.0) Gecko/140.0 Firefox/140.0"
    }
}
