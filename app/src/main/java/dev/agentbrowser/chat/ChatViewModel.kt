package dev.agentbrowser.chat

import dev.agentbrowser.agent.AgentEvent
import dev.agentbrowser.agent.AgentLoop
import dev.agentbrowser.ui.En
import dev.agentbrowser.ui.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface ChatItem {
    data class User(val text: String) : ChatItem
    data class Assistant(val text: String) : ChatItem
    data class Action(val text: String) : ChatItem
    data class Notice(val text: String, val openSettings: Boolean = false) : ChatItem
}

/** Turns [AgentLoop] events into what the chat panel shows. Lives as long as [scope]. */
class ChatViewModel(
    private val loop: AgentLoop,
    private val scope: CoroutineScope,
    private val strings: () -> Strings = { En },
) {
    private val _items = MutableStateFlow<List<ChatItem>>(emptyList())
    private val _running = MutableStateFlow(false)
    private val _pendingConfirm = MutableStateFlow<String?>(null)
    val items: StateFlow<List<ChatItem>> = _items
    val running: StateFlow<Boolean> = _running
    /** Description of the action waiting for the user's approval, or null. */
    val pendingConfirm: StateFlow<String?> = _pendingConfirm

    private var job: Job? = null

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { loop.events.collect(::onEvent) }
    }

    private fun add(item: ChatItem) {
        _items.value = _items.value + item
    }

    // The last words of a run arrive after it is over, so they are shown whether or not one is running.
    private fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.AssistantText -> add(ChatItem.Assistant(event.text))
            is AgentEvent.Action -> add(ChatItem.Action(event.description))
            // A run that was stopped meanwhile no longer waits for the answer.
            is AgentEvent.ConfirmRequest -> if (_running.value) _pendingConfirm.value = event.description
            is AgentEvent.Failed -> add(ChatItem.Notice(event.message, openSettings = event.isAuth))
            AgentEvent.StepLimit -> add(ChatItem.Notice(strings().stepLimitReached))
            AgentEvent.Done -> Unit
        }
    }

    fun send(text: String) {
        if (_running.value || text.isBlank()) return
        val trimmed = text.trim()
        add(ChatItem.User(trimmed))
        _running.value = true
        val previous = job
        lateinit var current: Job
        current = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (previous != null && previous.isActive) previous.cancelAndJoin()
                loop.run(trimmed)
            } finally {
                if (job === current) {
                    _running.value = false
                    _pendingConfirm.value = null
                    job = null
                }
            }
        }
        job = current
        current.start()
    }

    fun stop() = stop(strings().stopped)

    /** The user went to a tab of the other kind, which has a conversation of its own. */
    fun stopForTab() = stop(strings().stoppedForTab)

    private fun stop(why: String) {
        if (!_running.value) return
        _running.value = false
        _pendingConfirm.value = null
        job?.cancel()
        add(ChatItem.Notice(why))
    }

    fun answerConfirm(approved: Boolean) {
        _pendingConfirm.value = null
        loop.confirm(approved)
    }

    fun newChat() {
        _running.value = false
        _pendingConfirm.value = null
        job?.cancel()
        loop.reset()
        _items.value = emptyList()
    }
}
