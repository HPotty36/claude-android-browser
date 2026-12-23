package dev.agentbrowser.browser

import org.mozilla.geckoview.StorageController
import dev.agentbrowser.ui.Strings
import dev.agentbrowser.ui.En
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import dev.agentbrowser.page.CurrentTabDriver
import dev.agentbrowser.page.DialogWatch
import dev.agentbrowser.page.GeckoPageDriver
import dev.agentbrowser.page.PageDriver
import dev.agentbrowser.page.await
import kotlinx.coroutines.CoroutineScope
import dev.agentbrowser.translate.TranslationState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny

/** The blank page the start screen is drawn over. */
const val HOME_URL = "about:blank"

/** Where site addresses are looked up when encrypted DNS is on. */
const val DOH_URL = "https://cloudflare-dns.com/dns-query"

private const val AGENT = "agent"
private const val XMEDIA = "xmedia"

/** uBlock Origin, bundled as assets/ublock by the build. */
const val AD_BLOCKER_ID = "uBlock0@raymondhill.net"

// "First" falls back to the network's own DNS when the encrypted resolver cannot be reached, so pages still load.
private fun trrMode(on: Boolean) =
    if (on) GeckoRuntimeSettings.TRR_MODE_FIRST else GeckoRuntimeSettings.TRR_MODE_OFF

/** One open page: its engine session and what the chrome shows about it. */
class Tab internal constructor(
    val id: Long,
    val session: GeckoSession,
    /** The tab whose page opened this one as a window of its own (a sign-in window, say); null for the rest. */
    val openerId: Long? = null,
    capture: suspend () -> Bitmap?,
) {
    /** A private tab keeps no history, cookies or site data once it is closed. */
    val private: Boolean get() = session.settings.usePrivateMode

    /** Whether another app handed over the link this tab was opened for. Going back from it leads to that app. */
    var fromApp: Boolean = false
        internal set

    internal val _url = MutableStateFlow("")
    internal val _title = MutableStateFlow("")
    internal val _progress = MutableStateFlow(100)
    internal val _canGoBack = MutableStateFlow(false)
    internal val _canGoForward = MutableStateFlow(false)
    internal val _fullScreen = MutableStateFlow(false)
    internal val _isSecure = MutableStateFlow(false)
    internal val _pages = MutableStateFlow(0)
    val url: StateFlow<String> = _url
    val title: StateFlow<String> = _title
    /** Page load progress, 0..100; 100 when idle. */
    val progress: StateFlow<Int> = _progress
    val canGoBack: StateFlow<Boolean> = _canGoBack
    val canGoForward: StateFlow<Boolean> = _canGoForward
    /** Whether the page has something (a video, a game) filling the screen. */
    val fullScreen: StateFlow<Boolean> = _fullScreen
    /** Whether the current document's connection is verified secure by GeckoView. */
    val isSecure: StateFlow<Boolean> = _isSecure
    /** Goes up with every page loaded. A page that only changes its address, as some do while scrolled, does not count. */
    val pages: StateFlow<Int> = _pages

    private val _translation = MutableStateFlow<TranslationState>(TranslationState.Off)
    val translation: StateFlow<TranslationState> = _translation
    internal var translationJob: Job? = null

    internal fun setTranslation(state: TranslationState) {
        _translation.value = state
    }

    /** A new page: whatever was being translated belongs to the old one. */
    internal fun forgetTranslation() {
        translationJob?.cancel()
        translationJob = null
        _translation.value = TranslationState.Off
    }

    /** What the page is asking the user, if anything. */
    val dialogs = DialogWatch()
    internal val driver = GeckoPageDriver(session, capture, dialogs) { _url.value }
    /** A load asked for before the agent extension was ready. */
    internal var pendingUrl: String? = null

    private var leftMobileHost: String? = null
    private var leftMobileHostAt = 0L

    /**
     * Whether a mobile address may be swapped for its desktop one now. A site that sends the desktop address
     * straight back to the mobile one is left there, instead of being bounced between the two.
     */
    internal fun mayLeaveMobileHost(url: String): Boolean {
        val host = url.substringAfter("://").substringBefore('/').lowercase()
        val now = SystemClock.elapsedRealtime()
        if (host == leftMobileHost && now - leftMobileHostAt < 5_000) return false
        leftMobileHost = host
        leftMobileHostAt = now
        return true
    }
}

/** Owns the engine and the open tabs. Everything that acts on "the page" acts on the current tab. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowserController(
    context: Context,
    scope: CoroutineScope = MainScope(),
    encryptedDns: Boolean = true,
    adBlock: Boolean = true,
    privacy: Privacy = Privacy(),
    privateTabs: Boolean = true,
) {
    // With encrypted DNS on, the engine also uses ECH on sites that publish a key for it.
    val runtime: GeckoRuntime = GeckoRuntime.create(
        context.applicationContext,
        GeckoRuntimeSettings.Builder()
            .trustedRecursiveResolverUri(DOH_URL)
            .trustedRecursiveResolverMode(trrMode(encryptedDns))
            .build()
            .also { it.apply(privacy) },
    )

    /** The app's words, for the pages the app shows in a tab itself. */
    var strings: () -> Strings = { En }

    /** What the engine does to keep sites from following the user. */
    var privacy: Privacy = privacy
        private set

    fun setPrivacy(privacy: Privacy) {
        this.privacy = privacy
        runtime.settings.apply(privacy)
    }

    /** Set by the screen that shows the page; returns what is visible, or null when nothing is attached. */
    var capturePage: (suspend () -> Bitmap?)? = null

    /** Applied to every tab, present and future. */
    var promptDelegate: GeckoSession.PromptDelegate? = null
        set(value) {
            field = value
            _tabs.value.forEach { it.session.promptDelegate = value }
        }

    /** Applied to every tab, present and future. */
    var permissionDelegate: GeckoSession.PermissionDelegate? = null
        set(value) {
            field = value
            _tabs.value.forEach { it.session.permissionDelegate = value }
        }

    private val _contextLink = MutableStateFlow<String?>(null)
    /** The link the user asked a menu for, until they answer it. */
    val contextLink: StateFlow<String?> = _contextLink

    fun dismissContextLink() {
        _contextLink.value = null
    }

    /** Called when a web page has finished loading in a tab. */
    var onPageLoaded: ((Tab) -> Unit)? = null

    /** Called when the user takes a tab somewhere themselves: an address, a bookmark, reload, back. Not when a page does. */
    var onUserMovedOn: ((Tab) -> Unit)? = null

    /** Called as a tab closes, while its page can still be answered. */
    var onTabClosing: ((Tab) -> Unit)? = null

    /** Called when a tab's page names itself, with the page's address and its title. */
    var onTitleChange: ((Tab, String) -> Unit)? = null

    /** Applied to every tab, present and future: where visits are kept. */
    var historyDelegate: GeckoSession.HistoryDelegate? = null
        set(value) {
            field = value
            _tabs.value.forEach { it.session.historyDelegate = value }
        }

    private var nextId = 1L
    private var extension: WebExtension? = null
    private var extensionReady = false
    private val unsettled = mutableSetOf(AGENT, XMEDIA)

    private val _externalLink = MutableStateFlow<String?>(null)
    /** A link a page tried to open that is meant for another app (a sign-in handing back to its app, a payment app). */
    val externalLink: StateFlow<String?> = _externalLink

    fun dismissExternalLink() {
        _externalLink.value = null
    }

    private var adBlocker: WebExtension? = null
    private var adBlockWanted = adBlock
    private val _adBlockActive = MutableStateFlow<Boolean?>(null)
    /** Whether the ad blocker is running; null until the engine has installed it. */
    val adBlockActive: StateFlow<Boolean?> = _adBlockActive

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    val tabs: StateFlow<List<Tab>> = _tabs

    /** Whether a new tab is private unless asked for otherwise. Tabs already open stay as they are. */
    var privateTabs: Boolean = privateTabs
        private set

    fun setPrivateTabs(on: Boolean) {
        privateTabs = on
    }

    private fun newSession(private: Boolean) = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(private).build())

    private val _current = MutableStateFlow(addTab(newSession(privateTabs), HOME_URL))
    val current: StateFlow<Tab> = _current

    val url: StateFlow<String> = current.flatMapLatest { it.url }.stateIn(scope, SharingStarted.Eagerly, "")
    val title: StateFlow<String> = current.flatMapLatest { it.title }.stateIn(scope, SharingStarted.Eagerly, "")
    val progress: StateFlow<Int> = current.flatMapLatest { it.progress }.stateIn(scope, SharingStarted.Eagerly, 100)
    val canGoBack: StateFlow<Boolean> = current.flatMapLatest { it.canGoBack }.stateIn(scope, SharingStarted.Eagerly, false)
    val canGoForward: StateFlow<Boolean> =
        current.flatMapLatest { it.canGoForward }.stateIn(scope, SharingStarted.Eagerly, false)
    val fullScreen: StateFlow<Boolean> = current.flatMapLatest { it.fullScreen }.stateIn(scope, SharingStarted.Eagerly, false)
    val isSecure: StateFlow<Boolean> = current.flatMapLatest { it.isSecure }.stateIn(scope, SharingStarted.Eagerly, false)

    val translation: StateFlow<TranslationState> =
        current.flatMapLatest { it.translation }.stateIn(scope, SharingStarted.Eagerly, TranslationState.Off)

    val pageDriver: PageDriver = CurrentTabDriver { _current.value.driver }

    /** Acts on the tab on screen while it is a [private] one, or a normal one; a tab of the other kind stays out of reach. */
    fun pageDriverFor(private: Boolean): PageDriver = CurrentTabDriver {
        val tab = _current.value
        check(tab.private == private) { "The user has moved to another tab, which this conversation cannot see." }
        tab.driver
    }

    init {
        runtime.webExtensionController
            .ensureBuiltIn("resource://android/assets/agent/", "agent@agentbrowser")
            .then { installed -> allowInPrivateTabs(installed) }
            .accept(
                { installed -> onExtensionReady(installed) },
                { error ->
                    Log.e("AgentBrowser", "agent extension failed to install", error)
                    onExtensionReady(null)
                },
            )
    }

    init {
        runtime.webExtensionController
            .ensureBuiltIn("resource://android/assets/ublock/", AD_BLOCKER_ID)
            .then { installed -> allowInPrivateTabs(installed) }
            .accept(
                { installed -> onAdBlocker(installed) },
                { error -> Log.e("AgentBrowser", "ad blocker failed to install", error) },
            )
    }

    /** Called with whatever X sent a page that mentions a video, the address of that page, and whether it came from a private tab; see assets/xmedia. */
    var onXAnswer: ((body: String, page: String, private: Boolean) -> Unit)? = null

    /** Called with a file a page offers instead of showing; whoever takes it closes its body. */
    var onDownload: ((WebResponse) -> Unit)? = null

    private val xAnswers = object : WebExtension.MessageDelegate {
        override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
            val said = message as? JSONObject ?: return null
            if (said.optBoolean("ready")) settle(XMEDIA)
            said.optString("body").takeIf { it.isNotEmpty() }?.let {
                onXAnswer?.invoke(it, said.optString("page"), said.optBoolean("private"))
            }
            return null
        }
    }

    init {
        runtime.webExtensionController
            .ensureBuiltIn("resource://android/assets/xmedia/", "xmedia@agentbrowser")
            .then { installed ->
                installed?.setMessageDelegate(xAnswers, "xmedia")
                allowInPrivateTabs(installed)
            }
            .accept(
                { installed ->
                    installed?.setMessageDelegate(xAnswers, "xmedia")
                    // It says when it is listening; should it never say, pages are not held back for long.
                    scope.launch {
                        delay(2_000)
                        settle(XMEDIA)
                    }
                },
                { error ->
                    Log.e("AgentBrowser", "X video finder failed to install", error)
                    settle(XMEDIA)
                },
            )
    }

    /** Built-in extensions work in private tabs too: the page script for Claude, the ad blocker, the X video finder. */
    private fun allowInPrivateTabs(installed: WebExtension?): GeckoResult<WebExtension> =
        if (installed == null || installed.metaData.allowedInPrivateBrowsing) {
            GeckoResult.fromValue(installed)
        } else {
            runtime.webExtensionController.setAllowedInPrivateBrowsing(installed, true)
        }

    private fun onAdBlocker(installed: WebExtension?) {
        adBlocker = installed ?: return
        _adBlockActive.value = installed.metaData.enabled
        applyAdBlock()
    }

    private fun applyAdBlock() {
        val blocker = adBlocker ?: return
        if (blocker.metaData.enabled == adBlockWanted) return
        val extensions = runtime.webExtensionController
        val source = WebExtensionController.EnableSource.USER
        val change = if (adBlockWanted) extensions.enable(blocker, source) else extensions.disable(blocker, source)
        change.accept(
            { changed -> onAdBlocker(changed) },
            { error -> Log.e("AgentBrowser", "ad blocker could not be switched", error) },
        )
    }

    fun setAdBlock(on: Boolean) {
        adBlockWanted = on
        applyAdBlock()
    }

    /** Whether site addresses are looked up through [DOH_URL]. The engine does not report this back, so it is kept here. */
    var encryptedDns: Boolean = encryptedDns
        private set

    /** Whether pages are asked for their desktop version. */
    var desktopSite: Boolean = false
        private set

    /** Applies to every tab, present and future. Open pages reload so they come back in the other version. */
    fun setDesktopSite(on: Boolean) {
        if (desktopSite == on) return
        desktopSite = on
        _tabs.value.forEach { tab ->
            applyDesktopSite(tab.session)
            val url = tab.url.value
            // A page on a phone-only host name has to move to the other host; reloading would bring it back as it is.
            val desktop = if (on) desktopUrl(url) else null
            if (desktop != null) tab.session.loadUri(desktop) else if (url.startsWith("http")) tab.session.reload()
        }
    }

    private fun applyDesktopSite(session: GeckoSession) {
        session.settings.userAgentMode =
            if (desktopSite) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode =
            if (desktopSite) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
    }

    fun setEncryptedDns(on: Boolean) {
        encryptedDns = on
        runtime.settings.setTrustedRecursiveResolverMode(trrMode(on))
    }

    private fun onExtensionReady(installed: WebExtension?) {
        extension = installed
        _tabs.value.forEach(::attachDriver)
        settle(AGENT)
    }

    /**
     * Pages load only after the built-in extensions that read them are ready: the agent's page script, so it
     * can reach the app, and the X video finder, so it sees the first page as well as the later ones.
     */
    private fun settle(name: String) {
        if (!unsettled.remove(name) || unsettled.isNotEmpty()) return
        extensionReady = true
        _tabs.value.forEach { tab ->
            tab.pendingUrl?.let { tab.session.loadUri(it) }
            tab.pendingUrl = null
        }
    }

    private fun attachDriver(tab: Tab) {
        extension?.let { tab.session.webExtensionController.setMessageDelegate(it, tab.driver, "browser") }
    }

    /**
     * Adds a tab around [session]. With a [url] the session is opened here and loads it; without one the
     * engine opens the session itself (a page asked for a new window).
     */
    private fun addTab(session: GeckoSession, url: String?, openerId: Long? = null): Tab {
        val tab = Tab(nextId++, session, openerId) { capturePage?.invoke() }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                // A page that changes its address as it scrolls keeps its text, so its translation stays.
                tab._url.value = url.orEmpty()
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                tab._canGoBack.value = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                tab._canGoForward.value = canGoForward
            }

            // The engine cannot show links meant for apps; without this they fail without a word.
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                if (isWebAddress(request.uri)) {
                    // Tracking tags come off every page load, links and redirects included: the engine only strips
                    // some of them, between sites it can tell apart.
                    val clean = cleaned(request.uri)
                    val desktop = if (desktopSite && !request.isRedirect) desktopUrl(clean) else null
                    val target = if (desktop != null && tab.mayLeaveMobileHost(clean)) desktop else clean
                    if (target == request.uri) return null
                    session.loadUri(target)
                    return GeckoResult.deny()
                }
                _externalLink.value = request.uri
                return GeckoResult.deny()
            }

            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
                if (uri != null && error.code == WebRequestError.ERROR_HTTPS_ONLY) {
                    val host = uri.substringAfter("://").substringBefore('/').substringBefore('?')
                    return GeckoResult.fromValue(httpsOnlyPage(host, strings()))
                }
                if (uri != null && error.code == WebRequestError.ERROR_UNKNOWN_PROTOCOL && !isWebAddress(uri)) {
                    _externalLink.value = uri
                }
                return null
            }

            // A link that wants its own window gets its own tab.
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                // A window a private page opens is private too; otherwise the page could carry what it knows out of it.
                val child = newSession(session.settings.usePrivateMode)
                _current.value = addTab(child, url = null, openerId = tab.id)
                return GeckoResult.fromValue(child)
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            // A new document, a reload too, arrives in its own language.
            override fun onPageStart(session: GeckoSession, url: String) {
                tab._pages.value++
                tab._isSecure.value = false
                tab.forgetTranslation()
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                tab._progress.value = progress
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
            ) {
                tab._isSecure.value = securityInfo.isSecure
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tab._progress.value = 100
                if (success && tab.url.value.startsWith("http")) onPageLoaded?.invoke(tab)
            }
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                tab._title.value = title.orEmpty()
                if (!title.isNullOrBlank()) onTitleChange?.invoke(tab, title)
            }

            // A video, a game or a slide show asking for the whole screen, and letting it go.
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                tab._fullScreen.value = fullScreen
            }

            // A right click, or a long press: the link under it gets a menu.
            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val link = element.linkUri
                if (link != null && isHttpLink(link)) _contextLink.value = link
            }

            // A file the engine does not show itself: a download.
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val take = onDownload
                if (take != null) take(response) else runCatching { response.body?.close() }
            }

            // A sign-in window closes itself when it is done; the tab goes with it, back to the page that opened it.
            override fun onCloseRequest(session: GeckoSession) {
                close(tab.id)
            }
        }
        session.promptDelegate = promptDelegate
        session.permissionDelegate = permissionDelegate
        session.historyDelegate = historyDelegate
        applyDesktopSite(session)
        attachDriver(tab)
        if (url != null) {
            session.open(runtime)
            if (extensionReady) session.loadUri(url) else tab.pendingUrl = url
        }
        _tabs.value = _tabs.value + tab
        return tab
    }

    /**
     * Opens a link another app handed over, always in a normal tab: the link comes from where the user is
     * signed in, and a private tab would show the page as a stranger sees it. A blank normal tab takes the
     * link itself; a blank private one gives way to a new normal tab.
     */
    fun openLink(url: String) {
        val tab = _current.value
        // The start page still waiting for the engine is as blank as one already shown.
        val blank = !linkNeedsNewTab(tab.url.value, tab.pendingUrl?.takeIf { it != HOME_URL })
        if (blank && !tab.private) {
            tab.fromApp = true
            load(url)
            return
        }
        newTab(url, private = false).fromApp = true
        if (blank) close(tab.id)
    }

    /** The tab whose page opened [tab], while it is still open. */
    fun openerOf(tab: Tab): Tab? = tab.openerId?.let { id -> _tabs.value.firstOrNull { it.id == id } }

    /**
     * Where going back leads from a tab with no page left to go back to: [BackOut.Opener] closes a window a
     * page opened and returns to that page, [BackOut.App] closes a tab another app asked for so the user
     * lands back in that app, [BackOut.Nowhere] leaves everything as it is.
     */
    fun backOut(): BackOut {
        val tab = _current.value
        val target = backOutTarget(tab.canGoBack.value, openerOf(tab) != null, tab.fromApp)
        if (target != BackOut.Nowhere) close(tab.id)
        return target
    }

    /** Closes the current tab and shows the page that opened it. Does nothing in a tab no page opened. */
    fun returnToOpener() {
        val tab = _current.value
        if (openerOf(tab) != null) close(tab.id)
    }

    private fun cleaned(url: String) = if (privacy.stripTracking) withoutTrackingParameters(url) else url

    /** Opens [url] in a new tab and switches to it; a private one unless asked for otherwise. */
    fun newTab(url: String = HOME_URL, private: Boolean = privateTabs): Tab =
        addTab(newSession(private), cleaned(url)).also { _current.value = it }

    /**
     * Forgets what normal tabs kept: cookies, site data, caches, site settings and every tab's history.
     * Private tabs keep none of it to begin with.
     */
    fun clearBrowsingData(done: () -> Unit = {}) {
        _tabs.value.forEach { it.session.purgeHistory() }
        val flags = StorageController.ClearFlags.SITE_DATA or
            StorageController.ClearFlags.ALL_CACHES or
            StorageController.ClearFlags.SITE_SETTINGS or
            StorageController.ClearFlags.PERMISSIONS or
            StorageController.ClearFlags.AUTH_SESSIONS
        runtime.storageController.clearData(flags).accept(
            { done() },
            { error ->
                Log.e("AgentBrowser", "browsing data could not be cleared", error)
                done()
            },
        )
    }

    fun select(id: Long) {
        _tabs.value.firstOrNull { it.id == id }?.let { _current.value = it }
    }

    /** Switches to the tab [step] places along, wrapping round. */
    fun selectNeighbour(step: Int) = select(neighbourTab(_tabs.value.map { it.id }, _current.value.id, step))

    /** Closes a tab. Closing the last one leaves a fresh blank tab. */
    fun close(id: Long) {
        val closing = _tabs.value.firstOrNull { it.id == id } ?: return
        onTabClosing?.invoke(closing)
        val next = currentAfterClose(_tabs.value.map { it.id }, _current.value.id, id, closing.openerId)
        _tabs.value = _tabs.value - closing
        if (next == null) newTab() else select(next)
        if (searched === closing.session) searched = null
        closing.forgetTranslation()
        closing.session.close()
    }

    /** A load requested before the extension is ready waits for it instead of racing it. */
    fun load(url: String) {
        val tab = _current.value
        onUserMovedOn?.invoke(tab)
        val address = cleaned(url)
        if (extensionReady) tab.session.loadUri(address) else tab.pendingUrl = address
    }

    /** The user takes the current tab somewhere; [go] does it. */
    private inline fun moveOn(go: (GeckoSession) -> Unit) {
        val tab = _current.value
        onUserMovedOn?.invoke(tab)
        go(tab.session)
    }

    fun back() = moveOn { it.goBack() }
    fun forward() = moveOn { it.goForward() }
    fun home() = load(HOME_URL)
    fun reload() = moveOn { it.reload() }
    fun stop() = _current.value.session.stop()

    /** Gives the screen back from whatever on the page is filling it. */
    fun exitFullScreen() {
        _tabs.value.filter { it.fullScreen.value }.forEach { it.session.exitFullScreen() }
    }

    /** The page last searched, which is where the highlighting is, whichever tab is on screen by now. */
    private var searched: GeckoSession? = null

    /**
     * Finds [text] on the page and shows the next match ([backwards]: the one before); a null [text] moves on from
     * the last search. Every match is highlighted. Null when the page could not be searched.
     */
    suspend fun find(text: String?, backwards: Boolean = false): FindResult? = withContext(Dispatchers.Main) {
        val session = _current.value.session
        if (searched !== session) clearFind()
        searched = session
        val finder = session.finder
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL or GeckoSession.FINDER_DISPLAY_DRAW_LINK_OUTLINE
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else GeckoSession.FINDER_FIND_FORWARD
        finder.find(text, flags).await()?.let { FindResult(found = it.found, current = it.current, total = it.total) }
    }

    /** Takes the highlighting of a search off the page. */
    fun clearFind() {
        searched?.takeIf { it.isOpen }?.finder?.clear()
        searched = null
    }

    /**
     * Has the engine forget what it wrote down about [permission], which it otherwise keeps for good. Asking for
     * it again starts from nothing.
     */
    fun forgetPermission(permission: GeckoSession.PermissionDelegate.ContentPermission) =
        runtime.storageController.setPermission(permission, GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT)

    /**
     * Forgets the answers earlier runs of the app left with the engine: what the user allows holds while the tab
     * is open, and no tab outlives the app.
     */
    fun forgetPermissions() {
        runtime.storageController.allPermissions.accept { all ->
            all.orEmpty()
                .filter { it.permission != GeckoSession.PermissionDelegate.PERMISSION_TRACKING }
                .forEach(::forgetPermission)
        }
    }
}

/** Where a search on a page got to: the match shown, of how many; 0 of 0 when there is none. */
data class FindResult(val found: Boolean, val current: Int, val total: Int)
