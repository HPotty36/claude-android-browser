package dev.agentbrowser.page

import android.graphics.Bitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import dev.agentbrowser.translate.TextItem
import dev.agentbrowser.translate.TranslatablePage
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import java.io.ByteArrayOutputStream

/** [lang] is the page's own `lang` attribute, empty when it has none. */
data class PageLanguage(val lang: String, val sample: String, val hasPasswordField: Boolean)

private const val TIMEOUT_MS = 10_000L
private const val NO_RESPONSE = "The page did not respond."
private const val SCREENSHOT_MAX_SIDE = 1024

/**
 * Drives the page through the built-in extension's content script. Each page load opens a new port,
 * so commands wait for the current page's port and treat a port that closes mid-command as navigation.
 *
 * [capture] returns the visible page as a bitmap, or null when no view is attached.
 */
class GeckoPageDriver(
    private val session: GeckoSession,
    private val capture: suspend () -> Bitmap?,
    /** The questions the page has on screen for the user; it cannot answer while one is open. */
    private val dialogs: DialogWatch = DialogWatch(),
    /** Current URL of the tab this driver belongs to, when known. */
    private val pageUrl: () -> String = { "" },
) : PageDriver, TranslatablePage, WebExtension.MessageDelegate, WebExtension.PortDelegate {

    private class Pending(val port: WebExtension.Port, val reply: CompletableDeferred<JSONObject?>)

    private val port = MutableStateFlow<WebExtension.Port?>(null)
    private val pending = mutableMapOf<Int, Pending>()
    private var nextId = 1

    // Delegate callbacks arrive on the main thread, the same thread every command runs on.
    override fun onConnect(port: WebExtension.Port) {
        val previous = this.port.value
        port.setDelegate(this)
        this.port.value = port
        if (previous != null && previous !== port) {
            pending.entries.filter { it.value.port === previous }.forEach {
                pending.remove(it.key)
                it.value.reply.complete(null)
            }
        }
    }

    override fun onDisconnect(port: WebExtension.Port) {
        if (this.port.value === port) this.port.value = null
        pending.entries.filter { it.value.port === port }.forEach {
            pending.remove(it.key)
            it.value.reply.complete(null)
        }
    }

    override fun onPortMessage(message: Any, port: WebExtension.Port) {
        val json = message as? JSONObject ?: return
        if (json.optString("event") == "untranslated") {
            if (this.port.value === port) untranslated.tryEmit(Unit)
            return
        }
        val id = json.optInt("id")
        val entry = pending[id] ?: return
        if (entry.port !== port) return
        pending.remove(id)
        entry.reply.complete(json.optJSONObject("result") ?: JSONObject())
    }

    // The page says so at most once per pause in its changes; one waiting is enough to act on.
    private val untranslated = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val changes: Flow<Unit> = untranslated

    private sealed interface Reply {
        data class Result(val json: JSONObject) : Reply
        data object Navigated : Reply
        data object NoResponse : Reply
    }

    /** Sends the page a command. A question it has on screen for the user stops the clock, unless [waitForUser] is off. */
    private suspend fun call(
        cmd: String,
        args: JSONObject = JSONObject(),
        timeoutMs: Long = TIMEOUT_MS,
        waitForUser: Boolean = true,
    ): Reply =
        withContext(Dispatchers.Main) {
            suspend fun <T : Any> inTime(block: suspend CoroutineScope.() -> T): T? =
                if (waitForUser) dialogs.within(timeoutMs, block) else withTimeoutOrNull(timeoutMs, block)
            val current = inTime { port.filterNotNull().first() } ?: return@withContext Reply.NoResponse
            val id = nextId++
            val reply = CompletableDeferred<JSONObject?>()
            pending[id] = Pending(current, reply)
            try {
                current.postMessage(JSONObject().put("id", id).put("cmd", cmd).put("args", args))
                inTime<Reply> { reply.await()?.let { Reply.Result(it) } ?: Reply.Navigated } ?: Reply.NoResponse
            } finally {
                pending.remove(id)
            }
        }

    private fun toAction(reply: Reply): ActionResult = when (reply) {
        is Reply.Result -> {
            val error = reply.json.optString("error")
            if (error.isNotEmpty()) ActionResult.Error(error) else ActionResult.Ok(reply.json.optString("ok"))
        }
        Reply.Navigated -> ActionResult.Ok("Done, and the page navigated. Read the page again.")
        Reply.NoResponse -> ActionResult.Error(NO_RESPONSE)
    }

    override suspend fun snapshot(): PageSnapshot {
        repeat(2) {
            val reply = call("snapshot")
            if (reply is Reply.Result) {
                return PageSnapshot(
                    url = reply.json.optString("url"),
                    title = reply.json.optString("title"),
                    text = reply.json.optString("text"),
                    hasPasswordField = reply.json.optBoolean("hasPasswordField"),
                )
            }
        }
        return PageSnapshot("", "", "$NO_RESPONSE It may still be loading, or it is a page that cannot be read.", false)
    }

    private suspend fun info(ref: Int): JSONObject? =
        (call("info", JSONObject().put("ref", ref)) as? Reply.Result)?.json?.takeIf { !it.has("error") }

    override suspend fun elementLabel(ref: Int): String? = info(ref)?.optString("label")
    override suspend fun elementRiskText(ref: Int): String? = info(ref)?.optString("riskText")?.takeIf { it.isNotEmpty() }
    override suspend fun elementVisibleText(ref: Int): String? = info(ref)?.optString("visibleText")?.takeIf { it.isNotEmpty() }
    override suspend fun elementKind(ref: Int): String? = info(ref)?.optString("kind")
    override suspend fun currentUrl(): String? = pageUrl().takeIf { it.isNotBlank() }

    /** Runs [action] and adds to its result what the page asked the user meanwhile; Claude cannot see that itself. */
    private suspend fun noting(action: suspend () -> ActionResult): ActionResult {
        val before = dialogs.shown
        val result = action()
        if (dialogs.shown == before || result !is ActionResult.Ok) return result
        val note = if (dialogs.isOpen) "The page now shows a dialog that only the user can answer." else "The page showed the user a dialog, and they have answered it."
        return ActionResult.Ok("${result.detail} $note Read the page before doing anything else.".trim())
    }

    override suspend fun click(ref: Int): ActionResult = noting {
        toAction(call("click", JSONObject().put("ref", ref))).also { settle() }
    }

    override suspend fun type(ref: Int, text: String, submit: Boolean): ActionResult = noting {
        toAction(call("type", JSONObject().put("ref", ref).put("text", text).put("submit", submit)))
            .also { if (submit) settle() }
    }

    override suspend fun scroll(direction: String): ActionResult =
        toAction(call("scroll", JSONObject().put("direction", direction)))

    override suspend fun navigate(target: String): ActionResult = withContext(Dispatchers.Main) {
        when {
            target == "back" -> session.goBack()
            target == "forward" -> session.goForward()
            target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true) ->
                session.loadUri(target)
            else -> return@withContext ActionResult.Error("Only an http or https address, \"back\" or \"forward\" can be used.")
        }
        settle()
        ActionResult.Ok("Navigated. Read the page again.")
    }

    override suspend fun screenshot(): ByteArray? {
        // Fail closed: if the page cannot confirm it has no password/payment fields, refuse to capture.
        // Uses a read-only check so element refs from an earlier read_page stay intact.
        val reply = call("hasPassword")
        if (reply !is Reply.Result || reply.json.optBoolean("hasPasswordField", true)) return null
        val bitmap = withContext(Dispatchers.Main) { capture() } ?: return null
        return withContext(Dispatchers.Default) { toJpeg(bitmap) }
    }

    override suspend fun highlight(ref: Int?) {
        // Also runs as a task is being stopped, which must not wait for the user to answer the page.
        call("highlight", JSONObject().put("ref", ref ?: JSONObject.NULL), timeoutMs = 1_000, waitForUser = false)
    }

    /** What the page says about its language, and a sample of its text; null when the page does not answer. */
    suspend fun pageLanguage(): PageLanguage? {
        val json = (call("language") as? Reply.Result)?.json ?: return null
        return PageLanguage(json.optString("lang"), json.optString("sample"), json.optBoolean("hasPasswordField"))
    }

    override suspend fun collect(maxChars: Int): List<TextItem> {
        val reply = call("collect", JSONObject().put("maxChars", maxChars)) as? Reply.Result
        val items = reply?.json?.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optInt("id")
            TextItem(id, item.optString("text"), item.optInt("block", -id), item.optBoolean("onScreen"))
        }
    }

    override suspend fun apply(items: List<TextItem>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text)) }
        call("apply", JSONObject().put("items", array))
    }

    override suspend fun restore() {
        call("restore")
    }

    override suspend fun awaitQuiet() {
        call("quiet", timeoutMs = 4_000)
    }

    /** Gives a navigation started by the last action a moment to begin, so the next read sees the new page. */
    private suspend fun settle() = delay(700)

    private fun toJpeg(bitmap: Bitmap): ByteArray {
        val longSide = maxOf(bitmap.width, bitmap.height)
        val scaled = if (longSide <= SCREENSHOT_MAX_SIDE) bitmap else {
            val ratio = SCREENSHOT_MAX_SIDE.toFloat() / longSide
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        }
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
    }
}
