package dev.agentbrowser.prompt

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.MimeTypeMap
import java.util.WeakHashMap
import dev.agentbrowser.passwords.LoginPromptDelegate
import dev.agentbrowser.site.originOf
import dev.agentbrowser.site.siteOf
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

private fun onMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
}

/**
 * A question a page puts to the user (an alert, a list to pick from, a file to upload...), from the tab showing
 * [session]; [site] is the host the question is shown as coming from. It is answered once: an answer, [dismiss],
 * or the page taking the question back takes it off the list.
 */
sealed class PagePrompt(
    val session: GeckoSession,
    val site: String,
    private val base: BasePrompt,
    private val result: GeckoResult<PromptResponse>,
) {
    internal var done: (PagePrompt) -> Unit = {}
    private val answered = AtomicBoolean(false)

    /** Set when the page has shown dialog after dialog: stops the rest of them from this page. */
    internal var stopper: (() -> Unit)? = null

    /** Whether the user is offered to stop this page's dialogs. */
    val canStopPage: Boolean get() = stopper != null

    /** Answers no, and no more alerts, confirms or prompts from this site reach the user until they reload or go elsewhere. */
    fun stopPage() {
        stopper?.invoke()
        dismiss()
    }

    /** The heading the engine gave, if any: a shared page's title, say. */
    protected val title: String? get() = base.title?.takeIf { it.isNotBlank() }

    protected fun reply(response: () -> PromptResponse) {
        if (!answered.compareAndSet(false, true)) return
        done(this)
        onMain { result.complete(response()) }
    }

    /** An answer that takes a while to put together (copying a picked file), put together off the main thread. */
    protected fun replyInBackground(response: () -> PromptResponse) {
        if (!answered.compareAndSet(false, true)) return
        done(this)
        thread(name = "page-prompt") {
            val answer = runCatching(response).getOrElse { base.dismiss() }
            onMain { result.complete(answer) }
        }
    }

    /** The page took the question back (it went away, or answered it itself). */
    internal fun withdrawn() {
        if (answered.compareAndSet(false, true)) done(this)
    }

    /** No answer: what closing the question or pressing back means. */
    open fun dismiss() = reply { base.dismiss() }

    /** `alert()`: a message with one button. */
    class Message internal constructor(
        session: GeckoSession, val source: DialogSource, val message: String,
        prompt: PromptDelegate.AlertPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, source.site, prompt, result) {
        fun ok() = dismiss()
    }

    /** `confirm()`: yes or no. */
    class Question internal constructor(
        session: GeckoSession, val source: DialogSource, val message: String,
        private val prompt: PromptDelegate.ButtonPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, source.site, prompt, result) {
        fun answer(yes: Boolean) = reply {
            prompt.confirm(if (yes) PromptDelegate.ButtonPrompt.Type.POSITIVE else PromptDelegate.ButtonPrompt.Type.NEGATIVE)
        }
    }

    /** `prompt()`: a line of text. */
    class Input internal constructor(
        session: GeckoSession, val source: DialogSource, val message: String, val defaultValue: String,
        private val prompt: PromptDelegate.TextPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, source.site, prompt, result) {
        fun submit(text: String) = reply { prompt.confirm(text) }
    }

    /** A site, or a proxy, asking to sign in with the browser's own box (HTTP authentication). */
    class SignIn internal constructor(
        session: GeckoSession, site: String, val message: String,
        val needsUsername: Boolean, val username: String, val failedBefore: Boolean,
        private val prompt: PromptDelegate.AuthPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun submit(username: String, password: String) = reply {
            if (needsUsername) prompt.confirm(username, password) else prompt.confirm(password)
        }
    }

    /** A `<select>` list; several can be picked when [multiple]. */
    class Options internal constructor(
        session: GeckoSession, site: String, val multiple: Boolean, val rows: List<OptionRow>,
        private val prompt: PromptDelegate.ChoicePrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun choose(ids: List<String>) = reply {
            if (multiple) prompt.confirm(ids.toTypedArray()) else ids.firstOrNull()?.let(prompt::confirm) ?: prompt.dismiss()
        }
    }

    /** A date, month, week, time, or date-and-time field. */
    class DateTime internal constructor(
        session: GeckoSession, site: String, val kind: DateKind,
        val value: String, val min: String?, val max: String?,
        private val prompt: PromptDelegate.DateTimePrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun set(value: String) = reply { prompt.confirm(value) }
        fun clear() = set("")
    }

    /** A colour field. */
    class ColorPick internal constructor(
        session: GeckoSession, site: String, val value: String, val suggested: List<String>,
        private val prompt: PromptDelegate.ColorPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun set(color: String) = reply { prompt.confirm(color) }
    }

    /** A file field: the files it takes, whether several, and what the user can pick them from. */
    class Files internal constructor(
        session: GeckoSession, site: String, val types: AcceptedFiles, val multiple: Boolean,
        val sources: List<FileSource>, private val uploads: UploadFiles,
        private val prompt: PromptDelegate.FilePrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        /** Gives the page [uris], copied where it can read them; none, or none readable, is no answer. */
        fun pick(uris: List<Uri>) {
            if (uris.isEmpty()) return dismiss()
            replyInBackground {
                val local = uris.mapNotNull { uploads.copyFor(session, it) }
                when {
                    local.isEmpty() -> prompt.dismiss()
                    multiple -> prompt.confirm(uploads.context, local.toTypedArray())
                    else -> prompt.confirm(uploads.context, local.first())
                }
            }
        }

        internal var launched: Boolean = false
        internal var pendingCapture: UploadFiles.Capture? = null
        internal var waitingFor: FileSource? = null

        /** Where the camera app is to put a photo or a video for the page. */
        fun newCapture(video: Boolean): UploadFiles.Capture = uploads.newCapture(session, video)

        /** Gives the page the photo or video just taken. */
        fun taken(capture: UploadFiles.Capture) = reply { prompt.confirm(uploads.context, Uri.fromFile(capture.file)) }
    }

    /** A page that would lose what the user typed asks before it is left. */
    class LeavePage internal constructor(
        session: GeckoSession, site: String,
        private val prompt: PromptDelegate.BeforeUnloadPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun leave(yes: Boolean) = reply { prompt.confirm(if (yes) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
    }

    /** Reloading a page that was the answer to a form would send the form again. */
    class Resend internal constructor(
        session: GeckoSession, site: String,
        private val prompt: PromptDelegate.RepostConfirmPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        fun resend(yes: Boolean) = reply { prompt.confirm(if (yes) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
    }

    /** A window the page tried to open without being tapped, which the browser held back. */
    class Popup internal constructor(
        session: GeckoSession, site: String, val target: String?,
        private val prompt: PromptDelegate.PopupPrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        internal var blocker: () -> Unit = {}

        fun open(yes: Boolean) = reply { prompt.confirm(if (yes) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }

        /** No, and no more windows from this site are asked about until the user reloads or goes elsewhere. */
        fun block() {
            blocker()
            open(false)
        }
    }

    /** `navigator.share()`: handed to Android's share sheet rather than asked about. */
    class Share internal constructor(
        session: GeckoSession, site: String, val text: String?, val url: String?,
        private val prompt: PromptDelegate.SharePrompt, result: GeckoResult<PromptResponse>,
    ) : PagePrompt(session, site, prompt, result) {
        val heading: String? get() = title
        fun shared(ok: Boolean) = reply {
            prompt.confirm(if (ok) PromptDelegate.SharePrompt.Result.SUCCESS else PromptDelegate.SharePrompt.Result.FAILURE)
        }
    }
}

/** The engine's list entry, as the list is shown. */
private fun PromptDelegate.ChoicePrompt.Choice.node(): ChoiceNode =
    ChoiceNode(id, label.orEmpty(), disabled, selected, separator, items?.map { it.node() })

/**
 * Every question a page can put to the user, kept in [prompts] for the screen to show one at a time. Saving and
 * filling in passwords is the [logins] delegate's.
 */
class PagePromptDelegate(private val logins: LoginPromptDelegate, private val uploads: UploadFiles) : PromptDelegate {
    private val _prompts = MutableStateFlow<List<PagePrompt>>(emptyList())
    val prompts: StateFlow<List<PagePrompt>> = _prompts

    /** The address of the page in the tab showing a session; set by the app. */
    @Volatile var addressOf: (GeckoSession) -> String? = { null }

    /** Told when a page puts a question to the user (true) and when it has its answer (false); set by the app. */
    @Volatile var onAsking: (GeckoSession, Boolean) -> Unit = { _, _ -> }

    private fun hostIn(session: GeckoSession): String = addressOf(session)?.let(::siteOf).orEmpty()
    private fun originIn(session: GeckoSession): String = addressOf(session)?.let(::originOf).orEmpty()
    private fun sourceOf(session: GeckoSession, prompt: BasePrompt) = dialogSource(prompt.title, addressOf(session))

    /** What a tab's pages have shown, and the sites the user has told to stop. */
    private class InTab {
        /** The run of alerts, confirms and prompts so far, and when the last was answered. */
        var streak = 0
        var answeredAt: Long? = null
        val dialogsStopped = mutableSetOf<String>()
        val popupsBlocked = mutableSetOf<String>()
    }
    private val tabs = WeakHashMap<GeckoSession, InTab>()
    private fun inTab(session: GeckoSession) = tabs.getOrPut(session) { InTab() }

    /** The user reloaded, went back or opened another page in the tab: a site told to stop may ask once more. */
    fun userMovedOn(session: GeckoSession) {
        tabs[session]?.run {
            dialogsStopped.clear()
            popupsBlocked.clear()
        }
    }

    /** The tab is closing; its pages' questions are answered no. */
    fun closed(session: GeckoSession) {
        _prompts.value.filter { it.session === session }.forEach { it.dismiss() }
        logins.closed(session)
        tabs.remove(session)
    }

    private fun show(
        prompt: PagePrompt,
        base: BasePrompt,
        blocksPage: Boolean = true,
        onAnswered: () -> Unit = {},
    ) {
        if (blocksPage) onAsking(prompt.session, true)
        prompt.done = { finished ->
            onAnswered()
            _prompts.update { list -> list.filter { it !== finished } }
            if (blocksPage) onAsking(finished.session, false)
        }
        base.delegate = object : PromptDelegate.PromptInstanceDelegate {
            override fun onPromptDismiss(dismissed: BasePrompt) = prompt.withdrawn()
        }
        _prompts.update { it + prompt }
    }

    private inline fun ask(
        base: BasePrompt,
        blocksPage: Boolean = true,
        make: (GeckoResult<PromptResponse>) -> PagePrompt,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        show(make(result), base, blocksPage = blocksPage)
        return result
    }

    /**
     * [ask] for an alert, a confirm or a prompt: answered no at once while the user has stopped this site's
     * dialogs, and offering to stop them once the page shows them one after another. The site is what counts, not
     * the address: a page can change that itself, down to the part after the #, without the user doing anything.
     */
    private inline fun dialog(
        session: GeckoSession,
        base: BasePrompt,
        make: (GeckoResult<PromptResponse>) -> PagePrompt,
    ): GeckoResult<PromptResponse> {
        val origin = originIn(session)
        val tab = inTab(session)
        if (origin in tab.dialogsStopped) return GeckoResult.fromValue(base.dismiss())
        tab.streak = nextStreak(tab.streak, tab.answeredAt, SystemClock.elapsedRealtime())
        val result = GeckoResult<PromptResponse>()
        val prompt = make(result)
        if (offersToStop(tab.streak)) prompt.stopper = { tab.dialogsStopped += origin }
        show(prompt, base) { tab.answeredAt = SystemClock.elapsedRealtime() }
        return result
    }

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt) =
        dialog(session, prompt) { PagePrompt.Message(session, sourceOf(session, prompt), prompt.message.orEmpty(), prompt, it) }

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt) =
        dialog(session, prompt) { PagePrompt.Question(session, sourceOf(session, prompt), prompt.message.orEmpty(), prompt, it) }

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt) =
        dialog(session, prompt) {
            PagePrompt.Input(session, sourceOf(session, prompt), prompt.message.orEmpty(), prompt.defaultValue.orEmpty(), prompt, it)
        }

    override fun onAuthPrompt(session: GeckoSession, prompt: PromptDelegate.AuthPrompt): GeckoResult<PromptResponse> {
        val options = prompt.authOptions
        val flags = options.flags
        // Block cross-origin subresource auth prompts (e.g. embedded <img src=".../401"> phishing).
        if ((flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.CROSS_ORIGIN_SUB_RESOURCE) != 0) {
            return GeckoResult.fromValue(prompt.dismiss())
        }
        val uri = options.uri
        val where = when {
            uri != null && uri.startsWith("http://", ignoreCase = true) -> "http://${siteOf(uri)}"
            uri != null -> siteOf(uri)
            else -> hostIn(session)
        }
        return ask(prompt) {
            PagePrompt.SignIn(
                session, where, prompt.message.orEmpty(),
                needsUsername = (flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) == 0,
                username = options.username.orEmpty(),
                failedBefore = (flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.PREVIOUS_FAILED) != 0,
                prompt = prompt, result = it,
            )
        }
    }

    override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt) = ask(prompt) {
        PagePrompt.Options(
            session, hostIn(session),
            multiple = prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE,
            rows = optionRows(prompt.choices.map { choice -> choice.node() }),
            prompt = prompt, result = it,
        )
    }

    override fun onDateTimePrompt(session: GeckoSession, prompt: PromptDelegate.DateTimePrompt): GeckoResult<PromptResponse> {
        val kind = when (prompt.type) {
            PromptDelegate.DateTimePrompt.Type.MONTH -> DateKind.MONTH
            PromptDelegate.DateTimePrompt.Type.WEEK -> DateKind.WEEK
            PromptDelegate.DateTimePrompt.Type.TIME -> DateKind.TIME
            PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL -> DateKind.DATE_TIME
            else -> DateKind.DATE
        }
        return ask(prompt) {
            PagePrompt.DateTime(
                session, hostIn(session), kind, prompt.defaultValue.orEmpty(),
                prompt.minValue?.takeIf { v -> v.isNotBlank() }, prompt.maxValue?.takeIf { v -> v.isNotBlank() }, prompt, it,
            )
        }
    }

    override fun onColorPrompt(session: GeckoSession, prompt: PromptDelegate.ColorPrompt) = ask(prompt) {
        PagePrompt.ColorPick(
            session, hostIn(session), normalizeColor(prompt.defaultValue.orEmpty()) ?: "#000000",
            prompt.predefinedValues.orEmpty().mapNotNull(::normalizeColor), prompt, it,
        )
    }

    override fun onFilePrompt(session: GeckoSession, prompt: PromptDelegate.FilePrompt): GeckoResult<PromptResponse>? {
        // A folder to upload whole is not something Android's pickers hand back as files.
        if (prompt.type == PromptDelegate.FilePrompt.Type.FOLDER) return GeckoResult.fromValue(prompt.dismiss())
        val types = acceptedTypes(prompt.mimeTypes.orEmpty().toList()) { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        val capture = prompt.capture != PromptDelegate.FilePrompt.Capture.NONE
        return ask(prompt) {
            PagePrompt.Files(
                session, hostIn(session), types,
                multiple = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE,
                sources = fileSources(types, capture),
                uploads = uploads,
                prompt = prompt, result = it,
            )
        }
    }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: PromptDelegate.BeforeUnloadPrompt) =
        ask(prompt) { PagePrompt.LeavePage(session, hostIn(session), prompt, it) }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: PromptDelegate.RepostConfirmPrompt) =
        ask(prompt) { PagePrompt.Resend(session, hostIn(session), prompt, it) }

    // A page does not wait for the answer, so it can ask for window after window; one question at a time is enough.
    override fun onPopupPrompt(session: GeckoSession, prompt: PromptDelegate.PopupPrompt): GeckoResult<PromptResponse> {
        val origin = originIn(session)
        val tab = inTab(session)
        if (origin in tab.popupsBlocked || _prompts.value.any { it is PagePrompt.Popup && it.session === session }) {
            return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
        }
        return ask(prompt, blocksPage = false) { result ->
            PagePrompt.Popup(session, hostIn(session), prompt.targetUri, prompt, result).apply {
                blocker = { tab.popupsBlocked += origin }
            }
        }
    }

    override fun onSharePrompt(session: GeckoSession, prompt: PromptDelegate.SharePrompt) =
        ask(prompt) { PagePrompt.Share(session, hostIn(session), prompt.text, prompt.uri, prompt, it) }

    override fun onLoginSave(
        session: GeckoSession,
        request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>,
    ) = logins.onLoginSave(session, request)

    override fun onLoginSelect(
        session: GeckoSession,
        request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>,
    ) = logins.onLoginSelect(session, request)
}
