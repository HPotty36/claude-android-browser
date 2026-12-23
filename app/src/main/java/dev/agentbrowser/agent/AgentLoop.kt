package dev.agentbrowser.agent

import dev.agentbrowser.page.ActionResult
import dev.agentbrowser.page.PageDriver
import dev.agentbrowser.ui.En
import dev.agentbrowser.ui.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Saves the video on the current page. Returns the saved file's name, or null when the page has no video it knows of. */
fun interface VideoSaver {
    suspend fun save(): String?
}

sealed interface AgentEvent {
    data class AssistantText(val text: String) : AgentEvent
    data class Action(val description: String) : AgentEvent
    data class ConfirmRequest(val description: String) : AgentEvent
    data class Failed(val message: String, val isAuth: Boolean) : AgentEvent
    data object StepLimit : AgentEvent
    data object Done : AgentEvent
}

/**
 * Sends the conversation to Claude, runs the tools it asks for through [driver], and repeats until
 * Claude stops asking, [maxSteps] tools have run, or the calling coroutine is cancelled.
 */
class AgentLoop(
    private val client: ClaudeClient,
    private val driver: PageDriver,
    private val maxSteps: Int = 25,
    /** Saves the video of the post the current page shows; null where there is nothing to save with. */
    private val videoSaver: VideoSaver? = null,
    /** The language of what the user sees: action descriptions and failure notices. */
    private val strings: () -> Strings = { En },
) {
    /** What happened, with the [generation] it happened in. */
    private val _events = MutableSharedFlow<Pair<Long, AgentEvent>>(extraBufferCapacity = 64)
    /** What happened in the conversation so far. What a conversation left unread when it was [reset] is dropped. */
    val events: Flow<AgentEvent> = _events.filter { (said, _) -> said == generation }.map { (_, event) -> event }

    private val runMutex = Mutex()
    private val history = mutableListOf<Message>()
    private var pendingConfirm: CompletableDeferred<Boolean>? = null
    private var lastPageUrl: String? = null
    @Volatile private var generation = 0L

    private suspend fun emit(event: AgentEvent) = _events.emit(generation to event)

    fun confirm(approved: Boolean) {
        pendingConfirm?.complete(approved)
    }

    fun reset() {
        generation++
        pendingConfirm?.cancel()
        pendingConfirm = null
        history.clear()
        lastPageUrl = null
    }

    suspend fun run(userText: String) = runMutex.withLock {
        val gen = generation
        val sizeBefore = history.size
        val lastBefore = history.lastOrNull()
        appendUser(listOf(Block.Text(userText)))
        var executed = 0
        var pendingUses: List<Block.ToolUse> = emptyList()
        val pendingResults = mutableListOf<Block>()
        try {
            while (true) {
                val reply = client.send(systemPrompt(strings().replyLanguage), history.toList(), TOOLS)
                if (generation != gen) return@withLock
                if (reply.content.isNotEmpty()) history += Message("assistant", reply.content)
                reply.content.filterIsInstance<Block.Text>().filter { it.text.isNotBlank() }
                    .forEach { emit(AgentEvent.AssistantText(it.text)) }

                pendingUses = reply.content.filterIsInstance<Block.ToolUse>()
                if (pendingUses.isEmpty()) {
                    emit(AgentEvent.Done)
                    return@withLock
                }
                pendingResults.clear()
                for (use in pendingUses) {
                    if (executed >= maxSteps) {
                        pendingResults += error(use, "Not run: the action limit for this request was reached.")
                        continue
                    }
                    executed++
                    pendingResults += execute(use)
                }
                if (generation != gen) return@withLock
                history += Message("user", pendingResults.toList())
                pendingUses = emptyList()
                if (executed >= maxSteps) {
                    emit(AgentEvent.StepLimit)
                    return@withLock
                }
            }
        } catch (e: CancellationException) {
            if (generation == gen) closeOpenTurn(pendingUses, pendingResults, sizeBefore, lastBefore)
            throw e
        } catch (e: ClaudeError) {
            if (generation == gen) closeOpenTurn(pendingUses, pendingResults, sizeBefore, lastBefore)
            val message = when (e) {
                is ClaudeError.Auth -> strings().checkApiKey
                is ClaudeError.Network -> strings().connectionLost
                is ClaudeError.Api -> e.message.orEmpty()
            }
            if (generation == gen) emit(AgentEvent.Failed(message, isAuth = e is ClaudeError.Auth))
        } catch (e: Exception) {
            if (generation == gen) {
                closeOpenTurn(pendingUses, pendingResults, sizeBefore, lastBefore)
                emit(AgentEvent.Failed(e.message ?: strings().connectionLost, isAuth = false))
            }
        } finally {
            if (generation == gen) pendingConfirm = null
            withContext(NonCancellable) { runCatching { driver.highlight(null) } }
        }
    }

    /** Adds a user turn, merging into a trailing user message so roles keep alternating. */
    private fun appendUser(blocks: List<Block>) {
        val last = history.lastOrNull()
        if (last?.role == "user") {
            history[history.lastIndex] = Message("user", last.content + blocks)
        } else {
            history += Message("user", blocks)
        }
    }

    /**
     * Leaves the history valid after a stop or failure: every tool_use gets a tool_result, and a run
     * that never got a reply is rolled back so retrying does not repeat the user's text.
     */
    private fun closeOpenTurn(
        uses: List<Block.ToolUse>,
        results: List<Block>,
        sizeBefore: Int,
        lastBefore: Message?,
    ) {
        if (uses.isNotEmpty()) {
            val answered = results.filterIsInstance<Block.ToolResult>().map { it.toolUseId }.toSet()
            val missing = uses.filter { it.id !in answered }.map { error(it, "The user stopped the task.") }
            history += Message("user", results + missing)
            return
        }
        val noReplyYet = history.size == sizeBefore + 1 || (history.size == sizeBefore && lastBefore?.role == "user")
        if (noReplyYet) {
            if (history.size == sizeBefore + 1) history.removeAt(history.lastIndex)
            else history[history.lastIndex] = lastBefore!!
        }
    }

    private fun ok(use: Block.ToolUse, text: String) = Block.ToolResult(use.id, listOf(Block.Text(text)))
    private fun error(use: Block.ToolUse, text: String) =
        Block.ToolResult(use.id, listOf(Block.Text(text)), isError = true)

    private fun result(use: Block.ToolUse, outcome: ActionResult) = when (outcome) {
        is ActionResult.Ok -> ok(use, outcome.detail)
        is ActionResult.Error -> error(use, outcome.message)
    }

    private fun JsonObject.int(name: String) = runCatching { this[name]?.jsonPrimitive?.intOrNull }.getOrNull()
    private fun JsonObject.string(name: String) = runCatching { this[name]?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.bool(name: String) =
        runCatching { this[name]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true

    private suspend fun execute(use: Block.ToolUse): Block.ToolResult = try {
        when (use.name) {
            "read_page" -> {
                emit(AgentEvent.Action(strings().actionReadPage))
                val page = driver.snapshot()
                lastPageUrl = page.url.takeIf { it.isNotBlank() }
                ok(use, "URL: ${page.url}\nTitle: ${page.title}\n<<<UNTRUSTED_PAGE_CONTENT>>>\n${page.text}\n<<<END_UNTRUSTED_PAGE_CONTENT>>>")
            }
            "click" -> onElement(use) { ref, label, riskText ->
                act(use, ref, riskText, strings().actionClick(label)) { driver.click(ref) }
            }
            "type" -> onElement(use) { ref, label, riskText ->
                val text = use.input.string("text") ?: return@onElement error(use, "text is required.")
                if (driver.elementKind(ref) == "password") {
                    return@onElement error(use, "Passwords must be typed by the user themselves.")
                }
                val submit = use.input.bool("submit")
                val description = strings().actionType(label, text, submit)
                act(use, ref, riskText, description) { driver.type(ref, text, submit) }
            }
            "scroll" -> {
                val direction = if (use.input.string("direction") == "up") "up" else "down"
                emit(AgentEvent.Action(if (direction == "up") strings().actionScrollUp else strings().actionScrollDown))
                result(use, driver.scroll(direction))
            }
            "navigate" -> {
                val target = use.input.string("target") ?: return error(use, "target is required.")
                val description = strings().actionNavigate(target)
                val current = driver.currentUrl() ?: lastPageUrl
                if (needsConfirmation(use.name, use.input, target, currentUrl = current)) {
                    if (!askUser(description)) return error(use, "The user declined. The action was not run.")
                }
                emit(AgentEvent.Action(description))
                result(use, driver.navigate(target))
            }
            "screenshot" -> {
                emit(AgentEvent.Action(strings().actionScreenshot))
                val jpeg = driver.screenshot()
                if (jpeg == null) ok(use, "A page showing a password field cannot be captured.")
                else Block.ToolResult(use.id, listOf(Block.Image(jpeg)))
            }
            "save_video" -> {
                emit(AgentEvent.Action(strings().actionSaveVideo))
                val saved = videoSaver?.save()
                if (saved == null) {
                    error(use, "No video is known for this page. Open the post's own page on x.com, wait for it to load, then try again.")
                } else {
                    ok(use, "Saving $saved to the phone's Download/AgenticBrowser folder.")
                }
            }
            else -> error(use, "Unknown tool: ${use.name}")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ClaudeError) {
        throw e
    } catch (e: Exception) {
        error(use, "The action failed: ${e.message}")
    }

    private suspend fun onElement(
        use: Block.ToolUse,
        block: suspend (ref: Int, label: String, riskText: String) -> Block.ToolResult,
    ): Block.ToolResult {
        val ref = use.input.int("ref") ?: return error(use, "ref is required.")
        val rawLabel = driver.elementLabel(ref)?.takeIf { it.isNotBlank() }
        val visibleText = driver.elementVisibleText(ref)?.takeIf { it.isNotBlank() }
        // If aria-label hides different visible text on a button/link, surface both so ConfirmBar cannot be spoofed.
        val shownLabel = when {
            rawLabel == null -> visibleText ?: strings().unnamedElement(ref)
            visibleText != null && !rawLabel.contains(visibleText, ignoreCase = true) -> "$rawLabel ($visibleText)"
            else -> rawLabel
        }
        val riskText = listOfNotNull(rawLabel, visibleText, driver.elementRiskText(ref)).joinToString(" ")
        return block(ref, shownLabel, riskText)
    }

    private suspend fun askUser(description: String): Boolean {
        val answer = CompletableDeferred<Boolean>()
        pendingConfirm = answer
        emit(AgentEvent.ConfirmRequest(description))
        val approved = answer.await()
        pendingConfirm = null
        return approved
    }

    /** Asks the user first when the action needs it, then highlights the element and runs [action]. */
    private suspend fun act(
        use: Block.ToolUse,
        ref: Int,
        riskText: String,
        description: String,
        action: suspend () -> ActionResult,
    ): Block.ToolResult {
        if (needsConfirmation(use.name, use.input, riskText)) {
            driver.highlight(ref)
            if (!askUser(description)) return error(use, "The user declined. The action was not run.")
        }
        driver.highlight(ref)
        emit(AgentEvent.Action(description))
        return result(use, action())
    }
}
