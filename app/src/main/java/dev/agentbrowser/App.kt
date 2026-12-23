package dev.agentbrowser

import dev.agentbrowser.browser.SiteIcons
import dev.agentbrowser.translate.TranslationModel
import dev.agentbrowser.agent.Block
import dev.agentbrowser.agent.Message
import dev.agentbrowser.settings.TRANSLATION_MODEL
import dev.agentbrowser.translate.ClaudeTranslationClient
import dev.agentbrowser.translate.PageTranslations
import dev.agentbrowser.translate.Translator
import android.app.Application
import dev.agentbrowser.agent.AgentLoop
import dev.agentbrowser.agent.HttpClaudeClient
import dev.agentbrowser.browser.BrowserController
import dev.agentbrowser.bookmarks.BookmarkRepository
import dev.agentbrowser.chat.ChatViewModel
import dev.agentbrowser.data.AppDatabase
import dev.agentbrowser.passwords.GeckoLoginStorage
import dev.agentbrowser.passwords.LoginPromptDelegate
import dev.agentbrowser.site.SitePermissions
import dev.agentbrowser.prompt.PagePromptDelegate
import dev.agentbrowser.prompt.UploadFiles
import org.mozilla.geckoview.GeckoSession
import dev.agentbrowser.history.BrowsingHistory
import dev.agentbrowser.history.HistoryRepository
import dev.agentbrowser.passwords.LoginRepository
import dev.agentbrowser.settings.AppSettings
import dev.agentbrowser.settings.SecretStore
import dev.agentbrowser.update.Updater
import dev.agentbrowser.update.installApk
import java.io.File
import dev.agentbrowser.browser.KeyShortcut
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import dev.agentbrowser.download.Downloads
import dev.agentbrowser.download.bareMimeType
import dev.agentbrowser.download.downloadFileName
import dev.agentbrowser.x.XVideos
import dev.agentbrowser.x.xFileName
import dev.agentbrowser.x.xPostRef
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient

class App : Application() {
    val scope = MainScope()
    val secrets: SecretStore by lazy { SecretStore() }
    val settings: AppSettings by lazy { AppSettings(this, secrets) }

    val database: AppDatabase by lazy { AppDatabase(this) }
    val bookmarks: BookmarkRepository by lazy { BookmarkRepository(database) }
    val siteIcons: SiteIcons by lazy { SiteIcons(File(filesDir, "site-icons")) }
    val logins: LoginRepository by lazy { LoginRepository(database, secrets) }
    /** Pages visited in normal tabs, for the history screen and the address bar's suggestions. */
    val history: HistoryRepository by lazy { HistoryRepository(database) }
    val loginPrompts = LoginPromptDelegate()
    /** Pages asking for the camera, the microphone, the user's location: what the user is asked, and when. */
    val sitePermissions = SitePermissions(scope)
    /** alert(), a <select>, a date field, a file to upload...: what pages ask the user. */
    val pagePrompts by lazy { PagePromptDelegate(loginPrompts, uploads) }
    /** Files the open pages were given to upload. */
    val uploads: UploadFiles by lazy { UploadFiles(this) }

    /** One GeckoRuntime per process, so the controller lives with the application. */
    val browser: BrowserController by lazy {
        BrowserController(
            this,
            encryptedDns = settings.encryptedDns.value,
            adBlock = settings.adBlock.value,
            privacy = settings.privacy.value,
            privateTabs = settings.privateTabs.value,
        ).also { controller ->
            controller.runtime.autocompleteStorageDelegate = GeckoLoginStorage(logins, scope)
            // No tab outlives the app, so what earlier ones were given to upload has nobody left to read it. Done
            // here and not in onCreate, which the engine's own processes run too, each time a tab needs one.
            uploads.clear()
            controller.promptDelegate = pagePrompts
            fun tabOf(session: GeckoSession) = controller.tabs.value.firstOrNull { it.session === session }
            pagePrompts.addressOf = { session -> tabOf(session)?.url?.value }
            pagePrompts.onAsking = { session, asking -> tabOf(session)?.dialogs?.run { if (asking) opened() else answered() } }
            controller.permissionDelegate = sitePermissions
            sitePermissions.addressOf = { session -> tabOf(session)?.url?.value }
            sitePermissions.forget = controller::forgetPermission
            controller.forgetPermissions()
            controller.onUserMovedOn = { tab ->
                pagePrompts.userMovedOn(tab.session)
                sitePermissions.userMovedOn(tab.session)
            }
            controller.onTabClosing = { tab ->
                pagePrompts.closed(tab.session)
                sitePermissions.closed(tab.session)
                uploads.drop(tab.session)
                if (tab.private && controller.tabs.value.none { it !== tab && it.private }) {
                    xVideos.clearPrivate()
                    if (privateChatLazy.isInitialized()) privateChatLazy.value.newChat()
                }
            }
            controller.historyDelegate = BrowsingHistory(history, scope)
            controller.onTitleChange = { tab, title ->
                if (!tab.private) {
                    val url = tab.url.value
                    scope.launch { history.setTitle(url, title) }
                }
            }
            controller.strings = settings::strings
            controller.onPageLoaded = { tab -> translations.onPageLoaded(tab) }
            // Reading one of X's answers can take a moment; the engine's thread does not wait for it.
            controller.onXAnswer = { body, page, private ->
                scope.launch(Dispatchers.Default) { xVideos.take(body, page, private) }
            }
            controller.onDownload = { response ->
                fun header(name: String) = response.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                val body = response.body
                if (body != null) {
                    val type = header("Content-Type")
                    downloads.save(
                        name = downloadFileName(header("Content-Disposition"), response.uri, type),
                        mime = bareMimeType(type),
                        length = header("Content-Length")?.toLongOrNull(),
                        body = body,
                    )
                }
            }
            scope.launch { settings.adBlock.collect(controller::setAdBlock) }
            scope.launch { settings.encryptedDns.collect(controller::setEncryptedDns) }
            scope.launch { settings.privacy.collect(controller::setPrivacy) }
            scope.launch { settings.privateTabs.collect(controller::setPrivateTabs) }
        }
    }

    val translations: PageTranslations by lazy {
        // Should the translation model be retired, the chat model takes over rather than every page failing.
        val model = TranslationModel(TRANSLATION_MODEL) { settings.modelBlocking() }
        // A chunk's translation can run longer than its source; room for it, so the reply is not cut off.
        val client = HttpClaudeClient(settings::apiKeyBlocking, model::current, maxTokens = 8_192)
        val translator = Translator(ClaudeTranslationClient { system, user ->
            model.withFallback { client.send(system, listOf(Message("user", listOf(Block.Text(user)))), emptyList()) }
                .content.filterIsInstance<Block.Text>().joinToString("") { it.text }
        })
        PageTranslations(
            translator = translator,
            scope = scope,
            automatic = { settings.autoTranslate.value },
            target = { settings.translateTarget.value },
            hasKey = { settings.apiKeyBlocking() != null },
        )
    }

    val downloads: Downloads by lazy { Downloads(this, OkHttpClient(), scope, settings::strings) }

    /** The videos of the X posts the open pages have been sent. */
    val xVideos = XVideos()

    /** Saves the video the current page's post has, at its best quality; null when the page has none known. */
    private suspend fun saveCurrentVideo(): String? {
        val tab = browser.current.value
        val url = tab.url.value
        val post = xVideos.postAt(url, private = tab.private) ?: return null
        // An address that points at the second of several videos saves that one.
        val index = ((xPostRef(url)?.video ?: 1) - 1).coerceIn(0, post.videos.lastIndex)
        val name = xFileName(post, index, post.videos.size)
        downloads.fetch(post.videos[index].best.url, name, "video/mp4")
        return name
    }

    /** Hardware keyboard shortcuts, from the activity that sees the keys to the screen that acts on them. */
    val shortcuts = MutableSharedFlow<KeyShortcut>(extraBufferCapacity = 8)

    val updater: Updater by lazy {
        Updater(
            installedVersion = BuildConfig.VERSION_NAME,
            // A debug build is a different app id; the release APK would install beside it, not over it.
            enabled = !BuildConfig.DEBUG,
            dir = File(cacheDir, "update"),
            install = { installApk(this, it) },
            lastCheck = { settings.lastUpdateCheck },
            saveLastCheck = { settings.lastUpdateCheck = it },
        )
    }

    private fun newChatModel(): ChatViewModel {
        val client = HttpClaudeClient(settings::apiKeyBlocking, settings::modelBlocking)
        val loop = AgentLoop(client, browser.pageDriver, videoSaver = ::saveCurrentVideo, strings = settings::strings)
        return ChatViewModel(loop, scope, settings::strings)
    }

    private val normalChatLazy = lazy { newChatModel() }
    private val privateChatLazy = lazy { newChatModel() }

    /** Separate chat sessions for normal and private tabs so private page data never leaks across. */
    fun chatFor(private: Boolean): ChatViewModel = if (private) privateChatLazy.value else normalChatLazy.value

    /** The chat session for whichever tab is active now. */
    val chat: ChatViewModel get() = chatFor(browser.current.value.private)

    /** Wipes every initialized chat session, used when clearing browsing data. */
    fun clearChats() {
        if (normalChatLazy.isInitialized()) normalChatLazy.value.newChat()
        if (privateChatLazy.isInitialized()) privateChatLazy.value.newChat()
    }
}
