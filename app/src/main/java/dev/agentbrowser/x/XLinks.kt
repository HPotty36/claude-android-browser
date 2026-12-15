package dev.agentbrowser.x

import java.net.URI

/** A post on X, and which of its videos an address points at ([video] counts from 1; null for none in particular). */
data class XPostRef(val id: String, val video: Int? = null)

private val X_HOSTS = setOf("x.com", "twitter.com")
private val POST_ID = Regex("\\d{1,25}")

/** Whether the address is on X, under either of its names. */
fun isXAddress(url: String): Boolean {
    val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase() ?: return false
    return host.removePrefix("www.").removePrefix("mobile.") in X_HOSTS
}

/**
 * The post an address on X shows, or null when it shows something else (a profile, the timeline, a search).
 * Posts are found at /name/status/id, /i/status/id and /i/web/status/id, with /video/2 or /photo/1 after them
 * while one of the post's pictures is open.
 */
fun xPostRef(url: String): XPostRef? {
    if (!isXAddress(url)) return null
    val path = runCatching { URI(url.trim()).path }.getOrNull().orEmpty().split('/').filter { it.isNotEmpty() }
    val at = path.indexOf("status").takeIf { it in 1..2 } ?: return null
    val id = path.getOrNull(at + 1)?.takeIf { POST_ID.matches(it) } ?: return null
    val video = if (path.getOrNull(at + 2) == "video") path.getOrNull(at + 3)?.toIntOrNull()?.takeIf { it >= 1 } else null
    return XPostRef(id, video)
}

/** The handle in a post's address (/name/status/id), or null where the address does not name the author. */
fun xAuthorIn(url: String): String? {
    if (!isXAddress(url)) return null
    val path = runCatching { URI(url.trim()).path }.getOrNull().orEmpty().split('/').filter { it.isNotEmpty() }
    return path.firstOrNull()?.takeIf { path.getOrNull(1) == "status" && it != "i" }
}
