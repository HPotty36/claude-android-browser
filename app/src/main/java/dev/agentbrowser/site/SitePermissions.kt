package dev.agentbrowser.site

import android.os.Handler
import android.os.Looper
import java.net.URI
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

/** What a page may use once the user says it may. */
enum class SiteAccess { LOCATION, STORAGE, LOCAL_NETWORK }

/** How a page's request is answered: at once, or by asking the user. */
sealed interface ContentAnswer {
    data object Allow : ContentAnswer
    data object Deny : ContentAnswer
    data class Ask(val access: SiteAccess) : ContentAnswer
}

/**
 * The answer to a page asking for [permission]. Where the user is and access to devices on their network are
 * theirs to give. A muted video playing by itself and protected video (streaming services) are let through, as
 * other browsers do; sound playing by itself waits for a tap. Notifications would need a service the app does
 * not have, so they and the rest are refused without asking.
 */
fun contentAnswer(permission: Int): ContentAnswer = when (permission) {
    PermissionDelegate.PERMISSION_GEOLOCATION -> ContentAnswer.Ask(SiteAccess.LOCATION)
    PermissionDelegate.PERMISSION_STORAGE_ACCESS -> ContentAnswer.Ask(SiteAccess.STORAGE)
    PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS, PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS ->
        ContentAnswer.Ask(SiteAccess.LOCAL_NETWORK)
    PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE, PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> ContentAnswer.Allow
    else -> ContentAnswer.Deny
}

/** A camera or a microphone the page may be given. */
data class MediaDevice(val id: String, val name: String)

enum class CameraFacing { FRONT, BACK, OTHER }

/** Which way a camera faces, read off the name the engine gives it ("camera 1, Facing front, Orientation 270"). */
fun facingOf(name: String): CameraFacing = when {
    name.contains("front", ignoreCase = true) -> CameraFacing.FRONT
    name.contains("back", ignoreCase = true) -> CameraFacing.BACK
    else -> CameraFacing.OTHER
}

/** The camera offered first: the one facing the user, as a video call or an exam check wants. */
fun preferredCamera(cameras: List<MediaDevice>): MediaDevice? =
    cameras.firstOrNull { facingOf(it.name) == CameraFacing.FRONT } ?: cameras.firstOrNull()

/**
 * The cameras the user chooses between: the first facing them and the first facing away, then any whose way of
 * facing is unknown. A phone's other back cameras (wide, macro, depth) look the same in a list.
 */
fun cameraChoices(cameras: List<MediaDevice>): List<MediaDevice> =
    listOfNotNull(
        cameras.firstOrNull { facingOf(it.name) == CameraFacing.FRONT },
        cameras.firstOrNull { facingOf(it.name) == CameraFacing.BACK },
    ) + cameras.filter { facingOf(it.name) == CameraFacing.OTHER }

/** The site a request comes from, as the user knows it. */
fun siteOf(uri: String): String = runCatching { URI(uri).host }.getOrNull() ?: uri

/** What an answer is kept for: the scheme, the host and a port that is not the scheme's own, as browsers key permissions. */
fun originOf(uri: String): String = runCatching {
    val parsed = URI(uri)
    parsed.host?.let { host -> "${parsed.scheme}://$host" + if (parsed.port == -1) "" else ":${parsed.port}" }
}.getOrNull() ?: uri

/** Whether Android let the app have anything it was asked for; the engine sorts out what that is enough for. */
fun androidGranted(results: Map<String, Boolean>): Boolean = results.values.any { it }

/**
 * A page's request waiting for the user, from the tab showing [session]. Answering it, either way, takes it off
 * the list; the engine hears the answer on its own thread.
 */
sealed class SiteAsk(val session: GeckoSession, val site: String, private val done: (SiteAsk) -> Unit) {
    private var answered = false

    protected fun answer(reply: () -> Unit) {
        synchronized(this) {
            if (answered) return
            answered = true
        }
        done(this)
        if (Looper.myLooper() == Looper.getMainLooper()) reply() else Handler(Looper.getMainLooper()).post(reply)
    }

    abstract fun refuse()

    /** The camera and microphone the page asked for; a list is empty when it did not ask for that kind. */
    class Media internal constructor(
        session: GeckoSession,
        site: String,
        val cameras: List<MediaDevice>,
        val microphones: List<MediaDevice>,
        done: (SiteAsk) -> Unit,
        private val remember: (camera: MediaDevice?, microphone: MediaDevice?) -> Unit,
        private val callback: PermissionDelegate.MediaCallback,
    ) : SiteAsk(session, site, done) {
        /** Gives the page [camera] and [microphone]; a null one is not given. */
        fun allow(camera: MediaDevice?, microphone: MediaDevice?) = answer {
            if (camera == null && microphone == null) {
                callback.reject()
            } else {
                remember(camera, microphone)
                callback.grant(camera?.id, microphone?.id)
            }
        }

        override fun refuse() = answer { callback.reject() }
    }

    /** [access] for the site; [embeddedIn] is the site showing it inside its own page, when there is one. */
    class Access internal constructor(
        session: GeckoSession,
        site: String,
        val access: SiteAccess,
        val embeddedIn: String?,
        done: (SiteAsk) -> Unit,
        private val remember: () -> Unit,
        private val result: GeckoResult<Int>,
    ) : SiteAsk(session, site, done) {
        fun allow() = answer {
            remember()
            result.complete(ContentPermission.VALUE_ALLOW)
        }
        override fun refuse() = answer { result.complete(ContentPermission.VALUE_DENY) }
    }
}

/**
 * Answers pages that ask to use the camera, the microphone, the user's location and the like: some by
 * themselves (see [contentAnswer]), the rest by putting a [SiteAsk] in [asks] for the screen to show. Android's
 * own permission, which the app needs before the engine can use a camera, is asked for through
 * [requestAndroid], which the activity provides while it is on screen.
 *
 * What the user allows is given again without asking to the same site in the same tab, for as long as the tab
 * is open, as other browsers do for "this time"; nothing is kept once the app closes.
 */
class SitePermissions(private val scope: CoroutineScope) : PermissionDelegate {
    private val _asks = MutableStateFlow<List<SiteAsk>>(emptyList())
    val asks: StateFlow<List<SiteAsk>> = _asks

    /** Asks Android for the permissions given and says whether any was granted. */
    @Volatile var requestAndroid: (suspend (Array<String>) -> Boolean)? = null

    private fun add(ask: SiteAsk) = _asks.update { it + ask }
    private fun remove(ask: SiteAsk) = _asks.update { list -> list.filter { it !== ask } }

    /** What the user allowed so far, by tab and then by origin. */
    private class Allowed {
        var camera: String? = null
        var microphone: String? = null
        val access = mutableSetOf<SiteAccess>()
    }
    private val allowed = WeakHashMap<GeckoSession, MutableMap<String, Allowed>>()

    private fun allowedFor(session: GeckoSession, origin: String): Allowed = synchronized(allowed) {
        allowed.getOrPut(session) { mutableMapOf() }.getOrPut(origin) { Allowed() }
    }

    /** Refuses what tabs no longer open were asking; their pages are gone. */
    fun dropAllBut(sessions: Collection<GeckoSession>) {
        _asks.value.filter { ask -> sessions.none { it === ask.session } }.forEach { it.refuse() }
    }

    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<out String>?,
        callback: PermissionDelegate.Callback,
    ) {
        val wanted = permissions?.map { it }?.toTypedArray()
        if (wanted.isNullOrEmpty()) {
            callback.grant()
            return
        }
        val request = requestAndroid
        if (request == null) {
            callback.reject()
            return
        }
        scope.launch { if (request(wanted)) callback.grant() else callback.reject() }
    }

    override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int> =
        when (val answer = contentAnswer(perm.permission)) {
            ContentAnswer.Allow -> GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
            ContentAnswer.Deny -> GeckoResult.fromValue(ContentPermission.VALUE_DENY)
            is ContentAnswer.Ask -> {
                val before = allowedFor(session, originOf(perm.uri))
                if (answer.access in before.access) {
                    GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
                } else {
                    GeckoResult<Int>().also { result ->
                        val embeddedIn = perm.thirdPartyOrigin?.let(::siteOf)?.takeIf { it != siteOf(perm.uri) }
                        val remember = { synchronized(allowed) { before.access += answer.access } }
                        add(SiteAsk.Access(session, siteOf(perm.uri), answer.access, embeddedIn, ::remove, remember, result))
                    }
                }
            }
        }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out MediaSource>?,
        audio: Array<out MediaSource>?,
        callback: PermissionDelegate.MediaCallback,
    ) {
        val cameras = video.orEmpty().filter { it.source == MediaSource.SOURCE_CAMERA }.map { MediaDevice(it.id, it.name.orEmpty()) }
        val microphones = audio.orEmpty().filter { it.source == MediaSource.SOURCE_MICROPHONE }.map { MediaDevice(it.id, it.name.orEmpty()) }
        if (cameras.isEmpty() && microphones.isEmpty()) {
            callback.reject()
            return
        }
        val before = allowedFor(session, originOf(uri))
        val camera = synchronized(allowed) { before.camera }?.takeIf { id -> cameras.any { it.id == id } }
        val microphone = synchronized(allowed) { before.microphone }?.takeIf { id -> microphones.any { it.id == id } }
        if ((cameras.isEmpty() || camera != null) && (microphones.isEmpty() || microphone != null)) {
            callback.grant(camera, microphone)
            return
        }
        val remember = { cam: MediaDevice?, mic: MediaDevice? ->
            synchronized(allowed) {
                if (cam != null) before.camera = cam.id
                if (mic != null) before.microphone = mic.id
            }
        }
        add(SiteAsk.Media(session, siteOf(uri), cameras, microphones, ::remove, remember, callback))
    }
}
