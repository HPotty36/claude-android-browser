package dev.agentbrowser.site

import android.os.Handler
import android.os.Looper
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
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
enum class SiteAccess { LOCATION, STORAGE, LOCAL_NETWORK, CAMERA, MICROPHONE }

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

/**
 * The camera offered first. The engine lists first the one the page wants: the back one for a code to scan, and
 * the one facing the user when the page does not say.
 */
fun preferredCamera(cameras: List<MediaDevice>): MediaDevice? = cameras.firstOrNull()

/**
 * The cameras the user chooses between: the first facing them and the first facing away, then any whose way of
 * facing is unknown. A phone's other back cameras (wide, macro, depth) look the same in a list.
 */
fun cameraChoices(cameras: List<MediaDevice>): List<MediaDevice> =
    listOfNotNull(
        cameras.firstOrNull { facingOf(it.name) == CameraFacing.FRONT },
        cameras.firstOrNull { facingOf(it.name) == CameraFacing.BACK },
    ) + cameras.filter { facingOf(it.name) == CameraFacing.OTHER }

/** Whether Android let the app have anything it was asked for; the engine sorts out what that is enough for. */
fun androidGranted(results: Map<String, Boolean>): Boolean = results.values.any { it }

/** How the user answers a question: outside it or back means [NOT_NOW], and the page may ask again. */
enum class SiteReply { ALLOW, NOT_NOW, BLOCK }

/**
 * A page's request waiting for the user, from the tab showing [session]. Answered once; the engine hears the
 * answer on its own thread.
 */
sealed class SiteAsk(
    val session: GeckoSession,
    val asker: Asker,
    val wants: Set<SiteAccess>,
    private val answered: (SiteAsk, SiteReply) -> Unit,
) {
    private val done = AtomicBoolean(false)

    fun answer(reply: SiteReply) {
        if (done.compareAndSet(false, true)) answered(this, reply)
    }

    /** Not now: the page is told no, and may ask again. */
    fun refuse() = answer(SiteReply.NOT_NOW)

    /** No, and no more questions about it until the user reloads or goes elsewhere. */
    fun block() = answer(SiteReply.BLOCK)

    /** Whether [other] is the same question put twice, which one answer settles. */
    internal open fun isLike(other: SiteAsk) = session === other.session && asker.key == other.asker.key && wants == other.wants

    /** Passes the answer on to the engine once, without recursing back into [SitePermissions.answered]. */
    internal fun settleDirectly(reply: SiteReply) {
        if (done.compareAndSet(false, true)) tell(reply)
    }

    /** Passes the answer on to the engine. */
    internal abstract fun tell(reply: SiteReply)

    /**
     * The camera and microphone the page asked for; a list is empty when it did not ask for that kind. A page
     * that asked for both gets both or neither: the engine has no answer in between.
     */
    class Media internal constructor(
        session: GeckoSession,
        asker: Asker,
        val cameras: List<MediaDevice>,
        val microphones: List<MediaDevice>,
        answered: (SiteAsk, SiteReply) -> Unit,
        private val callback: PermissionDelegate.MediaCallback,
    ) : SiteAsk(session, asker, mediaWants(cameras, microphones), answered) {
        internal var chosen: MediaDevice? = preferredCamera(cameras)

        /** Gives the page [camera], and the microphone when it asked for one. */
        fun allow(camera: MediaDevice? = preferredCamera(cameras)) {
            chosen = camera
            answer(SiteReply.ALLOW)
        }

        override fun isLike(other: SiteAsk) =
            super.isLike(other) && other is Media && cameras.firstOrNull()?.id == other.cameras.firstOrNull()?.id

        override fun tell(reply: SiteReply) =
            if (reply == SiteReply.ALLOW) callback.grant(chosen?.id, microphones.firstOrNull()?.id) else callback.reject()
    }

    /** [access] for the site. */
    class Access internal constructor(
        session: GeckoSession,
        asker: Asker,
        val access: SiteAccess,
        answered: (SiteAsk, SiteReply) -> Unit,
        private val result: GeckoResult<Int>,
    ) : SiteAsk(session, asker, setOf(access), answered) {
        fun allow() = answer(SiteReply.ALLOW)

        override fun tell(reply: SiteReply) =
            result.complete(if (reply == SiteReply.ALLOW) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
    }
}

private const val MAX_PENDING_ASKS_PER_SESSION = 64

private fun mediaWants(cameras: List<MediaDevice>, microphones: List<MediaDevice>): Set<SiteAccess> =
    setOfNotNull(SiteAccess.CAMERA.takeIf { cameras.isNotEmpty() }, SiteAccess.MICROPHONE.takeIf { microphones.isNotEmpty() })

private fun onMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
}

/**
 * Answers pages that ask to use the camera, the microphone, the user's location and the like: some by
 * themselves (see [contentAnswer]), the rest by putting a [SiteAsk] in [asks] for the screen to show. Android's
 * own permission, which the app needs before the engine can use a camera, is asked for through
 * [requestAndroid], which the activity provides while it is on screen.
 *
 * What the user allows is given again without asking to the same site in the same tab, for as long as the tab
 * is open, as other browsers do for "this time" (see [TabAnswers]). The engine would write some answers down for
 * good; [forget] takes them back when the tab closes.
 */
class SitePermissions(private val scope: CoroutineScope) : PermissionDelegate {
    private val _asks = MutableStateFlow<List<SiteAsk>>(emptyList())
    val asks: StateFlow<List<SiteAsk>> = _asks

    /** Asks Android for the permissions given and says whether any was granted. */
    @Volatile var requestAndroid: (suspend (Array<String>) -> Boolean)? = null

    /** The address of the page in the tab showing a session; set by the app. */
    @Volatile var addressOf: (GeckoSession) -> String? = { null }

    /** Makes the engine forget an answer it wrote down; set by the app. */
    @Volatile var forget: (ContentPermission) -> Unit = {}

    /** What was said in one tab. Used on the main thread only. */
    private class InTab {
        val answers = TabAnswers()
        /** The camera the user chose, by site and by the camera the page would have had first. */
        val cameras = mutableMapOf<String, String>()
        /** What the engine wrote down, by permission, address and third-party origin. */
        val written = mutableMapOf<Triple<Int, String, String>, ContentPermission>()
    }
    private val tabs = WeakHashMap<GeckoSession, InTab>()
    private fun inTab(session: GeckoSession) = tabs.getOrPut(session) { InTab() }

    private fun cameraKey(key: String, cameras: List<MediaDevice>) = "$key ${cameras.firstOrNull()?.id}"

    private fun answered(ask: SiteAsk, reply: SiteReply) {
        var duplicates: List<SiteAsk> = emptyList()
        _asks.update { list ->
            duplicates = list.filter { it !== ask && it.isLike(ask) }
            list.filter { it !== ask && !it.isLike(ask) }
        }
        onMain {
            val tab = inTab(ask.session)
            when (reply) {
                SiteReply.ALLOW -> {
                    tab.answers.allow(ask.asker.key, ask.wants)
                    if (ask is SiteAsk.Media) ask.chosen?.let { tab.cameras[cameraKey(ask.asker.key, ask.cameras)] = it.id }
                }
                SiteReply.BLOCK -> tab.answers.block(ask.asker.key, ask.wants)
                SiteReply.NOT_NOW -> Unit
            }
            ask.tell(reply)
            // A page may have asked the same thing many times while the question was on screen; settle iteratively.
            for (same in duplicates) {
                if (same is SiteAsk.Media && ask is SiteAsk.Media) same.chosen = ask.chosen
                same.settleDirectly(reply)
            }
        }
    }

    /** The user reloaded, went back or opened another page in the tab. */
    fun userMovedOn(session: GeckoSession) {
        tabs[session]?.answers?.userMovedOn()
    }

    /** Forgets every permission answer kept across open tabs (used when clearing browsing data). */
    fun clearAll() {
        onMain {
            tabs.values.forEach { tab ->
                tab.answers.clear()
                tab.cameras.clear()
                tab.written.values.forEach { forget(it) }
                tab.written.clear()
            }
        }
    }

    /** The tab is closing: its questions are answered no, and nothing said in it is kept. */
    fun closed(session: GeckoSession) {
        var pendingForSession: List<SiteAsk> = emptyList()
        _asks.update { list ->
            pendingForSession = list.filter { it.session === session }
            list.filter { it.session !== session }
        }
        onMain {
            pendingForSession.forEach { it.settleDirectly(SiteReply.NOT_NOW) }
            tabs.remove(session)?.written?.values?.forEach { forget(it) }
        }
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
        scope.launch {
            val granted = runCatching { request(wanted) }.getOrDefault(false)
            if (granted) callback.grant() else callback.reject()
        }
    }

    override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int> {
        val tab = inTab(session)
        // A private tab's answers go with the tab; the engine writes the others down for good.
        if (!perm.privateMode) tab.written[Triple(perm.permission, perm.uri, perm.thirdPartyOrigin.orEmpty())] = perm
        return when (val answer = contentAnswer(perm.permission)) {
            ContentAnswer.Allow -> GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
            ContentAnswer.Deny -> GeckoResult.fromValue(ContentPermission.VALUE_DENY)
            is ContentAnswer.Ask -> {
                val asker = askerOf(answer.access, perm.uri, perm.thirdPartyOrigin, addressOf(session))
                when (tab.answers.about(asker.key, setOf(answer.access))) {
                    TabAnswers.Said.Allowed -> GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
                    TabAnswers.Said.Blocked -> GeckoResult.fromValue(ContentPermission.VALUE_DENY)
                    TabAnswers.Said.Nothing -> {
                        if (_asks.value.count { it.session === session } >= MAX_PENDING_ASKS_PER_SESSION) {
                            return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
                        }
                        GeckoResult<Int>().also { result ->
                            _asks.update { it + SiteAsk.Access(session, asker, answer.access, ::answered, result) }
                        }
                    }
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
        // A page wanting something else (the screen, another tab's sound) cannot be given half of what it asked for.
        val wantsMore = (!video.isNullOrEmpty() && cameras.isEmpty()) || (!audio.isNullOrEmpty() && microphones.isEmpty())
        if (wantsMore || (cameras.isEmpty() && microphones.isEmpty())) {
            callback.reject()
            return
        }
        val tab = inTab(session)
        val site = siteOf(uri)
        val inside = addressOf(session)?.let(::siteOf)?.takeIf { it.isNotEmpty() && it != site }
        val asker = Asker(originOf(uri), site, inside = inside)
        val camera = tab.cameras[cameraKey(asker.key, cameras)]?.takeIf { id -> cameras.any { it.id == id } }
        val said = tab.answers.about(asker.key, mediaWants(cameras, microphones))
        when {
            said == TabAnswers.Said.Blocked -> callback.reject()
            said == TabAnswers.Said.Allowed && (cameras.isEmpty() || camera != null) ->
                callback.grant(camera, microphones.firstOrNull()?.id)
            _asks.value.count { it.session === session } >= MAX_PENDING_ASKS_PER_SESSION -> callback.reject()
            else -> _asks.update { it + SiteAsk.Media(session, asker, cameras, microphones, ::answered, callback) }
        }
    }
}
