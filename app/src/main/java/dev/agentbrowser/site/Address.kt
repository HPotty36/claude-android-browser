package dev.agentbrowser.site

/** Scheme, host and port of an address; the user and password some addresses carry are left out. */
private val ADDRESS = Regex("""^([a-zA-Z][a-zA-Z0-9+.\-]*)://(?:[^/?#@]*@)?(\[[^\]]+]|[^/?#:^]+)(?::(\d+))?""")

/**
 * The host of [address], which is how the user knows a site; [address] itself when it has none. Read by hand
 * because the engine's addresses hold things a strict parser refuses: underscores, braces, and its own notes on
 * an origin after a "^" ("https://a.example^privateBrowsingId=1").
 */
fun siteOf(address: String): String = ADDRESS.find(address)?.groupValues?.get(2)?.lowercase() ?: address

/** What an answer is kept for: the scheme, the host and a port that is not the scheme's own, as browsers key permissions. */
fun originOf(address: String): String {
    val (scheme, host, port) = ADDRESS.find(address)?.destructured ?: return address
    return "${scheme.lowercase()}://${host.lowercase()}" + if (port.isEmpty()) "" else ":$port"
}
