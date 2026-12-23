package dev.agentbrowser.bookmarks

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal const val MAX_BOOKMARK_URL = 8_000
internal const val MAX_BOOKMARK_TITLE = 300
internal const val MAX_BOOKMARK_FOLDER = 500

/** [folder] is the path of folder names joined with "/", or "" at the top level. */
data class ParsedBookmark(val title: String, val url: String, val folder: String)

/**
 * Reads the Netscape bookmark HTML that Chrome exports. Only http(s) links are kept.
 * Never throws: input that is not a bookmark file yields an empty list.
 */
fun parseBookmarkHtml(html: String): List<ParsedBookmark> = try {
    Jsoup.parse(html).select("a[href]").mapNotNull { link ->
        val url = link.attr("href").trim()
        if (url.length > MAX_BOOKMARK_URL) return@mapNotNull null
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return@mapNotNull null
        }
        val title = link.text().trim().ifEmpty { url }.take(MAX_BOOKMARK_TITLE)
        ParsedBookmark(title, url, cleanFolderPath(folderPath(link), MAX_BOOKMARK_FOLDER))
    }
} catch (e: Exception) {
    emptyList()
}

/** A folder is an H3 followed by the DL that holds its entries, so each enclosing DL names one level. */
private fun folderPath(link: Element): String =
    link.parents().filter { it.normalName() == "dl" }.mapNotNull { folderName(it) }.reversed().joinToString("/")

private fun folderName(list: Element): String? {
    var sibling = list.previousElementSibling()
    while (sibling != null) {
        when (sibling.normalName()) {
            "h3" -> return cleanFolderName(sibling.text())
            "dt" -> {
                sibling.selectFirst("> h3")?.let { return cleanFolderName(it.text()) }
                if (sibling.selectFirst("a[href], dl") != null) return null
            }
            "dl" -> return null
        }
        sibling = sibling.previousElementSibling()
    }
    return null
}
