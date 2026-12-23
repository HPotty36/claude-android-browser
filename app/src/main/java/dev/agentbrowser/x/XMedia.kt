package dev.agentbrowser.x

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** One MP4 of a video, at one quality. [height] and [width] are 0 when the address does not say. */
data class XVariant(val url: String, val bitrate: Int, val width: Int, val height: Int)

/** A video or GIF in a post. [variants] are best first and never empty. */
data class XVideo(val thumbnailUrl: String?, val durationMs: Long?, val gif: Boolean, val variants: List<XVariant>) {
    val best: XVariant get() = variants.first()
}

/** A post and the videos in it. [author] is the handle without the @, when the answer named it. */
data class XPost(val id: String, val author: String?, val text: String, val videos: List<XVideo>)

private val SIZE_IN_ADDRESS = Regex("/(\\d{2,5})x(\\d{2,5})/")
private val LINK = Regex("\\s*https?://\\S+")

private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
private fun JsonElement?.array(): JsonArray? = this as? JsonArray
private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
private fun JsonObject.at(vararg path: String): JsonElement? = path.fold<String, JsonElement?>(this) { node, key -> node.obj()?.get(key) }

private fun variantOf(node: JsonObject): XVariant? {
    if (node["content_type"].string() != "video/mp4") return null
    val url = node["url"].string()?.takeIf { it.startsWith("https://") } ?: return null
    val size = SIZE_IN_ADDRESS.find(url)
    return XVariant(
        url = url,
        bitrate = (node["bitrate"] as? JsonPrimitive)?.intOrNull ?: 0,
        width = size?.groupValues?.get(1)?.toIntOrNull() ?: 0,
        height = size?.groupValues?.get(2)?.toIntOrNull() ?: 0,
    )
}

private fun videoOf(media: JsonObject): XVideo? {
    val type = media["type"].string()
    if (type != "video" && type != "animated_gif") return null
    val info = media["video_info"].obj() ?: return null
    val variants = info["variants"].array().orEmpty().mapNotNull { it.obj()?.let(::variantOf) }
        .sortedWith(compareByDescending<XVariant> { it.bitrate }.thenByDescending { it.height })
    if (variants.isEmpty()) return null
    return XVideo(
        thumbnailUrl = media["media_url_https"].string(),
        durationMs = (info["duration_millis"] as? JsonPrimitive)?.longOrNull,
        gif = type == "animated_gif",
        variants = variants,
    )
}

/** The handle of whoever wrote the post that [holder] wraps; X has kept it in two places over time. */
private fun authorOf(holder: JsonObject?): String? {
    val user = holder?.at("core", "user_results", "result").obj() ?: return null
    return user.at("core", "screen_name").string() ?: user.at("legacy", "screen_name").string()
}

/**
 * Every post with a video in one of X's answers, whatever the answer is for (a post's page, a timeline, a
 * search): the posts are found by their shape, not by where the answer keeps them, so a rearranged answer
 * still reads. A post that only quotes one with a video is listed too, with the quoted post's videos, since
 * that is the video its page plays. Returns nothing for text that is not JSON.
 */
fun xPostsIn(body: String): List<XPost> {
    val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
    val posts = LinkedHashMap<String, XPost>()
    val quotes = mutableListOf<Pair<String, String>>()

    fun walk(node: JsonElement, holder: JsonObject?) {
        when (node) {
            is JsonObject -> {
                val id = node["id_str"].string()
                val media = (node.at("extended_entities", "media") ?: node["mediaDetails"]).array()
                if (id != null && media != null) {
                    val videos = media.mapNotNull { it.obj()?.let(::videoOf) }
                    if (videos.isNotEmpty() && id !in posts) {
                        val text = (node["full_text"] ?: node["text"]).string().orEmpty()
                        val author = authorOf(holder) ?: node.at("user", "screen_name").string()
                        posts[id] = XPost(id, author, LINK.replace(text, "").trim(), videos)
                    }
                }
                val own = node.at("legacy", "id_str").string() ?: node["rest_id"].string()
                val quoted = node["quoted_status_result"].obj()?.get("result").obj()
                val quotedId = (quoted?.get("tweet").obj() ?: quoted)?.let { it.at("legacy", "id_str").string() ?: it["rest_id"].string() }
                if (own != null && quotedId != null) quotes += own to quotedId
                node.values.forEach { walk(it, node) }
            }
            is JsonArray -> node.forEach { walk(it, holder) }
            else -> Unit
        }
    }
    walk(root, null)
    for ((own, quotedId) in quotes) {
        val quoted = posts[quotedId] ?: continue
        if (own !in posts) posts[own] = quoted.copy(id = own)
    }
    return posts.values.toList()
}

private val MP4_ADDRESS = Regex("https://video\\.twimg\\.com/[A-Za-z0-9_./-]+?\\.mp4(?:\\?tag=\\d+)?")
private val ESCAPED_SLASH = Regex("\\\\+(?:/|u002[Ff])")
private val MEDIA_NUMBER = Regex("video\\.twimg\\.com/[a-z_]+/(\\d+)/")

/**
 * The first video named in text that could not be read as one of X's usual answers: a page's own HTML, or
 * data in a form X has not used before. Its MP4 addresses are picked out wherever they stand, and the ones
 * that belong to the same upload make one video. Which post it belongs to is not in the addresses, so the
 * caller goes by the page that asked. Null when the text names no MP4.
 */
fun xVideoInText(text: String): XVideo? {
    // Inside a script or a string the slashes may be written as \/ or \u002F, once or several times over.
    val plain = ESCAPED_SLASH.replace(text, "/")
    val addresses = MP4_ADDRESS.findAll(plain).map { it.value }.distinct().toList()
    val first = addresses.firstOrNull() ?: return null
    val upload = MEDIA_NUMBER.find(first)?.groupValues?.get(1)
    val variants = addresses.filter { MEDIA_NUMBER.find(it)?.groupValues?.get(1) == upload }.map { url ->
        val size = SIZE_IN_ADDRESS.find(url)
        XVariant(url, 0, size?.groupValues?.get(1)?.toIntOrNull() ?: 0, size?.groupValues?.get(2)?.toIntOrNull() ?: 0)
    }.sortedByDescending { it.width.toLong() * it.height }
    return XVideo(thumbnailUrl = null, durationMs = null, gif = "/tweet_video/" in first, variants = variants)
}

/** The videos of the posts X has sent to the pages open in this browser, kept separate for normal and private tabs. */
class XVideos(private val limit: Int = 400) {
    private fun lru() = object : LinkedHashMap<String, XPost>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, XPost>): Boolean = size > limit
    }
    private val normalPosts = lru()
    private val privatePosts = lru()
    private val _version = MutableStateFlow(0)
    /** Goes up whenever a post is added or cleared, so whoever shows a button for one looks again. */
    val version: StateFlow<Int> = _version

    private fun store(private: Boolean) = if (private) privatePosts else normalPosts

    /**
     * Reads something X sent the page at [page] and keeps the posts with videos in it. What does not read as
     * one of X's usual answers is searched for a video all the same, and that video is put down to the post
     * [page] shows, unless that post's videos are already known for certain.
     */
    fun take(body: String, page: String = "", private: Boolean = false) {
        val parsed = xPostsIn(body)
        val fallback = if (parsed.isEmpty()) {
            val id = xPostRef(page)?.id ?: return
            if (synchronized(this) { id in store(private) }) return
            val video = xVideoInText(body) ?: return
            XPost(id, xAuthorIn(page), "", listOf(video))
        } else null
        synchronized(this) {
            val target = store(private)
            if (parsed.isNotEmpty()) {
                parsed.forEach { target[it.id] = it }
                _version.value++
            } else if (fallback != null && fallback.id !in target) {
                target[fallback.id] = fallback
                _version.value++
            }
        }
    }

    /** The post the page at [url] shows, when it has a video and X has already sent it. */
    fun postAt(url: String, private: Boolean = false): XPost? = synchronized(this) {
        xPostRef(url)?.let { store(private)[it.id] }
    }

    /** Forgets everything seen in private tabs. */
    fun clearPrivate() = synchronized(this) {
        if (privatePosts.isEmpty()) return@synchronized
        privatePosts.clear()
        _version.value++
    }

    /** Forgets every cached post across normal and private tabs. */
    fun clear() = synchronized(this) {
        if (normalPosts.isEmpty() && privatePosts.isEmpty()) return@synchronized
        normalPosts.clear()
        privatePosts.clear()
        _version.value++
    }
}

private val SAFE_FILE_PART = Regex("[^A-Za-z0-9_-]")

/** The file name a post's video is saved under: who posted it and the post's number, so two never collide. */
fun xFileName(post: XPost, index: Int, count: Int): String {
    val who = post.author?.replace(SAFE_FILE_PART, "")?.takeIf { it.isNotEmpty() } ?: "x"
    val id = post.id.replace(SAFE_FILE_PART, "").ifEmpty { "video" }
    val part = if (count > 1) "-${index + 1}" else ""
    return "$who-$id$part.mp4"
}

/** How a quality reads in the list: "720p", or the bitrate when the address gives no size. */
fun xQualityLabel(variant: XVariant): String = when {
    variant.height > 0 && variant.width > 0 -> "${minOf(variant.width, variant.height)}p"
    variant.bitrate > 0 -> "${variant.bitrate / 1000} kbps"
    else -> "MP4"
}
