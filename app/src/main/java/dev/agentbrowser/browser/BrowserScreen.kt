package dev.agentbrowser.browser

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.vectorResource
import androidx.compose.material.icons.outlined.Tab
import dev.agentbrowser.chat.typedLineBreak
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.MutableState
import dev.agentbrowser.translate.TranslationState
import kotlinx.coroutines.channels.Channel
import dev.agentbrowser.ui.LocalStrings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Download
import dev.agentbrowser.x.SaveVideoSheet
import dev.agentbrowser.x.XVideos
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.Activity
import android.view.View
import android.widget.Toast
import android.content.Intent
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.agentbrowser.history.Suggestion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import android.graphics.Bitmap
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.Flow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.agentbrowser.R
import dev.agentbrowser.chat.ChatPanel
import dev.agentbrowser.chat.ChatViewModel
import dev.agentbrowser.chat.ConfirmBar
import dev.agentbrowser.chat.PANEL_DEFAULT
import dev.agentbrowser.chat.PanelRest
import dev.agentbrowser.chat.dragPanel
import dev.agentbrowser.chat.panelBeside
import dev.agentbrowser.chat.sidePanelWidth
import dev.agentbrowser.chat.restPanel
import dev.agentbrowser.chat.showsRunningStrip
import dev.agentbrowser.page.await
import dev.agentbrowser.passwords.LoginPromptDelegate
import dev.agentbrowser.passwords.LoginPromptDialog
import dev.agentbrowser.ui.PillField
import org.mozilla.geckoview.GeckoView

private const val BAR_MAX_DP = 720

@Composable
fun BrowserScreen(
    controller: BrowserController,
    chat: ChatViewModel,
    loginPrompts: LoginPromptDelegate,
    shortcuts: List<Shortcut>,
    shortcutIcon: suspend (url: String) -> ImageBitmap?,
    onUnpin: (id: Long) -> Unit,
    searchUrl: String,
    isBookmarked: Boolean,
    updateAvailable: Boolean,
    shortcutEvents: Flow<KeyShortcut>,
    onTranslate: () -> Boolean,
    onShowOriginal: () -> Unit,
    onToggleBookmark: () -> Unit,
    onBookmarks: () -> Unit,
    onSettings: () -> Unit,
    xVideos: XVideos,
    onSaveVideo: (name: String, url: String) -> Unit,
    onDownloads: () -> Unit,
    onHistory: () -> Unit = {},
    suggestionsFor: suspend (String) -> List<Suggestion> = { emptyList() },
    modifier: Modifier = Modifier,
) {
    val url by controller.url.collectAsState()
    val tab by controller.current.collectAsState()
    val canGoBack by controller.canGoBack.collectAsState()
    var chatOpen by rememberSaveable { mutableStateOf(false) }
    // Expanded, the chat takes the whole screen: the page and the bar step aside until it is shrunk again.
    var chatExpanded by rememberSaveable { mutableStateOf(false) }
    val fullChat = chatOpen && chatExpanded
    // The panel's share of the space above the bar; dragging its top edge changes it.
    var chatFraction by rememberSaveable { mutableStateOf(PANEL_DEFAULT) }
    var areaPx by remember { mutableStateOf(0) }
    val agentRunning by chat.running.collectAsState()
    val translation by controller.translation.collectAsState()
    val pendingConfirm by chat.pendingConfirm.collectAsState()
    val loginPrompt by loginPrompts.prompt.collectAsState()
    loginPrompt?.let { LoginPromptDialog(it) }
    val onStartPage = url.isEmpty() || url == HOME_URL
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current

    val context = LocalContext.current
    val tabs by controller.tabs.collectAsState()
    val opened = tab.openerId != null && tabs.any { it.id == tab.openerId }
    // With no earlier page, a window a page opened closes back to that page, and a link from another app
    // closes back to that app.
    BackHandler(enabled = !canGoBack && (opened || tab.fromApp)) {
        if (controller.backOut() == BackOut.App) (context as? Activity)?.moveTaskToBack(true)
    }
    BackHandler(enabled = canGoBack) { controller.back() }
    BackHandler(enabled = chatOpen) { chatOpen = false }
    BackHandler(enabled = fullChat) { chatExpanded = false }

    val externalLink by controller.externalLink.collectAsState()
    externalLink?.let { link ->
        AlertDialog(
            onDismissRequest = controller::dismissExternalLink,
            title = { Text(s.openInApp) },
            text = { Text(externalLinkLabel(link)) },
            confirmButton = {
                TextButton(onClick = {
                    controller.dismissExternalLink()
                    if (!openExternal(context, link)) {
                        // An intent link may name a web page for when its app is missing.
                        externalFallback(link)?.let(controller::load)
                            ?: Toast.makeText(context, s.noAppForLink, Toast.LENGTH_SHORT).show()
                    }
                }) { Text(s.open) }
            },
            dismissButton = { TextButton(onClick = controller::dismissExternalLink) { Text(s.cancel) } },
        )
    }

    val contextLink by controller.contextLink.collectAsState()
    contextLink?.let { link ->
        AlertDialog(
            onDismissRequest = controller::dismissContextLink,
            text = { Text(link, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    controller.dismissContextLink()
                    controller.newTab(link)
                }) { Text(s.openInNewTab) }
            },
            dismissButton = {
                TextButton(onClick = {
                    controller.dismissContextLink()
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("link", link))
                }) { Text(s.copyLink) }
            },
        )
    }

    // The address being typed, or null while the bar only shows where the page is.
    val addressEditState = remember { mutableStateOf<TextFieldValue?>(null) }
    var addressEdit by addressEditState
    // What is being looked for on the page, or null while the bar shows the address.
    val findState = remember { mutableStateOf<TextFieldValue?>(null) }
    var finding by findState
    val findNext = remember { Channel<Boolean>(Channel.CONFLATED) }
    // A search belongs to the page it was made on, though not to its address: some pages change that as they are
    // scrolled, which stepping through the matches does.
    val pageLoads by tab.pages.collectAsState()
    LaunchedEffect(tab.id, pageLoads) {
        if (finding != null) {
            finding = null
            controller.clearFind()
        }
    }
    // The page's view, so the keyboard can be handed back to the page.
    var pageView by remember { mutableStateOf<GeckoView?>(null) }
    val chatFocus = remember { Channel<Unit>(Channel.CONFLATED) }
    // Full-screen chat hides the bar, and an address nobody can see is not being typed.
    LaunchedEffect(fullChat) { if (fullChat) addressEdit = null }
    val toggleBookmark by rememberUpdatedState(onToggleBookmark)
    LaunchedEffect(shortcutEvents) {
        shortcutEvents.collect { shortcut ->
            // These act on the page and the bar, so both come back into view first.
            if (shortcut != KeyShortcut.ToggleClaude && shortcut != KeyShortcut.Escape) chatExpanded = false
            when (shortcut) {
                KeyShortcut.FocusAddress -> {
                    val current = addressEdit
                    addressEdit = if (current != null) {
                        current.copy(selection = TextRange(0, current.text.length))
                    } else {
                        val shown = controller.url.value.takeUnless { it == HOME_URL }.orEmpty()
                        TextFieldValue(shown, TextRange(0, shown.length))
                    }
                }
                KeyShortcut.NewTab -> {
                    controller.newTab()
                    addressEdit = TextFieldValue("")
                }
                KeyShortcut.Escape -> when {
                    finding != null -> {
                        finding = null
                        controller.clearFind()
                        pageView?.requestFocus()
                    }
                    addressEdit != null -> {
                        addressEdit = null
                        pageView?.requestFocus()
                    }
                    chatExpanded -> chatExpanded = false
                    chatOpen -> {
                        chatOpen = false
                        pageView?.requestFocus()
                    }
                    else -> controller.stop()
                }
                KeyShortcut.CloseTab -> controller.close(controller.current.value.id)
                KeyShortcut.NextTab -> controller.selectNeighbour(1)
                KeyShortcut.PreviousTab -> controller.selectNeighbour(-1)
                KeyShortcut.Reload -> controller.reload()
                KeyShortcut.Back -> controller.back()
                KeyShortcut.Forward -> controller.forward()
                KeyShortcut.ToggleBookmark -> if (controller.url.value.startsWith("http")) toggleBookmark()
                KeyShortcut.ToggleClaude -> {
                    chatOpen = !chatOpen
                    if (chatOpen) chatFocus.trySend(Unit) else pageView?.requestFocus()
                }
                KeyShortcut.Find -> if (finding == null) {
                    val currentUrl = controller.url.value
                    if (currentUrl.isNotEmpty() && currentUrl != HOME_URL) finding = TextFieldValue("")
                } else {
                    findNext.trySend(false)
                }
            }
        }
    }

    val openSettings by rememberUpdatedState(onSettings)
    // One panel that moves between the bottom and the side, so what is typed in it survives the move.
    // Keyed on [chat] so normal and private tabs keep separate conversations and drafts.
    val panel = remember(chat) {
        movableContentOf { panelModifier: Modifier, resizable: Boolean, suggestions: List<String>, footInset: Dp ->
            ChatPanel(
                model = chat,
                expanded = chatExpanded,
                onToggleExpanded = {
                    chatExpanded = !chatExpanded
                    if (!chatExpanded) chatFraction = PANEL_DEFAULT
                },
                onDrag = { dragPx ->
                    if (resizable) {
                        // Pulling down from full screen starts from just under the top.
                        val from = if (chatExpanded) 1f else chatFraction
                        chatExpanded = false
                        chatFraction = dragPanel(from, dragPx, areaPx.toFloat())
                    }
                },
                onDragEnd = {
                    if (resizable) {
                        when (val rest = restPanel(chatFraction)) {
                            PanelRest.Full -> chatExpanded = true
                            PanelRest.Closed -> {
                                chatOpen = false
                                chatFraction = PANEL_DEFAULT
                            }
                            is PanelRest.Partial -> chatFraction = rest.fraction
                        }
                    }
                },
                suggestions = suggestions,
                onClose = { chatOpen = false },
                onOpenSettings = { openSettings() },
                modifier = panelModifier,
                beside = !resizable,
                focusRequests = chatFocus,
                bottomInset = footInset,
            )
        }
    }
    val suggestions = if (onStartPage) emptyList() else listOf(s.suggestSummary, s.suggestPrice)
    // The page runs down behind the navigation bar; what sits at the bottom keeps clear of it. With the keyboard
    // up, the screen already ends above it.
    val navInset = WindowInsets.navigationBars.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    // The bar's height with the navigation bar under it, measured, so whatever it floats over can keep clear of it.
    var barPx by remember { mutableIntStateOf(0) }
    val bar = @Composable {
        Box(Modifier.onSizeChanged { barPx = it.height }.padding(bottom = navInset)) {
            CommandBar(
                controller = controller,
                searchUrl = searchUrl,
                onStartPage = onStartPage,
                chatOpen = chatOpen,
                agentRunning = agentRunning,
                isBookmarked = isBookmarked,
                updateAvailable = updateAvailable,
                addressEdit = addressEditState,
                finding = findState,
                findNext = findNext,
                suggestionsFor = suggestionsFor,
                onHistory = onHistory,
                translation = translation,
                onTranslate = { if (!onTranslate()) Toast.makeText(context, s.translateNeedsKey, Toast.LENGTH_SHORT).show() },
                onShowOriginal = onShowOriginal,
                onPageFocus = { pageView?.requestFocus() },
                onClaude = { chatOpen = !chatOpen },
                onToggleBookmark = onToggleBookmark,
                onBookmarks = onBookmarks,
                onSettings = onSettings,
                xVideos = xVideos,
                onSaveVideo = onSaveVideo,
                onDownloads = onDownloads,
            )
        }
    }

    // A video filling the screen takes the bar and the panels away with it; back gives them back.
    val fullScreen by controller.fullScreen.collectAsState()
    BackHandler(enabled = fullScreen) { controller.exitFullScreen() }
    LaunchedEffect(fullScreen) { if (fullScreen) Toast.makeText(context, s.fullScreenHint, Toast.LENGTH_SHORT).show() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        // A wide window (a monitor, a tablet, a phone on its side) keeps the page whole and puts Claude beside it.
        val side = panelBeside(maxWidth.value, maxHeight.value) && chatOpen && !chatExpanded && !fullScreen
        val sideWidth = sidePanelWidth(maxWidth.value).dp
        // The bar floats over the page instead of taking a strip of its own, on a phone as on a wide window, so
        // the page fills the screen round it and under the navigation bar.
        val floatBar = !fullChat && !fullScreen
        val barHeight = with(LocalDensity.current) { barPx.toDp() }
        val bottomPanel = chatOpen && !side && !fullScreen
        val strip = showsRunningStrip(agentRunning, chatOpen, fullScreen)
        // The lowest thing in the column makes room for a floating bar; when that is the page, the page is told.
        val pageAtFoot = !bottomPanel && !strip && pendingConfirm == null
        val pageUnderBar = if (floatBar && pageAtFoot) barPx else 0
        // Told again whenever the view is handed another tab, so that tab's page also knows the bar is there.
        LaunchedEffect(pageView, pageUnderBar, tab.session) {
            pageView?.let { view ->
                view.setDynamicToolbarMaxHeight(pageUnderBar)
                view.setVerticalClipping(0)
            }
        }
        val footInset = if (floatBar) barHeight else navInset
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxWidth().onSizeChanged { areaPx = it.height }) {
                    // While the panel is open the page keeps a sliver at least, so its view never loses its session.
                    val pageWeight = if (bottomPanel) (1f - chatFraction).coerceAtLeast(0.05f) else 1f
                    Box(if (fullChat) Modifier.fillMaxWidth().height(0.dp) else Modifier.weight(pageWeight).fillMaxWidth()) {
                        var captureHandle by remember { mutableStateOf<(suspend () -> Bitmap?)?>(null) }
                        AndroidView(
                            factory = { context ->
                                GeckoView(context).apply {
                                    // A view made in code has no id, and Android leaves such views out of what it
                                    // shows password managers unless they say they matter.
                                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
                                    setSession(tab.session)
                                    val capture: suspend () -> Bitmap? = { capturePixels().await() }
                                    captureHandle = capture
                                    controller.capturePage = capture
                                    pageView = this
                                }
                            },
                            // Switching tabs hands the view the other tab's session.
                            update = { view ->
                                if (view.session !== tab.session) {
                                    view.releaseSession()
                                    view.setSession(tab.session)
                                }
                            },
                            onRelease = { view ->
                                if (pageView === view) pageView = null
                                if (controller.capturePage === captureHandle) controller.capturePage = null
                                captureHandle = null
                                view.releaseSession()
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        val pageFoot = if (pageAtFoot) footInset else 0.dp
                        if (onStartPage) {
                            StartPage(
                                shortcuts,
                                onOpen = controller::load,
                                bottomInset = pageFoot,
                                iconFor = shortcutIcon,
                                onUnpin = onUnpin,
                            )
                        }
                        // The page wears the accent while Claude has the controls.
                        if (agentRunning) Box(Modifier.fillMaxSize().border(2.dp, colors.primary))
                    }
                    // Always on screen while Claude waits for an answer, whether or not the chat panel is open.
                    pendingConfirm?.let { description ->
                        ConfirmBar(
                            description,
                            onAnswer = chat::answerConfirm,
                            bottomInset = if (!bottomPanel && !strip) footInset else 0.dp,
                        )
                    }
                    if (bottomPanel) {
                        panel(Modifier.weight(if (fullChat) 1f else chatFraction.coerceIn(0.05f, 0.95f)), true, suggestions, footInset)
                    } else if (strip) {
                        RunningStrip(onOpen = { chatOpen = true; controller.exitFullScreen() }, onStop = chat::stop, modifier = Modifier.padding(bottom = footInset))
                    }
                }
            }
            if (floatBar) Box(Modifier.align(Alignment.BottomCenter)) { bar() }
            }
            if (side) {
                VerticalDivider(color = colors.outlineVariant)
                panel(Modifier.width(sideWidth).fillMaxHeight(), false, suggestions, navInset)
            }
        }
    }
}

/** The floating bar at the bottom: the address on top, the controls under it. */
@Composable
private fun CommandBar(
    controller: BrowserController,
    searchUrl: String,
    onStartPage: Boolean,
    chatOpen: Boolean,
    agentRunning: Boolean,
    isBookmarked: Boolean,
    updateAvailable: Boolean,
    addressEdit: MutableState<TextFieldValue?>,
    finding: MutableState<TextFieldValue?>,
    findNext: Channel<Boolean>,
    suggestionsFor: suspend (String) -> List<Suggestion>,
    onHistory: () -> Unit,
    translation: TranslationState,
    onTranslate: () -> Unit,
    onShowOriginal: () -> Unit,
    onPageFocus: () -> Unit,
    onClaude: () -> Unit,
    onToggleBookmark: () -> Unit,
    onBookmarks: () -> Unit,
    onSettings: () -> Unit,
    xVideos: XVideos,
    onSaveVideo: (name: String, url: String) -> Unit,
    onDownloads: () -> Unit,
) {
    val url by controller.url.collectAsState()
    val progress by controller.progress.collectAsState()
    val canGoBack by controller.canGoBack.collectAsState()
    val canGoForward by controller.canGoForward.collectAsState()
    val isSecure by controller.isSecure.collectAsState()
    val tabs by controller.tabs.collectAsState()
    val currentTab by controller.current.collectAsState()
    val privateTab = currentTab.private
    val opened = currentTab.openerId != null && tabs.any { it.id == currentTab.openerId }
    val loading = progress in 1..99 && !onStartPage
    // Editing swaps the read-only host for a fresh text field, so the field always starts from the full URL.
    var editing by addressEdit
    var menuOpen by remember { mutableStateOf(false) }
    var tabsOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current

    var find by finding
    BackHandler(enabled = editing != null) { editing = null }
    BackHandler(enabled = find != null && editing == null) {
        find = null
        controller.clearFind()
    }
    val context = LocalContext.current
    if (tabsOpen) TabsSheet(controller, onDismiss = { tabsOpen = false })
    // The post this page shows, once X has sent the page its video.
    val xVersion by xVideos.version.collectAsState()
    val xPost = remember(url, privateTab, xVersion) { xVideos.postAt(url, private = privateTab) }
    var savingVideo by remember { mutableStateOf(false) }
    if (savingVideo) xPost?.let { SaveVideoSheet(it, onSave = onSaveVideo, onDismiss = { savingVideo = false }) }

    // On a wide window the bar stays a bar: centred, not stretched from edge to edge.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.widthIn(max = BAR_MAX_DP.dp).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column {
            val draft = editing
            val go = { text: String ->
                if (text.isNotBlank()) controller.load(toUrl(text, searchUrl))
                focus.clearFocus()
                editing = null
                // The page takes the keyboard, so the arrows and the space bar scroll it straight away.
                onPageFocus()
            }
            val searching = find
            if (draft != null) {
                // Pages that match what is typed, from bookmarks and the history, above the field.
                var suggestions by remember { mutableStateOf(emptyList<Suggestion>()) }
                // The field opens with the page's own address in it, which nobody has typed.
                val untouched = remember { draft.text }
                LaunchedEffect(draft.text) {
                    delay(80)
                    suggestions = if (draft.text == untouched) emptyList() else suggestionsFor(draft.text)
                }
                if (suggestions.isNotEmpty() && draft.text.isNotBlank()) {
                    Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                        suggestions.forEach { suggestion ->
                            Row(
                                Modifier.fillMaxWidth().clickable { go(suggestion.url) }.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (suggestion.bookmarked) Icons.Outlined.StarBorder else Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(suggestion.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        displayHost(suggestion.url),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                }
                val requester = remember { FocusRequester() }
                var hadFocus by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { requester.requestFocus() }
                PillField(
                    value = draft,
                    onValueChange = { value ->
                        // A keyboard app composing Korean answers a hardware Enter by typing a line break.
                        val entered = typedLineBreak(draft.text, draft.composition?.let { it.min until it.max }, value.text, value.selection.start)
                        when {
                            entered != null -> go(entered)
                            // Pasted lines become one: the address has no room for a line break.
                            '\n' in value.text || '\r' in value.text ->
                                editing = value.copy(text = value.text.map { if (it == '\n' || it == '\r') ' ' else it }.joinToString(""))
                            else -> editing = value
                        }
                    },
                    placeholder = s.searchHint,
                    minHeight = 48.dp,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go(draft.text) }),
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp).focusRequester(requester).onFocusChanged { state ->
                        if (state.isFocused) hadFocus = true else if (hadFocus) editing = null
                    },
                    trailing = {
                        IconButton(onClick = { editing = TextFieldValue("") }) {
                            Icon(Icons.Filled.Close, contentDescription = s.clear, tint = colors.onSurfaceVariant)
                        }
                    },
                )
            } else if (searching != null) {
                FindRow(
                    controller = controller,
                    query = searching,
                    onQueryChange = { find = it },
                    next = findNext,
                    onClose = {
                        find = null
                        controller.clearFind()
                        onPageFocus()
                    },
                )
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable(onClickLabel = s.editAddress) {
                            val text = if (onStartPage) "" else url
                            editing = TextFieldValue(text, TextRange(0, text.length))
                        }
                        .padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (privateTab) {
                        Icon(
                            painterResource(R.drawable.ic_private),
                            contentDescription = s.privateTab,
                            tint = colors.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Icon(
                        when {
                            onStartPage -> Icons.Outlined.Search
                            isSecure -> Icons.Outlined.Lock
                            else -> Icons.Outlined.Public
                        },
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (onStartPage) s.searchHint else displayHost(url),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (onStartPage) FontWeight.Normal else FontWeight.Medium,
                        color = if (onStartPage) colors.onSurfaceVariant else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    when (translation) {
                        TranslationState.Off -> Unit
                        // A tap shows how far it has got, with a way to stop; it does not stop it by itself.
                        is TranslationState.Working -> Box {
                            var progressOpen by remember { mutableStateOf(false) }
                            val status = s.translating(translation.done, translation.total)
                            IconButton(onClick = { progressOpen = true }) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (translation.done == 0) {
                                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = colors.primary)
                                    } else {
                                        CircularProgressIndicator(
                                            progress = { translation.done.toFloat() / translation.total },
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.dp,
                                            color = colors.primary,
                                            trackColor = colors.outlineVariant,
                                        )
                                    }
                                    Icon(Icons.Outlined.Translate, contentDescription = status, tint = colors.primary, modifier = Modifier.size(16.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = progressOpen,
                                onDismissRequest = { progressOpen = false },
                                containerColor = colors.surfaceContainerHigh,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                            ) {
                                DropdownMenuItem(
                                    text = { Text(status, color = colors.onSurfaceVariant) },
                                    leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null, tint = colors.primary) },
                                    enabled = false,
                                    onClick = {},
                                )
                                DropdownMenuItem(
                                    text = { Text(s.cancelTranslation) },
                                    leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                                    onClick = {
                                        progressOpen = false
                                        onShowOriginal()
                                    },
                                )
                            }
                        }
                        TranslationState.Translated -> IconButton(onClick = onShowOriginal) {
                            Icon(Icons.Outlined.Translate, contentDescription = s.translatedTapForOriginal, tint = colors.primary)
                        }
                        TranslationState.Failed -> IconButton(onClick = onTranslate) {
                            Icon(Icons.Outlined.Translate, contentDescription = s.translationFailed, tint = colors.error)
                        }
                        // Some requests failed: the page is mostly translated, and a tap tries the rest again.
                        is TranslationState.PartlyTranslated -> IconButton(onClick = onTranslate) {
                            Icon(Icons.Outlined.Translate, contentDescription = s.partlyTranslated, tint = colors.error)
                        }
                    }
                    if (xPost != null) {
                        IconButton(onClick = { savingVideo = true }) {
                            Icon(Icons.Outlined.Download, contentDescription = s.saveVideo, tint = colors.primary)
                        }
                    }
                    if (opened) {
                        IconButton(onClick = controller::returnToOpener) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = s.backToOpener, tint = colors.primary)
                        }
                    }
                    if (loading) {
                        IconButton(onClick = controller::stop) {
                            Icon(Icons.Filled.Close, contentDescription = s.stopLoading, tint = colors.onSurfaceVariant)
                        }
                    } else if (!onStartPage) {
                        IconButton(onClick = controller::reload) {
                            Icon(Icons.Filled.Refresh, contentDescription = s.reload, tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            // The rule between the rows doubles as the loading bar.
            if (loading) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = colors.primary,
                    trackColor = colors.outlineVariant,
                    modifier = Modifier.fillMaxWidth().height(1.dp),
                )
            } else {
                HorizontalDivider(color = colors.outlineVariant)
            }
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = controller::back, enabled = canGoBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                }
                IconButton(onClick = controller::forward, enabled = canGoForward) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = s.forward)
                }
                IconButton(onClick = onToggleBookmark, enabled = url.startsWith("http")) {
                    if (isBookmarked) Icon(Icons.Filled.Star, contentDescription = s.removeBookmark, tint = colors.primary)
                    else Icon(Icons.Outlined.StarBorder, contentDescription = s.addBookmark)
                }
                ClaudeOrb(active = chatOpen, running = agentRunning, onClick = onClaude)
                IconButton(onClick = { tabsOpen = true }) {
                    Box(
                        Modifier.size(22.dp).border(1.5.dp, LocalContentColor.current, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (tabs.size > 99) "99" else tabs.size.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { contentDescription = s.tabCount(tabs.size) },
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        BadgedBox(badge = { if (updateAvailable) Badge() }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = s.menu)
                        }
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = colors.surfaceContainerHigh,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        @Composable
                        fun item(label: String, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) {
                            DropdownMenuItem(
                                text = { Text(label) },
                                leadingIcon = { Icon(icon, contentDescription = null) },
                                enabled = enabled,
                                onClick = {
                                    menuOpen = false
                                    action()
                                },
                            )
                        }
                        if (updateAvailable) item(s.updateMenu, Icons.Outlined.SystemUpdate, action = onSettings)
                        if (opened) item(s.backToOpener, Icons.AutoMirrored.Filled.Undo, action = controller::returnToOpener)
                        item(s.newTab, Icons.Filled.Add) { controller.newTab() }
                        // The other kind of tab than new tabs are by default.
                        if (controller.privateTabs) {
                            item(s.newNormalTab, Icons.Outlined.Tab) { controller.newTab(private = false) }
                        } else {
                            item(s.newPrivateTab, ImageVector.vectorResource(R.drawable.ic_private)) { controller.newTab(private = true) }
                        }
                        when (translation) {
                            TranslationState.Off, TranslationState.Failed ->
                                item(s.translatePage, Icons.Outlined.Translate, enabled = !onStartPage, action = onTranslate)
                            is TranslationState.Working -> item(s.cancelTranslation, Icons.Outlined.Translate, action = onShowOriginal)
                            TranslationState.Translated -> item(s.showOriginal, Icons.Outlined.Translate, action = onShowOriginal)
                            is TranslationState.PartlyTranslated -> {
                                item(s.translateTheRest, Icons.Outlined.Translate, action = onTranslate)
                                item(s.showOriginal, Icons.Outlined.Translate, action = onShowOriginal)
                            }
                        }
                        if (xPost != null) item(s.saveVideo, Icons.Outlined.Download) { savingVideo = true }
                        item(s.findInPage, Icons.Outlined.FindInPage, enabled = !onStartPage) {
                            editing = null
                            find = TextFieldValue("")
                        }
                        item(s.sharePage, Icons.Outlined.Share, enabled = !onStartPage) {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, url)
                                .putExtra(Intent.EXTRA_SUBJECT, controller.title.value)
                            runCatching { context.startActivity(Intent.createChooser(send, null)) }
                        }
                        item(s.bookmarks, Icons.Outlined.Bookmarks, action = onBookmarks)
                        item(s.history, Icons.Outlined.History, action = onHistory)
                        item(s.downloads, Icons.Outlined.Download, action = onDownloads)
                        item(s.home, Icons.Outlined.Home, enabled = !onStartPage, action = controller::home)
                        item(s.settings, Icons.Outlined.Settings, action = onSettings)
                    }
                }
            }
        }
    }
    }
}

/**
 * The bar while looking for text on the page: what to find, which match is shown of how many, and the way to the
 * next or previous one. Enter goes to the next match. [next] carries requests from the keyboard (true: previous).
 */
@Composable
private fun FindRow(
    controller: BrowserController,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    next: Channel<Boolean>,
    onClose: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<FindResult?>(null) }
    val requester = remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { controller.clearFind() } }
    LaunchedEffect(Unit) { requester.requestFocus() }
    LaunchedEffect(query.text) {
        if (query.text.isEmpty()) {
            controller.clearFind()
            result = null
        } else {
            delay(150)
            result = controller.find(query.text)
        }
    }
    val latestQuery by rememberUpdatedState(query)
    fun step(backwards: Boolean) {
        if (latestQuery.text.isEmpty()) return
        scope.launch { result = controller.find(null, backwards) }
    }
    LaunchedEffect(next) { for (backwards in next) step(backwards) }
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PillField(
            value = query,
            onValueChange = { value ->
                if ('\n' in value.text) step(false) else onQueryChange(value)
            },
            placeholder = s.findInPage,
            minHeight = 40.dp,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { step(false) }),
            modifier = Modifier.weight(1f).focusRequester(requester),
        )
        val shown = result
        if (shown != null && query.text.isNotEmpty()) {
            Text(
                s.findCount(if (shown.total == 0) 0 else shown.current, shown.total),
                style = MaterialTheme.typography.labelLarge,
                color = if (shown.total == 0) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        IconButton(onClick = { step(true) }, enabled = (shown?.total ?: 0) > 0) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = s.previousMatch)
        }
        IconButton(onClick = { step(false) }, enabled = (shown?.total ?: 0) > 0) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = s.nextMatch)
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = s.closeFind, tint = colors.onSurfaceVariant)
        }
    }
}

/** The open tabs: tap one to switch, close any of them, or open a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabsSheet(controller: BrowserController, onDismiss: () -> Unit) {
    val tabs by controller.tabs.collectAsState()
    val current by controller.current.collectAsState()
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.tabCount(tabs.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                controller.newTab()
                onDismiss()
            }) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.newTab)
            }
        }
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
            items(tabs, key = { it.id }) { tab ->
                val title by tab.title.collectAsState()
                val url by tab.url.collectAsState()
                val blank = url.isEmpty() || url == HOME_URL
                val selected = tab.id == current.id
                ListItem(
                    leadingContent = if (tab.private) {
                        { Icon(painterResource(R.drawable.ic_private), contentDescription = s.privateTab, modifier = Modifier.size(20.dp)) }
                    } else {
                        null
                    },
                    headlineContent = {
                        Text(if (blank) s.newTab else title.ifBlank { displayHost(url) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = if (blank) null else {
                        { Text(displayHost(url), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    },
                    trailingContent = {
                        IconButton(onClick = { controller.close(tab.id) }) {
                            Icon(Icons.Filled.Close, contentDescription = s.closeTab, tint = colors.onSurfaceVariant)
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (selected) colors.primaryContainer else Color.Transparent,
                        headlineColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                        supportingColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    ),
                    modifier = Modifier.padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp)).clickable {
                        controller.select(tab.id)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** The app's mark as a button: filled when the panel is open, circled by a spinner while Claude works. */
@Composable
private fun ClaudeOrb(active: Boolean, running: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (active) colors.primary else colors.primaryContainer)
                .clickable(onClickLabel = s.claudePanel, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_mark),
                contentDescription = "Claude",
                tint = if (active) colors.onPrimary else colors.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        if (running) CircularProgressIndicator(Modifier.size(48.dp), strokeWidth = 2.dp, color = colors.primary)
    }
}

@Composable
private fun RunningStrip(onOpen: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Surface(
        color = colors.primaryContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp).height(44.dp),
    ) {
        Row(
            Modifier.fillMaxSize().clickable(onClickLabel = s.openChat, onClick = onOpen).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                s.claudeWorking,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onStop, colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                Text(s.stop)
            }
        }
    }
}
