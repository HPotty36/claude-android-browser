package dev.agentbrowser

import kotlinx.coroutines.flow.MutableStateFlow
import dev.agentbrowser.bookmarks.BookmarkDialog
import android.os.Build
import androidx.compose.runtime.remember
import dev.agentbrowser.browser.KeyShortcut
import dev.agentbrowser.browser.smallestSideDp
import org.mozilla.geckoview.GeckoView
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.agentbrowser.bookmarks.BookmarksScreen
import dev.agentbrowser.browser.BrowserScreen
import dev.agentbrowser.browser.Shortcut
import dev.agentbrowser.passwords.PasswordsScreen
import dev.agentbrowser.settings.ImportSection
import android.view.KeyEvent
import dev.agentbrowser.browser.incomingLink
import dev.agentbrowser.browser.shortcutFor
import dev.agentbrowser.browser.wantsDesktopSite
import dev.agentbrowser.settings.SettingsScreen
import dev.agentbrowser.ui.AppTheme
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.stringsFor
import dev.agentbrowser.update.UpdateSection
import dev.agentbrowser.update.hasUpdate
import java.util.Locale
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import dev.agentbrowser.download.DownloadEvent
import dev.agentbrowser.download.DownloadsScreen
import dev.agentbrowser.download.SHOW_DOWNLOADS
import dev.agentbrowser.site.SiteAskDialog
import dev.agentbrowser.prompt.PagePromptDialog
import dev.agentbrowser.history.HistoryScreen
import dev.agentbrowser.history.addressSuggestions
import dev.agentbrowser.history.historyQuery
import android.os.SystemClock
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.agentbrowser.site.androidGranted
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whether this run of the app has already asked to show notifications; once is enough. */
private var notifyAsked = false

class MainActivity : ComponentActivity() {
    /** Counts links other apps hand over, so a screen in front of the browser gives way to the page. */
    private val linksOpened = MutableStateFlow(0)

    /** Counts taps on a download's notification, which ask for the list of downloads. */
    private val downloadsAsked = MutableStateFlow(0)

    /** Android's answer to what was asked for last, while its question is on screen. */
    private var androidAnswer: CompletableDeferred<Map<String, Boolean>>? = null
    private val androidAsking = Mutex()
    private var saidOffUntil = 0L
    private val askAndroid = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        androidAnswer?.complete(results)
        androidAnswer = null
    }

    /**
     * Asks Android for what a page needs the app to have (the camera for a video call, the location for a map),
     * one question at a time; what the app already has is not asked for again. Android stops showing its
     * question once the user has said no twice, so then the user is told where to turn it back on.
     */
    private val requestAndroid: suspend (Array<String>) -> Boolean = { wanted ->
        androidAsking.withLock {
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext false
                val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isEmpty()) return@withContext true
                val answer = CompletableDeferred<Map<String, Boolean>>()
                androidAnswer = answer
                val launched = runCatching { askAndroid.launch(missing.toTypedArray()) }.isSuccess
                if (!launched) {
                    if (androidAnswer === answer) androidAnswer = null
                    return@withContext false
                }
                val results = try {
                    answer.await()
                } finally {
                    if (androidAnswer === answer) androidAnswer = null
                }
                val granted = androidGranted(results) || missing.size < wanted.size
                // A page may ask over and over; the user is told once in a while, not each time.
                val now = SystemClock.elapsedRealtime()
                if (!granted && !isFinishing && now > saidOffUntil && missing.none { shouldShowRequestPermissionRationale(it) }) {
                    saidOffUntil = now + 60_000
                    val app = application as App
                    Toast.makeText(this@MainActivity, app.settings.strings().permissionOffInAndroid, Toast.LENGTH_LONG).show()
                }
                granted
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as App
        app.sitePermissions.requestAndroid = requestAndroid
        if (savedInstanceState == null) {
            openLink(intent)
            app.scope.launch { app.updater.checkIfDue(System.currentTimeMillis()) }
        }
        setContent {
            // The shorter side of the screen decides, so a tablet, an unfolded foldable or an external display
            // gets desktop pages and a phone held sideways does not.
            val desktopChoice by app.settings.desktopSite.collectAsState()
            // Measured on the display, not the window: resizing a free-form window must not reload every tab.
            val configuration = LocalConfiguration.current
            val displayDp = remember(configuration) { displaySmallestWidthDp() }
            val desktopSite = wantsDesktopSite(desktopChoice, displayDp)
            LaunchedEffect(desktopSite) { app.browser.setDesktopSite(desktopSite) }
            var screen by rememberSaveable { mutableStateOf("browser") }
            val links by linksOpened.collectAsState()
            LaunchedEffect(links) { if (links > 0) screen = "browser" }
            val asked by downloadsAsked.collectAsState()
            LaunchedEffect(asked) { if (asked > 0) screen = "downloads" }
            // Launch pending self-update confirmation only while resumed in foreground so Android BAL never drops it.
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            LaunchedEffect(lifecycleOwner) {
                lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                    dev.agentbrowser.update.UpdateConfirmations.pending.collect { pending ->
                        if (pending == null) return@collect
                        val confirm = dev.agentbrowser.update.UpdateConfirmations.consume() ?: return@collect
                        val shown = runCatching { startActivity(confirm) }.isSuccess
                        if (!shown) app.updater.installFailed()
                    }
                }
            }
            // A download says so as it starts and ends, wherever in the app the user is by then.
            val context = LocalContext.current
            val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                app.downloads.events.collect { event ->
                    val words = app.settings.strings()
                    val text = when (event) {
                        is DownloadEvent.Started -> {
                            // Android 13 and later ask before an app may show how far a download has got.
                            if (Build.VERSION.SDK_INT >= 33 && !notifyAsked &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifyAsked = true
                                runCatching { notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            }
                            words.downloadStarted(event.name)
                        }
                        is DownloadEvent.Finished -> words.downloadFinished(event.name)
                        is DownloadEvent.Failed -> words.downloadDidNotFinish(event.name)
                    }
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                }
            }
            // Pages saved one after another usually go to the same folder.
            var lastFolder by rememberSaveable { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            val language by app.settings.language.collectAsState()
            val strings = stringsFor(language, Locale.getDefault().language)
            AppTheme {
              CompositionLocalProvider(LocalStrings provides strings) {
                // The surface fills the window so the system bars take the chrome's colour.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    // The browser draws its page down to the bottom edge, behind the navigation bar, and keeps its
                    // own bar clear of it; the other screens keep clear of the system bars as a whole.
                    // A video filling the screen gets all of it: no bars, no gap for them, and the screen stays on.
                    val fullScreen by app.browser.fullScreen.collectAsState()
                    val inFullScreen = fullScreen && screen == "browser"
                    LaunchedEffect(inFullScreen) { showSystemBars(!inFullScreen) }
                    val insets = if (screen in setOf("settings", "passwords", "bookmarks", "downloads", "history")) {
                        Modifier.safeDrawingPadding()
                    } else if (inFullScreen) {
                        Modifier
                    } else {
                        Modifier
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .windowInsetsPadding(WindowInsets.ime)
                    }
                    val screenState = rememberSaveableStateHolder()
                    Box(insets) {
                        screenState.SaveableStateProvider(screen) {
                        when (screen) {
                            "settings" -> {
                                BackHandler { screen = "browser" }
                                SettingsScreen(
                                    app.settings,
                                    onBack = { screen = "browser" },
                                    onClearBrowsingData = { done ->
                                        app.scope.launch { app.history.clear() }
                                        app.uploads.clear()
                                        app.xVideos.clear()
                                        app.sitePermissions.clearAll()
                                        app.chats.forgetAll()
                                        app.browser.clearBrowsingData(done)
                                    },
                                ) { snackbar ->
                                    ImportSection(app.bookmarks, app.logins, snackbar, onShowPasswords = { screen = "passwords" })
                                    UpdateSection(app.updater, BuildConfig.VERSION_NAME, app.scope)
                                }
                            }
                            "downloads" -> {
                                BackHandler { screen = "browser" }
                                DownloadsScreen(app.downloads, onBack = { screen = "browser" })
                            }
                            "history" -> {
                                BackHandler { screen = "browser" }
                                HistoryScreen(
                                    app.history,
                                    onOpen = {
                                        app.browser.load(it)
                                        screen = "browser"
                                    },
                                    onBack = { screen = "browser" },
                                )
                            }
                            "passwords" -> {
                                BackHandler { screen = "settings" }
                                PasswordsScreen(app.logins, onBack = { screen = "settings" })
                            }
                            "bookmarks" -> {
                                BackHandler { screen = "browser" }
                                BookmarksScreen(
                                    repo = app.bookmarks,
                                    onOpen = {
                                        app.browser.load(it)
                                        screen = "browser"
                                    },
                                    onImport = { screen = "settings" },
                                    onBack = { screen = "browser" },
                                    // Only icons already kept: opening the list must not contact every bookmarked site.
                                    iconFor = app.siteIcons::cached,
                                )
                            }
                            else -> {
                                val shownTab by app.browser.current.collectAsState()
                                val url by app.browser.url.collectAsState()
                                val title by app.browser.title.collectAsState()
                                val bookmarks by app.bookmarks.all.collectAsState()
                                val searchEngine by app.settings.searchEngine.collectAsState()
                                val saved = bookmarks.any { it.url == url }
                                val updateState by app.updater.state.collectAsState()
                                var bookmarkDialog by remember { mutableStateOf(false) }
                                val shortcuts = remember(bookmarks) {
                                    bookmarks.filter { it.pinned }.sortedBy { it.pinnedAt }.map { Shortcut(it.id, it.title, it.url) }
                                }
                                BrowserScreen(
                                    controller = app.browser,
                                    chat = app.chats.of(shownTab.private),
                                    loginPrompts = app.loginPrompts,
                                    shortcuts = shortcuts,
                                    shortcutIcon = app.siteIcons::icon,
                                    onUnpin = { id -> scope.launch { app.bookmarks.setPinned(id, false) } },
                                    searchUrl = searchEngine.queryUrl,
                                    isBookmarked = saved,
                                    updateAvailable = updateState.hasUpdate,
                                    shortcutEvents = app.shortcuts,
                                    onTranslate = { app.translations.translate(app.browser.current.value) },
                                    onShowOriginal = { app.translations.showOriginal(app.browser.current.value) },
                                    // Saving a page asks where to put it; a saved one opens to be changed or deleted.
                                    onToggleBookmark = { bookmarkDialog = true },
                                    onBookmarks = { screen = "bookmarks" },
                                    onSettings = { screen = "settings" },
                                    xVideos = app.xVideos,
                                    onSaveVideo = { name, address -> app.downloads.fetch(address, name, "video/mp4") },
                                    onDownloads = { screen = "downloads" },
                                    onHistory = { screen = "history" },
                                    suggestionsFor = { typed ->
                                        val query = historyQuery(typed)
                                        if (query.isEmpty()) emptyList() else {
                                            val marks = bookmarks.map { it.title to it.url }
                                            addressSuggestions(typed, marks, app.history.search(query, 50))
                                        }
                                    },
                                )
                                // What a page asks the user (an alert, a list, a file; the camera, the location), one at
                                // a time and only for the tab on screen: a tab in the background waits until it is shown.
                                val siteAsks by app.sitePermissions.asks.collectAsState()
                                val pagePrompts by app.pagePrompts.prompts.collectAsState()
                                val pagePrompt = pagePrompts.firstOrNull { it.session === shownTab.session }
                                if (pagePrompt != null) {
                                    PagePromptDialog(pagePrompt)
                                } else {
                                    siteAsks.firstOrNull { it.session === shownTab.session }?.let { SiteAskDialog(it) }
                                }
                                if (bookmarkDialog) {
                                    val existing = bookmarks.firstOrNull { it.url == url }
                                    val folders by app.bookmarks.folders.collectAsState()
                                    BookmarkDialog(
                                        title = if (existing == null) strings.addBookmark else strings.editBookmark,
                                        initialName = existing?.title ?: title.ifBlank { url },
                                        initialFolder = existing?.folder ?: lastFolder.takeIf { it in folders }.orEmpty(),
                                        initialPinned = existing?.pinned ?: false,
                                        folders = folders,
                                        onCreateFolder = app.bookmarks::createFolder,
                                        onSave = { name, folder, pinned ->
                                            bookmarkDialog = false
                                            lastFolder = folder
                                            scope.launch {
                                                if (existing == null) app.bookmarks.add(name, url, folder, pinned)
                                                else app.bookmarks.update(existing.id, name, folder, pinned)
                                            }
                                        },
                                        onDelete = existing?.let { bookmark ->
                                            {
                                                bookmarkDialog = false
                                                scope.launch { app.bookmarks.delete(bookmark.id) }
                                            }
                                        },
                                        onDismiss = { bookmarkDialog = false },
                                    )
                                }
                            }
                        }
                        }
                    }
                }
              }
            }
        }
    }

    /** Hides the status and navigation bars while something fills the screen; a swipe brings them back for a moment. */
    private fun showSystemBars(show: Boolean) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (show) {
            bars.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onDestroy() {
        // A question left open would keep the page waiting; it is answered no, and the next screen asks anew.
        androidAnswer?.complete(emptyMap())
        androidAnswer = null
        val permissions = (application as App).sitePermissions
        if (permissions.requestAndroid === requestAndroid) permissions.requestAndroid = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    // Shortcuts are taken here, ahead of the page, so they work while the page has the keyboard.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val shortcuts = (application as App).shortcuts
        if (event.action == KeyEvent.ACTION_DOWN && shortcuts.subscriptionCount.value > 0) {
            val shortcut = shortcutFor(event.keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed)
            // Escape belongs to the page while the page has the keyboard: it closes the page's own dialogs.
            val pagesKey = shortcut == KeyShortcut.Escape && currentFocus is GeckoView
            if (shortcut != null && !pagesKey) {
                if (event.repeatCount == 0) shortcuts.tryEmit(shortcut)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun displaySmallestWidthDp(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            smallestSideDp(bounds.width(), bounds.height(), resources.displayMetrics.density)
        } else {
            resources.configuration.smallestScreenWidthDp
        }

    /** Opens the web link another app handed over, opened or shared. */
    private fun openLink(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(SHOW_DOWNLOADS, false)) {
            downloadsAsked.value++
            return
        }
        val link = incomingLink(intent.action, intent.dataString, intent.getStringExtra(Intent.EXTRA_TEXT)) ?: return
        (application as App).browser.openLink(link)
        linksOpened.value++
    }
}
