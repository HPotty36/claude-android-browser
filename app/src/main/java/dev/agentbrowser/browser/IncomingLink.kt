package dev.agentbrowser.browser

private val WEB_LINK = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

// What tends to follow a link in a sentence rather than belong to it.
private const val TRAILING = ".,;:!?)]}'\""

/**
 * The web address another app handed over, or null when it handed over none. A link opened in the browser
 * arrives as [data] ("android.intent.action.VIEW"); something shared arrives as [sharedText]
 * ("android.intent.action.SEND"), usually a title with the link after it.
 */
fun incomingLink(action: String?, data: String?, sharedText: String?): String? = when (action) {
    "android.intent.action.VIEW" -> data?.trim()?.takeIf { isHttpLink(it) }
    "android.intent.action.SEND" -> sharedText?.let { text -> WEB_LINK.find(text)?.value?.trimEnd { it in TRAILING } }
    else -> null
}
