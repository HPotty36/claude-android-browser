package dev.agentbrowser.site

/**
 * Whose request a question is about. [key] is what the answer is kept for and [site] whom the question names;
 * [inside] is the site showing [site] inside its page, and [part] a site inside the page that made the request.
 */
data class Asker(val key: String, val site: String, val inside: String? = null, val part: String? = null)

/**
 * Who is asking, from what the engine says: the address [uri] the permission is for, the origin [requester] of
 * the page or the part of it that asked, and the [pageAddress] of the page on screen.
 *
 * A permission belongs to the page, whichever part of it asks. Reaching cookies from inside another site's page
 * is the exception: there [uri] is the site inside, and the answer is for that site inside that page alone.
 */
fun askerOf(access: SiteAccess, uri: String, requester: String?, pageAddress: String?): Asker {
    val site = siteOf(uri)
    if (access == SiteAccess.STORAGE) {
        val page = pageAddress.orEmpty()
        return Asker("${originOf(uri)} in ${originOf(page)}", site, inside = siteOf(page).takeIf { it.isNotEmpty() && it != site })
    }
    return Asker(originOf(uri), site, part = requester?.let(::siteOf)?.takeIf { it.isNotEmpty() && it != site })
}

/**
 * What the user told the sites in one tab. What is allowed stays so while the tab is open. What is blocked is not
 * asked about again until the user reloads or goes elsewhere, so a page cannot keep a question on the screen.
 */
class TabAnswers {
    enum class Said { Nothing, Allowed, Blocked }

    private val allowed = mutableSetOf<Pair<String, SiteAccess>>()
    private val blocked = mutableSetOf<Pair<String, SiteAccess>>()

    fun about(key: String, wants: Set<SiteAccess>): Said = when {
        wants.any { key to it in blocked } -> Said.Blocked
        wants.all { key to it in allowed } -> Said.Allowed
        else -> Said.Nothing
    }

    fun allow(key: String, wants: Set<SiteAccess>) {
        wants.forEach {
            blocked -= key to it
            allowed += key to it
        }
    }

    fun block(key: String, wants: Set<SiteAccess>) {
        wants.forEach {
            allowed -= key to it
            blocked += key to it
        }
    }

    /** The user reloaded, went back or opened another page: a blocked site may ask once more. */
    fun userMovedOn() = blocked.clear()

    /** Forgets every answer kept for this tab. */
    fun clear() {
        allowed.clear()
        blocked.clear()
    }
}
