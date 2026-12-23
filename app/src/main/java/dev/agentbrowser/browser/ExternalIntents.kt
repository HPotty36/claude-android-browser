package dev.agentbrowser.browser

import android.content.Context
import android.content.Intent
import android.net.Uri

private fun isIntentLink(uri: String) = uri.trim().startsWith("intent:", ignoreCase = true)

/**
 * The intent a link meant for an app asks for, or null when the link cannot be read. A page wrote the link, so
 * it may only reach what apps offer to browsers: it cannot pick a component inside an app.
 */
private val BLOCKED_EXTERNAL_SCHEMES = setOf("content", "file", "android-app")

fun externalIntent(uri: String): Intent? = runCatching {
    val trimmed = uri.trim()
    val intent =
        if (isIntentLink(trimmed)) Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME)
        else Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
    val dataScheme = intent.data?.scheme?.lowercase()
    if (dataScheme in BLOCKED_EXTERNAL_SCHEMES) return null
    val action = intent.action
    if (action != null && action != Intent.ACTION_VIEW) return null
    intent.action = Intent.ACTION_VIEW
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    intent.component = null
    intent.selector = null
    // Replace flags instead of adding so attacker-supplied launchFlags= (e.g. FLAG_GRANT_READ_URI_PERMISSION) are stripped.
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    intent
}.getOrNull()

/** The web page an intent link offers for when its app is not installed. */
fun externalFallback(uri: String): String? {
    if (!isIntentLink(uri)) return null
    val fallback = runCatching { Intent.parseUri(uri.trim(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url") }.getOrNull()
    return fallback?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
}

/** Hands the link to an app. False when no installed app takes it. */
fun openExternal(context: Context, uri: String): Boolean {
    val intent = externalIntent(uri) ?: return false
    if (intent.`package` == context.packageName) return false
    return runCatching { context.startActivity(intent) }.isSuccess
}
