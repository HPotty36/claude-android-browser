package dev.agentbrowser.download

import java.net.URLDecoder

private val EXTENDED_NAME = Regex("filename\\*\\s*=\\s*([\\w-]+)'[^']*'([^;]+)", RegexOption.IGNORE_CASE)
private val QUOTED_NAME = Regex("filename\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
private val PLAIN_NAME = Regex("filename\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cc}\\p{Cf}]")

private val EXTENSIONS = mapOf(
    "video/mp4" to "mp4", "video/webm" to "webm", "audio/mpeg" to "mp3", "audio/mp4" to "m4a",
    "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp",
    "application/pdf" to "pdf", "application/zip" to "zip", "application/json" to "json",
    "application/vnd.android.package-archive" to "apk", "text/plain" to "txt", "text/html" to "html", "text/csv" to "csv",
)

private fun decoded(text: String, charset: String = "UTF-8"): String =
    // A plus sign in a file name is a plus sign, not a space.
    runCatching { URLDecoder.decode(text.replace("+", "%2B"), charset) }.getOrDefault(text)

/** The media type alone, without the character set that may follow it. */
fun bareMimeType(contentType: String?): String? =
    contentType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

/**
 * The name a downloaded file is saved under: the one the server gives in its Content-Disposition header, or
 * else the last part of the address. Characters a file name cannot hold become spaces, and a name without
 * an ending gets the one that goes with [contentType] when that is a common kind.
 */
fun downloadFileName(contentDisposition: String?, url: String, contentType: String?): String {
    val header = contentDisposition.orEmpty()
    val given = EXTENDED_NAME.find(header)?.let { decoded(it.groupValues[2].trim(), it.groupValues[1]) }
        ?: QUOTED_NAME.find(header)?.groupValues?.get(1)
        ?: PLAIN_NAME.find(header)?.groupValues?.get(1)?.trim()
    val path = if ("://" in url) url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "") else ""
    val fromUrl = decoded(path.trimEnd('/').substringAfterLast('/'))
    // Only the last part of a path counts: a name must not climb out of the folder.
    val raw = (given?.takeIf { it.isNotBlank() } ?: fromUrl).replace('\\', '/').substringAfterLast('/')
    val cleaned = UNSAFE.replace(raw, " ").trim().trim('.').trim()
    val rawExt = cleaned.substringAfterLast('.', "").takeIf { it.length in 1..5 && it != cleaned && ' ' !in it }
    val name = if (cleaned.length <= 120) {
        cleaned.ifEmpty { "download" }
    } else if (rawExt != null) {
        val stem = cleaned.substringBeforeLast('.').take((120 - rawExt.length - 1).coerceAtLeast(1)).trim().trim('.')
        if (stem.isEmpty()) "download.$rawExt" else "$stem.$rawExt"
    } else {
        cleaned.take(120).trim().trim('.').ifEmpty { "download" }
    }
    val hasEnding = name.substringAfterLast('.', "").let { it.length in 1..5 && it != name }
    val ending = EXTENSIONS[bareMimeType(contentType)]
    return if (hasEnding || ending == null) name else "$name.$ending"
}
