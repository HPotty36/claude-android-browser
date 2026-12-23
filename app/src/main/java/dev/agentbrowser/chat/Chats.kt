package dev.agentbrowser.chat

/**
 * The conversation of the normal tabs and that of the private ones, kept apart so that what Claude read in a
 * private tab is never sent along with a question asked in a normal one, nor the other way round.
 */
class Chats(private val create: (private: Boolean) -> ChatViewModel) {
    private val open = mutableMapOf<Boolean, ChatViewModel>()

    /** The conversation of the private tabs, or of the normal ones. */
    fun of(private: Boolean): ChatViewModel = open.getOrPut(private) { create(private) }

    /**
     * The user is now looking at a private tab, or at a normal one. Claude still at work in the other conversation
     * stops: its stop button and its questions went out of sight with it.
     */
    fun movedTo(private: Boolean) {
        open[!private]?.stopForTab()
    }

    /** The last private tab is closing. */
    fun forgetPrivate() {
        open[true]?.newChat()
    }

    fun forgetAll() = open.values.forEach { it.newChat() }
}
