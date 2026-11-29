package dev.agentbrowser.browser

import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings

/** What the engine does to keep sites from following the user. Everything is on until the user turns it off. */
data class Privacy(
    /** Strict tracking protection: trackers, fingerprinting and cryptomining scripts blocked, other sites' cookies kept apart. */
    val strictTracking: Boolean = true,
    /** Tracking tags such as utm_source and fbclid are taken out of addresses before they load. */
    val stripTracking: Boolean = true,
    /** Unencrypted sites are upgraded to HTTPS, and one that cannot be opens only after a warning. */
    val httpsOnly: Boolean = true,
    /** Sites are asked not to sell or share what they learn (Global Privacy Control). */
    val doNotTrack: Boolean = true,
)

/** Address parameters that only say where a click came from or who made it. */
val TRACKING_PARAMETERS = arrayOf(
    "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
    "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "ttclid",
    "igshid", "li_fat_id", "mc_eid", "mc_cid", "oly_anon_id", "oly_enc_id", "__s", "vero_id", "vero_conv",
    "_hsenc", "_hsmi", "__hssc", "__hstc", "__hsfp", "mkt_tok",
)

private val TRACKING_NAMES = TRACKING_PARAMETERS.toSet()

/**
 * [url] without its tracking tags. The engine strips them from links between sites; an address the app opens
 * itself (from another app, the address bar) has no site behind it, so it is cleaned here.
 */
fun withoutTrackingParameters(url: String): String {
    val scheme = url.substringBefore(':').lowercase()
    if (scheme != "http" && scheme != "https") return url
    val hash = url.indexOf('#').let { if (it < 0) url.length else it }
    val question = url.indexOf('?').takeIf { it in 0 until hash } ?: return url
    val parameters = url.substring(question + 1, hash).split('&')
    val kept = parameters.filter { it.substringBefore('=').lowercase() !in TRACKING_NAMES }
    if (kept.size == parameters.size) return url
    val query = kept.joinToString("&")
    return url.substring(0, question) + (if (query.isEmpty()) "" else "?$query") + url.substring(hash)
}

/** The engine's settings for [privacy], from the start or when it changes. */
internal fun GeckoRuntimeSettings.apply(privacy: Privacy) {
    // Strict blocks other sites' cookies outright; keeping them apart instead (one jar per site) lets sign-ins work.
    contentBlocking
        .setEnhancedTrackingProtectionLevel(if (privacy.strictTracking) ContentBlocking.EtpLevel.STRICT else ContentBlocking.EtpLevel.DEFAULT)
        .setAntiTracking(if (privacy.strictTracking) ContentBlocking.AntiTracking.STRICT else ContentBlocking.AntiTracking.DEFAULT)
        .setStrictSocialTrackingProtection(privacy.strictTracking)
        .setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
        .setCookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
        .setQueryParameterStrippingStripList(*TRACKING_PARAMETERS)
        .setQueryParameterStrippingEnabled(privacy.stripTracking)
        .setQueryParameterStrippingPrivateBrowsingEnabled(privacy.stripTracking)

    setFingerprintingProtection(privacy.strictTracking)
    setFingerprintingProtectionPrivateBrowsing(privacy.strictTracking)
    setAllowInsecureConnections(if (privacy.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
    setGlobalPrivacyControl(privacy.doNotTrack)
}
